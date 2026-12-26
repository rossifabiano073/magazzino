package it.magazzino.ponte;

import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import java.io.IOException;
import java.util.*;
import org.json.*;

/** Lettura dei codici in un'immagine come quella della fotocamera, e domande al dispositivo. */
public final class ProvaLettore {
    static int no; static final int W = 1280, H = 720; static final Random CASO = new Random(4);
    static void v(String n, boolean x, Object extra) { if (!x) no++; System.out.println((x ? "ok   " : "NO   ") + n + (x ? "" : "  " + extra)); }
    /** Il codice in mezzo a una scena grigia, girato, poco contrastato e con disturbo. */
    static byte[] foto(String t, BarcodeFormat f, int w, int h, double gradi, int nero, int bianco, int disturbo) throws WriterException {
        BitMatrix m = new MultiFormatWriter().encode(t, f, w, h, new EnumMap<>(Map.of(EncodeHintType.MARGIN, f == BarcodeFormat.QR_CODE ? 4 : 10))); byte[] g = new byte[W * H]; double c = Math.cos(Math.toRadians(gradi)), s = Math.sin(Math.toRadians(gradi));
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { double dx = x - W / 2.0, dy = y - H / 2.0; int a = (int) Math.floor(dx * c + dy * s + m.getWidth() / 2.0), b = (int) Math.floor(-dx * s + dy * c + m.getHeight() / 2.0); int q = a >= 0 && b >= 0 && a < m.getWidth() && b < m.getHeight() ? m.get(a, b) ? nero : bianco : 120; g[y * W + x] = (byte) Math.max(0, Math.min(255, q + (disturbo == 0 ? 0 : CASO.nextInt(2 * disturbo) - disturbo))); }
        return g;
    }
    /** Come dal vero: qualche immagine di fila dello stesso codice. */
    static String dopo(Lettore l, byte[] f, int w, int h) { for (int i = 0; i < 4; i++) { String t = l.leggi(f, w, h); if (t != null) return t; } return null; }
    /** Ingrandito male: righe di 2 o 4 punti dove dovrebbero essere 3,5, come un codice piccolo visto da lontano. */
    static byte[] sgranato(byte[] f, double q) { byte[] g = new byte[W * H]; for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { double a = (x - W / 2.0) / q + W / 2.0; int i = (int) a; double k = a - i; int o = (int) ((y - H / 2.0) / q + H / 2.0) * W; g[y * W + x] = (byte) ((f[o + i] & 255) * (1 - k) + (f[o + Math.min(W - 1, i + 1)] & 255) * k); } return g; }
    public static void main(String[] a) throws Exception {
        String e = "http://192.168.1.50:3000/#filament/spool/15"; Lettore l = new Lettore();
        for (int g : new int[]{0, 12, 45, 90, 180}) v("etichetta girata di " + g + "°", e.equals(dopo(l, foto(e, BarcodeFormat.QR_CODE, 260, 260, g, 30, 220, 12), W, H)), g);
        v("etichetta piccola", "72KZ".equals(dopo(l, foto("72KZ", BarcodeFormat.QR_CODE, 110, 110, 5, 40, 210, 10), W, H)), 0); v("con poca luce", e.equals(dopo(l, foto(e, BarcodeFormat.QR_CODE, 300, 300, 3, 40, 95, 6), W, H)), 0); v("chiaro su scuro", e.equals(dopo(l, foto(e, BarcodeFormat.QR_CODE, 300, 300, 0, 220, 30, 6), W, H)), 0);
        for (int g : new int[]{0, 4, 90}) { l = new Lettore(); byte[] f = foto("6975337031239", BarcodeFormat.EAN_13, 420, 160, g, 30, 220, 8); v("codice a barre girato di " + g + "°: serve due volte", l.leggi(f, W, H) == null && "6975337031239".equals(l.leggi(f, W, H)), g); }
        for (double q : new double[]{1.15, 1.4, 1.78}) { l = new Lettore(); v("codice a barre sgranato, " + q, "6975337031239".equals(dopo(l, sgranato(foto("6975337031239", BarcodeFormat.EAN_13, 210, 130, 0, 16, 233, 0), q), W, H)), 0); }
        byte[] f = foto("A00-W1-1.75-1000", BarcodeFormat.CODE_128, 600, 140, 0, 30, 220, 8); l = new Lettore(); l.leggi(f, W, H); v("code 128", "A00-W1-1.75-1000".equals(l.leggi(f, W, H)), 0);
        byte[] vuota = new byte[W * H]; CASO.nextBytes(vuota); v("nessun codice", l.leggi(new byte[W * H], W, H) == null && l.leggi(vuota, W, H) == null && l.leggi(new byte[W * H], W, H) == null, 0); long t = System.nanoTime(); for (int i = 0; i < 10; i++) l.leggi(vuota, W, H); System.out.println("       a vuoto " + (System.nanoTime() - t) / 10000000 + " ms");

        int[] n = {0}; Chiamata[] r = {null}; Chiamata c = new Chiamata("/aggiungi", new JSONObject().put("id", "x"), x -> r[0] = x); List<String> visti = new ArrayList<>();
        c.esegui((m, u, b) -> { visti.add(m + u + b); if (n[0]++ < 2) throw new IOException("persa"); return "{\"esito\":\"aggiunta\"}"; }, 1); v("risposta persa: rimanda la stessa richiesta", r[0] == c && c.risposta.optString("esito").equals("aggiunta") && c.motivo.isEmpty() && new HashSet<>(visti).size() == 1 && visti.size() == 3, visti);
        n[0] = 0; c = new Chiamata("/catalogo", null, x -> r[0] = x); c.esegui((m, u, b) -> { n[0]++; v("elenco: si legge e basta", m.equals("GET") && b == null, m); throw new Rete.Rifiutata(404); }, 1); v("dispositivo vecchio: lo dice subito", r[0] == c && c.risposta == null && c.motivo.contains("va aggiornata") && n[0] == 1, c.motivo);
        n[0] = 0; c = new Chiamata("/x", null, x -> { }); c.esegui((m, u, b) -> { n[0]++; throw new Rete.Rifiutata(503); }, 1); v("magazzino occupato: riprova", c.motivo.contains("occupato") && n[0] == 3, c.motivo);
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no); System.exit(no == 0 ? 0 : 1);
    }
}
