package it.magazzino.ponte;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

/** Cruscotto orizzontale: a sinistra le sezioni, a destra quella scelta. */
public class Principale extends Activity {
    private static final int CRUSCOTTO = 0, MAGAZZINO = 1, STAMPE = 2, IMPOSTAZIONI = 3, SCARSA = 150; // grammi sotto cui una bobina e' quasi finita
    private static final String[] NOMI = {"Stampa", "Magazzino", "Storico", "Impostazioni"};
    private static int pagina = CRUSCOTTO;
    private Dati d;
    private final View[] pagine = new View[4], voci = new View[4];
    private TextView avvisoTitolo, avvisoTesto, nomeStampa, percento, resta, strato, ugello, piatto, versoUgello, versoPiatto, a1, mac, ultimaNome, ultimaTesto, scorte, daFareTesto, vuoto, contoBobine, esitoAbbina, versione, nuovaTesto;
    private ProgressBar barra;
    private EditText codice, ipA1, ipMac, codiceMac;
    private LinearLayout elenco, domande, avvisoScheda, daFare, bobine;
    private static final Map<String, String[]> scelte = new HashMap<>(); // bobine toccate ma non ancora confermate
    private String domandeMostrate = "", bobineMostrate = "", stampeMostrate = "";
    private Lontano lontano;
    private LinearLayout popup; private TextView popupNome, statoTelegram; private EditText codiceBot; private Button collegaTelegram, scollegaTelegram; private boolean mangia;
    private Button batteria, aggiorna, scorciatoia, installa; private LinearLayout nuovaScheda;
    private View comandi, luce, velocita, pausa, ferma; private TextView esitoComando; private long ignora;
    static volatile boolean visibile;
    private int px, testo, tenue, scheda, accento, avviso;
    private final BroadcastReceiver cambi = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { mostra(); } };
    private final Handler orologio = new Handler(Looper.getMainLooper());
    /** Finche' lo schermo e' acceso chiede novita' al Mac ogni minuto, anche a stampante spenta. */
    private final Runnable giro = new Runnable() { @Override public void run() { Servizio.avvia(Principale.this, "controllo"); mostra(); if (lontano.getVisibility() == View.VISIBLE) { lontano.sposta(); luce(Lontano.luce()); } orologio.postDelayed(this, 60000); } };
    private final Runnable allontana = this::lontano;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = Dati.di(this); px = Math.max(1, Math.round(getResources().getDisplayMetrics().density));
        testo = getColor(R.color.testo); tenue = getColor(R.color.tenue); scheda = getColor(R.color.scheda); accento = getColor(R.color.accento); avviso = getColor(R.color.avviso);
        LinearLayout r = new LinearLayout(this); r.setBackgroundColor(getColor(R.color.sfondo));
        r.setOnApplyWindowInsetsListener((v, w) -> {
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets i = w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime()); v.setPadding(i.left, i.top, i.right, i.bottom); }
            else { DisplayCutout t = w.getDisplayCutout(); v.setPadding(Math.max(w.getSystemWindowInsetLeft(), t == null ? 0 : t.getSafeInsetLeft()), Math.max(w.getSystemWindowInsetTop(), t == null ? 0 : t.getSafeInsetTop()), Math.max(w.getSystemWindowInsetRight(), t == null ? 0 : t.getSafeInsetRight()), Math.max(w.getSystemWindowInsetBottom(), t == null ? 0 : t.getSafeInsetBottom())); }
            lontano.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom()); // il nero arriva ai bordi, le scritte restano fuori dalla fotocamera
            return w;
        });
        LinearLayout menu = new LinearLayout(this); menu.setOrientation(LinearLayout.VERTICAL); menu.setGravity(Gravity.CENTER_VERTICAL); menu.setPadding(8 * px, 8 * px, 0, 8 * px); r.addView(menu, new LinearLayout.LayoutParams(104 * px, -1));
        int[] icone = {R.drawable.ic_stampa, R.drawable.ic_magazzino, R.drawable.ic_storico, R.drawable.ic_impostazioni};
        for (int i = 0; i < 4; i++) { final int k = i; menu.addView(voci[i] = voce(NOMI[i], icone[i], v -> vai(k)), new LinearLayout.LayoutParams(-1, 0, 1)); }
        FrameLayout f = new FrameLayout(this); r.addView(f, new LinearLayout.LayoutParams(0, -1, 1));
        pagine[0] = cruscotto(); pagine[1] = magazzino(); pagine[2] = storico(); pagine[3] = impostazioni(); for (View v : pagine) f.addView(v, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout tutto = new FrameLayout(this); tutto.addView(r, new FrameLayout.LayoutParams(-1, -1)); lontano = new Lontano(this); lontano.setOnClickListener(v -> vicino()); tutto.addView(lontano, new FrameLayout.LayoutParams(-1, -1)); tutto.addView(popup(), new FrameLayout.LayoutParams(-1, -1)); setContentView(tutto); barre(getWindow());
        if (!d.abbinata() || d.codice().isEmpty()) pagina = IMPOSTAZIONI;
        vai(pagina); schermo();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        Servizio.avvia(this, "controllo");
    }

    @Override protected void onStart() {
        super.onStart(); visibile = true; IntentFilter f = new IntentFilter(Servizio.CAMBIATO);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(cambi, f, RECEIVER_NOT_EXPORTED); else registerReceiver(cambi, f);
        if (bloccato() || d.accesoDaSolo) apriLontano(); d.accesoDaSolo = false; orologio.post(giro);
    }
    @Override protected void onResume() { super.onResume(); mostra(); }
    // ---- Vista da lontano: compare da sola dopo un minuto senza tocchi, si chiude con un tocco

    @Override public void onUserInteraction() { conta(); }
    @Override public void onWindowFocusChanged(boolean si) { super.onWindowFocusChanged(si); if (si) { barre(getWindow()); conta(); } else orologio.removeCallbacks(allontana); } // con una finestra aperta sopra non parte
    @Override public void onBackPressed() { if (popup.getVisibility() == View.VISIBLE) chiudiPopup(); else if (lontano.getVisibility() == View.VISIBLE) vicino(); else super.onBackPressed(); }
    private void conta() { orologio.removeCallbacks(allontana); orologio.postDelayed(allontana, Lontano.DOPO); }
    private void lontano() {
        if (!visibile || !d.tieniAcceso() || pagina == IMPOSTAZIONI || getSystemService(android.view.accessibility.AccessibilityManager.class).isTouchExplorationEnabled()) return;
        apriLontano();
    }
    private void apriLontano() { // la prima volta Android mostra sopra un avviso da chiudere a mano
        d.vistaMostrata(true);
        lontano.sposta(); lontano.setVisibility(View.VISIBLE); luce(Lontano.luce()); mostra();
    }
    // ---- "Puoi spegnere" a schermo intero, finche' non lo si tocca

    private View popup() {
        popup = new LinearLayout(this); popup.setOrientation(LinearLayout.VERTICAL); popup.setGravity(Gravity.CENTER); popup.setPadding(88 * px, 32 * px, 88 * px, 24 * px); popup.setBackgroundColor(accento); popup.setVisibility(View.GONE); popup.setFocusable(true); popup.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE); popup.setOnClickListener(v -> chiudiPopup());
        int su = getColor(R.color.su_accento); popupNome = scritta("", 20, su, false); popupNome.setGravity(Gravity.CENTER); popupNome.setMaxLines(1); popupNome.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); popup.addView(popupNome);
        TextView t = scritta("Salvata, puoi spegnere la stampante", 56, su, true); t.setGravity(Gravity.CENTER); t.setMaxLines(3); t.setAutoSizeTextTypeUniformWithConfiguration(24, 56, 2, android.util.TypedValue.COMPLEX_UNIT_SP); popup.addView(t, new LinearLayout.LayoutParams(-1, 0, 1));
        t = scritta("Tocca lo schermo per chiudere", 18, su, false); t.setGravity(Gravity.CENTER); popup.addView(t); return popup;
    }
    private void chiudiPopup() {
        d.popup(""); ignora = SystemClock.elapsedRealtime() + 800; popup.setVisibility(View.GONE); getSystemService(NotificationManager.class).cancel("spegni", 3); boolean domanda = !d.registro.aperte().isEmpty();
        if (lontano.getVisibility() == View.VISIBLE && (domanda || !bloccato())) vicino(); if (domanda) { vai(MAGAZZINO); ((ScrollView) ((ViewGroup) pagine[MAGAZZINO]).getChildAt(0)).scrollTo(0, 0); } mostra();
    }
    /** Il tocco che chiude una vista a schermo intero, anche se doppio, non deve finire su quello che c'e' sotto. */
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) mangia = SystemClock.elapsedRealtime() < ignora; if (mangia) { onUserInteraction(); return true; } return super.dispatchTouchEvent(e);
    }
    private boolean bloccato() { return getSystemService(KeyguardManager.class).isKeyguardLocked(); }
    private void vicino() {
        if (bloccato()) { getSystemService(KeyguardManager.class).requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() { @Override public void onDismissSucceeded() { vicino(); if (!d.registro.aperte().isEmpty()) vai(MAGAZZINO); } }); return; } // a telefono bloccato si vede solo la vista grande
        ignora = SystemClock.elapsedRealtime() + 800;
        lontano.setVisibility(View.GONE); luce(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE); vai(CRUSCOTTO); conta(); }
    private void luce(float l) { WindowManager.LayoutParams p = getWindow().getAttributes(); if (p.screenBrightness != l) { p.screenBrightness = l; getWindow().setAttributes(p); } }
    /** L'app occupa tutto lo schermo: le barre di Android tornano per un momento trascinando dal bordo. Vale anche per le finestre di scelta, che altrimenti le farebbero ricomparire. */
    @SuppressWarnings("deprecation") private static void barre(Window f) {
        if (Build.VERSION.SDK_INT >= 30) { f.getDecorView(); WindowInsetsController c = f.getInsetsController(); if (c == null) return; c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); c.hide(WindowInsets.Type.systemBars()); }
        else f.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    private static AlertDialog apri(AlertDialog.Builder b) { return apri(b.create()); }
    private static AlertDialog apri(AlertDialog a) { a.create(); barre(a.getWindow()); a.show(); return a; }

    @Override protected void onStop() { visibile = false; orologio.removeCallbacks(giro); orologio.removeCallbacks(allontana); Servizio.avvia(this, "controllo"); unregisterReceiver(cambi); super.onStop(); }

    private void vai(int k) {
        pagina = k;
        for (int i = 0; i < 4; i++) {
            pagine[i].setVisibility(i == k ? View.VISIBLE : View.GONE); boolean s = i == k; voci[i].setSelected(s);
            voci[i].setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33888888), s ? fondo(scheda) : null, fondo(0xFFFFFFFF)));
            ((ImageView) ((ViewGroup) voci[i]).getChildAt(0)).setImageTintList(ColorStateList.valueOf(s ? accento : tenue)); TextView t = (TextView) ((ViewGroup) voci[i]).getChildAt(1); t.setTextColor(s ? testo : tenue); t.setTypeface(s ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }
    private void schermo() { setShowWhenLocked(d.schermo()); if (d.tieniAcceso()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }

    // ---- Pagine

    private View cruscotto() {
        LinearLayout r = new LinearLayout(this); r.setPadding(12 * px, 0, 16 * px, 0);
        LinearLayout sinistra = new LinearLayout(this); sinistra.setOrientation(LinearLayout.VERTICAL); r.addView(sinistra, new LinearLayout.LayoutParams(0, -1, 3));
        ScrollView ss = new ScrollView(this); ss.setVerticalScrollBarEnabled(false); sinistra.addView(ss, new LinearLayout.LayoutParams(-1, 0, 1)); LinearLayout s = new LinearLayout(this); s.setOrientation(LinearLayout.VERTICAL); ss.addView(s); comandi(sinistra);
        LinearLayout destra = new LinearLayout(this); destra.setOrientation(LinearLayout.VERTICAL); LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(0, -1, 2); dp.setMarginStart(12 * px); r.addView(destra, dp);
        ScrollView st = new ScrollView(this); st.setVerticalScrollBarEnabled(false); destra.addView(st, new LinearLayout.LayoutParams(-1, 0, 1)); LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); st.addView(t);
        avvisoScheda = scheda(s); avvisoScheda.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); avvisoTitolo = scritta("", 20, testo, true); avvisoTesto = scritta("", 14, testo, false); avvisoScheda.addView(avvisoTitolo); avvisoScheda.addView(avvisoTesto);
        LinearLayout c = scheda(s); nomeStampa = scritta("", 16, tenue, false); nomeStampa.setMaxLines(1); nomeStampa.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); c.addView(nomeStampa);
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); percento = scritta("", 40, testo, true); percento.setFontFeatureSettings("tnum"); l.addView(percento);
        resta = scritta("", 16, testo, false); resta.setGravity(Gravity.END); resta.setFontFeatureSettings("tnum"); l.addView(resta, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(l);
        barra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); barra.setMax(100); barra.setProgressTintList(ColorStateList.valueOf(accento)); barra.setProgressBackgroundTintList(ColorStateList.valueOf(tenue)); c.addView(barra, new LinearLayout.LayoutParams(-1, 12 * px));
        LinearLayout m = new LinearLayout(this); m.setPadding(0, 6 * px, 0, 0); strato = misura(m, "Strato"); ugello = misura(m, "Ugello"); piatto = misura(m, "Piatto"); versoUgello = sotto(ugello); versoPiatto = sotto(piatto); c.addView(m);

        daFare = scheda(t); daFare.addView(scritta("Da fare", 14, tenue, false)); daFareTesto = scritta("", 16, testo, true); daFare.addView(daFareTesto);
        scorciatoia = bottone("", true); scorciatoia.setOnClickListener(v -> vai(!d.abbinata() || d.codice().isEmpty() ? IMPOSTAZIONI : MAGAZZINO)); daFare.addView(scorciatoia);
        nuovaScheda = scheda(t); nuovaScheda.addView(scritta("Aggiornamento", 14, tenue, false)); nuovaTesto = scritta("", 16, testo, true); nuovaScheda.addView(nuovaTesto); installa = bottone("Aggiorna", true); installa.setOnClickListener(v -> aggiorna()); nuovaScheda.addView(installa);
        c = scheda(t); c.addView(scritta("Ultima stampa", 14, tenue, false)); ultimaNome = scritta("", 16, testo, true); ultimaNome.setMaxLines(1); ultimaNome.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); c.addView(ultimaNome); ultimaTesto = scritta("", 14, testo, false); c.addView(ultimaTesto);
        c = scheda(t); c.addView(scritta("Bobine quasi finite", 14, tenue, false)); scorte = scritta("", 16, testo, true); c.addView(scorte);
        LinearLayout fissa = scheda(destra); fissa.setPadding(16 * px, 10 * px, 16 * px, 10 * px); ((LinearLayout.LayoutParams) fissa.getLayoutParams()).bottomMargin = 12 * px; a1 = collegamento(fissa, "Stampante"); mac = collegamento(fissa, "Dispositivo");
        return r;
    }

    // ---- Comandi alla stampante, sempre visibili sotto la stampa

    private void comandi(LinearLayout r) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(0, 8 * px, 0, 12 * px); r.addView(c, new LinearLayout.LayoutParams(-1, -2)); comandi = c; // sotto la parte che scorre
        esitoComando = scritta("", 14, avviso, true); esitoComando.setPadding(4 * px, 0, 4 * px, 6 * px); esitoComando.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(esitoComando);
        LinearLayout l = new LinearLayout(this); l.setBackground(fondo(scheda)); l.setPadding(4 * px, 4 * px, 4 * px, 4 * px); c.addView(l);
        luce = comando(l, v -> { Boolean x = Comandi.luce(d.vivo); manda(Comandi.LUCE, x != null && x ? 0 : 1, null); });
        velocita = comando(l, v -> { String k = Comandi.lavoro(d.vivo); int ora = d.vivo.optInt("spd_lvl");
            apri(new AlertDialog.Builder(this).setTitle("Velocità di stampa").setSingleChoiceItems(Comandi.VELOCI, ora - 1, (a, i) -> { a.dismiss(); if (i + 1 != ora) manda(Comandi.VELOCITA, i + 1, k); }).setNegativeButton("Annulla", null)); });
        pausa = comando(l, v -> { String k = Comandi.lavoro(d.vivo); if (!d.vivo.optString("gcode_state").equals("PAUSE")) { manda(Comandi.PAUSA, 0, k); return; }
            apri(new AlertDialog.Builder(this).setTitle("Riprendere la stampa?").setMessage("La stampante si muove subito. Controlla che la bobina sia pronta e che nessuno abbia le mani vicino.").setPositiveButton("Riprendi", (a, i) -> manda(Comandi.RIPRENDI, 0, k)).setNegativeButton("Annulla", null)); });
        ferma = comando(l, v -> { String k = Comandi.lavoro(d.vivo), n = d.vivo.optString("subtask_name");
            AlertDialog a = apri(new AlertDialog.Builder(this).setTitle("Fermare la stampa?").setMessage((n.isEmpty() ? "La stampa" : "\u201c" + n + "\u201d") + " si interrompe e non si può riprendere.").setPositiveButton("Ferma la stampa", (x, i) -> manda(Comandi.FERMA, 0, k)).setNegativeButton("Continua a stampare", null)); a.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(avviso); });
    }
    /** Icona con la scritta sotto, come le voci del menu. */
    private View comando(LinearLayout l, View.OnClickListener c) {
        View b = voce("", R.drawable.ic_pausa, c); b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33888888), null, fondo(0xFFFFFFFF)));
        b.setAccessibilityDelegate(new View.AccessibilityDelegate() { @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) { super.onInitializeAccessibilityNodeInfo(v, i); i.setClassName(Button.class.getName()); } });
        l.addView(b, new LinearLayout.LayoutParams(0, -2, 1)); return b;
    }
    private void manda(String azione, int valore, String lavoro) {
        try { startForegroundService(new Intent(this, Servizio.class).setAction("comando").putExtra("azione", azione).putExtra("valore", valore).putExtra("lavoro", lavoro)); } catch (RuntimeException e) { d.esitoComando = "Comando non inviato. Riprova."; mostra(); }
    }
    private void mostraComandi() {
        JSONObject v = d.vivo; boolean aspetta = d.comando != null, si = d.okA1 && !v.optString("gcode_state").isEmpty(), inPausa = v.optString("gcode_state").equals("PAUSE"); String e = aspetta ? "Aspetto la conferma della stampante…" : d.esitoComando;
        comandi.setVisibility(si || !e.isEmpty() ? View.VISIBLE : View.GONE); esitoComando.setVisibility(e.isEmpty() ? View.GONE : View.VISIBLE); if (!e.contentEquals(esitoComando.getText())) esitoComando.setText(e); esitoComando.setTextColor(aspetta ? tenue : avviso);
        Boolean l = Comandi.luce(v); boolean accesa = l != null && l; int s = v.optInt("spd_lvl"); String quale = s >= 1 && s <= 4 ? Comandi.VELOCI[s - 1] : "";
        aspetto(luce, accesa ? R.drawable.ic_luce_accesa : R.drawable.ic_luce_spenta, l == null ? "Luce" : accesa ? "Luce accesa" : "Luce spenta", accesa ? "Spegni luce" : "Accendi luce", accesa ? accento : testo);
        aspetto(velocita, R.drawable.ic_velocita, quale.isEmpty() ? "Velocità" : quale, ("Velocità " + quale).trim(), testo);
        aspetto(pausa, inPausa ? R.drawable.ic_riprendi : R.drawable.ic_pausa, inPausa ? "Riprendi" : "Pausa", inPausa ? "Riprendi" : "Pausa", testo); aspetto(ferma, R.drawable.ic_ferma, "Ferma", "Ferma", avviso);
        attiva(luce, si && Comandi.ammesso(Comandi.LUCE, v), aspetta); attiva(velocita, si && Comandi.ammesso(Comandi.VELOCITA, v), aspetta); attiva(pausa, si && (inPausa || Comandi.ammesso(Comandi.PAUSA, v)), aspetta); attiva(ferma, si && Comandi.ammesso(Comandi.FERMA, v), aspetta);
    }
    private static void aspetto(View b, int icona, String scritta, String descrizione, int colore) {
        ImageView i = (ImageView) ((ViewGroup) b).getChildAt(0); TextView t = (TextView) ((ViewGroup) b).getChildAt(1);
        if (!Integer.valueOf(icona).equals(i.getTag())) { i.setTag(icona); i.setImageResource(icona); } i.setImageTintList(ColorStateList.valueOf(colore)); t.setTextColor(colore);
        if (!scritta.contentEquals(t.getText())) t.setText(scritta); if (!descrizione.contentEquals(b.getContentDescription())) b.setContentDescription(descrizione);
    }
    private static void attiva(View b, boolean serve, boolean aspetta) { b.setVisibility(serve ? View.VISIBLE : View.GONE); b.setEnabled(!aspetta); b.setAlpha(aspetta ? .5f : 1); }

    private View magazzino() {
        LinearLayout r = new LinearLayout(this); r.setPadding(12 * px, 0, 16 * px, 0); LinearLayout c = colonna(r, 1);
        domande = new LinearLayout(this); domande.setOrientation(LinearLayout.VERTICAL); c.addView(domande);
        titolo(c, "Magazzino"); contoBobine = scritta("", 14, tenue, false); c.addView(contoBobine);
        bobine = new LinearLayout(this); bobine.setOrientation(LinearLayout.VERTICAL); c.addView(bobine); return r;
    }

    private View storico() {
        LinearLayout r = new LinearLayout(this); r.setPadding(12 * px, 0, 16 * px, 0); LinearLayout c = colonna(r, 1);
        titolo(c, "Ultime stampe"); elenco = scheda(c); vuoto = scritta("Le prossime stampe finite compariranno qui.", 16, tenue, false); return r;
    }

    private View impostazioni() {
        LinearLayout r = new LinearLayout(this); r.setPadding(12 * px, 0, 16 * px, 0); LinearLayout s = colonna(r, 1), t = colonna(r, 1);
        LinearLayout c = scheda(s); c.addView(scritta("1. Abbina il dispositivo", 18, testo, true)); c.addView(scritta("Sul dispositivo che tiene il magazzino, per esempio il computer, apri \u201cAbbina telefono\u201d e scrivi qui il codice che compare.", 14, tenue, false));
        codiceMac = campo(c, "Codice mostrato dal dispositivo", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); codiceMac.setHint("ABCD-EFGH");
        Button b = bottone("Abbina", true); b.setOnClickListener(v -> abbina()); c.addView(b); esitoAbbina = scritta("", 14, testo, true); esitoAbbina.setPadding(0, 8 * px, 0, 0); esitoAbbina.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(esitoAbbina);

        c = scheda(s); c.addView(scritta("2. Collega la stampante", 18, testo, true));
        codice = campo(c, "Codice di accesso della stampante", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        c.addView(scritta("Sulla stampante: Impostazioni, LAN Only Mode, Access Code. Non serve attivare la modalità LAN.", 14, tenue, false));
        b = bottone("Salva e collega", true); b.setOnClickListener(v -> salva()); c.addView(b);

        c = scheda(t); c.addView(scritta("Questo telefono", 18, testo, true));
        Switch w = new Switch(this); w.setText("Schermo acceso durante la stampa"); w.setTextSize(16); w.setTextColor(testo); w.setMinHeight(48 * px); w.setChecked(d.schermo()); w.setOnCheckedChangeListener((v, x) -> { d.schermo(x); schermo(); }); c.addView(w, new LinearLayout.LayoutParams(-1, -2));
        c.addView(scritta("Si accende da solo quando parte una stampa. Dopo un minuto senza tocchi mostra stato e percentuale in grande. Tieni il telefono in carica e lascia aperta questa app.", 14, tenue, false));
        b = bottone("Mostra la vista grande", false); b.setOnClickListener(v -> apriLontano()); contorno(b); c.addView(b);
        batteria = bottone("Consenti di restare attiva in background", false); batteria.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())))); contorno(batteria); c.addView(batteria);
        aggiorna = bottone("Consenti gli aggiornamenti automatici", false); aggiorna.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())))); contorno(aggiorna); c.addView(aggiorna);

        c = scheda(s); c.addView(scritta("3. Telegram, se vuoi", 18, testo, true)); c.addView(scritta("Dopo una stampa con pausa le bobine si possono scegliere anche da Telegram. Crea un bot con @BotFather e scrivi qui il codice che ti dà. Resta solo su questo telefono.", 14, tenue, false));
        codiceBot = campo(c, "Codice del bot", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); collegaTelegram = bottone("Collega Telegram", true); collegaTelegram.setOnClickListener(v -> telegram()); c.addView(collegaTelegram);
        statoTelegram = scritta("", 16, testo, true); statoTelegram.setPadding(0, 8 * px, 0, 0); statoTelegram.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(statoTelegram);
        scollegaTelegram = bottone("Scollega Telegram", false); contorno(scollegaTelegram); scollegaTelegram.setOnClickListener(v -> { d.telegram.collega(""); Servizio.avvia(this, "telegram"); mostra(); }); c.addView(scollegaTelegram);

        c = scheda(t); c.addView(scritta("Indirizzi", 18, testo, true)); c.addView(scritta("L'app li trova da sola: cambiali solo se serve.", 14, tenue, false));
        ipA1 = campo(c, "Indirizzo IP della stampante", d.ipA1(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ipMac = campo(c, "Indirizzo IP del dispositivo", d.ipMac(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        b = bottone("Salva indirizzi", false); b.setOnClickListener(v -> indirizzi()); contorno(b); c.addView(b);
        versione = scritta("", 14, tenue, false); versione.setPadding(0, 16 * px, 0, 16 * px); t.addView(versione); return r;
    }

    private void abbina() {
        String c = Abbina.pulisci(codiceMac.getText().toString());
        if (c.length() != 8) { codiceMac.setError("Il codice è di 8 caratteri"); codiceMac.requestFocus(); return; }
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(codiceMac.getWindowToken(), 0);
        try { startForegroundService(new Intent(this, Servizio.class).setAction("abbina").putExtra("codice", c)); } catch (RuntimeException e) { esitoAbbina.setText("Riprova tra qualche secondo."); }
    }

    private void telegram() {
        String t = codiceBot.getText().toString().trim();
        if (t.isEmpty() && d.telegram.attivo() && !d.telegram.abbinato()) d.telegram.nuovoCodice();
        else if (!Telegram.plausibile(t)) { codiceBot.setError("Copia tutto il codice dato da BotFather, compresi i due punti"); codiceBot.requestFocus(); return; }
        else d.telegram.collega(t);
        codiceBot.setText(""); d.esitoTelegram = ""; ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(codiceBot.getWindowToken(), 0); Servizio.avvia(this, "telegram"); mostra();
    }

    private void salva() {
        String c = codice.getText().toString().trim(), x = ipA1.getText().toString().trim(), y = ipMac.getText().toString().trim();
        if (!d.abbinata()) { codiceMac.setError("Prima abbina il dispositivo"); codiceMac.requestFocus(); return; }
        if (c.isEmpty() && d.codice().isEmpty()) { codice.setError("Scrivi il codice di 8 caratteri"); codice.requestFocus(); return; }
        if (!c.isEmpty() && c.length() != 8) { codice.setError("Il codice è di 8 caratteri"); codice.requestFocus(); return; }
        if (!validi(x, y)) return;
        d.salva(x, y, c); codice.setText(""); Servizio.avvia(this, "riprova");
        Toast.makeText(this, "Salvato, mi collego", Toast.LENGTH_SHORT).show(); vai(CRUSCOTTO); mostra(); if (!d.vistaMostrata() && d.schermo()) apriLontano();
    }

    private boolean validi(String x, String y) {
        if (!x.matches("[\\w.-]+")) { ipA1.setError("Indirizzo non valido"); ipA1.requestFocus(); return false; }
        if (!y.matches("[\\w.-]+")) { ipMac.setError("Indirizzo non valido"); ipMac.requestFocus(); return false; } return true;
    }
    private void indirizzi() {
        String x = ipA1.getText().toString().trim(), y = ipMac.getText().toString().trim(); if (!validi(x, y)) return;
        d.salva(x, y, ""); Servizio.avvia(this, "riprova"); Toast.makeText(this, "Indirizzi salvati", Toast.LENGTH_SHORT).show(); mostra();
    }

    /** Mostra l'indirizzo trovato dall'app, senza cancellare quello che stai scrivendo. */
    private void indirizzo(EditText e, String ip) { if (e.getTag() == null || e.getText().toString().equals(e.getTag())) { if (!e.getText().toString().equals(ip)) e.setText(ip); e.setTag(ip); } }

    // ---- Aggiornamento

    private void aggiorna() {
        if (!getPackageManager().canRequestPackageInstalls()) { Toast.makeText(this, "Consenti l'installazione, poi torna qui", Toast.LENGTH_LONG).show(); startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); return; }
        d.esitoAggiornamento(""); Servizio.avvia(this, "aggiorna");
    }

    private void mostra() {
        indirizzo(ipA1, d.ipA1()); indirizzo(ipMac, d.ipMac());
        a1.setText(d.okA1 ? "Collegata" : d.statoA1); a1.setTextColor(d.okA1 ? accento : testo); mac.setText(d.statoMac.split(":")[0]); mac.setTextColor(d.okMac ? accento : testo);
        codice.setHint(d.codice().isEmpty() ? "8 caratteri" : "Salvato"); esitoAbbina.setText(!d.esitoAbbina.isEmpty() ? d.esitoAbbina : d.abbinata() ? "Abbinato." : "Non ancora abbinato.");
        statoTelegram.setText(d.telegram.descrivi() + (d.telegram.attivo() && !d.esitoTelegram.isEmpty() ? "\n" + d.esitoTelegram : "")); scollegaTelegram.setVisibility(d.telegram.attivo() ? View.VISIBLE : View.GONE); codiceBot.setHint(d.telegram.attivo() ? "Salvato" : "");
        popup.setVisibility(d.popup().isEmpty() ? View.GONE : View.VISIBLE); popupNome.setText(d.popup());
        batteria.setVisibility(getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()) ? View.GONE : View.VISIBLE);
        aggiorna.setVisibility(getPackageManager().canRequestPackageInstalls() ? View.GONE : View.VISIBLE);
        versione.setText("Versione " + Aggiorna.nome(this) + (d.esitoAggiornamento().isEmpty() ? "" : "\nUltimo aggiornamento " + d.esitoAggiornamento()));
        JSONObject n = d.nuova; String es = d.esitoAggiornamento(); nuovaScheda.setVisibility(n != null && !d.stampaInCorso() ? View.VISIBLE : View.GONE);
        if (n != null) { nuovaTesto.setText("Versione " + n.optString("nome") + (d.aggiorno ? ": la scarico…" : " pronta") + (es.isEmpty() || d.aggiorno ? "" : "\nUltimo tentativo " + es)); installa.setEnabled(!d.aggiorno); installa.setAlpha(d.aggiorno ? .5f : 1); }
        schermo(); stampa(); mostraComandi(); domande(); bobine(); storia();
    }

    private void stampa() {
        JSONObject v = d.vivo; JSONArray u = d.ultime(); Monitor m = d.monitor(); String s = v.optString("gcode_state");
        boolean ok = m.stato == Monitor.Stato.OK, male = m.stato == Monitor.Stato.ATTENZIONE; int su = ok ? getColor(R.color.su_accento) : testo;
        avvisoTitolo.setText((ok ? "✓ " : male ? "! " : "") + m.titolo); avvisoTesto.setText(m.testo); avvisoTitolo.setTextColor(male ? avviso : su); avvisoTesto.setTextColor(su);
        GradientDrawable g = fondo(ok ? accento : scheda); if (male) g.setStroke(2 * px, avviso); avvisoScheda.setBackground(g);
        boolean attiva = d.okA1 && Tracciatore.ATTIVI.contains(s), prepara = attiva && !s.equals("RUNNING") && !s.equals("PAUSE"), vista = d.okA1 && !s.isEmpty();
        String n = v.optString("subtask_name"); nomeStampa.setText(!vista ? "Nessun dato dalla stampante" : n.isEmpty() ? "Nessuna stampa" : n);
        int pc = Math.max(0, Math.min(100, v.optInt("mc_percent"))); boolean fermo = !vista || prepara || s.equals("IDLE");
        percento.setText(fermo ? "–" : pc + "%"); barra.setProgress(fermo ? 0 : pc); barra.setContentDescription("Avanzamento " + (fermo ? 0 : pc) + "%");
        int min = v.optInt("mc_remaining_time");
        resta.setText(!vista ? "" : prepara ? "In preparazione" : s.equals("PAUSE") ? "In pausa" + (min > 0 ? "\nMancano " + durata(min) + " di stampa" : "") : attiva && min > 0 ? "Mancano " + durata(min) + "\nFine alle " + DateTimeFormatter.ofPattern("HH:mm").format(LocalTime.now().plusMinutes(min)) : s.equals("FINISH") ? "Finita" : s.equals("FAILED") ? "Interrotta" : "");
        strato.setText(vista && !fermo && v.optInt("total_layer_num") > 0 ? v.optInt("layer_num") + " di " + v.optInt("total_layer_num") : "–");
        gradi(v, "nozzle", ugello, versoUgello); gradi(v, "bed", piatto, versoPiatto);

        JSONObject e = u.optJSONObject(0); ultimaNome.setText(e == null ? "Ancora nessuna" : e.optString("nome"));
        if (e == null) ultimaTesto.setText(""); else { JSONObject x = e.optJSONObject("esito"); boolean no = x != null && x.optString("stato").equals("non_scalata"); ultimaTesto.setText(no ? x.optString("testo") : d.totale(e) + "\n" + (x == null ? e.optString("consegna") : x.optString("stato").equals("scalata") ? "Tolta dal magazzino" : x.optString("testo"))); ultimaTesto.setTextColor(no ? avviso : testo); }
        JSONArray q = d.domande().optJSONArray("domande"); int k = q == null ? 0 : q.length(); boolean incompleta = !d.abbinata() || d.codice().isEmpty();
        daFare.setVisibility(k > 0 || incompleta ? View.VISIBLE : View.GONE);
        daFareTesto.setText(incompleta ? "Completa il collegamento" : k == 1 ? "Indica le bobine usate" : "Indica le bobine di " + k + " stampe"); scorciatoia.setText(incompleta ? "Apri le impostazioni" : "Scegli le bobine");
        if (lontano.getVisibility() == View.VISIBLE) lontano.aggiorna(m, attiva && !fermo ? pc + "%" : "", resta.getText().toString(), (k > 0 ? daFareTesto.getText() + "  ·  " : "") + "Stampante " + (d.okA1 ? "collegata" : "non collegata") + "  ·  Dispositivo " + (d.okMac ? "raggiungibile" : "non raggiungibile"));
        JSONArray b = d.magazzino(); StringBuilder t = new StringBuilder(); int altre = 0, viste = 0;
        for (int i = 0; i < b.length(); i++) { JSONObject x = b.optJSONObject(i); if (x.optDouble("resto") >= SCARSA) continue; if (++viste > 3) { altre++; continue; } t.append(t.length() > 0 ? "\n" : "").append(x.optString("nome")).append(String.format(Locale.ITALY, ": %.0f g", x.optDouble("resto"))); }
        scorte.setText(b.length() == 0 ? "In attesa del dispositivo" : t.length() == 0 ? "Nessuna" : t + (altre > 0 ? "\ne altre " + altre : ""));
    }
    private static String durata(int min) { return (min >= 60 ? min / 60 + " h " : "") + min % 60 + " min"; }
    /** Temperatura attuale; l'obiettivo si vede solo mentre lo sta raggiungendo. */
    private void gradi(JSONObject v, String k, TextView ora, TextView verso) {
        if (!d.okA1 || !v.has(k + "_temper")) { ora.setText("–"); verso.setText(""); return; } double a = v.optDouble(k + "_temper"), o = v.optDouble(k + "_target_temper", 0);
        ora.setText(String.format(Locale.ITALY, "%.0f °C", a)); verso.setText(o > 0 && Math.abs(o - a) > 5 ? String.format(Locale.ITALY, "verso %.0f °C", o) : "");
    }

    private void bobine() {
        JSONArray b = d.magazzino(); String chiave = b.toString(); double tot = 0; for (int i = 0; i < b.length(); i++) tot += b.optJSONObject(i).optDouble("resto", 0);
        contoBobine.setText(b.length() == 0 ? "Le bobine compaiono appena il dispositivo è raggiungibile." : String.format(Locale.ITALY, "%d bobine, %.1f kg in tutto. Aggiornato %s", b.length(), tot / 1000, DateTimeFormatter.ofPattern("d MMM 'alle' HH:mm", Locale.ITALY).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(d.magazzinoOra()))));
        if (chiave.equals(bobineMostrate)) return; bobineMostrate = chiave; bobine.removeAllViews();
        List<JSONObject> l = new ArrayList<>(); for (int i = 0; i < b.length(); i++) l.add(b.optJSONObject(i)); l.sort(Comparator.comparingInt(x -> x.optDouble("resto") < SCARSA ? 0 : 1)); // prima quelle quasi finite
        LinearLayout riga = null;
        for (int i = 0; i < l.size() || i % 3 != 0; i++) {
            if (i % 3 == 0) { riga = new LinearLayout(this); riga.setBaselineAligned(false); bobine.addView(riga, new LinearLayout.LayoutParams(-1, -2)); }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); p.topMargin = 12 * px; if (i % 3 > 0) p.setMarginStart(12 * px);
            if (i >= l.size()) { riga.addView(new View(this), p); continue; }
            JSONObject x = l.get(i); LinearLayout c = scheda(riga); c.setLayoutParams(p); double resto = x.optDouble("resto", 0), pieno = Math.max(resto, x.optDouble("totale", 1000)); boolean poca = resto < SCARSA;
            LinearLayout h = new LinearLayout(this); h.setGravity(Gravity.CENTER_VERTICAL); disegno(h, x, 48); TextView n = scritta(x.optString("nome"), 14, testo, true); n.setMinLines(2); n.setMaxLines(2); n.setGravity(Gravity.CENTER_VERTICAL); n.setEllipsize(android.text.TextUtils.TruncateAt.END); h.addView(n, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(h);
            LinearLayout z = new LinearLayout(this); z.setGravity(Gravity.BOTTOM); TextView g = scritta(String.format(Locale.ITALY, "%.0f g", resto), 22, poca ? avviso : testo, true); g.setFontFeatureSettings("tnum"); z.addView(g, new LinearLayout.LayoutParams(0, -2, 1)); z.addView(scritta(x.optString("id"), 14, tenue, false)); c.addView(z);
            ProgressBar q = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); q.setMax(1000); q.setProgress((int) (1000 * resto / Math.max(1, pieno))); q.setProgressTintList(ColorStateList.valueOf(poca ? avviso : accento)); q.setProgressBackgroundTintList(ColorStateList.valueOf(tenue)); q.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); c.addView(q, new LinearLayout.LayoutParams(-1, 8 * px));
            if (poca) c.addView(scritta("Quasi finita", 14, avviso, true));
        }
    }

    private void storia() {
        JSONArray u = d.ultime(); if (u.toString().equals(stampeMostrate) && elenco.getChildCount() > 0) return; stampeMostrate = u.toString();
        elenco.removeAllViews(); if (u.length() == 0) { elenco.addView(vuoto); return; }
        DateTimeFormatter f = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ITALY).withZone(ZoneId.systemDefault());
        for (int i = 0; i < u.length(); i++) {
            JSONObject e = u.optJSONObject(i); TextView n = scritta(e.optString("nome"), 16, testo, true); if (i > 0) n.setPadding(0, 16 * px, 0, 0); elenco.addView(n);
            elenco.addView(riga(e));
            JSONObject x = e.optJSONObject("esito"); boolean male = x != null && x.optString("stato").equals("non_scalata");
            if (x != null) elenco.addView(scritta(x.optString("testo"), 14, male ? avviso : testo, male));
            elenco.addView(scritta(f.format(Instant.parse(e.optString("fine"))) + (x == null ? " · " + e.optString("consegna") : ""), 14, tenue, false));
        }
    }

    /** Una scheda per ogni stampa con pausa: grammi di ogni tratto e bobina da scegliere. */
    private void domande() {
        JSONObject tutto = d.domande(); if (tutto.toString().equals(domandeMostrate)) return; domandeMostrate = tutto.toString();
        domande.removeAllViews(); JSONArray q = tutto.optJSONArray("domande"), b = tutto.optJSONArray("bobine"); if (q == null || q.length() == 0) return;
        titolo(domande, "Quali bobine hai usato?");
        for (int i = 0; i < q.length(); i++) scheda(q.optJSONObject(i), b == null ? new JSONArray() : b);
    }

    private void scheda(JSONObject q, JSONArray bobine) {
        LinearLayout c = scheda(domande); String id = q.optString("id"); JSONArray t = q.optJSONArray("tratti"); int n = t == null ? 0 : t.length();
        String[] s = scelte.get(id); if (s == null || s.length != n) { s = new String[n]; for (int i = 0; i < n; i++) if (!t.optJSONObject(i).isNull("proposta")) s[i] = t.optJSONObject(i).optString("proposta"); scelte.put(id, s); }
        c.addView(scritta(q.optString("nome"), 16, testo, true));
        c.addView(scritta(q.optBoolean("stimata") ? "Stampa interrotta: i grammi sono stimati." : "Scegli la bobina di ogni tratto. Prima della conferma non viene tolto nulla.", 14, tenue, false));
        final String[] scelta = s; TextView errore = scritta("", 14, avviso, true); errore.setVisibility(View.GONE); errore.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        for (int i = 0; i < n; i++) {
            JSONObject x = t.optJSONObject(i); final int k = i; String z = String.format(Locale.ITALY, "%.1f mm", x.optDouble("z"));
            TextView e = scritta((i == 0 ? "Dall'inizio alla prima pausa" : n == 2 ? "Dopo la pausa, da " + z : "Dopo la pausa " + i + ", da " + z) + String.format(Locale.ITALY, ": %.2f g", x.optDouble("g")), 16, testo, true); e.setPadding(0, 16 * px, 0, 0); c.addView(e);
            Button b = bottone("", false); mostraScelta(b, scelta[k], bobine); b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START); b.setPadding(12 * px, 6 * px, 16 * px, 6 * px); GradientDrawable g = fondo(scheda); g.setStroke(px, tenue);
            b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33888888), g, null)); ((LinearLayout.LayoutParams) b.getLayoutParams()).topMargin = 6 * px;
            b.setOnClickListener(v -> scegli(k == 0 ? "Bobina iniziale" : "Bobina dopo la pausa", k > 0 ? scelta[k - 1] : null, scelta[k], bobine, y -> { scelta[k] = y; mostraScelta(b, y, bobine); errore.setVisibility(View.GONE); }));
            c.addView(b);
        }
        c.addView(errore);
        Button ok = bottone("Conferma le bobine", true); c.addView(ok);
        ok.setOnClickListener(v -> {
            for (String y : scelta) if (y == null) { errore.setText("Scegli la bobina di ogni tratto"); errore.setVisibility(View.VISIBLE); return; }
            boolean prima = d.registro.rispondi(id, new JSONArray(Arrays.asList(scelta)), "telefono");
            scelte.remove(id); Servizio.avvia(this, "telegram"); Toast.makeText(this, !prima ? "Avevi già risposto da un'altra parte" : d.okMac ? "Bobine inviate" : "Salvate: le invio appena il dispositivo è raggiungibile", Toast.LENGTH_LONG).show(); mostra();
        });
    }

    /** Griglia di bobine disegnate con il loro colore e quanto resta. */
    private void scegli(String titolo, String prima, String attuale, JSONArray bobine, java.util.function.Consumer<String> fatto) {
        LinearLayout tutte = new LinearLayout(this); tutte.setOrientation(LinearLayout.VERTICAL); tutte.setPadding(16 * px, 0, 16 * px, 12 * px); ScrollView s = new ScrollView(this); s.addView(tutte);
        AlertDialog a = new AlertDialog.Builder(this).setTitle(titolo).setView(s).setNegativeButton("Annulla", null).create();
        List<String> id = new ArrayList<>(); if (prima != null && !prima.equals("nessuna")) id.add(prima); // quella di prima subito a portata di mano
        for (int giro = 0; giro < 2; giro++) for (int i = 0; i < bobine.length(); i++) { // poi quelle gia' iniziate, infine le nuove
            JSONObject x = bobine.optJSONObject(i); boolean iniziata = x.optDouble("resto") < x.optDouble("totale", 1000); if (iniziata == (giro == 0) && !x.optString("id").equals(prima)) id.add(x.optString("id")); }
        id.add("nessuna");
        LinearLayout riga = null;
        for (int i = 0; i < id.size() || i % 4 != 0; i++) {
            if (i % 4 == 0) { riga = new LinearLayout(this); riga.setBaselineAligned(false); tutte.addView(riga, new LinearLayout.LayoutParams(-1, -2)); }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); p.topMargin = 8 * px; if (i % 4 > 0) p.setMarginStart(8 * px);
            if (i >= id.size()) { riga.addView(new View(this), p); continue; }
            String y = id.get(i); JSONObject x = trova(y, bobine); boolean scelta = y.equals(attuale);
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER_HORIZONTAL); c.setPadding(8 * px, 10 * px, 8 * px, 10 * px); c.setFocusable(true); c.setSelected(scelta);
            GradientDrawable g = fondo(scheda); g.setStroke(scelta ? 3 * px : px, scelta ? accento : tenue); c.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33888888), g, null));
            ImageView m = new ImageView(this); m.setImageDrawable(bobina(x)); c.addView(m, new LinearLayout.LayoutParams(72 * px, 72 * px));
            TextView n = scritta(x == null ? "Non in magazzino" : x.optString("nome"), 14, testo, true); n.setGravity(Gravity.CENTER); n.setMinLines(2); n.setMaxLines(2); n.setEllipsize(android.text.TextUtils.TruncateAt.END); n.setPadding(0, 6 * px, 0, 0); c.addView(n);
            TextView q = scritta(x == null ? "Non togliere nulla" : String.format(Locale.ITALY, "%.0f g · %s", x.optDouble("resto"), y), 14, tenue, false); q.setGravity(Gravity.CENTER); c.addView(q);
            if (scelta || y.equals(prima)) { TextView e = scritta(scelta ? "Scelta" : "Come prima", 14, accento, true); e.setGravity(Gravity.CENTER); c.addView(e); }
            c.setContentDescription(nome(y, bobine) + (scelta ? ", scelta" : y.equals(prima) ? ", come prima" : "")); c.setOnClickListener(v -> { fatto.accept(y); a.dismiss(); }); riga.addView(c, p);
        }
        apri(a).getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * .92), -1);
    }
    private void mostraScelta(Button b, String id, JSONArray bobine) {
        b.setText(nome(id, bobine)); Bobina m = id == null ? null : bobina(trova(id, bobine)); if (m != null) m.setBounds(0, 0, 40 * px, 40 * px); b.setCompoundDrawablesRelative(m, null, null, null); b.setCompoundDrawablePadding(12 * px);
    }
    private static JSONObject trova(String id, JSONArray bobine) { for (int i = 0; i < bobine.length(); i++) if (bobine.optJSONObject(i).optString("id").equals(id)) return bobine.optJSONObject(i); return null; }
    private Bobina bobina(JSONObject x) {
        if (x == null) return new Bobina("", 0, tenue, scheda); double resto = x.optDouble("resto", 0); return new Bobina(x.optString("colore"), resto / Math.max(1, Math.max(resto, x.optDouble("totale", 1000))), tenue, scheda);
    }
    private void disegno(LinearLayout l, JSONObject x, int lato) {
        ImageView m = new ImageView(this); m.setImageDrawable(bobina(x)); m.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(lato * px, lato * px); p.setMarginEnd(10 * px); l.addView(m, p);
    }

    private static String nome(String id, JSONArray bobine) {
        if (id == null) return "Scegli la bobina"; if (id.equals("nessuna")) return "Non in magazzino, non togliere";
        for (int i = 0; i < bobine.length(); i++) { JSONObject b = bobine.optJSONObject(i); if (b.optString("id").equals(id)) return b.optString("nome") + " · " + id + " · " + String.format(Locale.ITALY, "%.0f\u00a0g", b.optDouble("resto")); }
        return id;
    }

    /** Grammi e filamento, preceduti da un pallino del colore usato. */
    private View riga(JSONObject e) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); JSONObject s = e.optJSONObject("slice"); JSONArray f = s == null ? null : s.optJSONArray("filamenti");
        for (int i = 0; f != null && i < f.length(); i++) {
            pallino(l, f.optJSONObject(i).optString("colore"), 16);
        }
        l.addView(scritta(d.grammi(e), 16, testo, false), new LinearLayout.LayoutParams(0, -2, 1)); return l;
    }

    private void pallino(LinearLayout l, String colore, int lato) {
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setStroke(px, tenue); try { g.setColor(android.graphics.Color.parseColor(colore)); } catch (RuntimeException x) { return; }
        View v = new View(this); v.setBackground(g); v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(lato * px, lato * px); p.setMarginEnd(8 * px); l.addView(v, p);
    }
    private View voce(String nome, int icona, View.OnClickListener c) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER); l.setMinimumHeight(56 * px); l.setOnClickListener(c); l.setFocusable(true); l.setContentDescription(nome);
        ImageView i = new ImageView(this); i.setImageResource(icona); l.addView(i, new LinearLayout.LayoutParams(24 * px, 24 * px)); TextView t = scritta(nome, 12, tenue, false); t.setMaxLines(1); t.setGravity(Gravity.CENTER); t.setPadding(0, 4 * px, 0, 0); l.addView(t); return l;
    }
    /** Colonna che scorre da sola, con la larghezza data in proporzione. */
    private LinearLayout colonna(LinearLayout r, int peso) {
        ScrollView s = new ScrollView(this); s.setVerticalScrollBarEnabled(false); LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(0, 0, 0, 12 * px); s.addView(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, peso); if (r.getChildCount() > 0) p.setMarginStart(12 * px); r.addView(s, p); return l;
    }
    /** Riga con il nome a sinistra e lo stato a destra. */
    private TextView collegamento(LinearLayout c, String nome) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.addView(scritta(nome, 14, tenue, false)); TextView t = scritta("", 14, testo, true); t.setGravity(Gravity.END); t.setMaxLines(2); t.setPadding(8 * px, 2 * px, 0, 2 * px); l.addView(t, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(l); return t;
    }
    private TextView misura(LinearLayout r, String nome) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.addView(scritta(nome, 14, tenue, false)); TextView t = scritta("", 16, testo, true); t.setFontFeatureSettings("tnum"); l.addView(t); r.addView(l, new LinearLayout.LayoutParams(0, -2, 1)); return t;
    }
    private TextView sotto(TextView x) { TextView t = scritta("", 14, tenue, false); ((LinearLayout) x.getParent()).addView(t); return t; }
    private void contorno(Button b) { GradientDrawable g = fondo(scheda); g.setStroke(px, tenue); b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33888888), g, null)); }

    private TextView scritta(String s, int sp, int colore, boolean forte) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(colore); if (forte) t.setTypeface(Typeface.DEFAULT_BOLD); t.setLineSpacing(0, 1.15f); return t;
    }
    private void titolo(LinearLayout r, String s) { TextView t = scritta(s, 18, testo, true); t.setPadding(0, 16 * px, 0, 0); if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true); r.addView(t); }
    private GradientDrawable fondo(int colore) { GradientDrawable g = new GradientDrawable(); g.setColor(colore); g.setCornerRadius(12 * px); return g; }
    private LinearLayout scheda(LinearLayout r) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(16 * px, 14 * px, 16 * px, 14 * px); c.setBackground(fondo(scheda));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = 12 * px; r.addView(c, p); return c;
    }
    private EditText campo(LinearLayout c, String etichetta, String valore, int tipo) {
        TextView t = scritta(etichetta, 14, testo, true); t.setPadding(0, 12 * px, 0, 0); c.addView(t);
        EditText e = new EditText(this); e.setId(View.generateViewId()); t.setLabelFor(e.getId()); e.setInputType(tipo); e.setText(valore); e.setTextSize(16); e.setTextColor(testo); e.setHintTextColor(tenue); e.setSingleLine(); e.setMinHeight(48 * px); e.setSaveEnabled(false); e.setTypeface(Typeface.DEFAULT);
        c.addView(e, new LinearLayout.LayoutParams(-1, -2)); return e;
    }
    private Button bottone(String s, boolean primario) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setTextSize(16); b.setMinHeight(52 * px); b.setTextColor(primario ? getColor(R.color.su_accento) : testo);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33888888), fondo(primario ? accento : scheda), null)); b.setStateListAnimator(null);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = 16 * px; b.setLayoutParams(p); return b;
    }
}
