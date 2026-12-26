package it.magazzino.ponte;

import java.util.*;
import org.json.*;

/** Come si mostra il magazzino: filtri e bobine uguali raccolte insieme. */
final class Scaffale {
    static final String TUTTE = "Tutte", APERTE = "Aperte", QUASI = "Quasi finite";

    /** "PLA Basic Nero" -> "PLA". */
    static String materiale(JSONObject x) { String n = x.optString("nome").trim(); int i = n.indexOf(' '); return i < 0 ? n : n.substring(0, i); }
    static boolean passa(JSONObject x, String filtro) {
        switch (filtro) { case TUTTE: return true; case APERTE: return Casa.aperta(x); case QUASI: return x.optDouble("resto", 0) < Scheda.POCHI; default: return materiale(x).equals(filtro); }
    }
    static List<JSONObject> filtra(JSONArray b, String filtro) { List<JSONObject> l = new ArrayList<>(); for (int i = 0; i < b.length(); i++) if (passa(b.optJSONObject(i), filtro)) l.add(b.optJSONObject(i)); return l; }
    /** Filtri che servono davvero, con quante bobine mostrano: niente voci vuote, e i materiali solo se sono almeno due. */
    static LinkedHashMap<String, Integer> filtri(JSONArray b) {
        LinkedHashMap<String, Integer> r = new LinkedHashMap<>(); TreeMap<String, Integer> m = new TreeMap<>(); r.put(TUTTE, b.length());
        for (int i = 0; i < b.length(); i++) { String k = materiale(b.optJSONObject(i)); if (!k.isEmpty()) m.merge(k, 1, Integer::sum); }
        for (String k : new String[]{APERTE, QUASI}) { int n = filtra(b, k).size(); if (n > 0) r.put(k, n); }
        if (m.size() > 1) { List<Map.Entry<String, Integer>> l = new ArrayList<>(m.entrySet()); l.sort((x, y) -> y.getValue() - x.getValue()); for (Map.Entry<String, Integer> e : l) r.put(e.getKey(), e.getValue()); }
        return r;
    }

    static String chiave(JSONObject x) { return x.optString("nome") + "|" + x.optString("colore").toUpperCase(Locale.ROOT); }
    /** Bobine uguali insieme, la piu' vuota per prima; prima i gruppi con una bobina quasi finita, poi nell'ordine del magazzino. */
    static List<List<JSONObject>> gruppi(List<JSONObject> l) {
        LinkedHashMap<String, List<JSONObject>> m = new LinkedHashMap<>(); for (JSONObject x : l) m.computeIfAbsent(chiave(x), k -> new ArrayList<>()).add(x);
        List<List<JSONObject>> r = new ArrayList<>(m.values()); for (List<JSONObject> g : r) g.sort(Comparator.comparingDouble(x -> x.optDouble("resto", 0)));
        r.sort(Comparator.comparingInt(g -> g.get(0).optDouble("resto", 0) < Scheda.POCHI ? 0 : 1)); return r;
    }
    static double somma(List<JSONObject> g, String k) { double t = 0; for (JSONObject x : g) t += x.optDouble(k, 0); return t; }
    /** Che cosa segnalare sulla riga chiusa, vuoto se niente. */
    static String avviso(List<JSONObject> g) {
        int f = 0, q = 0; for (JSONObject x : g) { double r = x.optDouble("resto", 0); if (r <= 0) f++; else if (r < Scheda.POCHI) q++; }
        if (g.size() == 1) return f > 0 ? "Finita" : q > 0 ? "Quasi finita" : "";
        String a = q == 0 ? "" : q == 1 ? "1 quasi finita" : q + " quasi finite", b = f == 0 ? "" : f == 1 ? "1 finita" : f + " finite"; return a + (a.isEmpty() || b.isEmpty() ? "" : ", ") + b;
    }
}
