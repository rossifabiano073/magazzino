package it.magazzino.ponte;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import javax.net.ssl.SSLSocket;
import org.json.*;

/** Legge dalla stampante (sola lettura, FTPS) il file della stampa e ne ricava filamento e grammi. */
final class Slice {
    private static final long MAX = 200L << 20;

    static String base(String s) {
        s = s == null ? "" : s.substring(s.lastIndexOf('/') + 1);
        return Normalizer.normalize(s.replaceAll("(?i)(\\.gcode)?\\.3mf$|\\.gcode$", ""), Normalizer.Form.NFC).trim().toLowerCase(Locale.ROOT);
    }

    /** null = non ricavabile (file assente o ambiguo): ci riprovera' il Mac. */
    static JSONObject leggi(Rete r, String host, String codice, String nome, String gcode, File temp) throws IOException, JSONException {
        Set<String> nomi = new HashSet<>(); nomi.add(base(nome));
        if (!base(gcode).matches("plate_\\d+")) nomi.add(base(gcode));
        nomi.remove("");
        try (Ftps f = new Ftps(r, host, codice)) {
            for (String dir : new String[]{"/cache", "/", "/model"}) {
                List<String> ok = new ArrayList<>();
                for (String n : f.elenco(dir)) if (n.toLowerCase(Locale.ROOT).endsWith(".3mf") && nomi.contains(base(n))) ok.add(n);
                if (ok.isEmpty()) continue;
                if (ok.size() > 1) return null;
                try { f.scarica((dir.equals("/") ? "" : dir) + "/" + ok.get(0), temp); return apri(temp, gcode); }
                finally { temp.delete(); }
            }
        }
        return null;
    }

