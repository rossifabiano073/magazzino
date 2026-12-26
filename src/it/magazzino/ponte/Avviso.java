package it.magazzino.ponte;

import org.json.*;

/** Parole delle notifiche del telefono: nel titolo che cosa e' successo e che cosa fare, sotto il nome della stampa. */
final class Avviso {
    static String domanda(JSONObject q) { return q.optBoolean("interrotta") ? "Togliere i grammi usati?" : "Quali bobine hai usato?"; }
    /** @param via si puo' spegnere, @param g grammi, anche vuoto, @param q domanda aperta su questa stampa o null */
    static String[] fine(JSONObject e, boolean via, String g, JSONObject q) {
        String s = e.optString("stato"), n = e.optString("nome"), che = s.equals("failed") ? "Interrotta al " + e.optInt("percento") + "%" : s.equals("incerta") ? Monitor.NON_VISTA : "Stampa finita";
        return new String[]{via && s.equals("completed") ? "Puoi spegnere la stampante" : che + (via ? ". Puoi spegnere" : ". " + Monitor.ASPETTA), (n.isEmpty() ? "Stampa" : n) + (g.isEmpty() || s.equals("incerta") ? "" : ", " + g) + (q == null ? "" : ". " + domanda(q))};
    }
}
