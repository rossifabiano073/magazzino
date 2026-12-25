package it.magazzino.ponte;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.time.*;

/** Vista a tutto schermo da leggere a distanza. Fondo nero e contenuti che si spostano, per non segnare lo schermo. */
final class Lontano extends FrameLayout {
    static final long DOPO = 60000; // senza tocchi
    private static final int CHIARO = 0xFFEDF2EF, TENUE = 0xFFA3B0A9, VERDE = 0xFF5FD39B, ROSSO = 0xFFFFB4A6;
    private static final int[][] POSTI = {{0, 0}, {8, 4}, {-8, -4}, {8, -4}, {-8, 4}, {0, 6}, {0, -6}};
    private final TextView titolo, percento, tempo, piede; private final LinearLayout tutto, numeri; private final float dp;

    Lontano(Context c) {
        super(c); dp = getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); setClickable(true); setVisibility(GONE);
        tutto = new LinearLayout(c); tutto.setOrientation(LinearLayout.VERTICAL); int m = Math.round(28 * dp); tutto.setPadding(m, m / 2, m, m / 2); addView(tutto, new LayoutParams(-1, -1));
        titolo = scritta(CHIARO, true); titolo.setGravity(Gravity.CENTER_VERTICAL); titolo.setMaxLines(2); titolo.setAutoSizeTextTypeUniformWithConfiguration(24, 72, 2, TypedValue.COMPLEX_UNIT_SP); tutto.addView(titolo, new LinearLayout.LayoutParams(-1, 0, 2));
        numeri = new LinearLayout(c); numeri.setGravity(Gravity.CENTER_VERTICAL); tutto.addView(numeri, new LinearLayout.LayoutParams(-1, 0, 3));
        percento = scritta(CHIARO, true); percento.setGravity(Gravity.CENTER_VERTICAL); percento.setMaxLines(1); percento.setFontFeatureSettings("tnum"); percento.setAutoSizeTextTypeUniformWithConfiguration(40, 140, 4, TypedValue.COMPLEX_UNIT_SP); numeri.addView(percento, new LinearLayout.LayoutParams(0, -1, 1));
        tempo = scritta(CHIARO, false); tempo.setGravity(Gravity.CENTER_VERTICAL | Gravity.END); tempo.setMaxLines(2); tempo.setFontFeatureSettings("tnum"); tempo.setAutoSizeTextTypeUniformWithConfiguration(20, 48, 2, TypedValue.COMPLEX_UNIT_SP); numeri.addView(tempo, new LinearLayout.LayoutParams(0, -1, 1));
        piede = scritta(TENUE, false); piede.setTextSize(18); piede.setMaxLines(1); piede.setEllipsize(android.text.TextUtils.TruncateAt.END); tutto.addView(piede, new LinearLayout.LayoutParams(-1, -2));
    }
    private TextView scritta(int colore, boolean forte) { TextView t = new TextView(getContext()); t.setTextColor(colore); if (forte) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }

    void aggiorna(Monitor m, String avanzamento, String resta, String sotto) {
        boolean ok = m.stato == Monitor.Stato.OK, male = m.stato == Monitor.Stato.ATTENZIONE;
        titolo.setText((ok ? "✓ " : male ? "! " : "") + m.titolo); titolo.setTextColor(ok ? VERDE : male ? ROSSO : CHIARO);
        numeri.setVisibility(avanzamento.isEmpty() ? GONE : VISIBLE); percento.setText(avanzamento); tempo.setText(resta); piede.setText(sotto);
        setContentDescription(m.titolo + ". " + avanzamento + " " + resta.replace('\n', ' ') + ". " + sotto);
    }
    /** Da chiamare ogni minuto: sposta tutto di poco. */
    void sposta() { int[] p = POSTI[(int) (System.currentTimeMillis() / 60000 % POSTI.length)]; tutto.setTranslationX(p[0] * dp); tutto.setTranslationY(p[1] * dp); }
    /** Luminosita' della finestra: bassa di notte, altrimenti quella del telefono. */
    static float luce() { int h = LocalTime.now().getHour(); return h >= 22 || h < 7 ? .05f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE; }
}
