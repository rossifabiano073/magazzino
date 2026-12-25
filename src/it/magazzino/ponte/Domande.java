package it.magazzino.ponte;

import java.time.Instant;
import java.util.*;
import java.util.function.*;
import org.json.*;

/**
 * Stampe con pausa di cui si devono sapere le bobine. La domanda nasce sul telefono appena la stampa e' salvata, anche a dispositivo spento;
 * quando il dispositivo la crea a sua volta le due si riconoscono e la risposta si consegna una volta sola. Vale la prima risposta, da qualunque parte arrivi.
 * Ogni voce: id, ev (evento del telefono), mac (numero sul dispositivo), nome, fine, tratti, risposta, fonte, consegnata, chiusa, tg (messaggio Telegram).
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

    /** Una stampa appena salvata: se ha pause nasce la domanda. nome = nome del filamento in magazzino. */
    synchronized boolean daStampa(JSONObject e, Function<JSONObject, String> nome) {
        try {
            String ev = e.optString("id"); JSONObject s = e.optJSONObject("slice"), t = s == null ? null : s.optJSONObject("taglio"); JSONArray f = s == null ? null : s.optJSONArray("filamenti");
            if (e.has("esito") || e.optString("stato").equals("incerta") || t == null || f == null || f.length() != 1 || trova("ev", ev) != null || System.currentTimeMillis() - ora(e.optString("fine")) > GIORNI) return false;
            int pc = e.optString("stato").equals("completed") ? 100 : e.optInt("percento"); JSONArray r = tratti(t, f.optJSONObject(0).optDouble("g", 0), pc), b = bobine(); if (r == null || r.length() < 2 || b.length() == 0) return false;
            JSONObject x = simile("ev", e.optString("nome"), e.optString("fine"), e.optBoolean("recuperata"));
            if (x != null) { x.put("ev", ev); salva(); return false; } // il dispositivo l'aveva gia' chiesta
            JSONArray pause = t.optJSONArray("pause"); String colore = f.optJSONObject(0).optString("colore");
            for (int i = 0; i < r.length(); i++) {
                JSONObject y = r.getJSONObject(i); String c = colore; boolean prima = i == 0;
                if (!prima) { c = ""; for (int k = 0; k < pause.length(); k++) if (pause.getJSONObject(k).optDouble("z") == y.optDouble("z")) c = pause.getJSONObject(k).optString("colore"); if (c.equalsIgnoreCase(colore)) c = ""; }
                String p = proposta(b, c, prima ? nome.apply(f.optJSONObject(0)) : null); if (p != null) y.put("proposta", p);
            }
            l.add(new JSONObject().put("id", nuovo()).put("ev", ev).put("nome", e.optString("nome")).put("fine", e.optString("fine")).put("recuperata", e.optBoolean("recuperata")).put("stimata", pc < 100).put("tratti", r)); salva(); return true;
        } catch (JSONException x) { return false; }
    }
    private static String nuovo() { return UUID.randomUUID().toString().substring(0, 8); }
    /** Primo tratto: stesso filamento, meglio se gia' iniziato. Gli altri: solo se c'e' una bobina sola di quel colore. */
    private static String proposta(JSONArray b, String colore, String nome) {
        JSONObject m = null; int n = 0; if (colore.isEmpty()) return null;
        for (int i = 0; i < b.length(); i++) {
            JSONObject x = b.optJSONObject(i); if (!x.optString("colore").equalsIgnoreCase(colore) || nome != null && !x.optString("nome").equals(nome)) continue; n++;
            boolean iniziata = x.optDouble("resto") < x.optDouble("totale", 1000), gia = m != null && m.optDouble("resto") < m.optDouble("totale", 1000); if (m == null || iniziata && (!gia || x.optDouble("resto") < m.optDouble("resto"))) m = x;
        }
        return m == null || nome == null && n > 1 ? null : m.optString("id");
    }

    /** Domande aperte sul dispositivo: si uniscono a quelle nate qui. */
    synchronized void dalDispositivo(JSONArray q) throws JSONException {
        Set<String> viste = new HashSet<>(); long adesso = System.currentTimeMillis(); String prima = new JSONArray(l).toString();
        for (int i = 0; q != null && i < q.length(); i++) {
            JSONObject y = q.getJSONObject(i); String mac = y.getString("id"); viste.add(mac); JSONArray t = y.getJSONArray("tratti"); JSONObject x = trova("mac", mac);
            if (x == null) { x = simile("mac", y.optString("nome"), y.optString("fine"), false); if (x == null) { x = new JSONObject().put("id", nuovo()).put("nome", y.optString("nome")).put("fine", y.optString("fine")); l.add(x); } x.put("mac", mac); }
            x.remove("assente"); JSONArray r = x.optJSONArray("risposta");
            if (x.optBoolean("chiusa") || x.optBoolean("consegnata") || r != null && r.length() != t.length()) for (String k : new String[]{"chiusa", "risposta", "fonte", "consegnata", "tg"}) x.remove(k); // non accettata: si richiede
            x.put("tratti", t).put("stimata", y.optBoolean("stimata"));
        }
        for (JSONObject x : l) if (x.has("mac") && !x.optBoolean("chiusa") && !viste.contains(x.optString("mac"))) { // risposta da un'altra parte: si chiude se manca da un po'
            if (x.optBoolean("consegnata")) x.put("chiusa", true); else if (!x.has("assente")) x.put("assente", adesso); else if (adesso - x.optLong("assente") > 45000) x.put("chiusa", true);
        }
        if (!prima.equals(new JSONArray(l).toString())) salva();
    }
    /** Il dispositivo ha gia' chiuso questa stampa. */
    synchronized void chiudi(String ev) { JSONObject x = trova("ev", ev); if (x != null && !x.optBoolean("chiusa")) try { x.put("chiusa", true); salva(); } catch (JSONException ignored) { } }

    /** Vale solo la prima risposta: false se era gia' arrivata. */
    synchronized boolean rispondi(String id, JSONArray b, String fonte) {
        JSONObject x = trova("id", id); if (x == null || !aperta(x) || b.length() != x.optJSONArray("tratti").length()) return false;
        try { x.put("risposta", b).put("fonte", fonte); } catch (JSONException e) { return false; } salva(); return true;
    }
    /** Risposte che il dispositivo puo' ricevere adesso: numero sul dispositivo e bobine. */
    synchronized List<JSONObject> daConsegnare() { List<JSONObject> r = new ArrayList<>(); for (JSONObject x : l) if (x.has("mac") && x.has("risposta") && !x.optBoolean("consegnata") && !x.optBoolean("chiusa") && !x.has("assente")) r.add(copia(x)); return r; }
    synchronized boolean inAttesa() { for (JSONObject x : l) if (x.has("risposta") && !x.optBoolean("consegnata") && !x.optBoolean("chiusa")) return true; return false; }
    synchronized void consegnata(String id) { JSONObject x = trova("id", id); if (x != null) try { x.put("consegnata", true); salva(); } catch (JSONException ignored) { } }
    /** Aggiorna i dati del messaggio Telegram di una domanda. */
    synchronized void tg(String id, Consumer<JSONObject> f) { JSONObject x = trova("id", id); if (x == null) return; try { JSONObject t = x.optJSONObject("tg"); if (t == null) x.put("tg", t = new JSONObject()); f.accept(t); salva(); } catch (JSONException ignored) { } }

    /** Grammi di ogni tratto: stesso calcolo di taglio.mjs. null se i conti non tornano. */
    static JSONArray tratti(JSONObject t, double tot, int pc) throws JSONException {
        double k = Math.PI * Math.pow(t.optDouble("diametro", 0) / 2, 2) * t.optDouble("densita", 0) / 1000, mm = t.optDouble("mm", 0); if (!(k > 0)) return null;
        double extra = tot - mm * k; if (Math.abs(extra) > Math.max(.15, tot * .03)) return null;
        double fine = pc >= 100 ? mm : t.getJSONArray("percento").getDouble(Math.max(0, pc)); JSONArray p = t.getJSONArray("pause"), r = new JSONArray(); List<double[]> tagli = new ArrayList<>(); tagli.add(new double[]{0, 0});
        for (int i = 0; i < p.length(); i++) if (p.getJSONObject(i).getDouble("mm") < fine) tagli.add(new double[]{p.getJSONObject(i).getDouble("mm"), p.getJSONObject(i).getDouble("z")});
        double altri = 0;
        for (int i = 0; i < tagli.size(); i++) { double g = ((i + 1 < tagli.size() ? tagli.get(i + 1)[0] : fine) - tagli.get(i)[0]) * k + (i == 0 ? extra : 0); if (g >= .005 || i == 0) { g = due(Math.max(0, g)); if (r.length() > 0) altri += g; r.put(new JSONObject().put("g", g).put("z", tagli.get(i)[1])); } }
        if (pc >= 100) r.getJSONObject(0).put("g", due(tot - altri)); return r;
    }
    private static double due(double d) { return Math.round(d * 100) / 100.0; }

    static String nomeTratto(JSONArray t, int i) { return i == 0 ? "Dall'inizio alla prima pausa" : (t.length() == 2 ? "Dopo la pausa" : "Dopo la pausa " + i) + String.format(Locale.ITALY, ", da %.1f mm", t.optJSONObject(i).optDouble("z")); }
}
