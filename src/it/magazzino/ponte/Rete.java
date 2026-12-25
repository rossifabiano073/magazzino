package it.magazzino.ponte;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.*;
import java.util.*;
import javax.net.ssl.*;

/** Connessioni cifrate: si accetta solo il certificato gia' noto, prima di inviare qualsiasi codice. */
final class Rete {
    interface Presa { Socket apri(String host, int porta) throws IOException; }

    static final class Impronta implements X509TrustManager {
        private final String attesa;
        Impronta(String attesa) { this.attesa = attesa.replace(":", "").toLowerCase(java.util.Locale.ROOT); }
        public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException { throw new CertificateException("non previsto"); }
        public void checkServerTrusted(X509Certificate[] c, String a) throws CertificateException {
            try {
                StringBuilder s = new StringBuilder();
                for (byte b : MessageDigest.getInstance("SHA-256").digest(c[0].getEncoded())) s.append(String.format("%02x", b));
                if (!s.toString().equals(attesa)) throw new CertificateException("certificato non riconosciuto");
            } catch (java.security.NoSuchAlgorithmException e) { throw new CertificateException(e); }
        }
        public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }

    /** Impronta del certificato presentato, senza fidarsene: serve solo all'abbinamento, che poi la verifica con il codice. */
    static String impronta(Presa presa, String host, int porta) throws Exception {
        final X509Certificate[][] v = new X509Certificate[1][]; SSLContext c = SSLContext.getInstance("TLS");
        c.init(null, new TrustManager[]{new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] x, String a) throws CertificateException { throw new CertificateException("non previsto"); }
            public void checkServerTrusted(X509Certificate[] x, String a) { v[0] = x; }
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }}, null);
        try (Socket s = presa.apri(host, porta); SSLSocket t = (SSLSocket) c.getSocketFactory().createSocket(s, host, porta, true)) { t.setSoTimeout(8000); t.startHandshake(); }
        StringBuilder b = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(v[0][0].getEncoded())) b.append(b.length() > 0 ? ":" : "").append(String.format("%02X", x));
        return b.toString();
    }

    private final SSLSocketFactory fabbrica;
    private final Presa presa;

    Rete(String impronta, Presa presa) throws Exception {
        SSLContext c = SSLContext.getInstance("TLS");
        c.init(null, new TrustManager[]{new Impronta(impronta)}, null);
        fabbrica = c.getSocketFactory();
        this.presa = presa;
    }

    SSLSocket cifrata(String host, int porta) throws IOException { return cifra(presa.apri(host, porta), host, porta); }
    Socket semplice(String host, int porta) throws IOException { return presa.apri(host, porta); }

    SSLSocket cifra(Socket s, String host, int porta) throws IOException {
        try {
            SSLSocket t = (SSLSocket) fabbrica.createSocket(s, host, porta, true);
            t.setSoTimeout(15000);
            t.startHandshake();
            return t;
        } catch (IOException e) { s.close(); throw e; }
    }

    /** Cerca nella sottorete /24 dell'indirizzo dato il dispositivo con il certificato atteso. Non invia alcun codice. */
    String cerca(InetAddress mio, int porta) throws InterruptedException {
        List<String> l = aperti(mio, porta, host -> { try (SSLSocket s = cifrata(host, porta)) { return true; } catch (IOException e) { return false; } }, true); return l.isEmpty() ? null : l.get(0);
    }

    /** Dispositivi della sottorete /24 con la porta aperta e che superano il controllo. */
    static List<String> aperti(InetAddress mio, int porta, java.util.function.Predicate<String> buono, boolean unoSolo) throws InterruptedException {
        byte[] b = mio.getAddress(); int io = b[3] & 255;
        java.util.concurrent.ExecutorService x = java.util.concurrent.Executors.newFixedThreadPool(32);
        List<String> r = Collections.synchronizedList(new ArrayList<>());
        for (int i = 1; i < 255; i++) {
            if (i == io) continue;
            final String host = (b[0] & 255) + "." + (b[1] & 255) + "." + (b[2] & 255) + "." + i;
            x.execute(() -> {
                if (unoSolo && !r.isEmpty()) return;
                try (Socket s = new Socket()) { s.connect(new InetSocketAddress(host, porta), 1200); } catch (IOException e) { return; }
                if (buono.test(host)) r.add(host);
            });
        }
        x.shutdown();
        try { x.awaitTermination(25, java.util.concurrent.TimeUnit.SECONDS); } finally { x.shutdownNow(); }
        synchronized (r) { return new ArrayList<>(r); }
    }

    /** Piccola richiesta HTTPS; restituisce il corpo o lancia un errore se la risposta non e' 200. */
    String http(String metodo, String host, int porta, String percorso, String token, String corpo) throws IOException {
        ByteArrayOutputStream r = new ByteArrayOutputStream(); http(metodo, host, porta, percorso, token, corpo, r, 1 << 20); return r.toString("UTF-8");
    }

    void http(String metodo, String host, int porta, String percorso, String token, String corpo, OutputStream uscita, long max) throws IOException {
        try (SSLSocket s = cifrata(host, porta)) {
            byte[] b = corpo == null ? new byte[0] : corpo.getBytes(StandardCharsets.UTF_8);
            OutputStream o = s.getOutputStream();
            o.write((metodo + " " + percorso + " HTTP/1.0\r\nHost: magazzino\r\nAuthorization: Bearer " + token
                    + "\r\nContent-Type: application/json\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            o.write(b); o.flush();
            InputStream i = new BufferedInputStream(s.getInputStream()); StringBuilder t = new StringBuilder(); int c;
            while (t.indexOf("\r\n\r\n", Math.max(0, t.length() - 4)) < 0) { if ((c = i.read()) < 0 || t.length() > 16384) throw new IOException("risposta non valida"); t.append((char) c); }
            String[] p = t.substring(0, t.indexOf("\r\n")).split(" ");
            if (p.length < 2) throw new IOException("risposta non valida");
            int codice; try { codice = Integer.parseInt(p[1]); } catch (NumberFormatException e) { throw new IOException("risposta non valida"); }
            if (codice != 200) throw new Rifiutata(codice);
            byte[] x = new byte[16384]; int n; long tot = 0;
            while ((n = i.read(x)) > 0) { tot += n; if (tot > max) throw new IOException("risposta troppo grande"); uscita.write(x, 0, n); }
        }
    }

    static final class Rifiutata extends IOException {
        final int codice;
        Rifiutata(int c) { super("il Mac ha risposto " + c); codice = c; }
    }
}
