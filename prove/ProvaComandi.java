package it.magazzino.ponte;
import org.json.*;
public class ProvaComandi {
    static int no; static void v(String t, boolean ok) { if (!ok) no++; System.out.println((ok ? "ok   " : "NO   ") + t); }
    static JSONObject s(String g) { return new JSONObject().put("gcode_state", g); }
    static JSONObject luce(String m) { return s("IDLE").put("lights_report", new JSONArray().put(new JSONObject().put("node", "work_light").put("mode", "flashing")).put(new JSONObject().put("node", "chamber_light").put("mode", m))); }
    static JSONObject r(String dove, String cmd, int n, String esito, String motivo) { return new JSONObject().put(dove, new JSONObject().put("command", cmd).put("sequence_id", "" + n).put("result", esito).put("reason", motivo)); }
    public static void main(String[] z) throws Exception {
        String L = Comandi.LUCE, V = Comandi.VELOCITA, P = Comandi.PAUSA, R = Comandi.RIPRENDI, F = Comandi.FERMA;
        String[][] si = {{"IDLE", L}, {"FINISH", L}, {"PREPARE", L, F}, {"RUNNING", L, V, P, F}, {"PAUSE", L, R, F}, {"", }};
        for (String[] x : si) { StringBuilder b = new StringBuilder(); for (String a : new String[]{L, V, P, R, F}) if (Comandi.ammesso(a, s(x[0]))) b.append(a).append(' '); StringBuilder c = new StringBuilder(); for (String a : new String[]{L, V, P, R, F}) for (int i = 1; i < x.length; i++) if (x[i].equals(a)) c.append(a).append(' '); v("ammessi in \"" + x[0] + "\": " + b, b.toString().equals(c.toString())); }
        JSONObject m = new JSONObject(new Comandi(L, 1, 7).messaggio()).getJSONObject("system"); v("messaggio luce", m.getString("command").equals("ledctrl") && m.getString("led_mode").equals("on") && m.getString("led_node").equals("chamber_light") && m.getString("sequence_id").equals("7"));
        m = new JSONObject(new Comandi(V, 3, 7).messaggio()).getJSONObject("print"); v("messaggio velocita'", m.getString("command").equals("print_speed") && m.getString("param").equals("3"));
        for (String[] x : new String[][]{{P, "pause"}, {R, "resume"}, {F, "stop"}}) v("messaggio " + x[0], new JSONObject(new Comandi(x[0], 0, 1).messaggio()).getJSONObject("print").getString("command").equals(x[1]));
        Comandi c = new Comandi(P, 0, 5); v("accettato ma non ancora in pausa", c.risposta(r("print", "pause", 5, "success", "")) == null && !c.riuscito(s("RUNNING")) && c.riuscito(s("PAUSE")));
        v("bloccato dal firmware", Comandi.BLOCCATO.equals(c.risposta(r("print", "pause", 5, "failed", "mqtt message verify failed"))));
        v("rifiuto di un altro programma ignorato", c.risposta(r("print", "pause", 99, "fail", "busy")) == null && c.risposta(r("print", "gcode_line", 5, "fail", "x")) == null); v("rifiuto con motivo: niente testo tecnico", Comandi.BLOCCATO.equals(c.risposta(r("print", "pause", 5, "fail", "busy"))));
        c = new Comandi(L, 0, 6); v("luce ancora accesa", c.risposta(r("system", "ledctrl", 6, "success", "")) == null && !c.riuscito(luce("on")) && c.riuscito(luce("off"))); v("luce sconosciuta: basta la risposta", c.riuscito(s("IDLE")) && !new Comandi(L, 0, 8).riuscito(s("IDLE"))); v("luce letta", Comandi.luce(luce("on")) && !Comandi.luce(luce("off")) && Comandi.luce(s("IDLE")) == null);
        c = new Comandi(V, 3, 9); v("velocita'", !c.riuscito(s("RUNNING").put("spd_lvl", 2)) && c.riuscito(s("RUNNING").put("spd_lvl", 3)));
        c = new Comandi(F, 0, 9); v("ferma", !c.riuscito(s("PAUSE")) && !c.riuscito(s("")) && c.riuscito(s("FAILED")) && c.riuscito(s("IDLE"))); v("riprendi", new Comandi(R, 0, 1).riuscito(s("RUNNING")) && !new Comandi(R, 0, 1).riuscito(s("PAUSE")));
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no); System.exit(no == 0 ? 0 : 1); }
}
