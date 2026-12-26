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
    static final int CHIARO = 0xFFEDF2EF, TENUE = 0xFFA3B0A9, VERDE = 0xFF5FD39B, ROSSO = 0xFFFFB4A6, SPENTO = 0xFF8D9993;
    private static final int[][] POSTI = {{0, 0}, {8, 4}, {-8, -4}, {8, -4}, {-8, 4}, {0, 6}, {0, -6}};
    private final TextView titolo, piede, nome, grande, dettaglio, base, telegram, strato, rimane; private final LinearLayout generale, stampa, lato; private final Vaso vaso; private final float dp;

    Lontano(Context c) {
        super(c); dp = getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); setClickable(true); setVisibility(GONE);
        generale = colonna(); titolo = scritta(CHIARO, true); titolo.setGravity(Gravity.CENTER_VERTICAL); titolo.setMaxLines(2); titolo.setAutoSizeTextTypeUniformWithConfiguration(24, 72, 2, TypedValue.COMPLEX_UNIT_SP); generale.addView(titolo, new LinearLayout.LayoutParams(-1, 0, 1));
        piede = riga(18, TENUE, false, 1); generale.addView(piede);
        stampa = new LinearLayout(c); addView(stampa, new LayoutParams(-1, -1)); LinearLayout testi = colonna(); removeView(testi); stampa.addView(testi, new LinearLayout.LayoutParams(0, -1, 1));
        vaso = new Vaso(c); lato = new LinearLayout(c); lato.setOrientation(LinearLayout.VERTICAL); lato.addView(vaso, new LinearLayout.LayoutParams(-1, 0, 1)); strato = riga(22, CHIARO, false, 1); strato.setGravity(Gravity.CENTER); strato.setFontFeatureSettings("tnum"); strato.setAutoSizeTextTypeUniformWithConfiguration(12, 22, 1, TypedValue.COMPLEX_UNIT_SP); lato.addView(strato, new LinearLayout.LayoutParams(-1, Math.round(36 * dp))); lato.setPadding(0, 0, 0, Math.round(16 * dp)); LinearLayout.LayoutParams v = new LinearLayout.LayoutParams(0, -1, .36f); v.setMarginEnd(Math.round(16 * dp)); stampa.addView(lato, v); vaso.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        nome = riga(26, CHIARO, true, 1); testi.addView(nome);
        grande = scritta(CHIARO, true); grande(grande, 230); testi.addView(grande, new LinearLayout.LayoutParams(-1, 0, 1)); rimane = riga(26, TENUE, false, 1); rimane.setIncludeFontPadding(false); rimane.setPadding(0, 0, 0, Math.round(22 * dp)); testi.addView(rimane);
        dettaglio = riga(32, CHIARO, true, 2); testi.addView(dettaglio); base = riga(28, CHIARO, false, 1); base.setFontFeatureSettings("tnum"); testi.addView(base); telegram = riga(18, CHIARO, false, 1); testi.addView(telegram);
    }
    private LinearLayout colonna() { LinearLayout l = new LinearLayout(getContext()); l.setOrientation(LinearLayout.VERTICAL); int m = Math.round(28 * dp); l.setPadding(m, m / 2, m, m / 2); addView(l, new LayoutParams(-1, -1)); return l; }
    private TextView scritta(int colore, boolean forte) { TextView t = new TextView(getContext()); t.setTextColor(colore); if (forte) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
    private TextView riga(int sp, int colore, boolean forte, int righe) { TextView t = scritta(colore, forte); t.setTextSize(sp); t.setMaxLines(righe); t.setEllipsize(android.text.TextUtils.TruncateAt.END); return t; }
    /** Una riga sola, stretta e alta quanto lo spazio permette. */
    static void grande(TextView t, int massimo) { t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD)); t.setGravity(Gravity.CENTER_VERTICAL); t.setMaxLines(1); t.setIncludeFontPadding(false); t.setFontFeatureSettings("tnum"); t.setAutoSizeTextTypeUniformWithConfiguration(40, massimo, 2, TypedValue.COMPLEX_UNIT_SP); }
    /** "1 h 14 min" con i minuti scritti piccoli: contano le cifre. */
    static void scrivi(TextView t, String s) {
        if (s.contentEquals(t.getText())) return; android.text.SpannableString x = new android.text.SpannableString(s); if (s.endsWith(" min")) x.setSpan(new android.text.style.RelativeSizeSpan(.4f), s.length() - 4, s.length(), 0); t.setText(x);
    }

    /** @param aspetta non si puo' ancora spegnere: il motivo si legge anche da lontano */
    void aggiorna(Monitor m, String sotto, boolean aspetta) {
        piede.setTextSize(aspetta ? 28 : 18); piede.setMaxLines(aspetta ? 3 : 1); piede.setTextColor(aspetta ? CHIARO : TENUE);
        boolean ok = m.stato == Monitor.Stato.OK && !m.interrotta && !m.titolo.equals(Monitor.NON_VISTA), male = m.stato == Monitor.Stato.ATTENZIONE || m.interrotta; stampa.setVisibility(GONE); generale.setVisibility(VISIBLE);
        titolo.setText((ok ? "✓ " : male ? "! " : "") + m.titolo + (m.interrotta && m.stato == Monitor.Stato.OK ? ", puoi spegnere la stampante" : "")); titolo.setTextColor(ok ? VERDE : male ? ROSSO : CHIARO); piede.setText(sotto);
        setContentDescription(m.titolo + ". " + sotto);
    }
    /** Il vaso c'e' solo quando va tutto bene: in pausa, con un problema o senza notizie le scritte hanno tutto lo spazio. */
    void aggiorna(Quadro q, String avviso, int[] colori, int forma, String s) {
        boolean bene = !q.pausa && !q.male && !q.vecchio && !q.percento.isEmpty(); lato.setVisibility(bene ? VISIBLE : GONE); if (bene) { vaso.stampa(q.avanzamento, colori, forma); strato.setText(s); }
        telegram.setText(avviso); telegram.setVisibility(avviso.isEmpty() ? GONE : VISIBLE);
        generale.setVisibility(GONE); stampa.setVisibility(VISIBLE); int c = q.vecchio ? SPENTO : CHIARO; boolean serve = q.pausa || q.male; String sotto = q.sotto.replace('\n', ' ').replace(" Poi", ". Poi");
        nome.setText((q.male && !q.pausa ? "! " : "") + q.titolo); nome.setTextColor(q.male && !q.pausa ? ROSSO : q.pausa ? TENUE : CHIARO); scrivi(grande, (q.pausa ? "! " : "") + q.grande); grande.setTextColor(q.pausa ? ROSSO : c);
        rimane.setText(q.rimane()); rimane.setVisibility(rimane.length() == 0 ? GONE : VISIBLE); grande.setGravity(rimane.length() == 0 ? Gravity.CENTER_VERTICAL : Gravity.BOTTOM); // la parola sta attaccata al numero
        dettaglio.setText(q.dettaglio); dettaglio.setTextSize(q.pausa ? 32 : 22); dettaglio.setVisibility(serve ? VISIBLE : GONE); base.setText((q.vecchio && !q.percento.isEmpty() ? "Era al " : "") + q.percento + (q.percento.isEmpty() || sotto.isEmpty() ? "" : "   ") + sotto + (bene || q.pausa || q.vecchio || s.isEmpty() ? "" : "   " + s)); base.setTextColor(c); base.setVisibility(base.length() == 0 ? GONE : VISIBLE);
        setContentDescription(q.titolo + ". " + (q.grande + " " + q.rimane()).trim() + ". " + (serve ? q.dettaglio + " " : "") + base.getText() + (bene && !s.isEmpty() ? ". " + s : "") + (avviso.isEmpty() ? "" : ". " + avviso));
    }
    /** Da chiamare ogni minuto: sposta tutto di poco. */
    static int[] posto() { return POSTI[(int) (System.currentTimeMillis() / 60000 % POSTI.length)]; }
    void sposta() { int[] p = posto(); for (View v : new View[]{generale, stampa}) { v.setTranslationX(p[0] * dp); v.setTranslationY(p[1] * dp); } }
    /** Luminosita' della finestra: bassa di notte, altrimenti quella del telefono. */
    static float luce() { return Quadro.notte(LocalTime.now()) ? .05f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE; }
}
