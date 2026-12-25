package it.magazzino.ponte;
import java.io.*; import java.net.*; import java.time.Instant; import java.util.*; import org.json.*;
public class Prova {
    static int no;
    static JSONObject m(String s, String n, int pc, String id) { return new JSONObject().put("gcode_state", s).put("subtask_name", n).put("task_id", id).put("subtask_id", id).put("gcode_file", "").put("mc_percent", pc); }
    static void v(String t, List<JSONObject> r, String... attesi) {
        StringBuilder b = new StringBuilder(); for (JSONObject e : r) b.append(e.getString("nome")).append(':').append(e.getString("stato")).append(':').append(e.getInt("percento")).append(e.getBoolean("recuperata") ? "R" : "").append(' ');
        String a = String.join(" ", attesi); boolean ok = b.toString().trim().equals(a); if (!ok) no++;
        System.out.println((ok ? "ok   " : "NO   ") + t + " -> [" + b.toString().trim() + "]" + (ok ? "" : " atteso [" + a + "]"));
    }
    public static void main(String[] z) throws Exception {
        Instant o = Instant.now(); Tracciatore t = new Tracciatore(new JSONObject());
        v("primo avvio, stampa vecchia", t.aggiorna(m("FINISH", "vecchia", 100, "1"), o));
        v("inizio (percentuale vecchia)", t.aggiorna(m("PREPARE", "a", 100, "2"), o)); v("in corso", t.aggiorna(m("RUNNING", "a", 50, "2"), o));
        v("messaggio parziale", t.aggiorna(new JSONObject().put("mc_percent", 60), o)); v("finita", t.aggiorna(m("FINISH", "a", 100, "2"), o), "a:completed:100"); v("ripetuto", t.aggiorna(m("FINISH", "a", 100, "2"), o));
        t = new Tracciatore(new JSONObject(t.memoria().toString())); v("riavvio app", t.aggiorna(m("FINISH", "a", 100, "2"), o));
        t.collegata(); v("persa: attende conferma", t.aggiorna(m("FINISH", "b", 100, "3"), o)); v("dopo 1 min ancora no", t.aggiorna(m("FINISH", "b", 100, "3"), o.plusSeconds(60)));
        t = new Tracciatore(new JSONObject(t.memoria().toString())); v("persa del tutto (con riavvio app)", t.aggiorna(m("FINISH", "b", 100, "3"), o.plusSeconds(200)), "b:completed:100R"); v("non si ripete", t.aggiorna(m("FINISH", "b", 100, "3"), o.plusSeconds(400)));
        v("nome nuovo, stato vecchio", t.aggiorna(m("FINISH", "n", 100, "30"), o)); v("poi parte", t.aggiorna(m("PREPARE", "n", 100, "30"), o.plusSeconds(13))); t.aggiorna(m("RUNNING", "n", 30, "30"), o.plusSeconds(20)); v("finisce: una sola", t.aggiorna(m("FINISH", "n", 100, "30"), o.plusSeconds(800)), "n:completed:100"); v("e basta", t.aggiorna(m("FINISH", "n", 100, "30"), o.plusSeconds(1200)));
        v("avvio falso", t.aggiorna(m("FINISH", "k", 100, "31"), o)); t.aggiorna(m("RUNNING", "k", 5, "31"), o.plusSeconds(15)); t.collegata(); v("e hotspot spento fino alla fine", t.aggiorna(m("FINISH", "k", 100, "31"), o.plusSeconds(900)), "k:completed:100R");
        v("avvio falso senza vedere la partenza", t.aggiorna(m("FINISH", "w", 100, "32"), o)); t.collegata(); v("una sola al rientro", t.aggiorna(m("FINISH", "w", 100, "32"), o.plusSeconds(900)), "w:completed:100R");
        t.collegata(); v("persa", t.aggiorna(m("FINISH", "y", 100, "33"), o)); v("ne parte subito un'altra", t.aggiorna(m("RUNNING", "q", 1, "34"), o.plusSeconds(60)), "y:completed:100R"); v("e quella finisce", t.aggiorna(m("FINISH", "q", 100, "34"), o.plusSeconds(900)), "q:completed:100");
        t.collegata(); v("persa bis", t.aggiorna(m("FINISH", "u", 100, "35"), o)); v("A1 spenta subito dopo", t.aggiorna(m("IDLE", "", 0, "0"), o.plusSeconds(60)), "u:incerta:100R"); v("poi niente", t.aggiorna(m("IDLE", "", 0, "0"), o.plusSeconds(90)));
        t.aggiorna(m("RUNNING", "c", 10, "4"), o); t.collegata(); v("finita mentre ero via", t.aggiorna(m("FINISH", "c", 100, "4"), o), "c:completed:100R");
        t.aggiorna(m("PREPARE", "d", 100, "5"), o); t.aggiorna(m("RUNNING", "d", 40, "5"), o); v("annullata", t.aggiorna(m("FAILED", "d", 0, "5"), o), "d:failed:40");
        t.aggiorna(m("RUNNING", "e", 30, "0"), o); v("fermata senza nome", t.aggiorna(m("IDLE", "", 0, "0"), o), "e:failed:30");
        t.aggiorna(m("RUNNING", "f", 30, "6"), o); t.collegata(); v("stampante spenta e riaccesa", t.aggiorna(m("IDLE", "", 0, "0"), o), "f:incerta:30R");
        t.aggiorna(m("RUNNING", "g", 30, "7"), o); t.collegata(); v("ne e' partita un'altra", t.aggiorna(m("RUNNING", "h", 5, "8"), o), "g:incerta:30R"); v("e finisce", t.aggiorna(m("FINISH", "h", 100, "8"), o), "h:completed:100");
        t.aggiorna(m("RUNNING", "h", 5, "9"), o); v("ristampa stesso file", t.aggiorna(m("FINISH", "h", 100, "9"), o), "h:completed:100");
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no);
    }
}
