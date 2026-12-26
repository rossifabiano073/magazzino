package it.magazzino.ponte;

import android.Manifest;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

/** "Aggiungi bobina": fotocamera, elenco dei tipi, conferma, esito. Un foglio a tutto schermo sopra le pagine. */
final class Nuova extends FrameLayout {
    static final int PERMESSO = 7; private static final int LEGGI = 0, TIPI = 1, CONFERMA = 2, INVIO = 3, ESITO = 4; private static final String MIEI = "Le mie";
    private final Principale p; private final int px; private final Handler ui = new Handler(Looper.getMainLooper());
    private Occhio occhio; private TextView stato, conto; private int passo; private long calma; private String saltato = "", codice, filtro = MIEI, sbaglio = "", richiesta = ""; private JSONObject catalogo, tipo; private boolean riconosco, dallElenco, fermo; // fermo: codice rifiutato con Indietro, non si rilegge finche' resta davanti
    private int grammi, quante; private JSONArray fatte;

    Nuova(Principale p, int px) { super(p); this.p = p; this.px = px; setBackgroundColor(p.getColor(R.color.sfondo)); setClickable(true); setVisibility(GONE); }

    boolean aperta() { return getVisibility() == VISIBLE; }
    void apri() { saltato = ""; codice = null; tipo = null; filtro = MIEI; sbaglio = ""; setVisibility(VISIBLE); dietro(false); if (!permesso()) chiedi(); vai(LEGGI); }
    /** Lasciata li' senza toccarla: si chiude, tranne se una bobina sta partendo o c'e' da dire com'e' andata. */
    void lascia() { if (aperta() && passo != INVIO && passo != ESITO && (passo != CONFERMA || sbaglio.isEmpty())) chiudi(); }
    void chiudi() { spegni(); removeAllViews(); setVisibility(GONE); dietro(true); p.ignoraTocchi(400); p.mostra(); }
    /** La pagina sotto non si legge con TalkBack finche' il foglio la copre. */
    private void dietro(boolean si) { ((ViewGroup) getParent()).getChildAt(0).setImportantForAccessibility(si ? IMPORTANT_FOR_ACCESSIBILITY_AUTO : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS); }
    void ferma() { spegni(); }
    void riprendi() { if (aperta() && passo == LEGGI) vai(LEGGI); }
    void indietro() { if (passo == INVIO) return; if (passo == CONFERMA && dallElenco) vai(TIPI); else if (passo == CONFERMA || passo == TIPI) { if (codice != null) { saltato = codice; fermo = true; calma = SystemClock.elapsedRealtime() + 2500; } codice = null; vai(LEGGI); } else chiudi(); }