    static JSONObject apri(File file, String gcode) throws IOException, JSONException {
        String xml, piatto; JSONObject taglio = null; JSONArray fil = new JSONArray();
        try (ZipFile z = new ZipFile(file)) {
            ZipEntry e = z.getEntry("Metadata/slice_info.config"); if (e == null) return null;
            try (InputStream i = z.getInputStream(e)) { xml = new String(tutto(i, 4 << 20), StandardCharsets.UTF_8); }
        List<String> piatti = new ArrayList<>(Arrays.asList(xml.split("<plate>"))); piatti.remove(0);
        if (piatti.size() > 1) {
            Matcher m = Pattern.compile("plate_(\\d+)").matcher(gcode == null ? "" : gcode);
            String n = m.find() ? m.group(1) : null;
            piatti.removeIf(p -> n == null || !n.equals(valore(p, "index")));
        }
        if (piatti.size() != 1) return null;
        piatto = piatti.get(0); String n = valore(piatto, "index"); e = z.getEntry("Metadata/plate_" + (n == null ? "1" : n) + ".gcode");
        if (e != null) try (InputStream i = z.getInputStream(e)) { taglio = taglia(i); }
        e = z.getEntry("Metadata/custom_gcode_per_layer.xml");
        if (e != null && taglio != null && taglio.getJSONArray("pause").length() > 0) try (InputStream i = z.getInputStream(e)) { colori(new String(tutto(i, 4 << 20), StandardCharsets.UTF_8), taglio.getJSONArray("pause")); }
        }
        Matcher t = Pattern.compile("<filament\\s[^>]*>").matcher(piatto);
        while (t.find()) {
            Map<String, String> a = new HashMap<>(); Matcher k = Pattern.compile("(\\w+)=\"([^\"]*)\"").matcher(t.group());
            while (k.find()) a.put(k.group(1), k.group(2).replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&"));
            double g = numero(a.get("used_g")); String c = a.getOrDefault("color", "").toUpperCase(Locale.ROOT);
            if (g > 0 && c.length() >= 7) fil.put(new JSONObject().put("idx", a.getOrDefault("tray_info_idx", "")).put("tipo", a.getOrDefault("type", "")).put("colore", c.substring(0, 7)).put("g", g));
        }
        return fil.length() == 0 ? null : new JSONObject().put("secondi", numero(valore(piatto, "prediction"))).put("filamenti", fil).put("taglio", taglio == null ? JSONObject.NULL : taglio);
    }

    private static final Pattern PAUSA = Pattern.compile("(M400 U1|M600|M601|PAUSE|M25|M226)([\\s;].*)?"), Z = Pattern.compile("; Z_HEIGHT: ([\\d.]+).*"),
            DENS = Pattern.compile("; filament_density[:=\\s]+([\\d.]+).*"), DIAM = Pattern.compile("; filament_diameter[:=\\s]+([\\d.]+).*"), E = Pattern.compile("\\sE(-?[\\d.]+)"), P = Pattern.compile("\\sP(\\d+)");

    /** Pause (possibili cambi bobina) e filamento usato fra l'una e l'altra. Stesso calcolo di taglio.mjs sul Mac. */
    static JSONObject taglia(InputStream i) throws IOException, JSONException {
        BufferedReader r = new BufferedReader(new InputStreamReader(i, StandardCharsets.ISO_8859_1), 1 << 16);
        double mm = 0, e0 = 0, z = 0, dens = 0, diam = 0; int pc = 0; boolean rel = true, conta = false; Double[] perc = new Double[101]; JSONArray pause = new JSONArray(); Matcher m;
        for (String l; (l = r.readLine()) != null; ) {
            l = l.trim(); if (l.isEmpty()) continue; char c = l.charAt(0);
            if (c == ';') {
                if (l.startsWith("; MACHINE_START_GCODE_END")) { conta = true; mm = 0; }
                else if (l.startsWith("; MACHINE_END_GCODE_START")) break;
                else if (l.startsWith("; Z_HEIGHT") && (m = Z.matcher(l)).matches()) z = numero(m.group(1));
                else if (dens == 0 && l.startsWith("; filament_density") && (m = DENS.matcher(l)).matches()) dens = numero(m.group(1));
                else if (diam == 0 && l.startsWith("; filament_diameter") && (m = DIAM.matcher(l)).matches()) diam = numero(m.group(1));
            } else if (c == 'G') {
                boolean g92 = l.startsWith("G92") && fine(l, 3);
                if (!g92 && !(l.length() > 1 && l.charAt(1) >= '0' && l.charAt(1) <= '3' && fine(l, 2))) continue;
                int k = l.indexOf(';'); m = E.matcher(k < 0 ? l : l.substring(0, k)); if (!m.find()) continue;
                double e = numero(m.group(1)); if (g92) { e0 = e; continue; }
                if (conta) mm += rel ? e : e - e0; if (!rel) e0 = e;
            } else if (l.startsWith("M83") && fine(l, 3)) rel = true; else if (l.startsWith("M82") && fine(l, 3)) rel = false;
            else if (l.startsWith("M73") && fine(l, 3)) { m = P.matcher(l); if (m.find() && conta) { pc = (int) Math.min(100, numero(m.group(1))); if (perc[pc] == null) perc[pc] = mm; } }
            else if (conta && PAUSA.matcher(l).matches()) { if (pause.length() >= 50) return null; pause.put(new JSONObject().put("mm", due(mm)).put("z", due(z)).put("pc", pc)); }
        }
        if (!conta) return null; // file di un altro slicer: ci pensa il Mac
        double u = 0; perc[100] = mm; JSONArray a = new JSONArray(); for (Double x : perc) { if (x != null) u = x; a.put(due(u)); }
        return new JSONObject().put("mm", due(mm)).put("densita", dens).put("diametro", diam).put("pause", pause).put("percento", a);
    }
    /** Se il progetto dice il colore dopo la pausa, serve come proposta. */
    private static void colori(String xml, JSONArray pause) throws JSONException {
        List<String[]> l = new ArrayList<>(); Matcher t = Pattern.compile("<layer\\s[^>]*>").matcher(xml);
        while (t.find()) { String x = t.group(); if (!x.contains("M400 U1") && !x.contains("type=\"1\"")) continue; Matcher z = Pattern.compile("top_z=\"([^\"]*)\"").matcher(x), c = Pattern.compile("color=\"(#[0-9A-Fa-f]{6})").matcher(x); l.add(new String[]{z.find() ? z.group(1) : "0", c.find() ? c.group(1).toUpperCase(Locale.ROOT) : ""}); }
        if (l.size() != pause.length()) return; l.sort(Comparator.comparingDouble(x -> numero(x[0])));
        for (int i = 0; i < l.size(); i++) if (!l.get(i)[1].isEmpty()) pause.getJSONObject(i).put("colore", l.get(i)[1]);
    }
    private static boolean fine(String l, int n) { return l.length() == n || !Character.isLetterOrDigit(l.charAt(n)); }
    private static double due(double d) { return Math.round(d * 100) / 100.0; }

    private static String valore(String t, String k) { Matcher m = Pattern.compile("key=\"" + k + "\" value=\"([^\"]*)\"").matcher(t); return m.find() ? m.group(1) : null; }
    private static double numero(String s) { try { double d = Double.parseDouble(s); return Double.isFinite(d) ? d : 0; } catch (RuntimeException e) { return 0; } }

    private static byte[] tutto(InputStream i, long max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); copia(i, o, max); return o.toByteArray();
    }
    private static void copia(InputStream i, OutputStream o, long max) throws IOException {
        byte[] b = new byte[65536]; int n; long t = 0;
        while ((n = i.read(b)) > 0) { t += n; if (t > max) throw new IOException("file troppo grande"); o.write(b, 0, n); }
    }

