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
        d("ancora calda", c(vivo("FINISH", 180), true, o, "", f), "Si raffredda", "180 °C", "supporto_mensola, finita alle 11:27", false);
        JSONObject i = e("failed", ORA.withHour(9).withMinute(5));
        d("interrotta e fredda", c(vivo("FAILED", 25), true, o, "", i), "Interrotta al 32%", "", "supporto_mensola, puoi spegnere", true);
        d("interrotta ancora calda: non dice di spegnere", c(vivo("FAILED", 180), true, o, "", i), "Interrotta al 32%", "ancora caldo", "supporto_mensola, interrotta alle 09:05", true);
        d("non risponde: non dice spenta", c(o, false, o, "", f), "Non raggiungibile", "", "supporto_mensola, finita alle 11:27", false);
        d("codice errato: resta la causa", c(o, false, o, Monitor.CODICE, f), Monitor.CODICE, "Access Code", "supporto_mensola, finita alle 11:27", true);
        d("telefono senza rete", c(o, false, o, Monitor.RETE, f), Monitor.RETE, "hotspot", "supporto_mensola, finita alle 11:27", true);
        d("collegamento perso in stampa: non spegnere", c(o, false, corre, "", f), "Non spegnere la stampante", "Ho perso il collegamento", "supporto_mensola, finita alle 11:27", true);
        d("fine non vista", c(vivo("IDLE", 25), true, o, "", e("incerta", ORA)), "Pronta", "", "supporto_mensola, fine non vista", false);
        d("finita ieri", c(vivo("IDLE", 25), true, o, "", e("completed", ORA.minusDays(1))), "Pronta", "", "supporto_mensola, finita ieri alle 15:00", false);
        d("finita giorni fa", c(vivo("IDLE", 25), true, o, "", e("completed", ORA.minusDays(6))), "Pronta", "", "supporto_mensola, finita il 20 dicembre", false);
        d("stampa senza nome", c(vivo("IDLE", 25), true, o, "", e("completed", ORA).put("nome", "")), "Pronta", "", "Ultima stampa finita alle 15:00", false);
        v("nessuna bobina", s(m()).isEmpty() && Casa.nessuna(m(), false).contains("raggiungibile") && Casa.nessuna(m(), true).equals("Nessuna bobina in magazzino"), 0); v("tutte nuove: nessuna aperta", s(m(1000, 1000)).isEmpty() && Casa.nessuna(m(1000), true).equals("Nessuna bobina aperta"), 0);
        v("una", s(m(1000, 550)).equals("550"), s(m(1000, 550))); v("quasi finite prima, al massimo quattro", s(m(1000, 999.7, 550, 132, 800, 20, 700)).equals("20 132 550 700"), s(m(1000, 999.7, 550, 132, 800, 20, 700))); v("le finite non contano", s(m(0, 550)).equals("550"), s(m(0, 550)));
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no); System.exit(no == 0 ? 0 : 1);
    }
}