    private boolean permesso() { return p.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; }
    private void chiedi() { p.requestPermissions(new String[]{Manifest.permission.CAMERA}, PERMESSO); }
    void risposto() { if (aperta() && passo == LEGGI) vai(LEGGI); }
    private void spegni() { if (occhio != null) occhio.chiudi(); occhio = null; }
    private void vai(int k) { passo = k; spegni(); removeAllViews(); stato = null; p.ignoraTocchi(300); if (k == LEGGI) leggi(); else if (k == TIPI) tipi(); else if (k == CONFERMA) conferma(); else if (k == INVIO) invio(); else esito(); }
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
        if (no.isEmpty()) tasto(d, "Scegli dall'elenco", true, x -> { codice = null; vai(TIPI); }); tasto(d, no.isEmpty() ? "Annulla" : "Chiudi", false, x -> chiudi());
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
            case "tipo": codice = x; scegli(c.risposta.optJSONObject("tipo"), false); break;
            default: codice = x; vai(TIPI);
        }
    }

    // ---- Elenco dei tipi: prima quelli gia' usati, poi il catalogo Bambu Lab

    private void tipi() {
        LinearLayout f = pila(0); f.setPadding(24 * px, 16 * px, 24 * px, 0); addView(f, new LayoutParams(-1, -1)); LinearLayout su = new LinearLayout(p); su.setGravity(Gravity.CENTER_VERTICAL); f.addView(su);
        LinearLayout t = pila(0); su.addView(t, new LinearLayout.LayoutParams(0, -2, 1)); testata(t, codice == null ? "Che filamento è?" : "Codice nuovo: che filamento è?"); if (codice != null) t.addView(p.scritta("Lo ricordo: la prossima volta basta inquadrarlo.", 14, p.tenue, false));
        Button no = p.bottone("Indietro", false); p.contorno(no); no.setOnClickListener(v -> indietro()); no.setPadding(20 * px, 0, 20 * px, 0); su.addView(no, new LinearLayout.LayoutParams(-2, -2));
        if (catalogo == null) { stato = p.scritta("Carico l'elenco…", 16, p.tenue, false); stato.setPadding(0, 24 * px, 0, 0); f.addView(stato); carica(f); return; }
        HorizontalScrollView h = new HorizontalScrollView(p); h.setHorizontalScrollBarEnabled(false); LinearLayout voci = new LinearLayout(p); h.addView(voci); h.setPadding(0, 8 * px, 0, 8 * px); f.addView(h, new LinearLayout.LayoutParams(-1, -2));
        LinkedHashMap<String, List<JSONObject>> g = gruppi(catalogo); if (!g.containsKey(filtro)) filtro = g.keySet().iterator().next(); LinearLayout tutti = pila(0); tutti.setPadding(0, 0, 0, 16 * px); ScrollView s = new ScrollView(p); s.addView(tutti); f.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        for (String k : g.keySet()) { Button b = scelta(voci, k, k.equals(filtro)); b.setOnClickListener(v -> { filtro = k; int x = h.getScrollX(); vai(TIPI); ((HorizontalScrollView) ((ViewGroup) getChildAt(0)).getChildAt(1)).post(() -> { HorizontalScrollView n = getChildCount() == 0 ? null : (HorizontalScrollView) ((ViewGroup) getChildAt(0)).getChildAt(1); if (n != null) n.scrollTo(x, 0); }); }); }
        List<JSONObject> l = g.get(filtro); LinearLayout riga = null;
        for (int i = 0; i < l.size() || i % 4 != 0; i++) {
            if (i % 4 == 0) { riga = new LinearLayout(p); riga.setBaselineAligned(false); tutti.addView(riga, new LinearLayout.LayoutParams(-1, -2)); } LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -1, 1); q.topMargin = 8 * px; if (i % 4 > 0) q.setMarginStart(8 * px); if (i >= l.size()) { riga.addView(new View(p), q); continue; }
            JSONObject x = l.get(i); LinearLayout c = pila(8 * px); c.setGravity(Gravity.CENTER_HORIZONTAL); c.setFocusable(true); Principale.pulsante(c); c.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), p.fondo(p.scheda), null)); ImageView m = new ImageView(p); m.setImageDrawable(p.bobina(piena(x))); c.addView(m, new LinearLayout.LayoutParams(64 * px, 64 * px));
            TextView n = p.scritta(x.optString("nome"), 14, p.testo, true); n.setGravity(Gravity.CENTER); n.setMinLines(2); n.setMaxLines(2); n.setPadding(0, 6 * px, 0, 0); c.addView(n); c.setContentDescription(x.optString("nome")); c.setOnClickListener(v -> scegli(x, true)); riga.addView(c, q);
        }
    }
    static LinkedHashMap<String, List<JSONObject>> gruppi(JSONObject catalogo) {
        LinkedHashMap<String, List<JSONObject>> g = new LinkedHashMap<>(); JSONArray a = catalogo.optJSONArray("miei"), b = catalogo.optJSONArray("altri"); for (int i = 0; a != null && i < a.length(); i++) g.computeIfAbsent(MIEI, k -> new ArrayList<>()).add(a.optJSONObject(i));
        TreeMap<String, List<JSONObject>> t = new TreeMap<>(Comparator.comparingInt((String k) -> k.startsWith("PLA") ? 0 : k.startsWith("PETG") ? 1 : 2).thenComparing(Comparator.naturalOrder())); for (int i = 0; b != null && i < b.length(); i++) t.computeIfAbsent(b.optJSONObject(i).optString("tipo"), k -> new ArrayList<>()).add(b.optJSONObject(i)); for (JSONObject x : g.getOrDefault(MIEI, Collections.emptyList())) if (!x.optString("tipo").isEmpty()) t.computeIfAbsent(x.optString("tipo"), k -> new ArrayList<>()).add(x); // le mie stanno anche fra quelle del loro tipo
        for (List<JSONObject> l : t.values()) l.sort(Comparator.comparing(x -> x.optString("nome"))); g.putAll(t); return g;
    }
    private void carica(LinearLayout f) {
        p.chiama("/catalogo", null, c -> { if (!aperta() || passo != TIPI || catalogo != null) return; JSONArray m = c.risposta == null ? null : c.risposta.optJSONArray("miei"), a = c.risposta == null ? null : c.risposta.optJSONArray("altri"); if (m != null && a != null && m.length() + a.length() > 0) { catalogo = c.risposta; vai(TIPI); return; } dici(c.motivo.isEmpty() ? "L'elenco dei filamenti è vuoto." : c.motivo, true); tasto(f, "Riprova", true, v -> vai(TIPI)); });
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
        testata(c, "Aggiungo questa?"); LinearLayout r = new LinearLayout(p); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, 8 * px, 0, 0); p.disegno(r, piena(tipo), 56); r.addView(p.scritta(tipo.optString("nome"), 18, p.testo, true), new LinearLayout.LayoutParams(0, -2, 1)); c.addView(r);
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
        String no = p.aggiuntaImpedita(); if (!no.isEmpty()) { sbaglio = no; vai(CONFERMA); return; } sbaglio = ""; vai(INVIO);
        try { p.chiama("/aggiungi", new JSONObject().put("id", richiesta).put("tipo", tipo.optString("chiave")).put("grammi", grammi).put("quante", quante).put("codice", codice == null ? JSONObject.NULL : codice), c -> {
            if (passo != INVIO) return; String e = c.risposta == null ? "" : c.risposta.optString("esito"); if (e.equals("aggiunta")) { fatte = c.risposta.optJSONArray("bobine"); catalogo = null; vai(ESITO); return; }
            sbaglio = e.equals("sconosciuto") ? "Il dispositivo non trova più questo filamento. Sceglilo di nuovo." : c.motivo.isEmpty() ? "Il dispositivo ha dato una risposta che non capisco." : c.motivo + " Puoi riprovare: non la aggiunge due volte."; if (e.equals("sconosciuto")) catalogo = null; vai(CONFERMA); });
        } catch (JSONException e) { sbaglio = "Non riesco a preparare la richiesta."; vai(CONFERMA); }
    }
    private void invio() { LinearLayout f = pila(24 * px); f.setGravity(Gravity.CENTER); addView(f, new LayoutParams(-1, -1)); TextView t = p.scritta("La aggiungo al magazzino…", 22, p.testo, true); t.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); f.addView(t); }
    private void esito() {
        int n = fatte == null ? 0 : fatte.length(); StringBuilder s = new StringBuilder(); for (int i = 0; i < n; i++) s.append(i == 0 ? "" : ", ").append(fatte.optString(i)); LinearLayout f = pila(24 * px); f.setGravity(Gravity.CENTER); addView(f, new LayoutParams(-1, -1)); ScrollView v = new ScrollView(p); LinearLayout c = pila(0); c.setGravity(Gravity.CENTER); v.setFillViewport(true); v.addView(c); f.addView(v, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView t = p.scritta(n == 1 ? "Bobina aggiunta" : n + " bobine aggiunte", 22, p.accento, true); t.setGravity(Gravity.CENTER); t.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(t); t = p.scritta(tipo.optString("nome"), 16, p.testo, false); t.setGravity(Gravity.CENTER); c.addView(t); t = p.scritta(s.toString(), n > 4 ? 22 : 40, p.testo, true); t.setGravity(Gravity.CENTER); c.addView(t);
        t = p.scritta(n == 1 ? "Scrivi questo codice sulla bobina, per distinguerla da quelle uguali." : "Scrivi un codice su ogni bobina, per distinguerle.", 14, p.tenue, false); t.setGravity(Gravity.CENTER); c.addView(t);
        LinearLayout z = new LinearLayout(p); f.addView(z, new LinearLayout.LayoutParams(-1, -2)); Button a = p.bottone("Aggiungine un'altra", false), b = p.bottone("Fatto", true); p.contorno(a); a.setOnClickListener(x -> apri()); b.setOnClickListener(x -> { chiudi(); p.inMagazzino(); }); LinearLayout.LayoutParams k = new LinearLayout.LayoutParams(0, -2, 1); k.topMargin = 8 * px; z.addView(a, k); k = new LinearLayout.LayoutParams(0, -2, 1); k.topMargin = 8 * px; k.setMarginStart(16 * px); z.addView(b, k);
    }
}
