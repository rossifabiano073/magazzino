package it.magazzino.ponte;

import android.Manifest;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import org.json.*;

/** "Aggiungi bobina": fotocamera, elenco dei tipi, conferma, esito. Un foglio a tutto schermo sopra le pagine. */
final class Nuova extends FrameLayout {
    static final int PERMESSO = 7; private static final int LEGGI = 0, TIPI = 1, CONFERMA = 2, INVIO = 3, ESITO = 4;
    private final Principale p; private final int px; private final Handler ui = new Handler(Looper.getMainLooper());
    private Occhio occhio; private TextView stato, conto; private int passo; private long calma; private String saltato = "", codice, filtro = Filamenti.TUTTI, cerca = "", sbagliato = "", sbaglio = "", richiesta = ""; private JSONObject tipo; private List<Filamenti.Voce> voci; private EditText campo; private LinearLayout titoli; private HorizontalScrollView filtri; private Righe righe; private GridView griglia; private boolean tasti; private boolean riconosco, dallElenco, fermo; // fermo: codice rifiutato con Indietro, non si rilegge finche' resta davanti
    private int grammi, quante; private JSONArray fatte;

    Nuova(Principale p, int px) { super(p); this.p = p; this.px = px; setBackgroundColor(p.getColor(R.color.sfondo)); setClickable(true); setVisibility(GONE); }

    boolean aperta() { return getVisibility() == VISIBLE; }
    void apri() { saltato = ""; codice = null; tipo = null; filtro = Filamenti.TUTTI; cerca = sbagliato = sbaglio = ""; setVisibility(VISIBLE); dietro(false); if (!permesso()) chiedi(); vai(LEGGI); }
    /** Lasciata li' senza toccarla: si chiude, tranne se una bobina sta partendo o c'e' da dire com'e' andata. */
    void lascia() { if (aperta() && passo != INVIO && passo != ESITO && (passo != CONFERMA || sbaglio.isEmpty())) chiudi(); }
    void chiudi() { via(); campo = null; spegni(); removeAllViews(); setVisibility(GONE); dietro(true); p.ignoraTocchi(400); p.mostra(); }
    /** La pagina sotto non si legge con TalkBack finche' il foglio la copre. */
    private void dietro(boolean si) { ((ViewGroup) getParent()).getChildAt(0).setImportantForAccessibility(si ? IMPORTANT_FOR_ACCESSIBILITY_AUTO : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS); }
    void ferma() { spegni(); }
    void riprendi() { if (aperta() && passo == LEGGI) vai(LEGGI); }
    void indietro() { if (passo == INVIO) return; if (passo == CONFERMA && dallElenco) vai(TIPI); else if (passo == CONFERMA || passo == TIPI) { if (codice != null) { saltato = codice; fermo = true; calma = SystemClock.elapsedRealtime() + 2500; } codice = null; sbagliato = ""; vai(LEGGI); } else chiudi(); }

