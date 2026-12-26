package it.magazzino.ponte;

import java.time.Instant;
import java.util.*;
import java.util.function.*;
import org.json.*;

/**
 * Stampe con pausa di cui si devono sapere le bobine, e stampe interrotte di cui si sceglie se togliere i grammi. La domanda nasce sul telefono appena la stampa e' salvata, anche a dispositivo spento;
 * quando il dispositivo la crea a sua volta le due si riconoscono e la risposta si consegna una volta sola. Vale la prima risposta, da qualunque parte arrivi.
 * Ogni voce: id, ev (evento del telefono), mac (numero sul dispositivo), nome, fine, interrotta, tratti, risposta, fonte, consegnata, chiusa, tg (messaggio Telegram).
 */
final class Domande {
    private static final long MIN = 60000L, GIORNI = 7 * 86400000L;
    private final List<JSONObject> l = new ArrayList<>(); private final Consumer<String> salva; private final Supplier<JSONArray> magazzino;

    Domande(String testo, Consumer<String> salva, Supplier<JSONArray> magazzino) {
        this.salva = salva; this.magazzino = magazzino;
        try { JSONArray a = new JSONArray(testo); for (int i = 0; i < a.length(); i++) l.add(a.getJSONObject(i)); } catch (JSONException ignored) { }
    }
    private void salva() { while (l.size() > 60) { int k = 0; while (k < l.size() && !l.get(k).optBoolean("chiusa")) k++; l.remove(k < l.size() ? k : 0); } // prima le chiuse, poi le piu' vecchie
        salva.accept(new JSONArray(l).toString()); }
    private static JSONObject copia(JSONObject x) { try { return new JSONObject(x.toString()); } catch (JSONException e) { throw new IllegalStateException(e); } }
    private JSONObject trova(String k, String v) { for (JSONObject x : l) if (!v.isEmpty() && x.optString(k).equals(v)) return x; return null; }
    private static boolean aperta(JSONObject x) { return !x.has("risposta") && !x.optBoolean("chiusa"); }
    private static long ora(String s) { try { return Instant.parse(s).toEpochMilli(); } catch (RuntimeException e) { return 0; } }

