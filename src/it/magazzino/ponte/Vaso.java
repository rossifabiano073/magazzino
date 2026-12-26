package it.magazzino.ponte;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Salvaschermo a stampante scollegata: un ugello stampa un vaso, uno strato alla volta, con i colori delle bobine. Accanto l'ora.
 *  Gli strati finiti restano in un'immagine: a ogni passo si disegna solo quello in corso, cosi' il telefono non scalda. */
final class Vaso extends View {
    static final int STRATI = 50; static final long GIRO = 20000, FERMO = 45000, SFUMA = 3000, PASSO = 200; // pochi disegni al secondo: consuma meno
    private static final long DURATA = STRATI * GIRO + FERMO + SFUMA;
    private static final int FORME = 4; private static final DateTimeFormatter ORA = DateTimeFormatter.ofPattern("HH:mm"), GIORNO = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ITALY);
    private final Paint tratto = new Paint(Paint.ANTI_ALIAS_FLAG), pieno = new Paint(Paint.ANTI_ALIAS_FLAG), testo = new Paint(Paint.ANTI_ALIAS_FLAG), copia = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF(); private final Path ugello = new Path(); private final Typeface medio = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private int[] colori = {0xFF5FD39B}; private String nota = ""; private long inizio; private Bitmap fatto; private Canvas su; private int fatti; private long quale = -1;

    Vaso(Context c) { super(c); tratto.setStyle(Paint.Style.STROKE); }

    void mostra(boolean si) {
        if (si == (getVisibility() == VISIBLE)) return; if (si) { inizio = SystemClock.elapsedRealtime(); quale = -1; } else { fatto = null; su = null; } setVisibility(si ? VISIBLE : GONE);
    }
    void aggiorna(int[] c, String n) { if (c.length > 0 && !Arrays.equals(c, colori)) { colori = c; quale = -1; } if (!n.equals(nota)) { nota = n; invalidate(); } setContentDescription(n + ". Tocca per tornare alla prima pagina"); }

    /** Nella vista di stampa il vaso e' alto quanto la percentuale vera; l'ugello gira solo per dire che si lavora. -1 = salvaschermo. */
    private int percento = -1, modello;
    /** @param c un colore per strato, come nel file che si sta stampando */
    void stampa(int p, int[] c, int forma) {
        if (percento < 0) inizio = SystemClock.elapsedRealtime(); if (!Arrays.equals(c, colori) || forma != modello || p < percento) quale = -1; if (p != percento || quale < 0) invalidate(); colori = c; modello = forma; percento = p;
    }
    static int forma(String nome) { return Math.floorMod(nome.hashCode(), FORME); }
    /** Strati gia' fatti a questa percentuale: almeno uno, tutti solo alla fine. */
    static int strati(int percento) { return percento >= 100 ? STRATI : Math.max(1, Math.min(STRATI - 1, Math.round(percento * STRATI / 100f))); }

    /** Raggio del vaso all'altezza h, da 0 a 1. */
    static float raggio(int forma, float h) {
        double x = h * Math.PI;
        switch (forma) { case 0: return (float) (58 + 24 * Math.sin(h * 3.6 + .3) - 14 * h); case 1: return (float) (38 + 42 * Math.pow(Math.max(0, Math.sin(x)), 1.3) + 10 * h); case 2: return (float) (66 - 30 * Math.sin(x * .9) + 6 * h); default: return (float) (44 + 30 * h + 7 * Math.sin(h * 12)); }
    }
    /** I colori scuri sparirebbero sul nero: si schiariscono quanto basta. */
    static int visibile(int c) {
        int a = c >> 16 & 255, b = c >> 8 & 255, d = c & 255; double l = .3 * a + .59 * b + .11 * d; if (l >= 100) return c | 0xFF000000;
        double k = (100 - l) / (255 - l); return 0xFF000000 | (int) (a + (255 - a) * k) << 16 | (int) (b + (255 - b) * k) << 8 | (int) (d + (255 - d) * k);
    }
    private static int scuro(int c, float k) { return Color.rgb((int) (Color.red(c) * k), (int) (Color.green(c) * k), (int) (Color.blue(c) * k)); }

    @Override protected void onDraw(Canvas c) {
        if (percento >= 0) { inStampa(c); return; }
        boolean mosso = ValueAnimator.areAnimatorsEnabled(); long t = SystemClock.elapsedRealtime() - inizio, n = t / DURATA, dentro = t % DURATA;
        float in = mosso ? Math.min(STRATI, (float) dentro / GIRO) : STRATI, via = !mosso ? 1 : dentro > DURATA - SFUMA ? (DURATA - dentro) / (float) SFUMA : 1;
        float w = getWidth() - getPaddingLeft() - getPaddingRight(), h = getHeight() - getPaddingTop() - getPaddingBottom(), u = Math.min(h / 360, w / 680); if (u <= 0) return; int[] p = Lontano.posto(); float dp = getResources().getDisplayMetrics().density;
        c.translate(getPaddingLeft() + p[0] * dp, getPaddingTop() + p[1] * dp);
        boolean destra = n % 2 == 1; float cx = w * (destra ? .7f : .3f), tx = w * (destra ? .27f : .71f), base = h / 2 + 128 * u; // ora e vaso si scambiano di posto: niente resta fermo a lungo
        vaso(c, (int) (n % FORME), n, in, cx, base, u, Math.max(0, via));
        LocalDateTime ora = LocalDateTime.now(); testo.setTextAlign(Paint.Align.CENTER); testo.setFontFeatureSettings("tnum"); riga(c, ORA.format(ora), tx, h / 2 + 14 * u, 92 * u, Lontano.CHIARO, medio); riga(c, GIORNO.format(ora), tx, h / 2 + 50 * u, 20 * u, Lontano.TENUE, Typeface.DEFAULT);
        float y = h / 2 + 128 * u; for (String s : nota.split("\n")) { riga(c, s, tx, y, 16 * u, Lontano.TENUE, Typeface.DEFAULT); y += 22 * u; }
        if (isShown()) postInvalidateDelayed(!mosso || in >= STRATI && via >= 1 ? 1000 : PASSO);
    }
    private void inStampa(Canvas c) {
        float w = getWidth(), h = getHeight(), u = Math.min(h / 310, w / 264); if (u <= 0) return; boolean mosso = ValueAnimator.areAnimatorsEnabled(), finita = percento >= 100; int n = strati(percento); float base = h / 2 + 120 * u;
        vaso(c, modello, 0, n, w / 2, base, u, 1); if (finita) return;
        float giro = mosso ? (SystemClock.elapsedRealtime() - inizio) % GIRO * 360f / GIRO : 0, mx = 160 * u, giu = mx * 2 - 40 * u, a = (float) Math.toRadians(90 + giro), q = raggio(modello, (n - 1f) / STRATI) * u;
        c.save(); c.translate(w / 2 - mx, base - giu); if (mosso) scia(c, giro, mx, giu - (n - 1) * PIANO * u, q, u); ugello(c, mx + q * (float) Math.cos(a), giu - (n - 1) * PIANO * u + q * .19f * (float) Math.sin(a), u); c.restore();
        if (mosso && isShown()) postInvalidateDelayed(PASSO);
    }
    /** Il filo appena steso e' ancora caldo: si spegne dietro all'ugello. */
    private void scia(Canvas c, float giro, float mx, float y, float q, float u) {
        r.set(mx - q, y - q * .19f, mx + q, y + q * .19f); tratto.setShader(null); tratto.setStrokeWidth(3 * u);
        for (int i = 0; i < 6; i++) { tratto.setColor((200 - i * 32) << 24 | 0xFFD9A8); c.drawArc(r, 90 + giro - (i + 1) * 12, 12, false, tratto); }
    }
    private void riga(Canvas c, String s, float x, float y, float g, int colore, Typeface f) { testo.setTypeface(f); testo.setTextSize(g); testo.setColor(colore); c.drawText(s, x, y, testo); }

    private void vaso(Canvas c, int forma, long n, float in, float cx, float base, float u, float via) {
        int lato = Math.round(320 * u), interi = (int) in; float mx = lato / 2f, giu = lato - 40 * u;
        if (quale != n || fatto == null || fatto.getWidth() != lato) {
            quale = n; fatti = 0; if (fatto == null || fatto.getWidth() != lato) { fatto = Bitmap.createBitmap(lato, lato, Bitmap.Config.ARGB_8888); su = new Canvas(fatto); } fatto.eraseColor(0);
            tratto.setShader(null); tratto.setColor(0xFF2A352F); tratto.setStrokeWidth(2 * u); r.set(mx - 128 * u, giu - 20 * u, mx + 128 * u, giu + 28 * u); su.drawOval(r, tratto);
        }
        for (; fatti < interi; fatti++) strato(su, forma, n, fatti, 360, mx, giu, u);
        copia.setAlpha(Math.round(255 * via)); c.save(); c.translate(cx - mx, base - giu); c.drawBitmap(fatto, 0, 0, copia);
        if (percento < 0 && interi < STRATI) {
            float giro = (in - interi) * 360, q = raggio(forma, (float) interi / STRATI) * u, a = (float) Math.toRadians(90 + giro), x = mx + q * (float) Math.cos(a), y = giu - interi * PIANO * u + q * .19f * (float) Math.sin(a);
            strato(c, forma, n, interi, giro, mx, giu, u); ugello(c, x, y, u);
        }
        c.restore();
    }
    private static final float PIANO = 4.6f;
    private void strato(Canvas c, int forma, long n, int i, float giro, float mx, float giu, float u) {
        float h = (float) i / STRATI, q = raggio(forma, h) * u, y = giu - i * PIANO * u; int k = percento >= 0 ? colori[Math.min(i, colori.length - 1)] : colori[(int) ((n + (h > .55f ? 1 : 0)) % colori.length)]; if (i % 2 == 1) k = scuro(k, .86f);
        tratto.setShader(new LinearGradient(mx - q, 0, mx + q, 0, new int[]{scuro(k, .4f), k, scuro(k, .34f)}, new float[]{0, .36f, 1}, Shader.TileMode.CLAMP)); tratto.setStrokeWidth(4.9f * u); r.set(mx - q, y - q * .19f, mx + q, y + q * .19f); c.drawArc(r, 90, giro, false, tratto); tratto.setShader(null);
    }
    private void ugello(Canvas c, float x, float y, float u) {
        ugello.reset(); ugello.moveTo(x - 2 * u, y - 3 * u); ugello.lineTo(x - 9 * u, y - 15 * u); ugello.lineTo(x - 9 * u, y - 34 * u); ugello.lineTo(x + 9 * u, y - 34 * u); ugello.lineTo(x + 9 * u, y - 15 * u); ugello.lineTo(x + 2 * u, y - 3 * u); ugello.close();
        pieno.setColor(0xFF8D9993); c.drawPath(ugello, pieno); pieno.setColor(0xFFFFD9A8); c.drawCircle(x, y - u, 2.6f * u, pieno);
    }
}
