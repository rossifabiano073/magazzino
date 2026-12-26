package it.magazzino.ponte;

import java.io.*;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.SSLSocket;

/** Client MQTT 3.1.1 minimo: ascolta i messaggi della stampante, chiede lo stato completo e manda i comandi toccati nell'app. */
final class Mqtt implements Closeable {
    private static final int MAX = 4 << 20, SILENZIO = 15000, RISPOSTA = 10000; // spegnendola la stampante non saluta: se ne accorge solo chi chiede
    private final SSLSocket s;
    private final DataInputStream in;
    private final OutputStream out;
    private final String seriale;

    Mqtt(Rete r, String host, String codice, String seriale) throws IOException {
        this.seriale = seriale; s = r.cifrata(host, 8883);
        try {
            in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            out = s.getOutputStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream(); DataOutputStream d = new DataOutputStream(b);
            d.writeUTF("MQTT"); d.writeByte(4); d.writeByte(0xC2); d.writeShort(300);
            d.writeUTF("magazzino-" + Long.toHexString(new java.security.SecureRandom().nextLong())); d.writeUTF("bblp"); d.writeUTF(codice);
            invia(0x10, b.toByteArray());
            int tipo = in.readUnsignedByte(); byte[] c = corpo();
            if (tipo >> 4 != 2 || c.length < 2) throw new IOException("risposta inattesa dalla stampante");
            if (c[1] == 4 || c[1] == 5) throw new CodiceErrato();
            if (c[1] != 0) throw new IOException("la stampante rifiuta il collegamento (" + c[1] + ")");
            b.reset(); d.writeShort(1); d.writeUTF("device/" + seriale + "/report"); d.writeByte(0);
            invia(0x82, b.toByteArray());
            manda("{\"pushing\":{\"sequence_id\":\"0\",\"command\":\"pushall\"}}");
            s.setSoTimeout(SILENZIO);
        } catch (IOException e) { s.close(); throw e; }
    }

    void manda(String json) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); DataOutputStream d = new DataOutputStream(b);
        d.writeUTF("device/" + seriale + "/request"); d.write(json.getBytes(StandardCharsets.UTF_8)); invia(0x30, b.toByteArray());
    }

    static final class CodiceErrato extends IOException { CodiceErrato() { super("codice di accesso errato"); } }

    /** Prossimo messaggio, oppure null se c'e' silenzio ma la stampante risponde ancora. Se non risponde piu' il collegamento e' caduto. */
    byte[] leggi() throws IOException {
        boolean chiesto = false;
        while (true) {
            int t;
            try { t = in.readUnsignedByte(); }
            catch (SocketTimeoutException e) {
                if (chiesto) throw new IOException("la stampante non risponde");
                invia(0xC0, new byte[0]); chiesto = true; s.setSoTimeout(RISPOSTA); continue;
            }
            byte[] c = corpo(); if (chiesto) { chiesto = false; s.setSoTimeout(SILENZIO); }
            if (t >> 4 == 13) return null;
            if (t >> 4 != 3 || c.length < 2) continue;
            int n = 2 + ((c[0] & 255) << 8 | c[1] & 255) + ((t & 6) != 0 ? 2 : 0);
            if (n > c.length) throw new IOException("messaggio non valido");
            return java.util.Arrays.copyOfRange(c, n, c.length);
        }
    }

    private byte[] corpo() throws IOException {
        int n = 0, k = 0, b;
        do { b = in.readUnsignedByte(); n |= (b & 127) << k; k += 7; } while ((b & 128) != 0 && k < 28);
        if (n > MAX) throw new IOException("messaggio troppo grande");
        byte[] c = new byte[n]; in.readFully(c); return c;
    }

    private synchronized void invia(int tipo, byte[] c) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); b.write(tipo); int n = c.length;
        do { int x = n & 127; n >>= 7; b.write(n > 0 ? x | 128 : x); } while (n > 0);
        b.write(c); out.write(b.toByteArray()); out.flush();
    }

    public void close() { try { s.close(); } catch (IOException ignored) { } }
}
