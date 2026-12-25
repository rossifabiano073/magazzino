package it.magazzino.ponte;

import org.json.*;

/** Un comando mandato alla stampante. Risulta riuscito solo quando lo stato della stampante cambia davvero. */
final class Comandi {
    static final String LUCE = "luce", VELOCITA = "velocita", PAUSA = "pausa", RIPRENDI = "riprendi", FERMA = "ferma";
    static final String[] VELOCI = {"Silenziosa", "Normale", "Sportiva", "Massima"}; // livelli 1-4 della A1
    static final String BLOCCATO = "La stampante accetta questo comando solo dalle app di Bambu Lab.", MUTA = "Nessuna conferma dalla stampante. Controllala prima di riprovare.";
    final String azione; final int valore; private final String seq, nome; private boolean accettato;

    Comandi(String azione, int valore, int numero) {
        this.azione = azione; this.valore = valore; seq = String.valueOf(numero);
        nome = azione.equals(LUCE) ? "ledctrl" : azione.equals(VELOCITA) ? "print_speed" : azione.equals(PAUSA) ? "pause" : azione.equals(RIPRENDI) ? "resume" : "stop";
    }
    long attesa() { return azione.equals(FERMA) || azione.equals(RIPRENDI) ? 30000 : 12000; }

    String messaggio() throws JSONException {
        JSONObject c = new JSONObject().put("sequence_id", seq).put("command", nome);
        if (azione.equals(LUCE)) c.put("led_node", "chamber_light").put("led_mode", valore == 1 ? "on" : "off").put("led_on_time", 500).put("led_off_time", 500).put("loop_times", 0).put("interval_time", 0);
        else if (azione.equals(VELOCITA)) c.put("param", String.valueOf(valore));
        else c.put("param", "");
        return new JSONObject().put(azione.equals(LUCE) ? "system" : "print", c).toString();
    }

    /** Stampa a cui si riferisce il comando: se nel frattempo e' cambiata, non si manda nulla. */
    static String lavoro(JSONObject v) { return v.optString("task_id") + "|" + v.optString("subtask_id") + "|" + v.optString("subtask_name"); }
    /** Il comando ha senso con questo stato? */
    static boolean ammesso(String azione, JSONObject v) {
        String s = v.optString("gcode_state");
        switch (azione) {
            case LUCE: return !s.isEmpty();
            case VELOCITA: case PAUSA: return s.equals("RUNNING");
            case RIPRENDI: return s.equals("PAUSE");
            case FERMA: return Tracciatore.ATTIVI.contains(s);
            default: return false;
        }
    }
    /** Luce accesa, spenta, oppure null se la stampante non lo dice. */
    static Boolean luce(JSONObject v) {
        JSONArray l = v.optJSONArray("lights_report");
        for (int i = 0; l != null && i < l.length(); i++) { JSONObject x = l.optJSONObject(i); if (x != null && x.optString("node").equals("chamber_light") && !x.optString("mode").isEmpty()) return !x.optString("mode").equals("off"); }
        return null;
    }

    /** Legge la risposta della stampante. Restituisce il motivo se ha rifiutato, altrimenti null. */
    String risposta(JSONObject tutto) {
        for (String k : new String[]{"print", "system"}) {
            JSONObject x = tutto.optJSONObject(k); if (x == null) continue; String c = x.optString("command"), r = x.optString("result"), m = x.optString("reason");
            boolean mia = x.optString("sequence_id").equals(seq) && c.equals(nome);
            if (m.contains("verify failed") && (mia || c.equals(nome) || c.isEmpty())) return BLOCCATO;
            if (!mia || r.isEmpty()) continue;
            if (r.equalsIgnoreCase("success")) accettato = true; else return "La stampante ha rifiutato il comando" + (m.isEmpty() || m.equalsIgnoreCase(r) ? "." : ": " + m);
        }
        return null;
    }
    boolean riuscito(JSONObject v) {
        String s = v.optString("gcode_state");
        switch (azione) {
            case LUCE: Boolean l = luce(v); return l == null ? accettato : l == (valore == 1);
            case VELOCITA: return v.has("spd_lvl") ? v.optInt("spd_lvl") == valore : accettato;
            case PAUSA: return s.equals("PAUSE");
            case RIPRENDI: return s.equals("RUNNING");
            default: return !s.isEmpty() && !Tracciatore.ATTIVI.contains(s);
        }
    }
}