    /** FTP con cifratura implicita, solo elenco e lettura. */
    private static final class Ftps implements Closeable {
        private final Rete r; private final String host; private final SSLSocket s; private final BufferedReader in;

        Ftps(Rete r, String host, String codice) throws IOException {
            this.r = r; this.host = host; s = r.cifrata(host, 990);
            try {
                in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                aspetta('2'); cmd("USER bblp", '3'); cmd("PASS " + codice, '2'); cmd("PBSZ 0", '2'); cmd("PROT P", '2'); cmd("TYPE I", '2');
            } catch (IOException e) { s.close(); throw e; }
        }

        private String aspetta(char c) throws IOException {
            String l = in.readLine();
            if (l != null && l.length() > 3 && l.charAt(3) == '-') { String fine = l.substring(0, 3) + " "; do l = in.readLine(); while (l != null && !l.startsWith(fine)); }
            if (l == null || l.isEmpty() || l.charAt(0) != c) throw new IOException("la stampante non da' il file (" + (l == null ? "chiuso" : l.split(" ")[0]) + ")");
            return l;
        }

        private String cmd(String c, char atteso) throws IOException {
            if (c.indexOf('\r') >= 0 || c.indexOf('\n') >= 0) throw new IOException("nome non valido");
            s.getOutputStream().write((c + "\r\n").getBytes(StandardCharsets.UTF_8)); s.getOutputStream().flush();
            return aspetta(atteso);
        }

        private void dati(String comando, OutputStream o, long max) throws IOException {
            Matcher m = Pattern.compile("\\((?:\\d+,){4}(\\d+),(\\d+)\\)").matcher(cmd("PASV", '2'));
            if (!m.find()) throw new IOException("risposta non valida dalla stampante");
            int porta = Integer.parseInt(m.group(1)) * 256 + Integer.parseInt(m.group(2));
            Socket d = r.semplice(host, porta);
            try {
                cmd(comando, '1');
                try (SSLSocket t = r.cifra(d, host, porta)) { copia(t.getInputStream(), o, max); }
            } finally { d.close(); }
            aspetta('2');
        }

        List<String> elenco(String dir) throws IOException {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try { dati("NLST " + dir, b, 4 << 20); } catch (java.net.SocketException | java.net.SocketTimeoutException | javax.net.ssl.SSLException e) { throw e; }
            catch (IOException e) { return Collections.emptyList(); }
            List<String> l = new ArrayList<>();
            for (String n : b.toString("UTF-8").split("\r?\n")) if (!n.isEmpty()) l.add(n.substring(n.lastIndexOf('/') + 1));
            return l;
        }

        void scarica(String percorso, File f) throws IOException {
            try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f))) { dati("RETR " + percorso, o, MAX); }
        }

        public void close() { try { s.close(); } catch (IOException ignored) { } }
    }
}
