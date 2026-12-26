package it.magazzino.ponte;

import com.google.zxing.*;
import com.google.zxing.common.*;
import java.util.*;

/** Legge un codice in un'immagine in bianco e nero della fotocamera: QR e codici a barre delle scatole. */
final class Lettore {
    private static final Map<DecodeHintType, Object> COME = new EnumMap<>(DecodeHintType.class);
    static { COME.put(DecodeHintType.POSSIBLE_FORMATS, EnumSet.of(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.CODE_128)); COME.put(DecodeHintType.TRY_HARDER, true); COME.put(DecodeHintType.CHARACTER_SET, "UTF-8"); }
    private final MultiFormatReader r = new MultiFormatReader(); private String ultimo = ""; private boolean pari;

    /** Il testo del codice, o null. Un'immagine su due si prova in negativo, l'altra con righe piu' nette: insieme sarebbe lento su un telefono vecchio.
     *  Un codice a barre deve uscire uguale due volte: una riga letta male non deve passare per un altro codice. */
    String leggi(byte[] grigi, int w, int h) {
        pari = !pari; LuminanceSource s = new PlanarYUVLuminanceSource(grigi, w, h, 0, 0, w, h, false); Result x = prova(new HybridBinarizer(s)); if (x == null) x = prova(pari ? new Righe(s) : new HybridBinarizer(s.invert()));
        if (x == null) { s = new PlanarYUVLuminanceSource(diLato(grigi, w, h), h, w, 0, 0, h, w, false); x = prova(pari ? new Righe(s) : new HybridBinarizer(s)); }
        if (x == null) return null; String t = x.getText() == null ? "" : x.getText().trim(); if (t.isEmpty() || t.length() > 300 || t.matches("(?s).*\\p{Cntrl}.*")) return null;
        boolean sicuro = x.getBarcodeFormat() == BarcodeFormat.QR_CODE || x.getBarcodeFormat() == BarcodeFormat.DATA_MATRIX || t.equals(ultimo); ultimo = t; return sicuro ? t : null;
    }
    private static byte[] diLato(byte[] g, int w, int h) { byte[] r = new byte[w * h]; for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) r[x * h + h - 1 - y] = g[y * w + x]; return r; }
    private Result prova(Binarizer b) { try { return r.decode(new BinaryBitmap(b), COME); } catch (NotFoundException e) { return null; } finally { r.reset(); } }

    /** Per i codici a barre piccoli o sfocati: il confine fra bianco e nero si decide punto per punto, a meta' fra il piu' chiaro e il piu' scuro li' vicino. */
    private static final class Righe extends GlobalHistogramBinarizer {
        private static final int VICINO = 24;
        Righe(LuminanceSource s) { super(s); }
        @Override public Binarizer createBinarizer(LuminanceSource s) { return new Righe(s); }
        @Override public BitArray getBlackRow(int y, BitArray riga) {
            LuminanceSource s = getLuminanceSource(); int w = s.getWidth(); byte[] g = s.getRow(y, null); BitArray r = new BitArray(w); int[] basso = new int[w / VICINO + 1], alto = new int[w / VICINO + 1]; Arrays.fill(basso, 255);
            for (int x = 0; x < w; x++) { int v = g[x] & 255, k = x / VICINO; if (v < basso[k]) basso[k] = v; if (v > alto[k]) alto[k] = v; }
            for (int x = 0; x < w; x++) { int k = x / VICINO, b = 255, a = 0; for (int q = Math.max(0, k - 1); q <= Math.min(basso.length - 1, k + 1); q++) { b = Math.min(b, basso[q]); a = Math.max(a, alto[q]); } if (a - b > 24 && (g[x] & 255) * 2 < a + b) r.set(x); }
            return r;
        }
    }
}
