package it.magazzino.ponte;
import org.json.*; import java.time.Instant; import java.util.*;
public class ProvaMonitor {
    static int no; static void v(String t, Monitor m, Monitor.Stato a) { boolean ok = m.stato == a; if (!ok) no++; System.out.println((ok ? "ok   " : "NO   ") + t + " -> " + m.titolo + (ok ? "" : " [" + m.stato + " invece di " + a + "]")); }
    static JSONObject vivo(String s, double t, double o) { return new JSONObject().put("gcode_state", s).put("nozzle_temper", t).put("nozzle_target_temper", o); }
    static JSONArray u(JSONObject... e) { return new JSONArray(Arrays.asList(e)); }
    public static void main(String[] z) throws Exception {
        JSONObject buona = new JSONObject("{slice:{filamenti:[{g:3}],taglio:{pause:[]}},stato:completed}"), senza = new JSONObject("{slice:null,stato:completed}"), senzaTratti = new JSONObject("{slice:{filamenti:[{g:3}],taglio:null}}"), dalMac = new JSONObject("{slice:null,esito:{stato:scalata}}"), finite = new JSONObject("{slice:null,letture:10}");
        JSONObject vuota = new JSONObject(), corr = new JSONObject("{corrente:{}}"), sosp = new JSONObject("{sospetta:{}}"); Monitor.Stato OK = Monitor.Stato.OK, AT = Monitor.Stato.ATTESA, AL = Monitor.Stato.ATTENZIONE, FE = Monitor.Stato.FERMO, ST = Monitor.Stato.STAMPA;
        v("finita, salvata, fredda", Monitor.valuta(vivo("FINISH", 32, 0), true, vuota, u(buona)), OK);
        v("interrotta, salvata, fredda", Monitor.valuta(vivo("FAILED", 32, 0), true, vuota, u(buona)), OK);
        v("ugello ancora caldo", Monitor.valuta(vivo("FINISH", 120, 0), true, vuota, u(buona)), AT); v("a 50 gradi esatti", Monitor.valuta(vivo("FINISH", 50, 0), true, vuota, u(buona)), AT);
        v("fredda ma si sta riscaldando", Monitor.valuta(vivo("IDLE", 30, 220), true, vuota, u(buona)), AT); v("temperatura sconosciuta", Monitor.valuta(new JSONObject().put("gcode_state", "FINISH"), true, vuota, u(buona)), AT);
        v("grammi non letti", Monitor.valuta(vivo("FINISH", 30, 0), true, vuota, u(senza)), AT); v("grammi senza tratti", Monitor.valuta(vivo("FINISH", 30, 0), true, vuota, u(senzaTratti)), AT);
        v("letture esaurite", Monitor.valuta(vivo("FINISH", 30, 0), true, vuota, u(finite)), AL); v("chiusa dal Mac", Monitor.valuta(vivo("FINISH", 30, 0), true, vuota, u(dalMac)), OK);
        v("quella prima non salvata", Monitor.valuta(vivo("FINISH", 30, 0), true, vuota, u(buona, senza)), AT);
        for (String s : new String[]{"PREPARE", "SLICING", "RUNNING"}) v("in stampa " + s, Monitor.valuta(vivo(s, 30, 0), true, corr, u(buona)), ST); v("in pausa", Monitor.valuta(vivo("PAUSE", 30, 0), true, corr, u(buona)), AL);
        v("finita ma non ancora registrata", Monitor.valuta(vivo("FINISH", 30, 0), true, corr, u(buona)), AT); v("da confermare", Monitor.valuta(vivo("FINISH", 30, 0), true, sosp, u(buona)), AT);
        v("scollegata durante la stampa", Monitor.valuta(vuota, false, corr, u(buona)), AL); v("scollegata, grammi mancanti", Monitor.valuta(vuota, false, vuota, u(senza)), AL); v("spenta dopo il salvataggio", Monitor.valuta(vivo("FINISH", 30, 0), false, vuota, u(buona)), FE); v("appena collegata, nessuno stato", Monitor.valuta(vuota, true, vuota, u(buona)), FE);
        v("mai stampato", Monitor.valuta(vivo("IDLE", 25, 0), true, vuota, u()), FE);
        // filamento insufficiente
        java.util.function.Function<JSONObject, String> nome = f -> "PLA"; JSONArray mag = u(new JSONObject("{id:NUOV,nome:PLA,colore:'#FFFFFF',resto:1000,totale:1000}"), new JSONObject("{id:INIZ,nome:PLA,colore:'#FFFFFF',resto:30,totale:1000}"), new JSONObject("{id:ALTR,nome:PLA,colore:'#000000',resto:5,totale:1000}"));
        JSONObject serve = new JSONObject("{filamenti:[{g:45,colore:'#ffffff'}],taglio:{mm:100,pause:[]}}"), poco = new JSONObject("{filamenti:[{g:20,colore:'#FFFFFF'}],taglio:{mm:100,pause:[]}}"), pausa = new JSONObject("{filamenti:[{g:45,colore:'#FFFFFF'}],taglio:{mm:100,pause:[{mm:50}]}}"), ignoto = new JSONObject("{filamenti:[{g:45,colore:'#123456'}],taglio:null}");
        String[][] casi = {{"non basta", "" + Monitor.scarsa(serve, mag, nome), "Servono 45 g di PLA, sulla bobina INIZ ne risultano 30."}, {"basta", "" + Monitor.scarsa(poco, mag, nome), "null"}, {"basta fino alla pausa", "" + Monitor.scarsa(pausa, mag, nome), "null"}, {"bobina sconosciuta", "" + Monitor.scarsa(ignoto, mag, nome), "null"}, {"file non letto", "" + Monitor.scarsa(null, mag, nome), "null"}};
        for (String[] c : casi) { boolean ok = c[1].equals(c[2]); if (!ok) no++; System.out.println((ok ? "ok   " : "NO   ") + "filamento: " + c[0] + " -> " + c[1]); }
        v("in stampa, filamento scarso", Monitor.valuta(vivo("RUNNING", 220, 220), true, corr, u(buona)).conFilamento("x"), AL); v("finita, filamento scarso non conta", Monitor.valuta(vivo("FINISH", 30, 0), true, vuota, u(buona)).conFilamento("x"), OK);
        // numero di lavoro uguale per due telefoni, diverso per una ristampa
        Tracciatore a = new Tracciatore(new JSONObject()), b = new Tracciatore(new JSONObject()); List<String> l = new ArrayList<>(); Instant o = Instant.now();
        for (String id : new String[]{"7001", "7002", "0"}) for (Tracciatore t : new Tracciatore[]{a, b}) for (String s : new String[]{"RUNNING", "FINISH"}) for (JSONObject e : t.aggiorna(new JSONObject().put("gcode_state", s).put("subtask_name", "x" + id).put("task_id", id).put("subtask_id", "9" + id).put("gcode_file", "").put("mc_percent", 50), o)) l.add(e.optString("lavoro"));
        boolean ok = l.equals(Arrays.asList("7001|97001", "7001|97001", "7002|97002", "7002|97002", "", "")); if (!ok) no++; System.out.println((ok ? "ok   " : "NO   ") + "numero di lavoro " + l);
        // abbinamento con il Mac di prova
        if (z.length > 1) { Rete.Presa p = (h, q) -> { java.net.Socket s = new java.net.Socket(); s.connect(new java.net.InetSocketAddress(h, q), 3000); return s; };
            try { Abbina.chiedi(p, "127.0.0.1", 34801, "AAAAAAAA"); no++; System.out.println("NO   codice errato accettato"); } catch (Rete.Rifiutata e) { System.out.println((e.codice == 403 ? "ok   " : "NO   ") + "codice errato: " + e.codice); }
            JSONObject c = Abbina.chiedi(p, "127.0.0.1", 34801, Abbina.pulisci(z[1])); boolean g = c.getJSONObject("mac").getString("token").length() == 64 && c.getJSONObject("mac").getString("ip").equals("127.0.0.1"); if (!g) no++; System.out.println((g ? "ok   " : "NO   ") + "abbinamento app-Mac");
            JSONObject s = new JSONObject(new Rete(c.getJSONObject("mac").getString("impronta"), p).http("GET", "127.0.0.1", 34801, "/stato", c.getJSONObject("mac").getString("token"), null)); System.out.println("ok   bobine lette dopo l'abbinamento: " + s.getJSONArray("magazzino").length()); }
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no); }
}