    /** Bobine fra cui scegliere, dall'ultimo elenco ricevuto. */
    JSONArray bobine() { JSONArray a = magazzino.get(), r = new JSONArray(); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optDouble("resto", 0) > 0) r.put(a.opt(i)); return r; }
    synchronized List<JSONObject> aperte() { List<JSONObject> r = new ArrayList<>(); for (JSONObject x : l) if (aperta(x)) r.add(copia(x)); return r; }
    /** Tempo per ripensarci dopo la conferma sul telefono: fino ad allora la risposta non parte. */
    static final long RIPENSAMENTO = 10000, RIPENSAMENTO_TELEGRAM = 60000;
    static boolean sospesa(JSONObject x) { long m = x.optLong("dopo") - System.currentTimeMillis(); return x.has("risposta") && !x.optBoolean("consegnata") && !x.optBoolean("chiusa") && m > 0 && m <= x.optLong("attesa", RIPENSAMENTO); } // oltre l'attesa: l'orologio e' cambiato
    synchronized List<JSONObject> sospese() { List<JSONObject> r = new ArrayList<>(); for (JSONObject x : l) if (sospesa(x)) r.add(copia(x)); return r; }
    /** Ritira una risposta non ancora partita. Restituisce le bobine scelte, o null se e' tardi. */
    synchronized JSONArray annulla(String id) { JSONObject x = trova("id", id); if (x == null || !sospesa(x)) return null; JSONArray r = x.optJSONArray("risposta"); for (String k : new String[]{"risposta", "fonte", "dopo", "attesa"}) x.remove(k); JSONObject t = x.optJSONObject("tg"); if (t != null) try { t.put("sporco", true).remove("chiuso"); } catch (JSONException ignored) { } salva(); return r; } // anche il messaggio su Telegram torna aperto
    synchronized List<JSONObject> tutte() { List<JSONObject> r = new ArrayList<>(); for (JSONObject x : l) r.add(copia(x)); return r; }
    synchronized JSONObject una(String id) { JSONObject x = trova("id", id); return x == null ? null : copia(x); }

    /** Stessa regola del dispositivo: stesso nome e fine vicina; chi si e' ricollegato dopo conosce solo l'ora del rientro. */
    private JSONObject simile(String manca, String nome, String fine, boolean recuperata) {
        JSONObject m = null; long meglio = Long.MAX_VALUE, f = ora(fine);
        for (JSONObject x : l) {
            if (x.has(manca) || manca.equals("mac") && x.optBoolean("chiusa") || !Slice.base(x.optString("nome")).equals(Slice.base(nome))) continue; long g = ora(x.optString("fine")), d = Math.abs(f - g);
            boolean dopo = recuperata && g <= f + 2 * MIN && f - g < GIORNI || x.optBoolean("recuperata") && f <= g + 2 * MIN && g - f < GIORNI;
            if ((d <= 10 * MIN || dopo) && d < meglio) { m = x; meglio = d; }
        }
        return m;
    }

    /** Una stampa appena salvata: la domanda nasce se ha pause, o se si e' interrotta dopo aver usato filamento. nome = nome del filamento in magazzino. */
    synchronized boolean daStampa(JSONObject e, Function<JSONObject, String> nome) {
        try {
            String ev = e.optString("id"); JSONObject s = e.optJSONObject("slice"), t = s == null ? null : s.optJSONObject("taglio"); JSONArray f = s == null ? null : s.optJSONArray("filamenti"); boolean interrotta = e.optString("stato").equals("failed");
            if (e.has("esito") || e.optString("stato").equals("incerta") || t == null || f == null || f.length() == 0 || trova("ev", ev) != null || System.currentTimeMillis() - ora(e.optString("fine")) > GIORNI) return false;
            int pc = e.optString("stato").equals("completed") ? 100 : e.optInt("percento"); JSONArray pause = t.optJSONArray("pause"), r = f.length() == 1 ? tratti(t, f.optJSONObject(0).optDouble("g", 0), pc) : null, b = bobine(); if (b.length() == 0) return false;
            if (r == null && pause != null && pause.length() > 0) return false; // non si riesce a dividere: lo dira' il dispositivo
            if (r == null || r.length() < 2) { if (!interrotta) return false; r = interi(s, pc, nome); if (r.length() == 0) return false; }
            JSONObject x = simile("ev", e.optString("nome"), e.optString("fine"), e.optBoolean("recuperata"));
            if (x != null) { x.put("ev", ev); salva(); return false; } // il dispositivo l'aveva gia' chiesta
            for (int i = 0; i < r.length(); i++) { String p = proposta(s, r.getJSONObject(i), i, b, nome); if (p != null) r.getJSONObject(i).put("proposta", p); }
            l.add(new JSONObject().put("id", nuovo()).put("ev", ev).put("nome", e.optString("nome")).put("fine", e.optString("fine")).put("recuperata", e.optBoolean("recuperata")).put("stimata", pc < 100).put("interrotta", interrotta).put("tratti", r)); salva(); return true;
        } catch (JSONException x) { return false; }
    }
    private static String nuovo() { return UUID.randomUUID().toString().substring(0, 8); }
    /** Una voce per ogni filamento usato: serve quando non ci sono tratti da dividere. */
    private static JSONArray interi(JSONObject s, int pc, Function<JSONObject, String> nome) throws JSONException {
        JSONArray f = s.getJSONArray("filamenti"), r = new JSONArray(); double[] g = usati(s, pc);
        for (int i = 0; i < g.length; i++) if (g[i] > 0) { JSONObject y = new JSONObject().put("g", g[i]).put("z", 0).put("k", i); if (f.length() > 1) y.put("filamento", nome.apply(f.getJSONObject(i))); r.put(y); } return r;
    }
    /** Primo tratto, o filamento intero: la stessa scelta del dispositivo. Dopo una pausa: solo se c'e' una bobina sola del colore scritto nel file. */
    private static String proposta(JSONObject s, JSONObject y, int i, JSONArray b, Function<JSONObject, String> nome) throws JSONException {
        JSONArray f = s.getJSONArray("filamenti"), pause = s.getJSONObject("taglio").optJSONArray("pause");
        if (i == 0 || y.has("k")) { int k = y.optInt("k"); y.remove("k"); JSONObject m = Monitor.montata(f.getJSONObject(k), b, nome, Monitor.serve(s, k)); return m == null ? null : m.optString("id"); }
        String c = "", m = null; for (int k = 0; k < pause.length(); k++) if (pause.getJSONObject(k).optDouble("z") == y.optDouble("z")) c = pause.getJSONObject(k).optString("colore");
        if (c.isEmpty() || c.equalsIgnoreCase(f.getJSONObject(0).optString("colore"))) return null;
        for (int k = 0; k < b.length(); k++) if (b.getJSONObject(k).optString("colore").equalsIgnoreCase(c)) { if (m != null) return null; m = b.getJSONObject(k).optString("id"); } return m;
    }

    /** C'e' una stampa non ancora registrata che usa, o potrebbe usare, questa bobina. */
    synchronized boolean riguarda(String bobina) {
        for (JSONObject x : l) { if (x.optBoolean("chiusa") || x.optBoolean("consegnata")) continue; JSONArray r = x.optJSONArray("risposta"), t = x.optJSONArray("tratti");
            for (int i = 0; r != null && i < r.length(); i++) if (r.optString(i).equals(bobina)) return true;
            for (int i = 0; r == null && t != null && i < t.length(); i++) if (t.optJSONObject(i).isNull("proposta") || t.optJSONObject(i).optString("proposta").equals(bobina)) return true; } return false;
    }
    /** Risposta "non togliere": tutte le bobine sono "nessuna", cosi' la capisce anche la versione di prima. */
    static boolean niente(JSONArray r) { if (r == null || r.length() == 0) return false; for (int i = 0; i < r.length(); i++) if (!r.optString(i).equals("nessuna")) return false; return true; }
    static JSONArray niente(int n) { JSONArray r = new JSONArray(); for (int i = 0; i < n; i++) r.put("nessuna"); return r; }
    static String somma(JSONArray t) { double g = 0; for (int i = 0; i < t.length(); i++) g += t.optJSONObject(i).optDouble("g", 0); return grammi(g); }
    static String grammi(double g) { return String.format(Locale.ITALY, g < 1 ? "%.2f g" : g < 10 ? "%.1f g" : "%.0f g", g); }
    /** Bobine della risposta data per questa stampa, vuoto se non c'e' ancora o se ha detto di non togliere. */
    synchronized List<String> usate(String ev) { List<String> r = new ArrayList<>(); JSONObject x = trova("ev", ev); JSONArray a = x == null ? null : x.optJSONArray("risposta"); for (int i = 0; a != null && i < a.length(); i++) if (!a.optString(i).equals("nessuna") && !r.contains(a.optString(i))) r.add(a.optString(i)); return r; }

    /** Domande aperte sul dispositivo: si uniscono a quelle nate qui. */
    synchronized void dalDispositivo(JSONArray q) throws JSONException {
        Set<String> viste = new HashSet<>(); long adesso = System.currentTimeMillis(); String prima = new JSONArray(l).toString();
        for (int i = 0; q != null && i < q.length(); i++) {
            JSONObject y = q.getJSONObject(i); String mac = y.getString("id"); viste.add(mac); JSONArray t = y.getJSONArray("tratti"); JSONObject x = trova("mac", mac);
            if (x == null) { x = simile("mac", y.optString("nome"), y.optString("fine"), false); if (x == null) { x = new JSONObject().put("id", nuovo()).put("nome", y.optString("nome")).put("fine", y.optString("fine")); l.add(x); } x.put("mac", mac); }
            x.remove("assente"); JSONArray r = x.optJSONArray("risposta"); if (niente(r) && r.length() != t.length() && !x.optBoolean("consegnata")) x.put("risposta", r = niente(t.length())); // un No vale comunque sia divisa la stampa
            if (x.optBoolean("chiusa") || x.optBoolean("consegnata") || r != null && r.length() != t.length()) for (String k : new String[]{"chiusa", "risposta", "fonte", "consegnata", "dopo", "attesa", "tg"}) x.remove(k); // non accettata: si richiede
            JSONObject m = x.optJSONObject("tg"); if (m != null && !String.valueOf(x.opt("tratti")).equals(t.toString())) m.put("sporco", true); // il messaggio deve dire i grammi giusti
            x.put("tratti", t).put("stimata", y.optBoolean("stimata")).put("interrotta", y.optBoolean("interrotta", y.optBoolean("stimata")));
        }
        for (JSONObject x : l) if (x.has("mac") && !x.optBoolean("chiusa") && !viste.contains(x.optString("mac"))) { // risposta da un'altra parte: si chiude se manca da un po'
            if (x.optBoolean("consegnata")) x.put("chiusa", true); else if (!x.has("assente")) x.put("assente", adesso); else if (adesso - x.optLong("assente") > 45000) x.put("chiusa", true);
        }
        if (!prima.equals(new JSONArray(l).toString())) salva();
    }
    /** Il dispositivo ha gia' chiuso questa stampa. */
    synchronized void chiudi(String ev) { JSONObject x = trova("ev", ev); if (x != null && !x.optBoolean("chiusa")) try { x.put("chiusa", true); salva(); } catch (JSONException ignored) { } }

    /** Vale solo la prima risposta: false se era gia' arrivata. */
    synchronized boolean rispondi(String id, JSONArray b, String fonte) { return rispondi(id, b, fonte, 0); }
    synchronized boolean rispondi(String id, JSONArray b, String fonte, long attesa) {
        JSONObject x = trova("id", id); if (x == null || !aperta(x) || b.length() != x.optJSONArray("tratti").length()) return false;
        try { x.put("risposta", b).put("fonte", fonte); if (attesa > 0) x.put("dopo", System.currentTimeMillis() + attesa).put("attesa", attesa); else { x.remove("dopo"); x.remove("attesa"); } } catch (JSONException e) { return false; } salva(); return true;
    }
    /** Risposte che il dispositivo puo' ricevere adesso: numero sul dispositivo e bobine. */
    synchronized List<JSONObject> daConsegnare() { List<JSONObject> r = new ArrayList<>(); for (JSONObject x : l) if (x.has("mac") && x.has("risposta") && !x.optBoolean("consegnata") && !x.optBoolean("chiusa") && !x.has("assente") && !sospesa(x)) r.add(copia(x)); return r; }
    synchronized boolean inAttesa() { for (JSONObject x : l) if (x.has("risposta") && !x.optBoolean("consegnata") && !x.optBoolean("chiusa")) return true; return false; }
    synchronized void consegnata(String id) { JSONObject x = trova("id", id); if (x != null) try { x.put("consegnata", true); salva(); } catch (JSONException ignored) { } }
    /** Aggiorna i dati del messaggio Telegram di una domanda. */
    synchronized void tg(String id, Consumer<JSONObject> f) { JSONObject x = trova("id", id); if (x == null) return; try { JSONObject t = x.optJSONObject("tg"); if (t == null) x.put("tg", t = new JSONObject()); f.accept(t); salva(); } catch (JSONException ignored) { } }

    /** Grammi di ogni tratto: stesso calcolo di taglio.mjs. null se i conti non tornano. */
    static JSONArray tratti(JSONObject t, double tot, int pc) throws JSONException { return tratti(t, tot, pc, true); }
    /** Grammi usati di ogni filamento. La percentuale della stampante segue il tempo: con un filamento solo si guarda quanto ne prevede il file fino a li'; se non si puo', in proporzione. Come consumo() in scala-grammi.mjs. */
    static double[] usati(JSONObject slice, int pc) {
        JSONArray f = slice.optJSONArray("filamenti"); double[] g = new double[f == null ? 0 : f.length()]; JSONObject t = slice.optJSONObject("taglio"); JSONArray p = t == null ? null : t.optJSONArray("percento");
        for (int i = 0; i < g.length; i++) { double tot = f.optJSONObject(i).optDouble("g", 0); g[i] = due(tot * Math.min(100, pc) / 100);
            if (pc > 0 && pc < 100 && g.length == 1 && p != null && p.length() == 101 && t.optJSONArray("pause") != null) try { JSONArray r = tratti(t, tot, pc, false); if (r != null) g[i] = r.getJSONObject(0).getDouble("g"); } catch (JSONException ignored) { } }
        return g;
    }
    private static JSONArray tratti(JSONObject t, double tot, int pc, boolean dividi) throws JSONException {
        double k = Math.PI * Math.pow(t.optDouble("diametro", 0) / 2, 2) * t.optDouble("densita", 0) / 1000, mm = t.optDouble("mm", 0); if (!(k > 0)) return null;
        double extra = tot - mm * k; if (Math.abs(extra) > Math.max(.15, tot * .03)) return null;
        double fine = pc >= 100 ? mm : t.getJSONArray("percento").getDouble(Math.max(0, pc)); JSONArray p = t.getJSONArray("pause"), r = new JSONArray(); List<double[]> tagli = new ArrayList<>(); tagli.add(new double[]{0, 0});
        for (int i = 0; dividi && i < p.length(); i++) if (p.getJSONObject(i).getDouble("mm") < fine) tagli.add(new double[]{p.getJSONObject(i).getDouble("mm"), p.getJSONObject(i).getDouble("z")});
        double altri = 0;
        for (int i = 0; i < tagli.size(); i++) { double g = ((i + 1 < tagli.size() ? tagli.get(i + 1)[0] : fine) - tagli.get(i)[0]) * k + (i == 0 ? extra : 0); if (g >= .005 || i == 0) { g = due(Math.max(0, g)); if (r.length() > 0) altri += g; r.put(new JSONObject().put("g", g).put("z", tagli.get(i)[1])); } }
        if (pc >= 100) r.getJSONObject(0).put("g", due(tot - altri)); return r;
    }
    private static double due(double d) { return Math.round(d * 100) / 100.0; }

    /** Avviso se la bobina scelta per questo tratto, contando anche i tratti prima, risulta avere meno grammi. Non blocca: i conti del magazzino possono sbagliare. */
    static String poca(JSONArray t, JSONArray scelte, int i, JSONArray bobine) {
        String id = scelte.optString(i, ""); double g = 0; if (scelte.isNull(i) || id.equals("nessuna")) return null; for (int k = 0; k <= i; k++) if (id.equals(scelte.optString(k, ""))) g += t.optJSONObject(k).optDouble("g", 0);
        for (int k = 0; k < bobine.length(); k++) { JSONObject b = bobine.optJSONObject(k); if (b.optString("id").equals(id)) return b.optDouble("resto", 0) < g ? String.format(Locale.ITALY, "! Ne risultano solo %.0f g: controlla.", Math.floor(b.optDouble("resto", 0))) : null; } return null;
    }

    static String nomeTratto(JSONArray t, int i) { if (t.optJSONObject(i).has("filamento")) return t.optJSONObject(i).optString("filamento"); if (t.length() == 1) return "Usati"; return i == 0 ? "Dall'inizio alla prima pausa" : (t.length() == 2 ? "Dopo la pausa" : "Dopo la pausa " + i) + String.format(Locale.ITALY, ", da %.1f mm", t.optJSONObject(i).optDouble("z")); }
}
