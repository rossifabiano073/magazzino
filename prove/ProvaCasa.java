package it.magazzino.ponte;
import java.time.*; import java.util.*; import org.json.*;
/** Prima pagina fuori stampa: stato, ultima stampa e bobine. */
public class ProvaCasa {
    static int no; static void v(String t, boolean ok, Object x) { if (!ok) no++; System.out.println((ok ? "ok   " : "NO   ") + t + (ok ? "" : ": " + x)); }
    static final ZonedDateTime ORA = ZonedDateTime.of(2026, 12, 26, 15, 0, 0, 0, ZoneId.of("Europe/Rome"));
    static JSONObject e(String stato, ZonedDateTime fine) { return new JSONObject("{nome:'supporto_mensola',percento:32,slice:{filamenti:[],taglio:{}}}").put("stato", stato).put("fine", fine.toInstant().toString()); }
    static JSONObject vivo(String s, double t) { return new JSONObject().put("gcode_state", s).put("nozzle_temper", t).put("nozzle_target_temper", 0); }
    static Casa c(JSONObject vivo, boolean col, JSONObject mem, String causa, JSONObject... u) { JSONArray a = new JSONArray(); for (JSONObject x : u) a.put(x); return Casa.fai(Monitor.valuta(vivo, col, mem, a).conCausa(causa, mem.has("corrente")), col, false, a, ORA); }
    static void d(String t, Casa c, String titolo, String dettaglio, String ultima, boolean male) { v(t, c.titolo.equals(titolo) && c.dettaglio.contains(dettaglio) && (!dettaglio.isEmpty() || c.dettaglio.isEmpty()) && c.ultima.equals(ultima) && c.male == male, c.titolo + " | " + c.dettaglio + " | " + c.ultima + " | " + c.male); }
    static JSONArray m(double... g) { JSONArray a = new JSONArray(); int i = 0; for (double x : g) a.put(new JSONObject().put("id", "B" + i++).put("resto", x).put("totale", 1000)); return a; }
    static String s(JSONArray a) { StringBuilder b = new StringBuilder(); for (JSONObject x : Casa.aperte(a)) b.append(x.optInt("resto")).append(' '); return b.toString().trim(); }
    public static void main(String[] z) {
        JSONObject o = new JSONObject(), corre = new JSONObject("{corrente:{}}"), f = e("completed", ORA.withHour(11).withMinute(27));
        d("ferma e fredda", c(vivo("FINISH", 25), true, o, "", f), "Pronta", "", "supporto_mensola, finita alle 11:27", false);
        d("mai stampato", c(vivo("IDLE", 25), true, o, ""), "Pronta", "", "", false);
        d("ancora calda", c(vivo("FINISH", 180), true, o, "", f), "Non spegnere ancora", "Ugello a 180 °C, si può sotto i 50 °C.", "supporto_mensola, finita alle 11:27", false);
        JSONObject i = e("failed", ORA.withHour(9).withMinute(5));
        d("interrotta e fredda", c(vivo("FAILED", 25), true, o, "", i), "Interrotta al 32%", "", "supporto_mensola, puoi spegnere", true);
        d("interrotta ancora calda: non dice di spegnere", c(vivo("FAILED", 180), true, o, "", i), "Interrotta al 32%", "ancora caldo", "supporto_mensola, interrotta alle 09:05", true);
        d("non risponde: non dice spenta", c(o, false, o, "", f), "Stampante scollegata", "", "supporto_mensola, finita alle 11:27", false);
        d("codice errato: resta la causa", c(o, false, o, Monitor.CODICE, f), Monitor.CODICE, "Access Code", "supporto_mensola, finita alle 11:27", true);
        d("telefono senza rete", c(o, false, o, Monitor.RETE, f), Monitor.RETE, "hotspot", "supporto_mensola, finita alle 11:27", true);
        d("collegamento perso in stampa: non spegnere", c(o, false, corre, "", f), "Non spegnere la stampante", "Ho perso il collegamento", "supporto_mensola, finita alle 11:27", true);
        d("fine non vista", c(vivo("IDLE", 25), true, o, "", e("incerta", ORA)), "Pronta", "", "supporto_mensola, fine non vista", false);
        d("finita ieri", c(vivo("IDLE", 25), true, o, "", e("completed", ORA.minusDays(1))), "Pronta", "", "supporto_mensola, finita ieri alle 15:00", false);
        d("finita giorni fa", c(vivo("IDLE", 25), true, o, "", e("completed", ORA.minusDays(6))), "Pronta", "", "supporto_mensola, finita il 20 dicembre", false);
        d("stampa senza nome", c(vivo("IDLE", 25), true, o, "", e("completed", ORA).put("nome", "")), "Pronta", "", "Ultima stampa finita alle 15:00", false);
        v("nessuna bobina", s(m()).isEmpty() && Casa.nessuna(m(), false).contains("raggiungibile") && Casa.nessuna(m(), true).equals("Nessuna bobina in magazzino"), 0); v("tutte nuove: nessuna aperta", s(m(1000, 1000)).isEmpty() && Casa.nessuna(m(1000), true).equals("Nessuna bobina aperta"), 0);
        StringBuilder mi = new StringBuilder(); for (String[] x : Casa.misure(new JSONObject("{nozzle_temper:28.6,bed_temper:23.9,wifi_signal:'-61dBm'}"), true)) mi.append(x[0]).append(' ').append(x[1]).append(';'); v("misure", mi.toString().equals("Ugello 29 °C;Piatto 24 °C;Wi-Fi Buono;"), mi);
        v("misure: scollegata o senza dati", Casa.misure(new JSONObject("{nozzle_temper:28}"), false).isEmpty() && Casa.misure(new JSONObject(), true).isEmpty() && Casa.segnale("-70dBm").equals("Medio") && Casa.segnale("-85dBm").equals("Debole") && Casa.segnale("").isEmpty() && Casa.segnale("boh").isEmpty(), "");
        v("una", s(m(1000, 550)).equals("550"), s(m(1000, 550))); v("quasi finite prima, tutte le aperte", s(m(1000, 999.7, 550, 132, 800, 20, 700)).equals("20 132 550 700 800 999"), s(m(1000, 999.7, 550, 132, 800, 20, 700))); StringBuilder fl = new StringBuilder(); for (JSONObject x : Casa.fila(m(1000, 0, 550, 1000, 20))) fl.append(x.optInt("resto")).append(' '); v("fila: aperte, poi nuove, mai finite", fl.toString().equals("20 550 1000 1000 "), fl); v("le finite non contano", s(m(0, 550)).equals("550"), s(m(0, 550)));
        java.util.List<JSONObject> l = Casa.aperte(new JSONArray("[{id:A,nome:PLA,colore:'#FFFFFF',resto:100,totale:1000},{id:B,nome:PLA,colore:'#ffffff',resto:200,totale:1000},{id:C,nome:PLA,colore:'#000000',resto:300,totale:1000}]")); v("uguali: serve il codice", Casa.doppia(l.get(0), l) && Casa.doppia(l.get(1), l) && !Casa.doppia(l.get(2), l), l);
        JSONObject r = e("failed", ORA), n = e("incerta", ORA), q = new JSONObject("{interrotta:false}"), qi = new JSONObject("{interrotta:true}");
        Object[][] a = {{f, false, "27 g", null, "Stampa finita. Non spegnere ancora|supporto_mensola, 27 g"}, {f, true, "27 g", null, "Puoi spegnere la stampante|supporto_mensola, 27 g"}, {f, false, "", q, "Stampa finita. Non spegnere ancora|supporto_mensola. Quali bobine hai usato?"}, {r, false, "9 g", qi, "Interrotta al 32%. Non spegnere ancora|supporto_mensola, 9 g. Togliere i grammi usati?"}, {r, true, "9 g", null, "Interrotta al 32%. Puoi spegnere|supporto_mensola, 9 g"}, {n, false, "27 g", null, "Non ho visto la fine. Non spegnere ancora|supporto_mensola"}, {n, true, "27 g", null, "Non ho visto la fine. Puoi spegnere|supporto_mensola"}};
        for (Object[] x : a) { String t = String.join("|", Avviso.fine((JSONObject) x[0], (boolean) x[1], (String) x[2], (JSONObject) x[3])); v("notifica: " + x[4], t.equals(x[4]), t); }
        JSONObject vuoto = new JSONObject(), corr = new JSONObject("{corrente:{}}"); JSONArray nulla = new JSONArray(); Monitor spenta = Monitor.valuta(vuoto, false, vuoto, nulla), persa = Monitor.valuta(vuoto, false, corr, nulla);
        v("vaso: spenta e niente da dire", Casa.riposa(spenta, false, false, true, 5), spenta.titolo); Monitor ok = Monitor.valuta(vivo("FINISH", 25), true, vuoto, new JSONArray().put(e("completed", ORA))), calda = Monitor.valuta(vivo("FINISH", 200), true, vuoto, new JSONArray().put(e("completed", ORA))), inCorso = Monitor.valuta(vivo("RUNNING", 220), true, corr, nulla), inPausa = Monitor.valuta(vivo("PAUSE", 220), true, corr, nulla);
        v("vaso: si' se collegata e ferma", Casa.riposa(ok, true, false, true, 90) && Casa.riposa(Monitor.valuta(vivo("IDLE", 25), true, vuoto, nulla), true, false, true, 90), ok.titolo); v("vaso: no in stampa, in pausa o ancora calda", !Casa.riposa(inCorso, true, false, true, 90) && !Casa.riposa(inPausa, true, false, true, 90) && !Casa.riposa(calda, true, false, true, 90), calda.titolo); v("vaso: no se c'e' da dire", !Casa.riposa(spenta, false, true, true, 90), ""); v("vaso: no se persa in stampa", !Casa.riposa(persa, false, false, true, 90), persa.titolo);
        v("vaso: no senza rete", !Casa.riposa(spenta.conCausa(Monitor.RETE, false), false, false, true, 90), ""); v("vaso: batteria", Casa.riposa(spenta, false, false, false, 11) && !Casa.riposa(spenta, false, false, false, 10), "");
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no); System.exit(no == 0 ? 0 : 1);
    }
}
