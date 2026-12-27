package it.magazzino.ponte;
import org.json.*; import java.time.*; import java.util.*;
/** Che cosa si legge durante la stampa, quando si passa da una vista all'altra e che cosa si dice in pausa. */
public class ProvaQuadro {
    static int no; static void v(String t, boolean ok, Object x) { if (!ok) no++; System.out.println((ok ? "ok   " : "NO   ") + t + (ok ? "" : " -> " + x)); }
    static final long ORA = Instant.parse("2026-12-26T20:44:00Z").toEpochMilli(), M = 60000;
    static JSONObject s(String g, int pc, int min) { return new JSONObject().put("gcode_state", g).put("subtask_name", "vaso").put("mc_percent", pc).put("mc_remaining_time", min); }
    static Quadro q(JSONObject x, boolean c, long quando, String causa, String scarsa, long pausaDa) { return Quadro.fai(x, c, quando, ORA, causa, scarsa, "Monta blu", pausaDa, ZoneOffset.UTC); }
    static String t(Quadro q) { return q.titolo + "|" + q.dettaglio + "|" + q.grande + "|" + q.percento + "|" + q.sotto; }
    static void e(String t, Quadro q, String a) { v(t, t(q).equals(a), t(q)); }
    public static void main(String[] z) throws Exception {
        { ZoneId roma = ZoneId.of("Europe/Rome"); long h = 3600000L;
          v("alle 7: di sera, dopo mezzanotte, un minuto prima", Quadro.allaMattina(ZonedDateTime.of(2026, 12, 27, 22, 0, 0, 0, roma)) == 9 * h && Quadro.allaMattina(ZonedDateTime.of(2026, 12, 28, 3, 0, 0, 0, roma)) == 4 * h && Quadro.allaMattina(ZonedDateTime.of(2026, 12, 28, 6, 59, 0, 0, roma)) == 60000, "");
          v("alle 7 anche quando cambia l'ora", Quadro.allaMattina(ZonedDateTime.of(2027, 3, 27, 22, 0, 0, 0, roma)) == 8 * h && Quadro.allaMattina(ZonedDateTime.of(2027, 10, 30, 22, 0, 0, 0, roma)) == 10 * h, ""); }
        v("notte dalle 22 alle 7", Quadro.notte(LocalTime.of(22, 0)) && Quadro.notte(LocalTime.of(3, 0)) && Quadro.notte(LocalTime.of(6, 59)) && !Quadro.notte(LocalTime.of(7, 0)) && !Quadro.notte(LocalTime.of(21, 59)), "");
        e("in stampa: tempo in grande", q(s("RUNNING", 63, 74), true, ORA, "", null, 0), "In stampa|vaso|1 h 14 min|63%|Finisce alle 21:58");
        e("senza tempo: percentuale in grande", q(s("RUNNING", 63, 0), true, ORA, "", null, 0), "In stampa|vaso|63%|63%|");
        e("in preparazione: niente numeri vecchi", q(s("PREPARE", 100, 0), true, ORA, "", null, 0), "Sta per cominciare|vaso|In preparazione||");
        Quadro q = q(s("RUNNING", 63, 74), true, ORA, "", "Servono 86 g", 0); e("filamento scarso", q, "Il filamento potrebbe non bastare|Servono 86 g|1 h 14 min|63%|Finisce alle 21:58"); v("  in evidenza", q.male, "");
        q = q(s("PAUSE", 41, 112), true, ORA, "", null, ORA - 6 * M); e("in pausa: stato in grande", q, "vaso|Monta blu|In pausa|41%|Ferma da 6 min\nPoi ancora 1 h 52 min"); v("  e Riprendi", q.pausa, "");
        e("in pausa da prima di collegarsi: non inventa da quanto", q(s("PAUSE", 41, 112), true, ORA, "", null, 0), "vaso|Monta blu|In pausa|41%|Poi ancora 1 h 52 min");
        q = q(s("RUNNING", 63, 74), false, ORA - 10 * M, "", null, 0); e("scollegata: ultimi dati e ora", q, "Stampante scollegata dalle 20:34|Non spegnere la stampante. Mi ricollego da solo.|Fine alle 21:48|63%|"); v("  in grigio", q.vecchio && !q.pausa, "");
        e("scollegata oltre la fine", q(s("RUNNING", 63, 5), false, ORA - 10 * M, "", null, 0), "Stampante scollegata dalle 20:34|Non spegnere la stampante. Mi ricollego da solo.|Forse finita|63%|Doveva finire alle 20:39");
        q = q(s("PAUSE", 41, 112), false, ORA - 10 * M, "", null, ORA - 20 * M); v("scollegata in pausa: niente Riprendi", q.vecchio && !q.pausa && q.grande.equals("In pausa"), t(q));
        v("codice errato in stampa", q(s("RUNNING", 63, 74), false, ORA, Monitor.CODICE, null, 0).dettaglio.equals("Scollegata dalle 20:44. Non spegnere la stampante. Apri Impostazioni e riscrivi il codice di accesso."), ""); v("  in chat: solo nell'app", Monitor.perChat(q(s("RUNNING", 63, 74), false, ORA, Monitor.CODICE, null, 0).dettaglio).endsWith("Non mandarlo in chat."), ""); v("telefono senza rete in stampa", q(s("RUNNING", 63, 74), false, ORA, Monitor.RETE, null, 0).titolo.equals(Monitor.RETE), "");

        JSONObject vuoto = new JSONObject(), corre = s("RUNNING", 50, 60), fermo = s("PAUSE", 50, 60);
        Object[][] casi = {{"in stampa", s("RUNNING", 1, 1), true, true, null, 0L, true}, {"in preparazione", s("PREPARE", 1, 1), true, true, null, 0L, true}, {"in pausa", s("PAUSE", 1, 1), true, true, null, 0L, true}, {"finita", s("FINISH", 100, 0), true, false, corre, 1L, false}, {"interrotta", s("FAILED", 30, 0), true, false, corre, 1L, false}, {"ferma", s("IDLE", 0, 0), true, false, null, 0L, false},
            {"scollegata senza stampa", vuoto, false, false, corre, 1L, false}, {"scollegata, mai visto nulla", vuoto, false, true, null, 0L, false}, {"scollegata a meta'", vuoto, false, true, corre, 1L, true}, {"  ancora 29 minuti dopo la fine", vuoto, false, true, corre, 89L, true}, {"  mezz'ora dopo la fine torna generale", vuoto, false, true, corre, 90L, false}, {"scollegata in pausa, 119 minuti", vuoto, false, true, fermo, 119L, true}, {"  dopo due ore torna generale", vuoto, false, true, fermo, 120L, false}, {"ricollegata, stato non ancora arrivato", vuoto, true, true, corre, 1L, true}};
        for (Object[] c : casi) v("vista: " + c[0], Quadro.inStampa((JSONObject) c[1], (boolean) c[2], (boolean) c[3], (JSONObject) c[4], ORA - (long) c[5] * M, ORA) == (boolean) c[6], "");

        JSONArray mag = new JSONArray("[{id:B1,nome:'PLA Bianco',colore:'#FFFFFF',resto:170,totale:1000},{id:B2,nome:'PLA Bianco',colore:'#FFFFFF',resto:1000,totale:1000},{id:R1,nome:'PLA Bordeaux',colore:'#951E23',resto:1000,totale:1000},{id:N1,nome:'PLA Nero',colore:'#000000',resto:500,totale:1000},{id:N2,nome:'PETG Nero',colore:'#000000',resto:500,totale:1000},{id:V1,nome:'PLA Verde',colore:'#00FF00',resto:0,totale:1000}]");
        String base = "{filamenti:[{g:2,colore:'#FFFFFF'}],taglio:{mm:100,pause:[{mm:80,pc:71,colore:'%s'}]}}"; JSONObject due = new JSONObject(String.format(base, "#951E23")), una = new JSONObject("{filamenti:[{g:2,colore:'#FFFFFF'}],taglio:{mm:100,pause:[]}}");
        String cambia = "Pausa prevista: cambia la bobina se serve, poi tocca Riprendi.", guarda = "Guarda la stampante: aspetta un tuo intervento.";
        String[][] p = {{"prevista con colore", Quadro.daFare(due, 71), cambia}, {"un punto di differenza", Quadro.daFare(due, 70), cambia}, {"altrove: non e' il cambio", Quadro.daFare(due, 40), guarda}, {"file non letto", Quadro.daFare(null, 71), guarda}, {"nessuna pausa nel file", Quadro.daFare(una, 71), guarda},
            {"colore non detto", Quadro.daFare(new JSONObject(String.format(base, "")), 71), cambia}, {"stesso colore di prima", Quadro.daFare(new JSONObject(String.format(base, "#ffffff")), 71), cambia}, {"due filamenti di quel colore: non indovina", Quadro.daFare(new JSONObject(String.format(base, "#000000")), 71), cambia}, {"bobina vuota: non la propone", Quadro.daFare(new JSONObject(String.format(base, "#00FF00")), 71), cambia}, {"magazzino non ancora letto", Quadro.daFare(due, 71), cambia}};
        for (String[] c : p) v("pausa: " + c[0], c[1].equals(c[2]), c[1]);
        java.util.function.Function<JSONObject, String> nome = f -> "PLA Bianco"; java.util.function.BiFunction<JSONObject, JSONObject, String> b = (f, x) -> { JSONObject y = Quadro.bobina(f, x, mag, nome); return y == null ? "-" : y.getString("id") + " " + y.getString("nota"); };
        String[][] u = {{"una sola", b.apply(una, s("RUNNING", 10, 5)), "B1 a fine stampa 168 g"}, {"prima della pausa", b.apply(due, s("RUNNING", 50, 5)), "B1 "}, {"in pausa al cambio: non dice quale montare", b.apply(due, s("PAUSE", 71, 5)), "-"}, {"dopo la pausa", b.apply(due, s("RUNNING", 80, 5)), "R1 "}, {"file non letto", b.apply(null, s("RUNNING", 80, 5)), "-"}, {"dopo, colore ignoto", b.apply(new JSONObject(String.format(base, "")), s("RUNNING", 80, 5)), "-"}};
        for (String[] c : u) v("bobina: " + c[0], c[1].equals(c[2]), c[1]);
        v("strato", Quadro.strato(new JSONObject("{gcode_state:RUNNING,layer_num:148,total_layer_num:235}")).equals("Strato 148 di 235") && Quadro.strato(new JSONObject("{gcode_state:PAUSE,layer_num:1,total_layer_num:2}")).isEmpty() && Quadro.strato(new JSONObject("{gcode_state:RUNNING}")).isEmpty(), "");
        v("rimanenti", q(s("RUNNING", 41, 74), true, ORA, "", null, 0).rimane().equals("rimanenti") && q(s("RUNNING", 99, 1), true, ORA, "", null, 0).rimane().equals("rimanente") && q(s("RUNNING", 99, 0), true, ORA, "", null, 0).rimane().isEmpty() && q(s("PAUSE", 41, 74), true, ORA, "", null, 0).rimane().isEmpty() && q(s("RUNNING", 41, 74), false, ORA, "", null, 0).rimane().isEmpty(), "");
        String[] cv = Quadro.colori(new JSONObject("{filamenti:[{colore:'#FFFFFF'}],taglio:{pause:[{pc:40,colore:'#9D2235'},{pc:60,colore:''}]}}"), 50); v("vaso: colore cambia alla pausa", cv[19].equals("#FFFFFF") && cv[20].equals("#9D2235") && cv[49].equals("#9D2235"), String.join(",", cv)); v("vaso: file non letto", Quadro.colori(null, 50)[0].isEmpty(), "");
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no); System.exit(no == 0 ? 0 : 1);
    }
}