    private boolean permesso() { return p.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; }
    private void chiedi() { p.requestPermissions(new String[]{Manifest.permission.CAMERA}, PERMESSO); }
    void risposto() { if (aperta() && passo == LEGGI) vai(LEGGI); }
    private void spegni() { if (occhio != null) occhio.chiudi(); occhio = null; }
    private void vai(int k) { if (tasti || campo != null) via(); campo = null; passo = k; spegni(); removeAllViews(); stato = null; p.ignoraTocchi(300); if (k == LEGGI) leggi(); else if (k == TIPI) tipi(); else if (k == CONFERMA) conferma(); else if (k == INVIO) invio(); else esito(); }
    private LinearLayout pila(int margine) { LinearLayout l = new LinearLayout(p); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(margine, margine, margine, margine); return l; }
    private TextView testata(LinearLayout l, String s) { TextView t = p.scritta(s, 22, p.testo, true); if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true); l.addView(t); return t; }
    private Button tasto(LinearLayout l, String s, boolean primo, View.OnClickListener c) { Button b = p.bottone(s, primo); if (!primo) p.contorno(b); b.setOnClickListener(c); l.addView(b); return b; }

    // ---- Fotocamera

    private void leggi() {
        LinearLayout r = new LinearLayout(p); addView(r, new LayoutParams(-1, -1)); LinearLayout d = pila(24 * px); riconosco = false; String no = p.aggiuntaImpedita(); boolean si = no.isEmpty() && permesso();
        if (si) {
            FrameLayout q = new FrameLayout(p); q.setBackgroundColor(0xFF000000); q.setClipChildren(true); occhio = new Occhio(p, this::letto, x -> { if (stato != null) dici(x + " Scegli dall'elenco.", true); }); q.addView(occhio, new LayoutParams(-1, -1));
            View m = new View(p); GradientDrawable g = new GradientDrawable(); g.setStroke(3 * px, 0xCCFFFFFF); g.setCornerRadius(16 * px); m.setBackground(g); q.addView(m, new LayoutParams(200 * px, 200 * px, Gravity.CENTER)); r.addView(q, new LinearLayout.LayoutParams(0, -1, 5)); occhio.apri();
        }
        ScrollView v = new ScrollView(p); v.setFillViewport(true); v.addView(d); r.addView(v, new LinearLayout.LayoutParams(0, -1, si ? 4 : 1)); testata(d, "Aggiungi bobina");
        stato = p.scritta("", 16, p.testo, false); stato.setPadding(0, 8 * px, 0, 0); stato.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); d.addView(stato, new LinearLayout.LayoutParams(-1, 0, 1));
        dici(!no.isEmpty() ? no : si ? "Inquadra il codice sulla scatola, oppure l'etichetta di 3DPrintForge se la bobina è già in magazzino." : "Per leggere i codici serve la fotocamera. Le immagini restano sul telefono.", !no.isEmpty());
        if (no.isEmpty() && !si) tasto(d, "Consenti la fotocamera", false, x -> { if (p.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) chiedi(); else p.impostazioniApp(); });
        if (no.isEmpty()) tasto(d, "Scegli dall'elenco", true, x -> { codice = null; sbagliato = ""; vai(TIPI); }); tasto(d, no.isEmpty() ? "Annulla" : "Chiudi", false, x -> chiudi());
    }
    private void dici(String s, boolean male) { if (stato != null && !stato.getText().toString().equals(s)) { stato.setText(s); stato.setTextColor(male ? p.avviso : p.testo); } }
    private void letto(String x) {
        if (!aperta() || passo != LEGGI || riconosco) return; long ora = SystemClock.elapsedRealtime(); if (x.equals(saltato) && ora < calma) { if (fermo) { calma = ora + 1500; dici("Allontana questo codice e inquadralo di nuovo, oppure scegli dall'elenco.", false); } return; } riconosco = true; p.tocca(); dici("Codice letto, lo cerco…", false); performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        try { p.chiama("/riconosci", new JSONObject().put("codice", x), c -> { if (!aperta() || passo != LEGGI) return; riconosco = false; saltato = x; calma = SystemClock.elapsedRealtime() + 4000; fermo = false; trovato(x, c); }); } catch (JSONException e) { riconosco = false; }
    }
    private void trovato(String x, Chiamata c) {
        if (c.risposta == null) { dici(c.motivo, true); return; } String b = c.risposta.optString("bobina");
        switch (c.risposta.optString("esito")) {
            case "bobina": if (p.conosce(b)) { chiudi(); p.apriFoglio(b); } else dici("Questa bobina è appena stata aggiunta. Riprova fra poco.", false); break;
            case "archiviata": fermo = true; dici("Questa bobina non è più in magazzino. Se è una nuova, scegli dall'elenco.", true); break;
            case "tipo": codice = x; sbagliato = ""; scegli(c.risposta.optJSONObject("tipo"), false); break;
            default: codice = x; sbagliato = cerca = ""; vai(TIPI);
        }
    }

    // ---- Elenco dei tipi: prima quelli gia' usati, poi il catalogo Bambu Lab. Si cerca per nome

    private void tipi() {
        LinearLayout f = pila(0); f.setPadding(24 * px, 12 * px, 24 * px, 0); addView(f, new LayoutParams(-1, -1)); titoli = pila(0); f.addView(titoli);
        testata(titoli, codice == null ? "Che filamento è?" : sbagliato.isEmpty() ? "Codice nuovo: che filamento è?" : "Qual è il filamento giusto?"); if (codice != null) titoli.addView(p.scritta(sbagliato.isEmpty() ? "Lo ricordo: la prossima volta basta inquadrarlo." : "Il codice passerà a quello che scegli, quando aggiungi la bobina.", 14, p.tenue, false));
        LinearLayout su = new LinearLayout(p); su.setGravity(Gravity.CENTER_VERTICAL); su.setPadding(0, 8 * px, 0, 0); f.addView(su); Button no = p.bottone("Indietro", false); p.contorno(no); no.setOnClickListener(v -> indietro()); no.setPadding(20 * px, 0, 20 * px, 0);
        if (voci == null) { su.addView(no, new LinearLayout.LayoutParams(-2, -2)); stato = p.scritta("Carico l'elenco…", 16, p.tenue, false); stato.setPadding(0, 24 * px, 0, 0); f.addView(stato); carica(f); return; }
        campo = new EditText(p); campo.setHint("Cerca, per esempio: bianco pla"); campo.setContentDescription("Cerca un filamento"); campo.setText(cerca); campo.setSelection(cerca.length()); campo.setTextSize(18); campo.setTextColor(p.testo); campo.setHintTextColor(p.tenue); campo.setSingleLine(); campo.setMinHeight(48 * px); campo.setPadding(16 * px, 0, 16 * px, 0); campo.setSaveEnabled(false);
        campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); campo.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN); campo.setOnEditorActionListener((v, k, e) -> { via(); return true; }); GradientDrawable g = p.fondo(p.scheda); g.setStroke(px, p.tenue); campo.setBackground(g);
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, 48 * px, 1); su.addView(campo, q); Button x = p.bottone("Cancella", false); x.setContentDescription("Cancella la ricerca"); x.setPadding(12 * px, 0, 12 * px, 0); x.setOnClickListener(v -> campo.setText("")); su.addView(x, new LinearLayout.LayoutParams(-2, -2)); q = new LinearLayout.LayoutParams(-2, -2); q.setMarginStart(8 * px); su.addView(no, q);
        ((LinearLayout.LayoutParams) x.getLayoutParams()).topMargin = 0; q.topMargin = 0; HorizontalScrollView h = new HorizontalScrollView(p); h.setHorizontalScrollBarEnabled(false); LinearLayout scelte = new LinearLayout(p); h.addView(scelte); h.setPadding(0, 8 * px, 0, 0); f.addView(h, new LinearLayout.LayoutParams(-1, -2)); filtri = h;
        List<String> nomi = Filamenti.filtri(voci); if (!nomi.contains(filtro)) filtro = Filamenti.TUTTI; for (String k : nomi) { Button b = scelta(scelte, k, k.equals(filtro)); b.setOnClickListener(v -> { filtro = k; int s = h.getScrollX(); vai(TIPI); filtri.post(() -> filtri.scrollTo(s, 0)); }); }
        FrameLayout sotto = new FrameLayout(p); f.addView(sotto, new LinearLayout.LayoutParams(-1, 0, 1)); GridView r = griglia = new GridView(p); r.setHorizontalSpacing(8 * px); r.setVerticalSpacing(8 * px); r.setPadding(0, 8 * px, 0, 16 * px); r.setClipToPadding(false); r.setSelector(new ColorDrawable(0)); righe = new Righe(); r.setAdapter(righe); r.setOnItemClickListener((a, v, i, id) -> scegli(righe.l.get(i).t, true)); sotto.addView(r, new FrameLayout.LayoutParams(-1, -1));
        ScrollView vs = new ScrollView(p); LinearLayout vuoto = pila(0); vs.addView(vuoto); vuoto.setPadding(0, 12 * px, 0, 8 * px); sotto.addView(vs, new FrameLayout.LayoutParams(-1, -1)); stato = p.scritta("", 16, p.testo, true); stato.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); vuoto.addView(stato); LinearLayout due = new LinearLayout(p); vuoto.addView(due);
        Button canc = p.bottone("Cancella la ricerca", true), ovunque = p.bottone("", false); p.contorno(ovunque); for (Button b : new Button[]{canc, ovunque}) { b.setPadding(20 * px, 0, 20 * px, 0); LinearLayout.LayoutParams z = new LinearLayout.LayoutParams(-2, -2); z.topMargin = 8 * px; z.setMarginEnd(8 * px); due.addView(b, z); } canc.setOnClickListener(v -> campo.setText("")); ovunque.setOnClickListener(v -> { filtro = Filamenti.TUTTI; vai(TIPI); });
        Runnable rifai = () -> { righe.l = Filamenti.scegli(voci, filtro, cerca); righe.notifyDataSetChanged(); r.setSelection(0); boolean nulla = righe.l.isEmpty(); r.setVisibility(nulla ? GONE : VISIBLE); vs.setVisibility(nulla ? VISIBLE : GONE); x.setVisibility(cerca.isEmpty() ? GONE : VISIBLE); if (!nulla) return;
            dici("Nessun filamento per \"" + cerca.trim() + "\"" + (filtro.equals(Filamenti.TUTTI) ? "" : " in " + filtro), false); int n = Filamenti.scegli(voci, Filamenti.TUTTI, cerca).size(); ovunque.setVisibility(n > 0 ? VISIBLE : GONE); ovunque.setText("Cerca in tutti (" + n + ")"); };
        campo.addTextChangedListener(new TextWatcher() { @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { } @Override public void onTextChanged(CharSequence s, int a, int b, int c) { } @Override public void afterTextChanged(Editable s) { cerca = s.toString(); p.tocca(); rifai.run(); } }); rifai.run(); stringi();
    }
    /** Righe riusate: con 240 filamenti rifarle a ogni lettera sarebbe lento. */
    private final class Righe extends BaseAdapter {
        List<Filamenti.Voce> l = new ArrayList<>();
        @Override public int getCount() { return l.size(); } @Override public Object getItem(int i) { return l.get(i); } @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup g) {
            LinearLayout r = (LinearLayout) v; if (r == null) { r = new LinearLayout(p); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(8 * px, 8 * px, 12 * px, 8 * px); r.setMinimumHeight(64 * px); r.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), p.fondo(p.scheda), null)); r.addView(new ImageView(p), new LinearLayout.LayoutParams(48 * px, 48 * px)); LinearLayout t = pila(0); t.setPadding(12 * px, 0, 0, 0); r.addView(t, new LinearLayout.LayoutParams(0, -2, 1)); for (int k = 0; k < 2; k++) { TextView x = p.scritta("", k == 0 ? 16 : 14, k == 0 ? p.testo : p.tenue, k == 0); x.setMaxLines(1); x.setEllipsize(TextUtils.TruncateAt.END); t.addView(x); } }
            int d = (tasti ? 36 : 48) * px, m = (tasti ? 2 : 8) * px; r.setPadding(8 * px, m, 12 * px, m); r.setMinimumHeight((tasti ? 48 : 64) * px); View im = r.getChildAt(0); if (im.getLayoutParams().width != d) im.setLayoutParams(new LinearLayout.LayoutParams(d, d));
            Filamenti.Voce y = l.get(i); String o = Filamenti.scatola(y.t); ((ImageView) r.getChildAt(0)).setImageDrawable(p.bobina(piena(y.t))); LinearLayout t = (LinearLayout) r.getChildAt(1); ((TextView) t.getChildAt(0)).setText(Filamenti.colore(y.t)); TextView s = (TextView) t.getChildAt(1); s.setText((y.mia ? "Già tua · " : "") + y.t.optString("tipo") + (o.isEmpty() ? "" : " · " + o)); s.setTextColor(y.mia ? p.accento : p.tenue); r.setContentDescription(Filamenti.nome(y.t) + (y.mia ? ", già tua" : "")); return r;
        }
    }
    /** Con la tastiera aperta restano solo la ricerca e i risultati. */
    void tastiera(boolean si) { if (si == tasti) return; tasti = si; stringi(); if (!si) p.barre(p.getWindow()); }
    private void stringi() { if (passo == TIPI && voci != null) { titoli.setVisibility(tasti ? GONE : VISIBLE); filtri.setVisibility(tasti ? GONE : VISIBLE); griglia.setNumColumns(tasti ? 3 : 2); int k = (tasti ? 4 : 8) * px; griglia.setVerticalSpacing(k); griglia.setPadding(0, k, 0, 2 * k); righe.notifyDataSetChanged(); ((View) titoli.getParent()).setPadding(24 * px, tasti ? 0 : 12 * px, 24 * px, 0); } }
    private void via() { if (campo != null) { campo.clearFocus(); p.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0); } }
    private void carica(LinearLayout f) {
        p.chiama("/catalogo", null, c -> { if (!aperta() || passo != TIPI || voci != null) return; List<Filamenti.Voce> l = c.risposta == null ? Collections.emptyList() : Filamenti.leggi(c.risposta); if (!l.isEmpty()) { voci = l; vai(TIPI); return; } dici(c.motivo.isEmpty() ? "L'elenco dei filamenti è vuoto." : c.motivo, true); tasto(f, "Riprova", true, v -> vai(TIPI)); });
    }
    private Button scelta(LinearLayout l, String s, boolean si) {
        Button b = new Button(p); b.setText(s); b.setAllCaps(false); b.setTextSize(16); b.setMinHeight(48 * px); b.setMinimumHeight(48 * px); b.setMinWidth(56 * px); b.setMinimumWidth(56 * px); b.setPadding(16 * px, 0, 16 * px, 0); b.setStateListAnimator(null); b.setSelected(si); b.setTextColor(si ? p.getColor(R.color.su_accento) : p.testo);
        GradientDrawable g = p.fondo(si ? p.accento : p.scheda); if (!si) g.setStroke(px, p.tenue); b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), g, null)); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-2, -2); q.setMarginEnd(8 * px); l.addView(b, q); return b;
    }
    /** Il disegno della bobina vuole i grammi: qui e' sempre piena. */
    private static JSONObject piena(JSONObject t) { try { return new JSONObject().put("nome", t.optString("nome")).put("colore", t.optString("colore")).put("resto", 1000).put("totale", 1000); } catch (JSONException e) { return new JSONObject(); } }

    // ---- Quanta e quante

    private void scegli(JSONObject t, boolean elenco) { if (t == null) return; tipo = t; dallElenco = elenco; grammi = (int) Math.round(t.optDouble("peso", 1000)); if (grammi < 1 || grammi > 10000) grammi = 1000; quante = 1; richiesta = UUID.randomUUID().toString(); sbaglio = ""; vai(CONFERMA); }
    private void conferma() {
        LinearLayout f = pila(0); f.setPadding(24 * px, 16 * px, 24 * px, 16 * px); addView(f, new LayoutParams(-1, -1)); ScrollView s = new ScrollView(p); LinearLayout c = pila(0); s.addView(c); f.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        testata(c, "Aggiungo questa?"); LinearLayout r = new LinearLayout(p); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, 8 * px, 0, 0); LinearLayout n0 = pila(0); n0.addView(p.scritta(Filamenti.nome(tipo), 20, p.testo, true)); String o = Filamenti.scatola(tipo), che = codice == null ? "" : !dallElenco ? "Riconosciuta dal codice" : sbagliato.isEmpty() || sbagliato.equals(Filamenti.nome(tipo)) ? "Ricorderò il codice per questo filamento" : "Il codice non varrà più per " + sbagliato, r2 = (o.isEmpty() ? "" : "Sulla scatola: " + o) + (o.isEmpty() || che.isEmpty() ? "" : "\n") + che; if (!r2.isEmpty()) n0.addView(p.scritta(r2, 14, p.tenue, false)); p.disegno(r, piena(tipo), 56); r.addView(n0, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(r);
        if (codice != null && !dallElenco) { Button b = p.bottone("Non è questo", false); p.contorno(b); b.setPadding(20 * px, 0, 20 * px, 0); b.setOnClickListener(v -> { sbagliato = Filamenti.nome(tipo); cerca = ""; filtro = Filamenti.TUTTI; vai(TIPI); }); LinearLayout.LayoutParams l0 = new LinearLayout.LayoutParams(-2, -2); r.addView(b, l0); }
        LinearLayout due = new LinearLayout(p); due.setBaselineAligned(false); c.addView(due); LinearLayout a = pila(0), b = pila(0); due.addView(a, new LinearLayout.LayoutParams(0, -2, 1)); due.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        TextView t = p.scritta("Filamento per bobina", 14, p.tenue, false); t.setPadding(0, 12 * px, 0, 6 * px); a.addView(t); LinearLayout pesi = new LinearLayout(p); a.addView(pesi); TreeSet<Integer> l = new TreeSet<>(Comparator.reverseOrder()); l.addAll(Arrays.asList(1000, 500, 250, grammi)); while (l.size() > 4) l.pollLast();
        for (int g : l) scelta(pesi, g == 1000 ? "1 kg" : g + " g", g == grammi).setOnClickListener(v -> { if (g == grammi) return; grammi = g; richiesta = UUID.randomUUID().toString(); vai(CONFERMA); });
        t = p.scritta("Quante bobine", 14, p.tenue, false); t.setPadding(0, 12 * px, 0, 6 * px); b.addView(t); LinearLayout q = new LinearLayout(p); q.setGravity(Gravity.CENTER_VERTICAL); b.addView(q);
        Button meno = scelta(q, "−", false); conto = p.scritta("" + quante, 22, p.testo, true); conto.setGravity(Gravity.CENTER); conto.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); q.addView(conto, new LinearLayout.LayoutParams(48 * px, -2)); Button piu = scelta(q, "+", false); ((LinearLayout.LayoutParams) piu.getLayoutParams()).setMarginStart(8 * px); meno.setContentDescription("Una in meno"); piu.setContentDescription("Una in più"); meno.setOnClickListener(v -> cambia(-1)); piu.setOnClickListener(v -> cambia(1));
        t = p.scritta(sbaglio.isEmpty() ? "Se è già iniziata, aggiungila e poi correggi i grammi." : sbaglio, 14, sbaglio.isEmpty() ? p.tenue : p.avviso, !sbaglio.isEmpty()); t.setPadding(0, 12 * px, 0, 0); t.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(t);
        LinearLayout z = new LinearLayout(p); f.addView(z); Button no = p.bottone("Indietro", false), si = p.bottone(sbaglio.isEmpty() ? "Aggiungi" : "Riprova", true); p.contorno(no); no.setOnClickListener(v -> indietro()); si.setOnClickListener(v -> manda()); LinearLayout.LayoutParams k = new LinearLayout.LayoutParams(0, -2, 1); k.topMargin = 8 * px; z.addView(no, k); k = new LinearLayout.LayoutParams(0, -2, 1); k.topMargin = 8 * px; k.setMarginStart(16 * px); z.addView(si, k);
    }
    private void cambia(int d) { int n = Math.max(1, Math.min(10, quante + d)); if (n == quante) return; quante = n; richiesta = UUID.randomUUID().toString(); conto.setText("" + n); }

    // ---- Invio. La stessa richiesta riprovata non aggiunge due volte

    private void manda() {
        // si prova sempre: l'app puo' credere spento un dispositivo appena tornato
        sbaglio = ""; vai(INVIO);
        try { p.chiama("/aggiungi", new JSONObject().put("id", richiesta).put("tipo", tipo.optString("chiave")).put("grammi", grammi).put("quante", quante).put("codice", codice == null ? JSONObject.NULL : codice), c -> {
            if (passo != INVIO) return; String e = c.risposta == null ? "" : c.risposta.optString("esito"); if (e.equals("aggiunta")) { fatte = c.risposta.optJSONArray("bobine"); voci = null; vai(ESITO); return; }
            sbaglio = e.equals("sconosciuto") ? "Il dispositivo non trova più questo filamento. Sceglilo di nuovo." : c.motivo.isEmpty() ? "Il dispositivo ha dato una risposta che non capisco." : c.motivo + " Puoi riprovare: non la aggiunge due volte."; if (e.equals("sconosciuto")) voci = null; vai(CONFERMA); });
        } catch (JSONException e) { sbaglio = "Non riesco a preparare la richiesta."; vai(CONFERMA); }
    }
    private void invio() { LinearLayout f = pila(24 * px); f.setGravity(Gravity.CENTER); addView(f, new LayoutParams(-1, -1)); TextView t = p.scritta("La aggiungo al magazzino…", 22, p.testo, true); t.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); f.addView(t); }
    private void esito() {
        int n = fatte == null ? 0 : fatte.length(); StringBuilder s = new StringBuilder(); for (int i = 0; i < n; i++) s.append(i == 0 ? "" : ", ").append(fatte.optString(i)); LinearLayout f = pila(24 * px); f.setGravity(Gravity.CENTER); addView(f, new LayoutParams(-1, -1)); ScrollView v = new ScrollView(p); LinearLayout c = pila(0); c.setGravity(Gravity.CENTER); v.setFillViewport(true); v.addView(c); f.addView(v, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView t = p.scritta(n == 1 ? "Bobina aggiunta" : n + " bobine aggiunte", 22, p.accento, true); t.setGravity(Gravity.CENTER); t.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(t); t = p.scritta(Filamenti.nome(tipo), 16, p.testo, false); t.setGravity(Gravity.CENTER); c.addView(t); t = p.scritta(s.toString(), n > 4 ? 22 : 40, p.testo, true); t.setGravity(Gravity.CENTER); c.addView(t);
        t = p.scritta((n == 1 ? "Scrivi questo codice sulla bobina, per distinguerla da quelle uguali." : "Scrivi un codice su ogni bobina, per distinguerle.") + (codice == null ? "" : "\nHo ricordato il codice della scatola. Se il filamento è sbagliato, inquadrala di nuovo e tocca \"Non è questo\"."), 14, p.tenue, false); t.setGravity(Gravity.CENTER); c.addView(t);
        LinearLayout z = new LinearLayout(p); f.addView(z, new LinearLayout.LayoutParams(-1, -2)); Button a = p.bottone("Aggiungine un'altra", false), b = p.bottone("Fatto", true); p.contorno(a); a.setOnClickListener(x -> apri()); b.setOnClickListener(x -> { chiudi(); p.inMagazzino(); }); LinearLayout.LayoutParams k = new LinearLayout.LayoutParams(0, -2, 1); k.topMargin = 8 * px; z.addView(a, k); k = new LinearLayout.LayoutParams(0, -2, 1); k.topMargin = 8 * px; k.setMarginStart(16 * px); z.addView(b, k);
    }
}
