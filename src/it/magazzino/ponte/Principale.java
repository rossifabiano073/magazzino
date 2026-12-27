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
    private static final int CRUSCOTTO = 0, MAGAZZINO = 1, STAMPE = 2, IMPOSTAZIONI = 3, SCARSA = Scheda.POCHI; // grammi sotto cui una bobina e' quasi finita
    private static final String[] NOMI = {"Stampa", "Magazzino", "Storico", "Impostazioni"};
    private static int pagina = CRUSCOTTO;
    private Dati d;
    private final View[] pagine = new View[4], voci = new View[4];
    private TextView casaTitolo, casaTesto, casaUltima, casaVuota, casaCollegamenti, gTelegram, casaCorretta, popupTitolo, popupTesto, popupChiudi, a1, mac, daFareTesto, vuoto, contoBobine, esitoAbbina, versione, nuovaTesto;
    private Button casaTasto; private LinearLayout casaBobine, casaCorrezione, casaMisure, menu; private Fila fila; private String casaMostrata = "\n";
    private boolean riposo, foglioSospeso, sblocca; private int primaDelRiposo;
    private EditText codice, ipA1, ipMac, codiceMac;
    private LinearLayout elenco, domande, daFare, bobine;
    private static final Map<String, String[]> scelte = new HashMap<>(); // bobine toccate ma non ancora confermate
    private Nuova nuova; private Button aggiungi, scarica; private TextView notaScarica; private String erroreScarica = ""; private LinearLayout filtri; private String filtro = Scaffale.TUTTE, aperto = ""; private boolean scorri;
    private int sospeseMostrate; private String aperteMostrate = "", domandeMostrate = "", bobineMostrate = "", stampeMostrate = "";
    private Lontano lontano; private Vaso vaso;
    private LinearLayout popup; private TextView popupNome, statoTelegram; private LinearLayout sceltaAvvisi; private EditText codiceBot; private Button collegaTelegram, scollegaTelegram, provaTelegram; private TextView esitoProva; private boolean mangia;
    private Button batteria, aggiorna, scorciatoia, installa; private LinearLayout nuovaScheda, novita; private TextView novitaTitolo, novitaTesto; private Button novitaSi;
    static final String TELEGRAM = "Telegram non funziona: gli avvisi non arrivano"; private View vistaGrande;
    /** Si puo' correggere e in basso c'e' posto per dirlo. */
    private boolean invita() { return d.nuova == null && impedita().isEmpty(); }
    private View comandi, luce; private TextView esitoComando; private long ignora, ultimoTocco;
    // Vista della stampa in corso: nera, con il tempo che manca in grande
    private View generale, grande, gRiga, gLuce, gVelocita, gPausa, gFerma, gBobina; private TextView gTitolo, gDettaglio, gMisure, gGrande, gPercento, gSotto, gNome, gNota, gEsito; private ImageView gDisegno; private ProgressBar gBarra;
    private static final long CALMA = 3000; // senza tocchi, prima di cambiare vista da soli
    static volatile boolean visibile;
    int px, testo, tenue, scheda, accento, avviso;
    private final BroadcastReceiver cambi = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { mostra(); } };
    private final Handler orologio = new Handler(Looper.getMainLooper());
    /** Finche' lo schermo e' acceso chiede novita' al Mac ogni minuto, anche a stampante spenta. */
    private final Runnable giro = new Runnable() { @Override public void run() { Servizio.avvia(Principale.this, "controllo"); mostra(); if (lontano.getVisibility() == View.VISIBLE) { lontano.sposta(); luce(Lontano.luce()); } if (riposo) sposta(); orologio.postDelayed(this, 60000); } };
    private final Runnable allontana = this::lontano, rivedi = this::mostra;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = Dati.di(this); px = Math.max(1, Math.round(getResources().getDisplayMetrics().density));
        testo = getColor(R.color.testo); tenue = getColor(R.color.tenue); scheda = getColor(R.color.scheda); accento = getColor(R.color.accento); avviso = getColor(R.color.avviso);
        LinearLayout r = new LinearLayout(this); r.setBackgroundColor(getColor(R.color.sfondo));
        r.setOnApplyWindowInsetsListener((v, w) -> {
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets i = w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime()); v.setPadding(i.left, i.top, i.right, i.bottom); }
            else { DisplayCutout t = w.getDisplayCutout(); v.setPadding(Math.max(w.getSystemWindowInsetLeft(), t == null ? 0 : t.getSafeInsetLeft()), Math.max(w.getSystemWindowInsetTop(), t == null ? 0 : t.getSafeInsetTop()), Math.max(w.getSystemWindowInsetRight(), t == null ? 0 : t.getSafeInsetRight()), Math.max(w.getSystemWindowInsetBottom(), t == null ? 0 : t.getSafeInsetBottom())); }
            boolean tasti = Build.VERSION.SDK_INT >= 30 ? w.isVisible(WindowInsets.Type.ime()) : w.getSystemWindowInsetBottom() > 120 * px; v.post(() -> nuova.tastiera(tasti));
            for (View x : new View[]{lontano, grande, vaso, nuova}) x.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom()); // il nero arriva ai bordi, le scritte restano fuori dalla fotocamera
            return w;
        });
        menu = new LinearLayout(this); menu.setOrientation(LinearLayout.VERTICAL); menu.setGravity(Gravity.CENTER_VERTICAL); menu.setPadding(8 * px, 8 * px, 0, 8 * px); r.addView(menu, new LinearLayout.LayoutParams(80 * px, -1));
        int[] icone = {R.drawable.ic_stampa, R.drawable.ic_magazzino, R.drawable.ic_storico, R.drawable.ic_impostazioni};
        for (int i = 0; i < 4; i++) { final int k = i; menu.addView(voci[i] = soloIcona(voce(NOMI[i], icone[i], v -> vai(k))), new LinearLayout.LayoutParams(-1, 0, 1)); }
        FrameLayout f = new FrameLayout(this); r.addView(f, new LinearLayout.LayoutParams(0, -1, 1));
        pagine[0] = cruscotto(); pagine[1] = magazzino(); pagine[2] = storico(); pagine[3] = impostazioni(); generale = r; for (View v : pagine) f.addView(v, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout tutto = new FrameLayout(this); tutto.addView(r, new FrameLayout.LayoutParams(-1, -1)); tutto.addView(grande = grande(), new FrameLayout.LayoutParams(-1, -1)); lontano = new Lontano(this); lontano.setOnClickListener(v -> vicino()); vaso = new Vaso(this); vaso.setBackgroundColor(0xFF000000); vaso.setVisibility(View.GONE); tutto.addView(foglio = foglio(), new FrameLayout.LayoutParams(-1, -1)); tutto.addView(nuova = new Nuova(this, px), new FrameLayout.LayoutParams(-1, -1)); tutto.addView(lontano, new FrameLayout.LayoutParams(-1, -1)); tutto.addView(vaso, new FrameLayout.LayoutParams(-1, -1)); tutto.addView(novita(), new FrameLayout.LayoutParams(-1, -1)); tutto.addView(popup(), new FrameLayout.LayoutParams(-1, -1)); setContentView(tutto); barre(getWindow());
        if (!d.abbinata() || d.codice().isEmpty()) pagina = IMPOSTAZIONI;
        vai(pagina); schermo();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        Servizio.avvia(this, "controllo");
    }

    @Override protected void onStart() {
        super.onStart(); visibile = true; IntentFilter f = new IntentFilter(Servizio.CAMBIATO);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(cambi, f, RECEIVER_NOT_EXPORTED); else registerReceiver(cambi, f);
        boolean solo = Dati.daSolo(d.accesoDaSolo), mattina = Dati.daSolo(d.mattina);
        if (mattina && !solo) { lontano.setVisibility(View.GONE); riposa(); }
        else { sveglia(); if (solo || bloccato()) apriLontano(); sblocca = !solo && bloccato() && !d.vistaStampa(); }
        nuova.riprendi(); vista(true); orologio.post(giro);
    }
    @Override protected void onResume() { super.onResume(); mostra(); if (sblocca) { sblocca = false; vicino(); } }
    // ---- Vista da lontano: compare da sola dopo un minuto senza tocchi, si chiude con un tocco

    @Override public void onUserInteraction() { ultimoTocco = SystemClock.elapsedRealtime(); conta(); }
    @Override public void onWindowFocusChanged(boolean si) { super.onWindowFocusChanged(si); if (si) { barre(getWindow()); conta(); mostra(); } else orologio.removeCallbacks(allontana); } // con una finestra aperta sopra non parte
    @Override public void onBackPressed() { if (popup.getVisibility() == View.VISIBLE) chiudiPopup(); else if (novita.getVisibility() == View.VISIBLE) rimanda(); else if (riposo) sveglia(); else if (lontano.getVisibility() == View.VISIBLE) vicino(); else if (nuova.aperta()) nuova.indietro(); else if (foglio.getVisibility() == View.VISIBLE) indietro(); else super.onBackPressed(); }
    private void conta() { orologio.removeCallbacks(allontana); orologio.postDelayed(allontana, Lontano.DOPO); }
    private void lontano() {
        if (!visibile || pagina == IMPOSTAZIONI || getSystemService(android.view.accessibility.AccessibilityManager.class).isTouchExplorationEnabled()) return;
        if (!d.vistaStampa() && !(d.aspetta() && d.tieniAcceso())) riposa(); else if (d.tieniAcceso()) apriLontano();
    }
    /** Fuori stampa resta la prima pagina, con meno luce e spostata di poco ogni minuto per non lasciare il segno. Il primo tocco la riaccende e basta. */
    private void riposa() {
        if (riposo) return; lasciaFoglio(); primaDelRiposo = pagina; foglioSospeso = foglio.getVisibility() == View.VISIBLE; foglio.setVisibility(View.GONE); if (pagina != CRUSCOTTO) vai(CRUSCOTTO); fila.scrollTo(0, 0); riposo = true; sposta();
    }
    private void sveglia() {
        if (!riposo) return; riposo = false; sposta(); int k = foglioSospeso || primaDelRiposo == MAGAZZINO && !d.registro.aperte().isEmpty() ? primaDelRiposo : CRUSCOTTO; if (k != pagina) vai(k); // quello che si stava facendo si ritrova
        if (foglioSospeso) { foglioSospeso = false; foglio.setVisibility(View.VISIBLE); mostraFoglio(); }
    }
    /** A riposo, se non si stampa, il vaso copre la prima pagina. Se arriva qualcosa da dire se ne va da solo. */
    private boolean puoVaso() { return novita.getVisibility() != View.VISIBLE && restaAcceso(); }
    private boolean restaAcceso() {
        if (pagina == IMPOSTAZIONI || getSystemService(android.view.accessibility.AccessibilityManager.class).isTouchExplorationEnabled()) return false;
        return d.riposa(this);
    }
    private void vaso() {
        boolean si = riposo && puoVaso(); if (si) {
            List<Integer> l = new ArrayList<>(); for (JSONObject x : Casa.aperte(d.magazzino())) try { int c = Vaso.visibile(android.graphics.Color.parseColor(x.optString("colore"))); if (!l.contains(c)) l.add(c); } catch (IllegalArgumentException ignored) { }
            int[] c = new int[l.size()]; for (int i = 0; i < c.length; i++) c[i] = l.get(i);
            vaso.aggiorna(c, (d.okA1 ? "Stampante pronta" : Casa.SCOLLEGATA) + (d.okMac || d.statoMac.equals("Non ancora contattato") ? "" : "\nDispositivo non raggiungibile"));
        }
        vaso.mostra(si);
    }
    private void sposta() {
        vaso();
        int[] p = riposo ? Lontano.posto() : new int[2]; for (View v : new View[]{menu, pagine[CRUSCOTTO], novitaDentro}) { v.setTranslationX(p[0] * px); v.setTranslationY(p[1] * px); }
        if (!riposo) luce(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE); else if (popup.getVisibility() == View.VISIBLE) luce(Lontano.luce());
        else { int m = getResources().getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android"); luce(Casa.luce(vaso.getVisibility() == View.VISIBLE, Quadro.notte(LocalTime.now()), Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 0), m == 0 ? 255 : getResources().getInteger(m))); }
    }
    /** Quando una stampa comincia o finisce mentre nessuno tocca, la vista a riposo cambia con lei. La vista grande resta finche' si puo' spegnere. */
    private void distanza() {
        boolean stampa = d.vistaStampa(); if (riposo && stampa) { sveglia(); apriLontano(); } else if (lontano.getVisibility() == View.VISIBLE && !stampa && !d.aspetta() && !bloccato()) { lontano.setVisibility(View.GONE); riposa(); } else if (riposo) sposta();
    }
    // ---- Quello che serve a "Aggiungi bobina"

    void ignoraTocchi(long ms) { ignora = SystemClock.elapsedRealtime() + ms; }
    /** Leggere un codice conta come un tocco: lo schermo non passa alla vista a riposo. */
    void tocca() { onUserInteraction(); }
    boolean conosce(String id) { return trova(id, d.magazzino()) != null; }
    void inMagazzino() { vai(MAGAZZINO); Servizio.avvia(this, "controllo"); }
    String aggiuntaImpedita() { return !d.okMac ? "Il dispositivo non è raggiungibile. Accendilo: le bobine si aggiungono solo quando risponde." : !d.aggiunte ? "La parte sul dispositivo va aggiornata per poter aggiungere bobine." : ""; }
    void impostazioniApp() { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
    void chiama(String indirizzo, JSONObject corpo, java.util.function.Consumer<Chiamata> fine) { d.chiamate.add(new Chiamata(indirizzo, corpo, c -> runOnUiThread(() -> { if (!isDestroyed()) fine.accept(c); }))); Servizio.avvia(this, "chiama"); }
    @Override public void onRequestPermissionsResult(int k, String[] n, int[] r) { super.onRequestPermissionsResult(k, n, r); if (k == Nuova.PERMESSO) nuova.risposto(); }

    private void apriLontano() { lasciaFoglio(); lontano.sposta(); lontano.setVisibility(View.VISIBLE); luce(Lontano.luce()); mostra(); }
    // ---- Versione nuova a schermo intero, solo dalla prima pagina e se non c'e' altro da fare

    private LinearLayout novitaDentro;
    private View novita() {
        novita = new LinearLayout(this); novita.setGravity(Gravity.CENTER); novita.setBackgroundColor(0xFF000000); novita.setClickable(true); novita.setVisibility(View.GONE);
        LinearLayout c = novitaDentro = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER); c.setPadding(48 * px, 16 * px, 48 * px, 16 * px); novita.addView(c, new LinearLayout.LayoutParams(-1, -1));
        novitaTitolo = scritta("", 40, Lontano.CHIARO, true); novitaTitolo.setGravity(Gravity.CENTER); if (Build.VERSION.SDK_INT >= 28) novitaTitolo.setAccessibilityHeading(true); c.addView(novitaTitolo);
        novitaTesto = scritta("", 20, Lontano.TENUE, false); novitaTesto.setGravity(Gravity.CENTER); novitaTesto.setPadding(0, 8 * px, 0, 12 * px); novitaTesto.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(novitaTesto);
        novitaSi = bottone("Aggiorna", true); novitaSi.setTextSize(24); novitaSi.setMinHeight(72 * px); novitaSi.setOnClickListener(v -> aggiorna()); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(320 * px, -2); p.topMargin = 8 * px; c.addView(novitaSi, p);
        Button no = new Button(this); no.setText("Più tardi"); no.setAllCaps(false); no.setTextSize(18); no.setTextColor(Lontano.CHIARO); no.setMinHeight(56 * px); no.setStateListAnimator(null); no.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), null, fondo(0xFFFFFFFF))); no.setOnClickListener(v -> rimanda()); p = new LinearLayout.LayoutParams(320 * px, -2); p.topMargin = 8 * px; c.addView(no, p); return novita;
    }
    private void mostraNovita() {
        JSONObject n = d.nuova; boolean si = d.daAvvisare() && pagina == CRUSCOTTO && !foglioSospeso && foglio.getVisibility() != View.VISIBLE && !nuova.aperta() && lontano.getVisibility() != View.VISIBLE && d.popup().isEmpty() && d.correzione == null && d.registro.aperte().isEmpty() && !bloccato();
        if (si && novita.getVisibility() != View.VISIBLE) ignora = Math.max(ignora, SystemClock.elapsedRealtime() + 800); novita.setVisibility(si ? View.VISIBLE : View.GONE); ((ViewGroup) novita.getParent()).getChildAt(0).setImportantForAccessibility(si ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO); if (!si) return;
        String es = d.esitoAggiornamento(); scrivi(novitaTitolo, "Nuova versione " + n.optString("nome")); scrivi(novitaTesto, d.aggiorno ? "La scarico…" : es.isEmpty() ? "L'app si chiude per qualche secondo" : es); novitaSi.setEnabled(!d.aggiorno); novitaSi.setAlpha(d.aggiorno ? .5f : 1);
    }
    /** "Più tardi": resta il tasto piccolo nella prima pagina, l'avviso grande torna dopo un giorno. */
    private void rimanda() { d.rimandaAggiornamento(); ignora = SystemClock.elapsedRealtime() + 400; mostra(); }
    // ---- "Puoi spegnere" a schermo intero, finche' non lo si tocca

    private View popup() {
        popup = new LinearLayout(this); popup.setOrientation(LinearLayout.VERTICAL); popup.setGravity(Gravity.CENTER); popup.setPadding(88 * px, 32 * px, 88 * px, 24 * px); popup.setVisibility(View.GONE); popup.setFocusable(true); popup.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE); popup.setOnClickListener(v -> chiudiPopup());
        popupNome = scritta("", 20, testo, false); popupNome.setGravity(Gravity.CENTER); popupNome.setMaxLines(1); popupNome.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); popup.addView(popupNome);
        TextView t = popupTitolo = scritta("", 56, testo, true); t.setGravity(Gravity.CENTER); t.setMaxLines(3); t.setAutoSizeTextTypeUniformWithConfiguration(24, 56, 2, android.util.TypedValue.COMPLEX_UNIT_SP); popup.addView(t, new LinearLayout.LayoutParams(-1, 0, 1));
        t = popupTesto = scritta("", 26, testo, false); t.setGravity(Gravity.CENTER); t.setPadding(0, 0, 0, 20 * px); popup.addView(t);
        t = popupChiudi = scritta("Tocca lo schermo per chiudere", 18, testo, false); t.setGravity(Gravity.CENTER); popup.addView(t); return popup;
    }
    /** Verde se la stampa e' riuscita; nero e rosso, con che cosa e' successo per prima cosa, se si e' interrotta. */
    private void mostraPopup() {
        String[] i = d.popupInterrotta().split("\n", 2); boolean male = i.length == 2; int su = male ? Lontano.CHIARO : getColor(R.color.su_accento); popup.setVisibility(d.popup().isEmpty() ? View.GONE : View.VISIBLE); popup.setBackgroundColor(male ? 0xFF000000 : accento);
        popupNome.setText(d.popup()); popupTitolo.setText(male ? "! " + i[0] : "Salvata, puoi spegnere la stampante"); popupTesto.setText(male ? i[1] : ""); popupTesto.setVisibility(male ? View.VISIBLE : View.GONE);
        popupTitolo.setTextColor(male ? Lontano.ROSSO : su); for (TextView t : new TextView[]{popupNome, popupTesto, popupChiudi}) t.setTextColor(su);
    }
    private void chiudiPopup() {
        d.popup("", ""); ignora = SystemClock.elapsedRealtime() + 800; popup.setVisibility(View.GONE); getSystemService(NotificationManager.class).cancel("fine", 3); boolean domanda = !d.registro.aperte().isEmpty();
        sveglia(); if (lontano.getVisibility() == View.VISIBLE && (domanda || !bloccato())) vicino(); if (domanda) { vai(MAGAZZINO); ((ScrollView) ((ViewGroup) pagine[MAGAZZINO]).getChildAt(0)).scrollTo(0, 0); } mostra();
    }
    /** Il tocco che chiude una vista a schermo intero, anche se doppio, non deve finire su quello che c'e' sotto. */
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { mangia = SystemClock.elapsedRealtime() < ignora; if (riposo && popup.getVisibility() != View.VISIBLE) { tocco(); mangia |= novita.getVisibility() != View.VISIBLE; } } if (mangia) { onUserInteraction(); return true; } return super.dispatchTouchEvent(e);
    }
    /** Il tocco sul vaso: se lo schermo si e' riacceso da solo il telefono puo' essere ancora bloccato. */
    private void tocco() {
        if (!bloccato()) { sveglia(); return; }
        getSystemService(KeyguardManager.class).requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() { @Override public void onDismissSucceeded() { sveglia(); } });
    }
    private boolean bloccato() { return getSystemService(KeyguardManager.class).isKeyguardLocked(); }
    private void vicino() {
        if (bloccato()) { getSystemService(KeyguardManager.class).requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() { @Override public void onDismissSucceeded() { vicino(); if (!d.registro.aperte().isEmpty()) vai(MAGAZZINO); } }); return; } // a telefono bloccato si vede solo la vista grande
        ignora = SystemClock.elapsedRealtime() + 800;
        lontano.setVisibility(View.GONE); luce(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE); vai(pagina == MAGAZZINO && !d.registro.aperte().isEmpty() ? MAGAZZINO : CRUSCOTTO); conta(); } // una scelta di bobine a meta' resta dov'era
    private void luce(float l) { WindowManager.LayoutParams p = getWindow().getAttributes(); if (p.screenBrightness != l) { p.screenBrightness = l; getWindow().setAttributes(p); } }
    /** L'app occupa tutto lo schermo: le barre di Android tornano per un momento trascinando dal bordo. Vale anche per le finestre di scelta, che altrimenti le farebbero ricomparire. */
    @SuppressWarnings("deprecation") static void barre(Window f) {
        if (Build.VERSION.SDK_INT >= 30) { f.getDecorView(); WindowInsetsController c = f.getInsetsController(); if (c == null) return; c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); c.hide(WindowInsets.Type.systemBars()); }
        else f.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    private static AlertDialog apri(AlertDialog.Builder b) { return apri(b.create()); }
    private static AlertDialog apri(AlertDialog a) { a.create(); barre(a.getWindow()); a.show(); return a; }

    @Override protected void onStop() { visibile = false; nuova.ferma(); orologio.removeCallbacks(giro); orologio.removeCallbacks(allontana); Servizio.avvia(this, "controllo"); unregisterReceiver(cambi); super.onStop(); }

    private void vai(int k) {
        pagina = k; boolean casa = k == CRUSCOTTO; generale.setBackgroundColor(casa ? 0xFF000000 : getColor(R.color.sfondo)); int si = casa ? Lontano.VERDE : accento, no = casa ? Lontano.TENUE : tenue;
        for (int i = 0; i < 4; i++) {
            boolean s = i == k; pagine[i].setVisibility(s ? View.VISIBLE : View.GONE); voci[i].setSelected(s); voci[i].setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(casa ? 0x55FFFFFF : 0x33888888), null, fondo(0xFFFFFFFF))); tinta(voci[i], s ? si : no);
        }
        vista(true);
    }
    private void schermo() { setShowWhenLocked(d.schermo() || d.salvaschermo() && d.notteSpenta()); if (d.tieniAcceso() || restaAcceso() && !d.spegneOra()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }

    // ---- Pagine

    /** Fuori stampa: nera, senza riquadri. Stato in alto, bobine aperte al centro, luce in basso; il resto compare solo se serve. */
    private View cruscotto() {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.VERTICAL); r.setPadding(20 * px, 18 * px, 32 * px, 6 * px);
        LinearLayout su = new LinearLayout(this); r.addView(su, new LinearLayout.LayoutParams(-1, -2)); Typeface medio = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        LinearLayout s = new LinearLayout(this); s.setOrientation(LinearLayout.VERTICAL); s.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); su.addView(s, new LinearLayout.LayoutParams(0, -2, 1));
        casaTitolo = scritta("", 32, Lontano.CHIARO, false); casaTitolo.setTypeface(medio); casaTitolo.setLineSpacing(0, 1); casaTitolo.setMaxLines(2); casaTitolo.setEllipsize(android.text.TextUtils.TruncateAt.END); if (Build.VERSION.SDK_INT >= 28) casaTitolo.setAccessibilityHeading(true); s.addView(casaTitolo);
        casaTesto = scritta("", 15, Lontano.TENUE, false); casaTesto.setMaxLines(2); casaTesto.setEllipsize(android.text.TextUtils.TruncateAt.END); casaTesto.setPadding(0, 2 * px, 0, 0); s.addView(casaTesto);
        casaUltima = scritta("", 15, Lontano.TENUE, false); casaUltima.setMaxLines(1); casaUltima.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); s.addView(casaUltima); // sotto lo stato: a destra ci sono le misure
        casaMisure = new LinearLayout(this); casaMisure.setBaselineAligned(false); casaMisure.setFocusable(true); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.setMarginStart(16 * px); su.addView(casaMisure, p);

        casaCorrezione = striscia(r); casaCorretta = (TextView) casaCorrezione.getChildAt(0); casaTasto = (Button) casaCorrezione.getChildAt(1);
        daFare = striscia(r); daFareTesto = (TextView) daFare.getChildAt(0); scorciatoia = (Button) daFare.getChildAt(1);
        scorciatoia.setOnClickListener(v -> { boolean errato = d.causa.equals(Monitor.CODICE); vai(errato || !d.abbinata() || d.codice().isEmpty() ? IMPOSTAZIONI : MAGAZZINO); if (errato) codice.post(() -> { codice.requestFocus(); getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(codice, 0); }); });

        FrameLayout f = new FrameLayout(this); r.addView(f, new LinearLayout.LayoutParams(-1, 0, 1));
        casaBobine = new LinearLayout(this); casaBobine.setGravity(Gravity.CENTER_HORIZONTAL); casaBobine.setBaselineAligned(false); fila = new Fila(); fila.addView(casaBobine, new FrameLayout.LayoutParams(-2, -1)); f.addView(fila, new FrameLayout.LayoutParams(-1, -1)); casaVuota = scritta("", 16, Lontano.TENUE, false); casaVuota.setGravity(Gravity.CENTER); f.addView(casaVuota, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout giu = new LinearLayout(this); giu.setGravity(Gravity.CENTER_VERTICAL); giu.setMinimumHeight(48 * px); r.addView(giu, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.setMinimumHeight(48 * px); l.setPadding(0, 0, 12 * px, 0); l.setFocusable(true); l.setContentDescription(""); l.setOnClickListener(accendi()); pulsante(l); l.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), null, fondo(0xFFFFFFFF)));
        l.addView(new ImageView(this), new LinearLayout.LayoutParams(24 * px, 24 * px)); TextView t = scritta("", 14, Lontano.CHIARO, false); t.setPadding(8 * px, 0, 0, 0); l.addView(t); giu.addView(l); luce = l;
        casaCollegamenti = scritta("", 14, Lontano.TENUE, false); casaCollegamenti.setMaxLines(3); giu.addView(casaCollegamenti, new LinearLayout.LayoutParams(0, -2, 1));
        esitoComando = scritta("", 14, Lontano.ROSSO, true); esitoComando.setMaxLines(2); esitoComando.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); giu.addView(esitoComando, new LinearLayout.LayoutParams(0, -2, 1));
        nuovaScheda = new LinearLayout(this); nuovaScheda.setGravity(Gravity.CENTER_VERTICAL); nuovaTesto = scritta("", 14, Lontano.CHIARO, false); nuovaTesto.setMaxLines(3); nuovaTesto.setMaxWidth(280 * px); nuovaScheda.addView(nuovaTesto); installa = azione(nuovaScheda, "Aggiorna"); installa.setOnClickListener(v -> aggiorna()); giu.addView(nuovaScheda);
        return r;
    }
    /** Riga con una cosa da fare e il suo pulsante, senza riquadro: si vede perche' e' l'unica scritta chiara a meta' pagina. */
    private LinearLayout striscia(LinearLayout r) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.setMinimumHeight(48 * px); l.setVisibility(View.GONE); TextView t = scritta("", 16, Lontano.CHIARO, true); t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END); t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); l.addView(t, new LinearLayout.LayoutParams(0, -2, 1)); azione(l, ""); r.addView(l, new LinearLayout.LayoutParams(-1, -2)); return l;
    }
    /** Pulsante di sola scritta verde, allineato al margine destro. */
    private Button azione(LinearLayout l, String s) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setTextSize(16); b.setTextColor(Lontano.VERDE); b.setMinHeight(48 * px); b.setMinimumHeight(48 * px); b.setMinWidth(48 * px); b.setMinimumWidth(48 * px); b.setPadding(12 * px, 0, 12 * px, 0); b.setStateListAnimator(null);
        b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), null, fondo(0xFFFFFFFF))); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.setMarginStart(12 * px); p.setMarginEnd(-12 * px); l.setClipToPadding(false); l.setClipChildren(false); l.addView(b, p); return b;
    }
    /** Una bobina con grammi e nome: il disegno prende lo spazio che resta, al massimo 124 dp. */
    /** Le bobine in fila, prima le aperte: fino a quattro stanno ferme al centro, di piu' si scorrono di lato e l'ultima si vede a meta' per farlo capire. */
    private final class Fila extends HorizontalScrollView {
        Fila() { super(Principale.this); setFillViewport(true); setHorizontalScrollBarEnabled(false); setHorizontalFadingEdgeEnabled(true); setFadingEdgeLength(32 * px); }
        @Override protected void onMeasure(int w, int h) {
            int n = casaBobine.getChildCount(), largo = (int) (MeasureSpec.getSize(w) / (n > Casa.BOBINE ? Casa.BOBINE + .4f : Casa.BOBINE)); for (int i = 0; i < n; i++) casaBobine.getChildAt(i).getLayoutParams().width = largo; super.onMeasure(w, h);
        }
    }
    private final class Cella extends LinearLayout {
        private final ImageView m = new ImageView(Principale.this);
        Cella(JSONObject x, boolean codice) {
            super(Principale.this); setOrientation(VERTICAL); setGravity(Gravity.CENTER); setPadding(4 * px, 0, 4 * px, 0); double g = x.optDouble("resto", 0); boolean poca = g < SCARSA; m.setImageDrawable(bobina(x)); addView(m, new LayoutParams(-1, 0));
            android.text.SpannableString s = new android.text.SpannableString(String.format(Locale.ITALY, "%.0f g", g) + (codice ? "  " + x.optString("id") : "")); int da = s.length() - x.optString("id").length(); if (codice) { s.setSpan(new android.text.style.RelativeSizeSpan(.64f), da, s.length(), 0); s.setSpan(new android.text.style.ForegroundColorSpan(Lontano.TENUE), da, s.length(), 0); }
            TextView t = scritta("", 22, poca ? Lontano.ROSSO : Lontano.CHIARO, false); t.setText(s); t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); t.setFontFeatureSettings("tnum"); t.setGravity(Gravity.CENTER); t.setMaxLines(1); t.setPadding(0, 6 * px, 0, 0); addView(t, new LayoutParams(-1, -2));
            t = scritta(x.optString("nome"), 14, Lontano.TENUE, false); t.setLineSpacing(0, 1); t.setGravity(Gravity.CENTER_HORIZONTAL); t.setLines(2); /* sempre lo stesso spazio: i dischi restano uguali */ t.setEllipsize(android.text.TextUtils.TruncateAt.END); addView(t, new LayoutParams(-1, -2));
            setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), null, fondo(0xFFFFFFFF))); setFocusable(true); pulsante(this); setContentDescription(x.optString("nome") + ", " + x.optString("id") + ", " + Correzione.g(g) + (poca ? ", quasi finita" : "") + ". Correggi i grammi"); setOnClickListener(v -> apriFoglio(x.optString("id")));
        }
        @Override protected void onMeasure(int w, int h) {
            m.getLayoutParams().height = 0; super.onMeasure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); m.getLayoutParams().height = Math.max(32 * px, Math.min(124 * px, MeasureSpec.getSize(h) - getMeasuredHeight())); super.onMeasure(w, h);
        }
    }
    static void pulsante(View b) { b.setAccessibilityDelegate(new View.AccessibilityDelegate() { @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) { super.onInitializeAccessibilityNodeInfo(v, i); i.setClassName(Button.class.getName()); } }); }
    private View.OnClickListener accendi() { return v -> { Boolean x = Comandi.luce(d.vivo); manda(Comandi.LUCE, x != null && x ? 0 : 1, null); }; }

    /** La stampa in corso: quanto manca in grande, che cosa fare se serve qualcuno, comandi in basso con Ferma da sola a destra. */
    private View grande() {
        LinearLayout fuori = new LinearLayout(this); fuori.setBackgroundColor(0xFF000000); fuori.setClickable(true); fuori.setVisibility(View.GONE); LinearLayout g = new LinearLayout(this); g.setOrientation(LinearLayout.VERTICAL); g.setPadding(24 * px, 6 * px, 20 * px, 6 * px); fuori.addView(g, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout su = new LinearLayout(this); su.setGravity(Gravity.CENTER_VERTICAL); g.addView(su, new LinearLayout.LayoutParams(-1, 56 * px));
        gTitolo = scritta("", 22, Lontano.CHIARO, true); gTitolo.setMaxLines(1); gTitolo.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); gTitolo.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); su.addView(gTitolo, new LinearLayout.LayoutParams(0, -2, 1));
        int[] icone = {R.drawable.ic_magazzino, R.drawable.ic_storico, R.drawable.ic_impostazioni};
        for (int i = 0; i < 3; i++) { final int k = i + 1; View b = soloIcona(voce(NOMI[k], icone[i], v -> vai(k))); tinta(b, Lontano.TENUE); b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), null, fondo(0xFFFFFFFF))); LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(56 * px, -1); if (i == 2) vp.setMarginEnd(-15 * px); su.addView(b, vp); } g.setClipToPadding(false); su.setClipChildren(false); // l'ultima icona arriva al margine degli altri testi
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setMinimumHeight(28 * px); gRiga = r; g.addView(r, new LinearLayout.LayoutParams(-1, -2));
        gDettaglio = scritta("", 18, Lontano.TENUE, false); gDettaglio.setMaxLines(2); gDettaglio.setEllipsize(android.text.TextUtils.TruncateAt.END); r.addView(gDettaglio, new LinearLayout.LayoutParams(0, -2, 1));
        gMisure = scritta("", 16, Lontano.TENUE, false); gMisure.setMaxLines(1); gMisure.setFontFeatureSettings("tnum"); gMisure.setPadding(16 * px, 0, 0, 0); r.addView(gMisure);
        LinearLayout c = new LinearLayout(this); c.setGravity(Gravity.CENTER_VERTICAL); g.addView(c, new LinearLayout.LayoutParams(-1, 0, 1));
        gGrande = scritta("", 40, Lontano.CHIARO, true); Lontano.grande(gGrande, 170); gGrande.setLineSpacing(0, 1); c.addView(gGrande, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout d2 = new LinearLayout(this); d2.setOrientation(LinearLayout.VERTICAL); c.addView(d2, new LinearLayout.LayoutParams(220 * px, -2)); // larghezza fissa: il numero grande non cambia misura
        gPercento = scritta("", 54, Lontano.CHIARO, true); gPercento.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD)); gPercento.setFontFeatureSettings("tnum"); gPercento.setGravity(Gravity.END); gPercento.setIncludeFontPadding(false); d2.addView(gPercento);
        gSotto = scritta("", 20, Lontano.CHIARO, false); gSotto.setFontFeatureSettings("tnum"); gSotto.setGravity(Gravity.END); gSotto.setMaxLines(3); d2.addView(gSotto);
        gBarra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); gBarra.setMax(100); gBarra.setProgressBackgroundTintList(ColorStateList.valueOf(Lontano.TENUE)); g.addView(gBarra, new LinearLayout.LayoutParams(-1, 10 * px));
        LinearLayout giu = new LinearLayout(this); giu.setGravity(Gravity.CENTER_VERTICAL); g.addView(giu, new LinearLayout.LayoutParams(-1, 68 * px));
        gPausa = tasto(giu, pausa()); gLuce = tasto(giu, accendi()); gVelocita = tasto(giu, velocita());
        FrameLayout m = new FrameLayout(this); LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, -1, 1); mp.setMarginStart(16 * px); mp.setMarginEnd(24 * px); giu.addView(m, mp);
        LinearLayout b = new LinearLayout(this); b.setGravity(Gravity.CENTER); gBobina = b; m.addView(b, new FrameLayout.LayoutParams(-1, -1)); gDisegno = new ImageView(this); gDisegno.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(40 * px, 40 * px); dp.setMarginEnd(10 * px); b.addView(gDisegno, dp);
        LinearLayout n = new LinearLayout(this); n.setOrientation(LinearLayout.VERTICAL); b.addView(n, new LinearLayout.LayoutParams(-2, -2)); gNome = scritta("", 15, Lontano.CHIARO, false); gNota = scritta("", 14, Lontano.TENUE, false); for (TextView t : new TextView[]{gNome, gNota}) { t.setMaxLines(t == gNome && getResources().getConfiguration().fontScale < 1.15f ? 2 : 1); t.setLineSpacing(0, 1); t.setEllipsize(android.text.TextUtils.TruncateAt.END); n.addView(t); }
        gEsito = scritta("", 16, Lontano.ROSSO, true); gEsito.setGravity(Gravity.CENTER); gEsito.setMaxLines(3); gEsito.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); m.addView(gEsito, new FrameLayout.LayoutParams(-1, -1));
        gFerma = tasto(giu, ferma());
        gTelegram = scritta(TELEGRAM, 14, Lontano.CHIARO, false); gTelegram.setGravity(Gravity.CENTER); gTelegram.setVisibility(View.GONE); g.addView(gTelegram, new LinearLayout.LayoutParams(-1, -2)); return fuori;
    }
    private View tasto(LinearLayout l, View.OnClickListener c) { View b = comando(l, c); b.setLayoutParams(new LinearLayout.LayoutParams(104 * px, 64 * px)); ((TextView) ((ViewGroup) b).getChildAt(1)).setTextSize(14); b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), null, fondo(0xFFFFFFFF))); return b; }
    private static void tinta(View voce, int colore) { ((ImageView) ((ViewGroup) voce).getChildAt(0)).setImageTintList(ColorStateList.valueOf(colore)); ((TextView) ((ViewGroup) voce).getChildAt(1)).setTextColor(colore); }

    /**
     * Sceglie fra vista della stampa e cruscotto generale. Se cambia da sola aspetta che nessuno stia toccando e che non ci siano finestre aperte,
     * poi per un attimo non accetta tocchi: un pulsante non deve finire sotto un dito gia' in arrivo. Magazzino, Storico e Impostazioni restano dove sono.
     */
    private void vista(boolean subito) {
        if (grande == null || generale == null) return; boolean vuole = pagina == CRUSCOTTO && d.vistaStampa(), ora = grande.getVisibility() == View.VISIBLE, coperta = lontano.getVisibility() == View.VISIBLE || popup.getVisibility() == View.VISIBLE;
        if (vuole != ora) {
            long manca = CALMA - (SystemClock.elapsedRealtime() - ultimoTocco); if (!subito && !coperta && (manca > 0 || !hasWindowFocus())) { if (manca > 0) { orologio.removeCallbacks(rivedi); orologio.postDelayed(rivedi, manca + 50); } return; } // chiusa la finestra si ripassa di qui
            ignora = Math.max(ignora, SystemClock.elapsedRealtime() + (subito ? 300 : 800)); grande.setVisibility(vuole ? View.VISIBLE : View.GONE); generale.setVisibility(vuole ? View.INVISIBLE : View.VISIBLE);
        }
        if (vuole) mostraGrande();
    }
    private void mostraGrande() {
        gTelegram.setVisibility(d.telegramMuto() ? View.VISIBLE : View.GONE);
        Quadro q = d.quadro(); JSONObject v = d.vivo; int c = q.vecchio ? Lontano.SPENTO : Lontano.CHIARO; boolean avvisa = q.male && !q.pausa;
        scrivi(gTitolo, (avvisa ? "! " : "") + q.titolo); gTitolo.setTextColor(avvisa ? Lontano.ROSSO : Lontano.CHIARO); scrivi(gDettaglio, q.dettaglio); gDettaglio.setTextSize(q.pausa ? 24 : 18); gDettaglio.setTextColor(q.pausa ? Lontano.CHIARO : Lontano.TENUE); gDettaglio.setTypeface(q.pausa ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        StringBuilder m = new StringBuilder(); if (!q.vecchio) m.append(Quadro.strato(v)); for (String[] k : new String[][]{{"nozzle", "Ugello"}, {"bed", "Piatto"}}) if (v.has(k[0] + "_temper")) m.append(m.length() > 0 ? "   " : "").append(k[1]).append(String.format(Locale.ITALY, " %.0f °C", v.optDouble(k[0] + "_temper")));
        scrivi(gMisure, m.toString()); gMisure.setVisibility(q.male ? View.GONE : View.VISIBLE);
        Lontano.scrivi(gGrande, (q.pausa ? "! " : "") + q.grande); gGrande.setTextColor(q.pausa ? Lontano.ROSSO : c); scrivi(gPercento, q.percento); gPercento.setTextColor(c); scrivi(gSotto, q.sotto); gSotto.setTextColor(c);
        gBarra.setProgress(q.avanzamento); gBarra.setProgressTintList(ColorStateList.valueOf(q.vecchio ? Lontano.SPENTO : Lontano.VERDE)); gBarra.setContentDescription("Avanzamento " + q.avanzamento + "%");
        boolean si = d.okA1 && v.has("gcode_state"), aspetta = d.comando != null; Boolean l = Comandi.luce(v); boolean accesa = l != null && l; int s = v.optInt("spd_lvl"); String quale = s >= 1 && s <= 4 ? Comandi.VELOCI[s - 1] : "";
        aspetto(gPausa, q.pausa ? R.drawable.ic_riprendi : R.drawable.ic_pausa, q.pausa ? "Riprendi" : "Pausa", q.pausa ? "Riprendi" : "Pausa", q.pausa ? 0xFF06281A : Lontano.CHIARO); if (!Boolean.valueOf(q.pausa).equals(gPausa.getTag())) { gPausa.setTag(q.pausa); gPausa.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x55888888), q.pausa ? fondo(Lontano.VERDE) : null, fondo(0xFFFFFFFF))); }
        aspetto(gLuce, accesa ? R.drawable.ic_luce_accesa : R.drawable.ic_luce_spenta, l == null ? "Luce" : accesa ? "Luce accesa" : "Luce spenta", accesa ? "Spegni luce" : "Accendi luce", accesa ? Lontano.VERDE : Lontano.CHIARO);
        aspetto(gVelocita, R.drawable.ic_velocita, quale.isEmpty() ? "Velocità" : quale, ("Velocità " + quale).trim(), Lontano.CHIARO); aspetto(gFerma, R.drawable.ic_ferma, "Ferma", "Ferma", Lontano.ROSSO);
        attiva(gPausa, si && (q.pausa || Comandi.ammesso(Comandi.PAUSA, v)), aspetta); attiva(gLuce, si, aspetta); attiva(gVelocita, si && Comandi.ammesso(Comandi.VELOCITA, v), aspetta); attiva(gFerma, si && Comandi.ammesso(Comandi.FERMA, v), aspetta);
        for (View b : new View[]{gPausa, gLuce, gVelocita, gFerma}) if (b.getVisibility() == View.GONE) b.setVisibility(View.INVISIBLE); // il posto resta: gli altri non si spostano
        String e = !si ? "I comandi tornano appena la stampante risponde." : aspetta ? "Aspetto la conferma della stampante…" : d.esitoComando; scrivi(gEsito, e); gEsito.setTextColor(!si || aspetta ? Lontano.TENUE : Lontano.ROSSO); gEsito.setVisibility(e.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        JSONObject b = null; try { b = e.isEmpty() ? Quadro.bobina(d.previsto, v, d.magazzino(), d::nome) : null; } catch (JSONException ignored) { } gBobina.setVisibility(b == null ? View.INVISIBLE : View.VISIBLE);
        if (b != null) { scrivi(gNome, b.optString("nome")); String n = b.optString("nota"); scrivi(gNota, b.optString("id") + (n.isEmpty() ? "" : ", " + n)); String k = b.optString("id") + b.optString("colore") + b.optDouble("resto"); if (!k.equals(gDisegno.getTag())) { gDisegno.setTag(k); gDisegno.setImageDrawable(bobina(b)); } }
    }
    private static void scrivi(TextView t, String s) { if (!s.contentEquals(t.getText())) t.setText(s); }

    private View.OnClickListener velocita() { return v -> { String k = Comandi.lavoro(d.vivo); int ora = d.vivo.optInt("spd_lvl");
            apri(new AlertDialog.Builder(this).setTitle("Velocità di stampa").setSingleChoiceItems(Comandi.VELOCI, ora - 1, (a, i) -> { a.dismiss(); if (i + 1 != ora) manda(Comandi.VELOCITA, i + 1, k); }).setNegativeButton("Annulla", null)); }; }
    private View.OnClickListener pausa() { return v -> { String k = Comandi.lavoro(d.vivo); if (!d.vivo.optString("gcode_state").equals("PAUSE")) { manda(Comandi.PAUSA, 0, k); return; }
            apri(new AlertDialog.Builder(this).setTitle("Riprendere la stampa?").setMessage("La stampante si muove subito. Controlla che la bobina sia pronta e che nessuno abbia le mani vicino.").setPositiveButton("Riprendi", (a, i) -> manda(Comandi.RIPRENDI, 0, k)).setNegativeButton("Annulla", null)); }; }
    private View.OnClickListener ferma() { return v -> { String k = Comandi.lavoro(d.vivo), n = d.vivo.optString("subtask_name");
            AlertDialog a = apri(new AlertDialog.Builder(this).setTitle("Fermare la stampa?").setMessage((n.isEmpty() ? "La stampa" : "\u201c" + n + "\u201d") + " si interrompe e non si può riprendere.").setPositiveButton("Ferma la stampa", (x, i) -> manda(Comandi.FERMA, 0, k)).setNegativeButton("Continua a stampare", null)); a.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(avviso); }; }
    /** Icona con la scritta sotto, come le voci del menu. */
    private View comando(LinearLayout l, View.OnClickListener c) {
        View b = voce("", R.drawable.ic_pausa, c); b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33888888), null, fondo(0xFFFFFFFF)));
        pulsante(b); l.addView(b, new LinearLayout.LayoutParams(0, -2, 1)); return b;
    }
    private void manda(String azione, int valore, String lavoro) {
        try { startForegroundService(new Intent(this, Servizio.class).setAction("comando").putExtra("azione", azione).putExtra("valore", valore).putExtra("lavoro", lavoro)); } catch (RuntimeException e) { d.esitoComando = "Comando non inviato. Riprova."; mostra(); }
    }
    private void mostraComandi() {
        JSONObject v = d.vivo; boolean aspetta = d.comando != null, si = d.okA1 && !v.optString("gcode_state").isEmpty(); String e = aspetta ? "Aspetto la conferma della stampante…" : d.esitoComando;
        esitoComando.setVisibility(e.isEmpty() ? View.GONE : View.VISIBLE); casaCollegamenti.setVisibility(e.isEmpty() ? View.VISIBLE : View.GONE); scrivi(esitoComando, e); esitoComando.setTextColor(aspetta ? Lontano.TENUE : Lontano.ROSSO);
        Boolean l = Comandi.luce(v); boolean accesa = l != null && l;
        aspetto(luce, accesa ? R.drawable.ic_luce_accesa : R.drawable.ic_luce_spenta, l == null ? "Luce" : accesa ? "Luce accesa" : "Luce spenta", accesa ? "Spegni luce" : "Accendi luce", accesa ? Lontano.VERDE : Lontano.CHIARO);
        attiva(luce, si && Comandi.ammesso(Comandi.LUCE, v), aspetta);
    }
    private static void aspetto(View b, int icona, String scritta, String descrizione, int colore) {
        ImageView i = (ImageView) ((ViewGroup) b).getChildAt(0); TextView t = (TextView) ((ViewGroup) b).getChildAt(1);
        if (!Integer.valueOf(icona).equals(i.getTag())) { i.setTag(icona); i.setImageResource(icona); } i.setImageTintList(ColorStateList.valueOf(colore)); t.setTextColor(colore);
        if (!scritta.contentEquals(t.getText())) t.setText(scritta); if (!descrizione.contentEquals(b.getContentDescription())) b.setContentDescription(descrizione);
    }
    private static void attiva(View b, boolean serve, boolean aspetta) { b.setVisibility(serve ? View.VISIBLE : View.GONE); b.setEnabled(!aspetta); b.setAlpha(aspetta ? .5f : 1); }

    private View magazzino() {
        LinearLayout r = new LinearLayout(this); r.setPadding(12 * px, 0, 16 * px, 0); LinearLayout c = colonna(r, 1);
        corretta = new LinearLayout(this); corretta.setOrientation(LinearLayout.VERTICAL); c.addView(corretta); domande = new LinearLayout(this); domande.setOrientation(LinearLayout.VERTICAL); c.addView(domande);
        LinearLayout h0 = new LinearLayout(this); h0.setGravity(Gravity.BOTTOM); h0.setBaselineAligned(false); LinearLayout h1 = new LinearLayout(this); h1.setOrientation(LinearLayout.VERTICAL); h0.addView(h1, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(h0); titolo(h1, "Magazzino");
        aggiungi = bottone("+  Aggiungi bobina", true); aggiungi.setContentDescription("Aggiungi bobina"); aggiungi.setPadding(20 * px, 0, 20 * px, 0); LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2); ap.topMargin = 12 * px; aggiungi.setOnClickListener(v -> nuova.apri()); h0.addView(aggiungi, ap); contoBobine = scritta("", 14, tenue, false); h1.addView(contoBobine); invitoBobine = scritta("Tocca una bobina per correggere i grammi.", 14, tenue, false); h1.addView(invitoBobine);
        HorizontalScrollView h = new HorizontalScrollView(this); h.setHorizontalScrollBarEnabled(false); filtri = new LinearLayout(this); h.addView(filtri); h.setPadding(0, 8 * px, 0, 0); c.addView(h);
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

        c = scheda(t); c.addView(scritta("Collegamenti", 18, testo, true)); a1 = collegamento(c, "Stampante"); mac = collegamento(c, "Dispositivo");
        c = scheda(t); c.addView(scritta("Questo telefono", 18, testo, true));
        Switch w = new Switch(this); w.setText("Schermo acceso durante la stampa"); w.setTextSize(16); w.setTextColor(testo); w.setMinHeight(48 * px); w.setChecked(d.schermo()); w.setOnCheckedChangeListener((v, x) -> { d.schermo(x); schermo(); }); c.addView(w, new LinearLayout.LayoutParams(-1, -2));
        c.addView(scritta("Si accende da solo quando parte una stampa. Dopo un minuto senza tocchi mostra in grande quanto manca. Fuori stampa abbassa la luce. Tieni il telefono in carica e lascia aperta questa app.", 14, tenue, false));
        w = new Switch(this); w.setText("Salvaschermo quando non stampi"); w.setTextSize(16); w.setTextColor(testo); w.setMinHeight(48 * px); w.setChecked(d.salvaschermo()); Switch diNotte = new Switch(this); w.setOnCheckedChangeListener((v, x) -> { d.salvaschermo(x); diNotte.setEnabled(x); schermo(); }); c.addView(w, new LinearLayout.LayoutParams(-1, -2));
        c.addView(scritta("Un vaso che si stampa da solo, con l'ora. Parte dopo un minuto senza tocchi e tiene acceso lo schermo. Usa poca luce. Senza caricatore si ferma solo se la batteria scende al 10%.", 14, tenue, false));
        diNotte.setText("Di notte spegni lo schermo"); diNotte.setTextSize(16); diNotte.setTextColor(testo); diNotte.setMinHeight(48 * px); diNotte.setChecked(d.notteSpenta()); diNotte.setEnabled(d.salvaschermo()); diNotte.setOnCheckedChangeListener((v, x) -> { d.notteSpenta(x); schermo(); Servizio.avvia(this, "controllo"); }); c.addView(diNotte, new LinearLayout.LayoutParams(-1, -2));
        c.addView(scritta("Dalle 22 alle 7, al posto del vaso. Durante una stampa resta acceso. Alle 7 si riaccende da solo.", 14, tenue, false));
        vistaGrande = b = bottone("Mostra la vista grande", false); b.setOnClickListener(v -> { if (d.vistaStampa()) apriLontano(); else vai(CRUSCOTTO); }); contorno(b); c.addView(b); // solo durante la stampa
        batteria = bottone("Consenti di restare attiva in background", false); batteria.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())))); contorno(batteria); c.addView(batteria);
        aggiorna = bottone("Consenti gli aggiornamenti automatici", false); aggiorna.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())))); contorno(aggiorna); c.addView(aggiorna);

        c = scheda(s); c.addView(scritta("3. Telegram, se vuoi", 18, testo, true)); c.addView(scritta("Ti avvisa quando una stampa finisce, va in pausa o si interrompe. Puoi chiedere a che punto è e scegliere le bobine da lì. Dalle 22 alle 7 il telefono non suona: pausa e interruzione ti avvisano solo qui. Crea un bot con @BotFather e scrivi qui il codice che ti dà. Resta solo su questo telefono.", 14, tenue, false));
        codiceBot = campo(c, "Codice del bot", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); collegaTelegram = bottone("Collega Telegram", true); collegaTelegram.setOnClickListener(v -> telegram()); c.addView(collegaTelegram);
        statoTelegram = scritta("", 16, testo, true); statoTelegram.setPadding(0, 8 * px, 0, 0); statoTelegram.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(statoTelegram);
        provaTelegram = bottone("Manda messaggio di prova", false); contorno(provaTelegram); provaTelegram.setOnClickListener(v -> { provaTelegram.setEnabled(false); Servizio.avvia(this, "prova"); }); c.addView(provaTelegram);
        esitoProva = scritta("", 14, testo, false); esitoProva.setPadding(0, 4 * px, 0, 8 * px); esitoProva.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(esitoProva);
        sceltaAvvisi = new LinearLayout(this); sceltaAvvisi.setOrientation(LinearLayout.VERTICAL); sceltaAvvisi.addView(scritta("Che cosa mandare", 16, testo, true));
        for (int i = 0; i < Telegram.TIPI.length; i++) { String k = Telegram.TIPI[i][0]; Switch a = new Switch(this); a.setText(Telegram.TIPI[i][1]); a.setTextSize(16); a.setTextColor(testo); a.setMinHeight(48 * px); a.setTag(k); a.setOnClickListener(v -> {
            boolean si = a.isChecked(); if (si || !k.equals("pausa")) { d.telegram.accendi(k, si); return; } a.setChecked(true);
            apri(new AlertDialog.Builder(this).setTitle("Spegnere questi avvisi?").setMessage("La stampante può restare ferma senza che tu lo sappia.").setPositiveButton("Spegni", (y, n) -> { d.telegram.accendi(k, false); mostra(); }).setNegativeButton("Lascia acceso", null)); }); sceltaAvvisi.addView(a, new LinearLayout.LayoutParams(-1, -2)); }
        c.addView(sceltaAvvisi);
        scollegaTelegram = bottone("Scollega Telegram", false); contorno(scollegaTelegram); scollegaTelegram.setOnClickListener(v -> apri(new AlertDialog.Builder(this).setTitle("Scollegare Telegram?").setMessage("Il codice del bot viene cancellato da questo telefono. Per ricollegarlo dovrai scriverlo di nuovo.").setPositiveButton("Scollega", (x, i) -> { d.esitoProva = ""; d.telegram.collega(""); Servizio.avvia(this, "telegram"); mostra(); }).setNegativeButton("Annulla", null))); c.addView(scollegaTelegram);

        c = scheda(t); c.addView(scritta("Indirizzi", 18, testo, true)); c.addView(scritta("L'app li trova da sola: cambiali solo se serve.", 14, tenue, false));
        ipA1 = campo(c, "Indirizzo IP della stampante", d.ipA1(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ipMac = campo(c, "Indirizzo IP del dispositivo", d.ipMac(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        b = bottone("Salva indirizzi", false); b.setOnClickListener(v -> indirizzi()); contorno(b); c.addView(b);
        c = scheda(t); c.addView(scritta("Versione", 18, testo, true)); versione = scritta("", 16, testo, false); c.addView(versione); scarica = bottone("Scarica l'ultima versione", false); contorno(scarica); scarica.setOnClickListener(v -> scarica()); c.addView(scarica);
        notaScarica = scritta("", 14, tenue, false); notaScarica.setPadding(0, 8 * px, 0, 0); notaScarica.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(notaScarica); return r;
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
        codiceBot.setText(""); d.esitoTelegram = ""; d.esitoProva = ""; ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(codiceBot.getWindowToken(), 0); Servizio.avvia(this, "telegram"); mostra();
    }

    private void salva() {
        String c = codice.getText().toString().trim(), x = ipA1.getText().toString().trim(), y = ipMac.getText().toString().trim();
        if (!d.abbinata()) { codiceMac.setError("Prima abbina il dispositivo"); codiceMac.requestFocus(); return; }
        if (c.isEmpty() && d.codice().isEmpty()) { codice.setError("Scrivi il codice di 8 caratteri"); codice.requestFocus(); return; }
        if (!c.isEmpty() && c.length() != 8) { codice.setError("Il codice è di 8 caratteri"); codice.requestFocus(); return; }
        if (!validi(x, y)) return;
        d.salva(x, y, c); codice.setText(""); Servizio.avvia(this, "riprova");
        Toast.makeText(this, "Salvato, mi collego", Toast.LENGTH_SHORT).show(); vai(CRUSCOTTO); mostra();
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

    /** Il file dell'ultima versione, senza aspettare il controllo dell'app. Ci pensa il browser. */
    private void scarica() {
        android.net.ConnectivityManager c = getSystemService(android.net.ConnectivityManager.class); android.net.NetworkCapabilities n = c.getNetworkCapabilities(c.getActiveNetwork()); erroreScarica = "";
        if (n == null || !n.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) erroreScarica = "Il telefono non è su Internet. Collegalo e riprova.";
        else try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Aggiorna.SCARICA)).addCategory(Intent.CATEGORY_BROWSABLE)); } catch (ActivityNotFoundException | SecurityException e) { erroreScarica = "Su questo telefono non c'è un browser per scaricarla."; } mostra();
    }
    private void aggiorna() {
        if (!getPackageManager().canRequestPackageInstalls()) { Toast.makeText(this, "Consenti l'installazione, poi torna qui", Toast.LENGTH_LONG).show(); startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); return; }
        d.esitoAggiornamento(""); Servizio.avvia(this, "aggiorna");
    }

    void mostra() {
        indirizzo(ipA1, d.ipA1()); indirizzo(ipMac, d.ipMac());
        a1.setText(d.okA1 ? "Collegata" : d.statoA1); a1.setTextColor(d.okA1 ? accento : testo); mac.setText(d.statoMac.split(":")[0]); mac.setTextColor(d.okMac ? accento : testo);
        codice.setHint(d.codice().isEmpty() ? "8 caratteri" : "Salvato"); esitoAbbina.setText(!d.esitoAbbina.isEmpty() ? d.esitoAbbina : d.abbinata() ? "Abbinato." : "Non ancora abbinato.");
        statoTelegram.setText(d.telegram.descrivi() + (d.telegram.attivo() && !d.esitoTelegram.isEmpty() ? "\n" + d.esitoTelegram : "")); scollegaTelegram.setVisibility(d.telegram.attivo() ? View.VISIBLE : View.GONE); codiceBot.setHint(d.telegram.attivo() ? "Salvato" : "");
        boolean ab = d.telegram.abbinato(); sceltaAvvisi.setVisibility(ab ? View.VISIBLE : View.GONE); for (String[] y : Telegram.TIPI) { Switch a = sceltaAvvisi.findViewWithTag(y[0]); if (a.isChecked() != d.telegram.acceso(y[0])) a.setChecked(d.telegram.acceso(y[0])); } provaTelegram.setVisibility(ab ? View.VISIBLE : View.GONE); provaTelegram.setEnabled(!d.telegram.inProva()); esitoProva.setText(d.esitoProva); esitoProva.setVisibility(ab && !d.esitoProva.isEmpty() ? View.VISIBLE : View.GONE);
        mostraPopup();
        vistaGrande.setVisibility(d.vistaStampa() ? View.VISIBLE : View.GONE); batteria.setVisibility(getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()) ? View.GONE : View.VISIBLE);
        aggiorna.setVisibility(getPackageManager().canRequestPackageInstalls() ? View.GONE : View.VISIBLE);
        boolean occupata = d.stampaInCorso() || d.vistaStampa(); scarica.setEnabled(!occupata); scarica.setAlpha(occupata ? .5f : 1); scrivi(notaScarica, occupata ? "Durante una stampa non si scarica: installare chiuderebbe l'app." : erroreScarica.isEmpty() ? "Apre il browser. A file scaricato, toccalo per installarlo." : erroreScarica);
        versione.setText("Installata: " + Aggiorna.nome(this) + "\nUltima disponibile: " + (d.ultima.isEmpty() ? "non ancora controllata" : d.ultima.equals(Aggiorna.nome(this)) ? d.ultima + ", è la tua" : d.ultima) + (d.esitoAggiornamento().isEmpty() ? "" : "\n" + d.esitoAggiornamento()));
        JSONObject n = d.nuova; String es = d.esitoAggiornamento(); nuovaScheda.setVisibility(n != null && !d.stampaInCorso() ? View.VISIBLE : View.GONE);
        if (n != null) { scrivi(nuovaTesto, "Versione " + n.optString("nome") + (d.aggiorno ? ": la scarico…" : " pronta") + (d.aggiorno ? "" : es.isEmpty() ? "\nL'app si chiude per qualche secondo" : "\n" + es)); installa.setEnabled(!d.aggiorno); installa.setAlpha(d.aggiorno ? .5f : 1); }
        mostraNovita(); distanza(); schermo(); stampa(); mostraComandi(); corretta(); domande(); bobine(); mostraFoglio(); storia(); vista(false);
    }

    private void misure() {
        List<String[]> l = Casa.misure(d.vivo, d.okA1); StringBuilder s = new StringBuilder(); for (String[] x : l) s.append(s.length() == 0 ? "" : ", ").append(x[0]).append(' ').append(x[1]);
        casaMisure.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE); if (s.toString().contentEquals(casaMisure.getContentDescription() == null ? "" : casaMisure.getContentDescription())) return; casaMisure.setContentDescription(s); casaMisure.removeAllViews();
        for (String[] x : l) {
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.END); c.setMinimumWidth(64 * px); c.setPadding(20 * px, 4 * px, 0, 0); c.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            TextView v = scritta(x[1], 22, x[1].equals("Debole") ? Lontano.ROSSO : Lontano.CHIARO, false); v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); v.setFontFeatureSettings("tnum"); v.setLineSpacing(0, 1); v.setMaxLines(1); c.addView(v); TextView n = scritta(x[0], 14, Lontano.TENUE, false); n.setLineSpacing(0, 1); c.addView(n); casaMisure.addView(c);
        }
    }

    private void stampa() {
        JSONArray u = d.ultime(), b = d.magazzino(); Monitor m = d.monitor(); JSONArray q = d.domande().optJSONArray("domande"); int k = q == null ? 0 : q.length(); boolean incompleta = !d.abbinata() || d.codice().isEmpty(), errato = !d.okA1 && d.causa.equals(Monitor.CODICE);
        Casa c = Casa.fai(m, d.okA1 && !d.vivo.optString("gcode_state").isEmpty(), d.okA1 || d.statoA1.equals("In attesa della rete"), u, ZonedDateTime.now());
        scrivi(casaTitolo, incompleta && !d.okA1 ? "Da collegare" : c.titolo); casaTitolo.setTextColor(c.male ? Lontano.ROSSO : Lontano.CHIARO); casaTitolo.setTextSize(casaTitolo.length() > 26 ? 24 : 32); scrivi(casaTesto, c.dettaglio); casaTesto.setVisibility(c.dettaglio.isEmpty() || errato ? View.GONE : View.VISIBLE); scrivi(casaUltima, c.ultima); casaUltima.setVisibility(c.ultima.isEmpty() ? View.GONE : View.VISIBLE); misure();
        daFare.setVisibility(k > 0 || incompleta || errato ? View.VISIBLE : View.GONE);
        int rotte = 0; for (JSONObject x : d.registro.aperte()) if (x.optBoolean("interrotta")) rotte++;
        scrivi(daFareTesto, errato ? "Riscrivi il codice della stampante" : incompleta ? "Completa il collegamento" : rotte == k ? k == 1 ? "Togliere dalla bobina i grammi della stampa interrotta?" : "Togliere dalle bobine i grammi di " + k + " stampe interrotte?" : rotte > 0 ? k + " stampe aspettano una risposta" : k == 1 ? "Indica le bobine usate" : "Indica le bobine di " + k + " stampe"); scrivi(scorciatoia, errato ? "Scrivi il codice" : incompleta ? "Apri le impostazioni" : rotte > 0 ? "Rispondi" : "Scegli le bobine");
        String no = incompleta ? "" : (d.okA1 || errato || d.statoA1.equals("In attesa della rete") || c.titolo.equals(Casa.SCOLLEGATA) ? "" : "Stampante scollegata") + (d.okMac || d.statoMac.equals("Non ancora contattato") ? "" : "\nDispositivo non raggiungibile"); no = ((d.telegramMuto() ? TELEGRAM + "\n" : "") + no.trim()).trim(); scrivi(casaCollegamenti, !no.isEmpty() ? no : casaBobine.getChildCount() > 0 && invita() ? "Tocca una bobina per correggere i grammi" : ""); casaCollegamenti.setTextColor(d.telegramMuto() ? Lontano.CHIARO : Lontano.TENUE);
        String chiave = b.toString() + d.okMac; if (!chiave.equals(casaMostrata)) { // si ridisegnano solo se cambia qualcosa
            casaMostrata = chiave; casaBobine.removeAllViews(); List<JSONObject> l = Casa.fila(b); for (JSONObject x : l) casaBobine.addView(new Cella(x, Casa.doppia(x, l)), new LinearLayout.LayoutParams(0, -1, 1)); casaVuota.setText(l.isEmpty() ? Casa.nessuna(b, d.okMac) : ""); }
        if (lontano.getVisibility() == View.VISIBLE) if (d.vistaStampa()) lontano.aggiorna(d.quadro(), d.telegramMuto() ? TELEGRAM : "", d.coloriStampa(), Vaso.forma(d.vivo.optString("subtask_name")), Quadro.strato(d.vivo)); else if (d.aspetta()) lontano.aggiorna(m, m.testo + (k > 0 ? "\n" + daFareTesto.getText() : ""), true); else lontano.aggiorna(m, (k > 0 ? daFareTesto.getText() + "  ·  " : "") + "Stampante " + (d.okA1 ? "collegata" : "non collegata") + "  ·  Dispositivo " + (d.okMac ? "raggiungibile" : "non raggiungibile"), false);
    }

    private void bobine() {
        JSONArray b = d.magazzino(); String chiave = b.toString(); double tot = 0; for (int i = 0; i < b.length(); i++) tot += b.optJSONObject(i).optDouble("resto", 0);
        contoBobine.setText(b.length() == 0 ? "Le bobine compaiono appena il dispositivo è raggiungibile." : String.format(Locale.ITALY, "%d bobine, %.1f kg in tutto. Aggiornato %s", b.length(), tot / 1000, DateTimeFormatter.ofPattern("d MMM 'alle' HH:mm", Locale.ITALY).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(d.magazzinoOra()))));
        LinkedHashMap<String, Integer> voci = Scaffale.filtri(b); if (!voci.containsKey(filtro)) filtro = Scaffale.TUTTE;
        invitoBobine.setVisibility(b.length() == 0 ? View.GONE : View.VISIBLE); chiave += filtro + "|" + aperto; if (chiave.equals(bobineMostrate)) return; bobineMostrate = chiave;
        filtri.removeAllViews(); filtri.setVisibility(voci.size() > 1 ? View.VISIBLE : View.GONE); for (Map.Entry<String, Integer> e : voci.entrySet()) filtri.addView(filtro(e.getKey(), e.getValue()));
        bobine.removeAllViews(); List<List<JSONObject>> l = Scaffale.gruppi(Scaffale.filtra(b, filtro)); LinearLayout riga = null; List<JSONObject> tendina = null;
        for (int i = 0; i < l.size() || i % 3 != 0; i++) {
            if (i % 3 == 0) riga = filaBobine(bobine);
            if (i >= l.size()) riga.addView(new View(this), posto(i)); else { List<JSONObject> g = l.get(i); if (g.size() == 1) singola(riga, g.get(0), i, true); else { gruppo(riga, g, i); if (aperto.equals(Scaffale.chiave(g.get(0)))) tendina = g; } }
            if (i % 3 == 2 && tendina != null) { tendina(tendina); tendina = null; } // si apre sotto la sua riga, il resto non cambia posto
        }
    }
    private LinearLayout filaBobine(LinearLayout dove) { LinearLayout r = new LinearLayout(this); r.setBaselineAligned(false); dove.addView(r, new LinearLayout.LayoutParams(-1, -2)); return r; }
    private LinearLayout.LayoutParams posto(int i) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); p.topMargin = 12 * px; if (i % 3 > 0) p.setMarginStart(12 * px); return p; }
    private View filtro(String nome, int quante) {
        boolean si = nome.equals(filtro); Button b = new Button(this); b.setText(nome + "  " + quante); b.setAllCaps(false); b.setTextSize(14); b.setMinHeight(48 * px); b.setMinimumHeight(48 * px); b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding(16 * px, 0, 16 * px, 0); b.setStateListAnimator(null); b.setTextColor(si ? getColor(R.color.su_accento) : testo);
        GradientDrawable g = fondo(si ? accento : scheda); if (!si) g.setStroke(px, tenue); b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33888888), g, null)); b.setSelected(si); b.setContentDescription("Filtro " + nome + ", " + (quante == 1 ? "1 bobina" : quante + " bobine"));
        b.setOnClickListener(v -> { filtro = nome; aperto = ""; bobine(); }); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.setMarginEnd(8 * px); b.setLayoutParams(p); return b;
    }
    /** Riquadro di una bobina o di un gruppo: disegno e nome, grammi, quanto resta, avviso. */
    private LinearLayout riquadro(LinearLayout riga, JSONObject x, int i, boolean conNome, double resto, double pieno, String destra, String nota, boolean poca) {
        LinearLayout c = scheda(riga); c.setLayoutParams(posto(i));
        if (conNome) { LinearLayout h = new LinearLayout(this); h.setGravity(Gravity.CENTER_VERTICAL); disegno(h, x, 48); TextView n = scritta(x.optString("nome"), 14, testo, true); n.setMinLines(2); n.setMaxLines(2); n.setGravity(Gravity.CENTER_VERTICAL); n.setEllipsize(android.text.TextUtils.TruncateAt.END); h.addView(n, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(h); }
        LinearLayout z = new LinearLayout(this); z.setGravity(Gravity.BOTTOM); TextView g = scritta(String.format(Locale.ITALY, "%.0f g", resto), 22, poca ? avviso : testo, true); g.setFontFeatureSettings("tnum"); g.setMaxLines(1); z.addView(g, new LinearLayout.LayoutParams(0, -2, 1)); TextView w = scritta(destra, 14, tenue, false); if (destra.endsWith("\u25B4") || destra.endsWith("\u25BE")) { android.text.SpannableString y = new android.text.SpannableString(destra); y.setSpan(new android.text.style.RelativeSizeSpan(1.7f), destra.length() - 1, destra.length(), 0); y.setSpan(new android.text.style.ForegroundColorSpan(accento), destra.length() - 1, destra.length(), 0); w.setText(y); } z.addView(w); c.addView(z);
        ProgressBar q = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); q.setMax(1000); q.setProgress((int) (1000 * resto / Math.max(1, pieno))); q.setProgressTintList(ColorStateList.valueOf(poca ? avviso : accento)); q.setProgressBackgroundTintList(ColorStateList.valueOf(tenue)); q.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); c.addView(q, new LinearLayout.LayoutParams(-1, 8 * px));
        if (!nota.isEmpty()) c.addView(scritta(nota, 14, avviso, true)); c.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33888888), fondo(scheda), null)); c.setFocusable(true); pulsante(c); return c;
    }
    private void singola(LinearLayout riga, JSONObject x, int i, boolean conNome) {
        double resto = x.optDouble("resto", 0); LinearLayout c = riquadro(riga, x, i, conNome, resto, Math.max(resto, x.optDouble("totale", 1000)), x.optString("id"), Scaffale.avviso(Collections.singletonList(x)), resto < SCARSA);
        c.setContentDescription(x.optString("nome") + ", " + x.optString("id") + ", " + Correzione.g(resto) + ". Correggi i grammi"); c.setOnClickListener(v -> apriFoglio(x.optString("id")));
    }
    /** Bobine uguali: una riga sola con il totale, che si apre a tendina. */
    private void gruppo(LinearLayout riga, List<JSONObject> g, int i) {
        JSONObject x = g.get(0); String k = Scaffale.chiave(x); boolean su = k.equals(aperto); double resto = Scaffale.somma(g, "resto"); String nota = Scaffale.avviso(g);
        LinearLayout c = riquadro(riga, x, i, true, resto, Math.max(resto, Scaffale.somma(g, "totale")), g.size() + (getResources().getConfiguration().fontScale > 1.15f ? "  " : " bobine  ") + (su ? "\u25B4" : "\u25BE"), nota, false);
        if (su) { GradientDrawable f = fondo(scheda); f.setStroke(2 * px, accento); c.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33888888), f, null)); }
        c.setContentDescription(x.optString("nome") + ", " + g.size() + " bobine, " + Correzione.g(resto) + " in tutto" + (nota.isEmpty() ? "" : ", " + nota) + ". " + (su ? "Chiudi l'elenco" : "Apri l'elenco")); c.setOnClickListener(v -> { aperto = su ? "" : k; scorri = !su; bobine(); });
    }
    private void tendina(List<JSONObject> g) {
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); GradientDrawable s = fondo(getColor(R.color.sfondo)); s.setStroke(2 * px, accento); f.setBackground(s); f.setPadding(12 * px, 8 * px, 12 * px, 12 * px); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = 8 * px; bobine.addView(f, p);
        f.addView(scritta(g.get(0).optString("nome"), 14, testo, true)); LinearLayout r = null; for (int i = 0; i < g.size() || i % 3 != 0; i++) { if (i % 3 == 0) r = filaBobine(f); if (i < g.size()) singola(r, g.get(i), i, false); else r.addView(new View(this), posto(i)); }
        if (scorri) { scorri = false; f.post(() -> f.requestRectangleOnScreen(new android.graphics.Rect(0, 0, f.getWidth(), f.getHeight()))); }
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

    // ---- Correzione a mano dei grammi: un foglio a tutto schermo con la sua tastiera, cosi' quella di Android non copre nulla

    private static final int PESO = 0, TARA = 1, RIEPILOGO = 2;
    private LinearLayout foglio, corretta, fRiga, fRiepilogo; private TextView invitoBobine, fTitolo, fDomanda, fNumero, fErrore, fDa, fDiff, fAvviso; private LinearLayout fBobina, fScelta; private Button fBilancia, fAvanti, fConferma;
    private int passo; private String fId = "", scritto = "", lordo = "", correttaMostrata = ""; private boolean conBobina, provato; private double fVisto, fNuovo, fTotale;

    private LinearLayout foglio() {
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(24 * px, 12 * px, 24 * px, 12 * px); f.setBackgroundColor(getColor(R.color.sfondo)); f.setClickable(true); f.setVisibility(View.GONE);
        fRiga = new LinearLayout(this); fRiga.setBaselineAligned(false); f.addView(fRiga, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout s = new LinearLayout(this), t = new LinearLayout(this); s.setOrientation(LinearLayout.VERTICAL); t.setOrientation(LinearLayout.VERTICAL); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); fRiga.addView(s, p); p = new LinearLayout.LayoutParams(0, -1, 1); p.setMarginStart(24 * px); fRiga.addView(t, p);
        ScrollView v = new ScrollView(this); LinearLayout a = new LinearLayout(this); a.setOrientation(LinearLayout.VERTICAL); v.addView(a); s.addView(v, new LinearLayout.LayoutParams(-1, 0, 1));
        fTitolo = scritta("Correggi i grammi", 18, testo, true); if (Build.VERSION.SDK_INT >= 28) fTitolo.setAccessibilityHeading(true); a.addView(fTitolo); fBobina = new LinearLayout(this); fBobina.setGravity(Gravity.CENTER_VERTICAL); fBobina.setPadding(0, 8 * px, 0, 12 * px); a.addView(fBobina);
        fDomanda = scritta("", 16, testo, false); a.addView(fDomanda); fNumero = scritta("", 44, testo, true); fNumero.setFontFeatureSettings("tnum"); fNumero.setMaxLines(1); a.addView(fNumero); fErrore = scritta("", 14, avviso, true); fErrore.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); a.addView(fErrore);
        fBilancia = bottone("", false); contorno(fBilancia); fBilancia.setOnClickListener(x -> { conBobina = !conBobina; lordo = ""; scritto = ""; passa(PESO); }); s.addView(fBilancia);
        String[] k = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ",", "0", "<"}; LinearLayout riga = null;
        for (int i = 0; i < k.length; i++) { String c = k[i]; if (i % 3 == 0) { riga = new LinearLayout(this); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-1, 0, 1); if (i > 0) q.topMargin = 8 * px; t.addView(riga, q); }
            Button b = bottone(c.equals("<") ? "Cancella" : c, false); b.setTextSize(c.equals("<") ? 16 : 24); b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(0, 0, 0, 0); if (c.equals(",")) b.setContentDescription("Virgola"); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -1, 1); if (i % 3 > 0) q.setMarginStart(8 * px); riga.addView(b, q);
            b.setOnClickListener(x -> { scritto = Correzione.tasto(scritto, c); provato = false; mostraFoglio(); }); if (c.equals("<")) b.setOnLongClickListener(x -> { scritto = ""; provato = false; mostraFoglio(); return true; }); }
        LinearLayout z = new LinearLayout(this); Button no = bottone("Annulla", false); contorno(no); no.setOnClickListener(x -> chiudiFoglio()); fAvanti = bottone("Continua", true); fAvanti.setOnClickListener(x -> avanti()); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -2, 1); z.addView(no, q); q = new LinearLayout.LayoutParams(0, -2, 1); q.setMarginStart(8 * px); z.addView(fAvanti, q); q = new LinearLayout.LayoutParams(-1, -2); q.topMargin = 12 * px; t.addView(z, q);
        fRiepilogo = new LinearLayout(this); fRiepilogo.setOrientation(LinearLayout.VERTICAL); f.addView(fRiepilogo, new LinearLayout.LayoutParams(-1, -1)); v = new ScrollView(this); a = new LinearLayout(this); a.setOrientation(LinearLayout.VERTICAL); v.addView(a); fRiepilogo.addView(v, new LinearLayout.LayoutParams(-1, 0, 1));
        a.addView(scritta("Confermi la correzione?", 18, testo, true)); fScelta = new LinearLayout(this); fScelta.setGravity(Gravity.CENTER_VERTICAL); fScelta.setPadding(0, 12 * px, 0, 0); a.addView(fScelta); fDa = scritta("", 32, testo, true); fDa.setPadding(0, 12 * px, 0, 4 * px); a.addView(fDa); fDiff = scritta("", 16, tenue, false); a.addView(fDiff); fAvviso = scritta("", 16, avviso, true); fAvviso.setPadding(0, 12 * px, 0, 0); a.addView(fAvviso);
        z = new LinearLayout(this); no = bottone("Indietro", false); contorno(no); no.setOnClickListener(x -> indietro()); fConferma = bottone("Conferma", true); fConferma.setOnClickListener(x -> conferma()); q = new LinearLayout.LayoutParams(0, -2, 1); z.addView(no, q); q = new LinearLayout.LayoutParams(0, -2, 1); q.setMarginStart(16 * px); z.addView(fConferma, q); fRiepilogo.addView(z, new LinearLayout.LayoutParams(-1, -2)); return f;
    }
    void apriFoglio(String id) {
        Correzione c = d.correzione; if (c != null && c.inCorso()) { Toast.makeText(this, "Aspetta: sto ancora salvando la correzione di " + c.bobina, Toast.LENGTH_LONG).show(); return; }
        JSONObject x = trova(id, d.magazzino()); if (x == null) return; fId = id; fVisto = x.optDouble("resto", 0); fTotale = x.optDouble("totale", 1000); scritto = ""; lordo = ""; conBobina = false;
        fBobina.removeAllViews(); disegno(fBobina, x, 48); fBobina.addView(scritta(x.optString("nome") + "\n" + id + " · risultano " + Correzione.g(fVisto), 16, testo, false), new LinearLayout.LayoutParams(0, -2, 1)); fScelta.removeAllViews(); disegno(fScelta, x, 48); fScelta.addView(scritta(x.optString("nome") + "\n" + id, 18, testo, true), new LinearLayout.LayoutParams(0, -2, 1)); foglio.setVisibility(View.VISIBLE); passa(PESO);
    }
    private void indietro() { if (passo == RIEPILOGO) passa(conBobina ? TARA : PESO); else if (passo == TARA) passa(PESO); else chiudiFoglio(); }
    /** Aperto e lasciato li' senza scrivere nulla: non deve ricomparire ore dopo. */
    private void lasciaFoglio() { nuova.lascia(); if (foglio.getVisibility() == View.VISIBLE && scritto.isEmpty() && lordo.isEmpty()) foglio.setVisibility(View.GONE); }
    private void chiudiFoglio() { foglio.setVisibility(View.GONE); ignora = SystemClock.elapsedRealtime() + 400; }
    private void passa(int k) { if (k == PESO && passo != PESO && conBobina && !lordo.isEmpty()) { scritto = lordo; lordo = ""; } passo = k; provato = false; ignora = SystemClock.elapsedRealtime() + 300; mostraFoglio(); }
    private void avanti() {
        double x = Correzione.leggi(scritto); String no = conBobina && passo == PESO ? Double.isNaN(x) ? "Scrivi quanto segna la bilancia." : null : passo == TARA && Double.isNaN(x) ? "Scrivi quanto pesa la bobina vuota." : Correzione.errore(passo == TARA ? Correzione.leggi(lordo) - x : x, fVisto, fTotale);
        if (no != null) { provato = true; fErrore.setText(no); mostraFoglio(); return; } if (conBobina && passo == PESO) { lordo = scritto; scritto = ""; passa(TARA); return; }
        fNuovo = Correzione.due(passo == TARA ? Correzione.leggi(lordo) - x : x); passa(RIEPILOGO);
    }
    /** Perche' adesso non si puo' correggere, o vuoto. */
    private String impedita() { return !d.okMac ? "Il dispositivo non è raggiungibile. Accendilo: i grammi si correggono solo quando risponde." : !d.correzioni ? "La parte sul dispositivo va aggiornata per poter correggere i grammi." : ""; }
    private void mostraFoglio() {
        if (foglio == null || foglio.getVisibility() != View.VISIBLE) return; String no = impedita(); boolean si = no.isEmpty(); fRiga.setVisibility(passo == RIEPILOGO ? View.GONE : View.VISIBLE); fRiepilogo.setVisibility(passo == RIEPILOGO ? View.VISIBLE : View.GONE);
        for (Button b : new Button[]{fAvanti, fConferma}) { b.setEnabled(si); b.setAlpha(si ? 1 : .5f); }
        if (passo == RIEPILOGO) {
            fDa.setText(Correzione.riepilogo(fVisto, fNuovo)); double q = fNuovo - fVisto; fDiff.setText(Correzione.g(Math.abs(q)) + (q < 0 ? " in meno" : " in più") + (conBobina ? ". Peso con la bobina " + Correzione.g(fNuovo + Correzione.leggi(scritto)) + ", bobina vuota " + Correzione.g(Correzione.leggi(scritto)) : ""));
            String a = d.ancoraDaTogliere(fId), z = fNuovo > 0 ? "" : "A 0 g la bobina risulta finita: resta nell'elenco, ma non viene più proposta per le stampe."; fAvviso.setText(si ? z + (z.isEmpty() || a.isEmpty() ? "" : "\n") + a : no); return;
        }
        fDomanda.setText(!conBobina ? "Quanti grammi restano?" : passo == PESO ? "Quanto segna la bilancia, con la bobina?" : "Quanto pesa la bobina vuota?"); fNumero.setText(scritto.isEmpty() ? "– g" : scritto + " g"); fNumero.setTextColor(scritto.isEmpty() ? tenue : testo);
        fErrore.setText(!si ? no : provato ? fErrore.getText() : passo == TARA && scritto.isEmpty() ? "Se non lo sai, pesane una vuota uguale." : ""); fErrore.setTextColor(!si || provato ? avviso : tenue); fBilancia.setText(conBobina ? "Scrivo solo il filamento" : "L'ho pesata con la bobina");
    }
    private void conferma() {
        Correzione c = d.correzione; if (passo != RIEPILOGO || !impedita().isEmpty() || c != null && c.inCorso()) return; JSONObject x = trova(fId, d.magazzino()); correggi(new Correzione(fId, x == null ? "" : x.optString("nome"), fVisto, fNuovo, Correzione.RIPENSAMENTO)); chiudiFoglio(); ((ScrollView) ((ViewGroup) pagine[MAGAZZINO]).getChildAt(0)).scrollTo(0, 0);
    }
    private void correggi(Correzione c) { d.correzione = c; ignora = SystemClock.elapsedRealtime() + 600; Servizio.avvia(this, "correggi"); mostra(); }
    /** Come sta andando la correzione. Dice "salvata" solo quando lo ha detto il dispositivo. */
    private void corretta() {
        Correzione c = d.correzione; String k = c == null ? "" : System.identityHashCode(c) + " " + c.stato() + d.okMac; if (k.equals(correttaMostrata)) return; correttaMostrata = k; corretta.removeAllViews(); casaCorretta(c); if (c == null) return; String cambio = c.cambio();
        LinearLayout r = scheda(corretta); r.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); Runnable via = () -> { d.correzione = null; ignora = SystemClock.elapsedRealtime() + 600; mostra(); }; Button b;
        switch (c.stato()) {
            case ATTESA: r.addView(scritta(cambio, 16, testo, true)); r.addView(scritta("Non ancora salvata: la mando al dispositivo fra 10 secondi.", 14, tenue, false)); b = bottone("Annulla", false); contorno(b); r.addView(b); b.setOnClickListener(v -> { if (c.annulla()) via.run(); else Toast.makeText(this, "Troppo tardi: è già partita", Toast.LENGTH_LONG).show(); }); break;
            case INVIO: r.addView(scritta(cambio, 16, testo, true)); r.addView(scritta("La sto salvando sul dispositivo…", 14, tenue, false)); break;
            case SALVATA: r.addView(scritta("Salvata. " + cambio, 16, accento, true)); orologio.postDelayed(() -> { if (d.correzione == c) { d.correzione = null; mostra(); } }, 8000); break;
            case CAMBIATA: r.addView(scritta("Non salvata: il peso di " + c.chi() + " è cambiato", 16, avviso, true)); r.addView(scritta("Intanto è passato da " + Correzione.g(c.visto) + " a " + Correzione.g(c.ora()) + ", di solito per una stampa appena tolta. Vuoi ancora portarlo a " + Correzione.g(c.nuovo) + "?", 14, testo, false));
                if (Correzione.due(c.ora()) == c.nuovo) { via.run(); return; } dueTasti(r, "Sì, porta a " + Correzione.g(c.nuovo), v -> correggi(new Correzione(c.bobina, c.nome, c.ora(), c.nuovo, 0)), "No, lascia " + Correzione.g(c.ora()), v -> via.run()); break;
            default: r.addView(scritta("Non risulta salvata. " + cambio, 16, avviso, true)); r.addView(scritta(c.motivo(), 14, testo, false)); if (c.riprovabile()) dueTasti(r, "Riprova", v -> correggi(c), "Lascia perdere", v -> via.run()); else { b = bottone("Ho capito", false); contorno(b); r.addView(b); b.setOnClickListener(v -> via.run()); }
        }
    }

    /** Lo stesso in una riga, per chi ha corretto dalla prima pagina. */
    private void casaCorretta(Correzione c) {
        casaCorrezione.setVisibility(c == null ? View.GONE : View.VISIBLE); if (c == null) return; String cambio = c.cambio(); Correzione.Stato s = c.stato(); boolean male = s == Correzione.Stato.CAMBIATA || s == Correzione.Stato.NON_SALVATA;
        scrivi(casaCorretta, s == Correzione.Stato.ATTESA ? cambio + ", fra 10 secondi" : s == Correzione.Stato.INVIO ? cambio + ", la sto salvando…" : s == Correzione.Stato.SALVATA ? "Salvata. " + cambio : s == Correzione.Stato.CAMBIATA ? "Non salvata: il peso di " + c.chi() + " è cambiato" : "Non risulta salvata. " + cambio);
        casaCorretta.setTextColor(male ? Lontano.ROSSO : s == Correzione.Stato.SALVATA ? Lontano.VERDE : Lontano.CHIARO); casaTasto.setVisibility(male || s == Correzione.Stato.ATTESA ? View.VISIBLE : View.GONE); casaTasto.setText(male ? "Apri" : "Annulla");
        casaTasto.setOnClickListener(v -> { if (male) { vai(MAGAZZINO); ((ScrollView) ((ViewGroup) pagine[MAGAZZINO]).getChildAt(0)).scrollTo(0, 0); } else if (c.annulla()) { d.correzione = null; mostra(); } else Toast.makeText(this, "Troppo tardi: è già partita", Toast.LENGTH_LONG).show(); });
    }

    /** Una scheda per ogni stampa con pausa: grammi di ogni tratto e bobina da scegliere. */
    private void domande() {
        JSONObject tutto = d.domande(); if (tutto.toString().equals(domandeMostrate)) return; String aperte = String.valueOf(tutto.optJSONArray("domande")); int sospese = tutto.optJSONArray("sospese").length();
        long manca = CALMA - (SystemClock.elapsedRealtime() - ultimoTocco); if (sospese < sospeseMostrate && aperte.equals(aperteMostrate) && manca > 0) { orologio.removeCallbacks(rivedi); orologio.postDelayed(rivedi, manca + 50); return; } // scaduto Annulla: le domande sotto non salgono mentre le stai toccando
        aperteMostrate = aperte; sospeseMostrate = sospese; domandeMostrate = tutto.toString();
        domande.removeAllViews(); JSONArray q = tutto.optJSONArray("domande"), b = tutto.optJSONArray("bobine"), s = tutto.optJSONArray("sospese"); for (int i = 0; s != null && i < s.length(); i++) registrata(s.optJSONObject(i), b); if (q == null || q.length() == 0) return;
        int rotte = 0; for (int i = 0; i < q.length(); i++) if (q.optJSONObject(i).optBoolean("interrotta")) rotte++;
        titolo(domande, rotte == 0 ? "Quali bobine hai usato?" : rotte == q.length() ? "Togliere i grammi usati?" : "Domande sulle ultime stampe");
        for (int i = 0; i < q.length(); i++) scheda(q.optJSONObject(i), b == null ? new JSONArray() : b);
    }

    /** Risposta appena confermata: per dieci secondi, o un minuto da Telegram, non parte e si puo' ritirare. */
    private void registrata(JSONObject x, JSONArray bobine) {
        String id = x.optString("id"); JSONArray r = x.optJSONArray("risposta"); LinearLayout c = scheda(domande); c.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); boolean no = x.optBoolean("interrotta") && Domande.niente(r); c.addView(scritta((no ? "Grammi non tolti: " : r.length() == 1 ? "Bobina registrata: " : "Bobine registrate: ") + x.optString("nome"), 16, testo, true)); StringBuilder t = new StringBuilder();
        for (int i = 0; i < r.length(); i++) { JSONObject b = trova(r.optString(i), bobine); t.append(i > 0 ? ", poi " : "").append(b == null ? "Non in magazzino" : b.optString("nome") + " (" + b.optString("id") + ")"); } boolean tg = x.optString("fonte").equals("telegram"); String fra = tg ? " entro un minuto." : " fra 10 secondi."; c.addView(scritta((no ? "" : t + ". ") + (tg ? "Hai risposto da Telegram. " : "") + (no ? "Registro la risposta" : r.length() == 1 ? "La invio" : "Le invio") + fra, 14, tenue, false));
        Button b = bottone("Annulla", false); contorno(b); c.addView(b); b.setOnClickListener(v -> {
            JSONArray y = d.registro.annulla(id); if (y == null) Toast.makeText(this, "Troppo tardi: la risposta è già registrata", Toast.LENGTH_LONG).show(); else if (!no) { String[] s = new String[y.length()]; for (int i = 0; i < s.length; i++) s[i] = y.optString(i); scelte.put(id, s); } if (y != null) Servizio.avvia(this, "telegram");
            ignora = SystemClock.elapsedRealtime() + 600; mostra(); });
        orologio.postDelayed(this::mostra, Math.max(100, x.optLong("dopo") - System.currentTimeMillis() + 100));
    }

    private void scheda(JSONObject q, JSONArray bobine) {
        LinearLayout c = scheda(domande); String id = q.optString("id"); JSONArray t = q.optJSONArray("tratti"); int n = t == null ? 0 : t.length();
        String[] s = scelte.get(id); if (s == null || s.length != n) { s = new String[n]; for (int i = 0; i < n; i++) if (!t.optJSONObject(i).isNull("proposta")) s[i] = t.optJSONObject(i).optString("proposta"); scelte.put(id, s); }
        boolean interrotta = q.optBoolean("interrotta"), una = interrotta && n == 1; String fine = finita(q.optString("fine"));
        c.addView(scritta(q.optString("nome") + (interrotta ? fine.replace("finita", "interrotta") : fine), 16, testo, true));
        c.addView(scritta(interrotta ? "Usati circa " + Domande.somma(t) + ", stimati. Finché non rispondi non tolgo nulla." : "Scegli una bobina per ogni parte. Finché non confermi non cambia nulla.", 14, tenue, false));
        final String[] scelta = s; final TextView[] poche = new TextView[n]; final Runnable conta = () -> { JSONArray y = new JSONArray(); for (String w : scelta) y.put(w == null ? JSONObject.NULL : w); for (int i = 0; i < n; i++) { String w = Domande.poca(t, y, i, bobine); poche[i].setText(w == null ? "" : w); poche[i].setVisibility(w == null ? View.GONE : View.VISIBLE); } }; TextView errore = scritta("", 14, avviso, true); errore.setVisibility(View.GONE); errore.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        final java.util.function.Consumer<JSONArray> invia = y -> {
            boolean prima = d.registro.rispondi(id, y, "telefono", Domande.RIPENSAMENTO); scelte.remove(id); dettoSi.remove(id); Servizio.avvia(this, "risposta"); if (!prima) Toast.makeText(this, "Avevi già risposto da un'altra parte", Toast.LENGTH_LONG).show();
            ignora = SystemClock.elapsedRealtime() + 600; mostra(); ((ScrollView) ((ViewGroup) pagine[MAGAZZINO]).getChildAt(0)).scrollTo(0, 0); }; // un doppio tocco non deve finire su Annulla
        if (interrotta && n > 1 && !dettoSi.contains(id)) { // prima si' o no, poi le bobine
            siNo(c, "Sì, scelgo le bobine", v -> { dettoSi.add(id); domandeMostrate = ""; ignora = SystemClock.elapsedRealtime() + 600; domande(); }, v -> invia.accept(Domande.niente(n))); return;
        }
        for (int i = 0; i < n; i++) {
            JSONObject x = t.optJSONObject(i); final int k = i; String z = String.format(Locale.ITALY, "%.1f mm", x.optDouble("z"));
            TextView e = scritta((una ? "Bobina" : x.has("filamento") ? x.optString("filamento") : i == 0 ? "Dall'inizio alla prima pausa" : n == 2 ? "Dopo la pausa, da " + z : "Dopo la pausa " + i + ", da " + z) + (una ? "" : String.format(Locale.ITALY, ": %.2f g", x.optDouble("g"))), 16, testo, true); e.setPadding(0, 16 * px, 0, 0); c.addView(e);
            Button b = bottone("", false); mostraScelta(b, scelta[k], bobine); b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START); b.setPadding(12 * px, 6 * px, 16 * px, 6 * px); GradientDrawable g = fondo(scheda); g.setStroke(px, tenue);
            b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33888888), g, null)); ((LinearLayout.LayoutParams) b.getLayoutParams()).topMargin = 6 * px;
            b.setOnClickListener(v -> scegli(una || x.has("filamento") ? "Bobina usata" : k == 0 ? "Bobina iniziale" : "Bobina dopo la pausa", !una, k > 0 ? scelta[k - 1] : null, scelta[k], x.optDouble("g", 0), bobine, y -> { scelta[k] = y; mostraScelta(b, y, bobine); errore.setVisibility(View.GONE); conta.run(); }));
            c.addView(b); poche[k] = scritta("", 14, avviso, true); poche[k].setPadding(4 * px, 4 * px, 0, 0); poche[k].setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(poche[k]);
        }
        conta.run();
        c.addView(errore);
        View.OnClickListener conferma = v -> { for (String y : scelta) if (y == null) { errore.setText(una ? "Scegli la bobina" : "Scegli una bobina per ogni parte"); errore.setVisibility(View.VISIBLE); return; } invia.accept(new JSONArray(Arrays.asList(scelta))); };
        if (interrotta) siNo(c, "Sì, togli " + Domande.somma(t), conferma, v -> invia.accept(Domande.niente(n))); else { Button ok = bottone("Conferma le bobine", true); c.addView(ok); ok.setOnClickListener(conferma); }
    }
    private static final Set<String> dettoSi = new HashSet<>(); // interrotte di cui si stanno scegliendo le bobine
    /** Due pulsanti affiancati della stessa misura: nessuna delle due risposte e' nascosta. */
    private void siNo(LinearLayout c, String testoSi, View.OnClickListener si, View.OnClickListener no) { dueTasti(c, testoSi, si, "No, non togliere", no); }
    private void dueTasti(LinearLayout c, String testoSi, View.OnClickListener si, String testoNo, View.OnClickListener no) {
        LinearLayout l = new LinearLayout(this); l.setBaselineAligned(false); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-1, -2); q.topMargin = 16 * px; c.addView(l, q);
        for (int i = 0; i < 2; i++) { Button b = bottone(i == 0 ? testoSi : testoNo, i == 0); if (i == 1) contorno(b); b.setOnClickListener(i == 0 ? si : no); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); if (i == 1) p.setMarginStart(16 * px); l.addView(b, p); }
    }

    /** Griglia di bobine disegnate con il loro colore e quanto resta. */
    private void scegli(String titolo, boolean fuori, String prima, String attuale, double servono, JSONArray bobine, java.util.function.Consumer<String> fatto) {
        LinearLayout tutte = new LinearLayout(this); tutte.setOrientation(LinearLayout.VERTICAL); tutte.setPadding(16 * px, 0, 16 * px, 12 * px); ScrollView s = new ScrollView(this); s.addView(tutte);
        AlertDialog a = new AlertDialog.Builder(this).setTitle(titolo).setView(s).setNegativeButton("Annulla", null).create();
        List<String> id = new ArrayList<>(); if (prima != null && !prima.equals("nessuna")) id.add(prima); // quella di prima subito a portata di mano
        for (int giro = 0; giro < 2; giro++) for (int i = 0; i < bobine.length(); i++) { // poi quelle gia' iniziate, infine le nuove
            JSONObject x = bobine.optJSONObject(i); boolean iniziata = x.optDouble("resto") < x.optDouble("totale", 1000); if (iniziata == (giro == 0) && !x.optString("id").equals(prima)) id.add(x.optString("id")); }
        if (fuori) id.add("nessuna");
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
            if (x != null && x.optDouble("resto") < servono) { TextView e = scritta("Non basta", 14, avviso, true); e.setGravity(Gravity.CENTER); c.addView(e); }
            c.setContentDescription(nome(y, bobine) + (x != null && x.optDouble("resto") < servono ? ", non basta" : "") + (scelta ? ", scelta" : y.equals(prima) ? ", come prima" : "")); c.setOnClickListener(v -> { fatto.accept(y); a.dismiss(); }); riga.addView(c, p);
        }
        apri(a).getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * .92), -1);
    }
    private void mostraScelta(Button b, String id, JSONArray bobine) {
        b.setText(nome(id, bobine)); Bobina m = id == null ? null : bobina(trova(id, bobine)); if (m != null) m.setBounds(0, 0, 40 * px, 40 * px); b.setCompoundDrawablesRelative(m, null, null, null); b.setCompoundDrawablePadding(12 * px);
    }
    private static JSONObject trova(String id, JSONArray bobine) { for (int i = 0; i < bobine.length(); i++) if (bobine.optJSONObject(i).optString("id").equals(id)) return bobine.optJSONObject(i); return null; }
    Bobina bobina(JSONObject x) {
        float dp = getResources().getDisplayMetrics().density; if (x == null) return new Bobina(null, 0, dp); double resto = x.optDouble("resto", 0); return new Bobina(x.optString("colore"), resto / Math.max(1, Math.max(resto, x.optDouble("totale", 1000))), dp);
    }
    void disegno(LinearLayout l, JSONObject x, int lato) {
        ImageView m = new ImageView(this); m.setImageDrawable(bobina(x)); m.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(lato * px, lato * px); p.setMarginEnd(10 * px); l.addView(m, p);
    }

    /** ", finita oggi alle 18:20": distingue due stampe con lo stesso nome. */
    private static String finita(String fine) { try { ZonedDateTime z = Instant.parse(fine).atZone(ZoneId.systemDefault()); return ", finita " + (z.toLocalDate().equals(LocalDate.now()) ? "oggi" : DateTimeFormatter.ofPattern("d MMM", Locale.ITALY).format(z)) + " alle " + DateTimeFormatter.ofPattern("HH:mm").format(z); } catch (RuntimeException e) { return ""; } }
    private static String nome(String id, JSONArray bobine) {
        if (id == null) return "Scegli la bobina"; if (id.equals("nessuna")) return "Non è in magazzino: non togliere grammi";
        for (int i = 0; i < bobine.length(); i++) { JSONObject b = bobine.optJSONObject(i); if (b.optString("id").equals(id)) return b.optString("nome") + " · " + id + " · " + String.format(Locale.ITALY, "%.0f\u00a0g", b.optDouble("resto")); }
        return id;
    }

    /** Grammi e filamento, preceduti da un pallino per ogni bobina usata. */
    private View riga(JSONObject e) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); List<String> c = d.colori(e); if (c.isEmpty()) pallino(l, "", 18); for (String x : c) pallino(l, x, 18);
        l.addView(scritta(d.grammi(e), 16, testo, false), new LinearLayout.LayoutParams(0, -2, 1)); return l;
    }

    /** Colore pieno con un bordo che si stacca sia dal bianco sia dal nero. Se il colore non si sa, un cerchio vuoto con il punto di domanda: mai un colore a caso. */
    private void pallino(LinearLayout l, String colore, int lato) {
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setStroke(Math.max(px, 3 * px / 2), tenue); boolean noto = colore.matches("#[0-9a-fA-F]{6}"); if (noto) g.setColor(android.graphics.Color.parseColor(colore));
        TextView v = scritta(noto ? "" : "?", 11, tenue, true); v.setLineSpacing(0, 1); v.setIncludeFontPadding(false); v.setGravity(Gravity.CENTER); v.setBackground(g); if (noto) v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); else v.setContentDescription("Colore sconosciuto");
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(lato * px, lato * px); p.setMarginEnd(8 * px); l.addView(v, p);
    }
    private View voce(String nome, int icona, View.OnClickListener c) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER); l.setMinimumHeight(56 * px); l.setOnClickListener(c); l.setFocusable(true); l.setContentDescription(nome);
        ImageView i = new ImageView(this); i.setImageResource(icona); l.addView(i, new LinearLayout.LayoutParams(24 * px, 24 * px)); TextView t = scritta(nome, 12, tenue, false); t.setMaxLines(1); t.setGravity(Gravity.CENTER); t.setPadding(0, 4 * px, 0, 0); l.addView(t); return l;
    }
    /** Il nome resta per i lettori di schermo. */
    private View soloIcona(View v) { ImageView i = (ImageView) ((ViewGroup) v).getChildAt(0); i.getLayoutParams().width = i.getLayoutParams().height = 26 * px; ((ViewGroup) v).getChildAt(1).setVisibility(View.GONE); return v; }
    /** Colonna che scorre da sola, con la larghezza data in proporzione. */
    private LinearLayout colonna(LinearLayout r, int peso) {
        ScrollView s = new ScrollView(this); s.setVerticalScrollBarEnabled(false); LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(0, 0, 0, 12 * px); s.addView(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, peso); if (r.getChildCount() > 0) p.setMarginStart(12 * px); r.addView(s, p); return l;
    }
    /** Riga con il nome a sinistra e lo stato a destra. */
    private TextView collegamento(LinearLayout c, String nome) {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); l.addView(scritta(nome, 14, tenue, false)); TextView t = scritta("", 14, testo, true); t.setGravity(Gravity.END); t.setMaxLines(2); t.setPadding(8 * px, 2 * px, 0, 2 * px); l.addView(t, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(l); return t;
    }
    void contorno(Button b) { GradientDrawable g = fondo(scheda); g.setStroke(px, tenue); b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33888888), g, null)); }

    TextView scritta(String s, int sp, int colore, boolean forte) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(colore); if (forte) t.setTypeface(Typeface.DEFAULT_BOLD); t.setLineSpacing(0, 1.15f); return t;
    }
    private void titolo(LinearLayout r, String s) { TextView t = scritta(s, 18, testo, true); t.setPadding(0, 16 * px, 0, 0); if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true); r.addView(t); }
    GradientDrawable fondo(int colore) { GradientDrawable g = new GradientDrawable(); g.setColor(colore); g.setCornerRadius(12 * px); return g; }
    private LinearLayout scheda(LinearLayout r) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(16 * px, 14 * px, 16 * px, 14 * px); c.setBackground(fondo(scheda));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = 12 * px; r.addView(c, p); return c;
    }
    private EditText campo(LinearLayout c, String etichetta, String valore, int tipo) {
        TextView t = scritta(etichetta, 14, testo, true); t.setPadding(0, 12 * px, 0, 0); c.addView(t);
        EditText e = new EditText(this); e.setId(View.generateViewId()); t.setLabelFor(e.getId()); e.setInputType(tipo); e.setText(valore); e.setTextSize(16); e.setTextColor(testo); e.setHintTextColor(tenue); e.setSingleLine(); e.setMinHeight(48 * px); e.setSaveEnabled(false); e.setTypeface(Typeface.DEFAULT);
        c.addView(e, new LinearLayout.LayoutParams(-1, -2)); return e;
    }
    Button bottone(String s, boolean primario) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setTextSize(16); b.setMinHeight(52 * px); b.setTextColor(primario ? getColor(R.color.su_accento) : testo);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33888888), fondo(primario ? accento : scheda), null)); b.setStateListAnimator(null);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = 16 * px; b.setLayoutParams(p); return b;
    }
}
