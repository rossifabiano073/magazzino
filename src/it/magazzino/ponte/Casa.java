package it.magazzino.ponte;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Che cosa dice la prima pagina quando non si stampa: lo stato in grande, l'ultima stampa e le bobine aperte. */
final class Casa {
    static final int BOBINE = 4; static final String SCOLLEGATA = "Stampante scollegata";
    final String titolo, dettaglio, ultima; final boolean male;
    private Casa(String t, String d, String u, boolean m) { titolo = t; dettaglio = d; ultima = u; male = m; }

    /** @param collegata la stampante risponde, @param cerca il primo tentativo di collegamento e' ancora in corso, @param ultime la piu' recente per prima */
    static Casa fai(Monitor m, boolean collegata, boolean cerca, JSONArray ultime, ZonedDateTime ora) {
        JSONObject e = ultime.optJSONObject(0); String u = e == null ? "" : ultima(e, ora);
        if (m.stato == Monitor.Stato.FERMO) return collegata ? new Casa("Pronta", "", u, false) : new Casa(cerca ? "Mi collego" : SCOLLEGATA, "", u, false); // spenta non si puo' sapere
        if (m.interrotta) return m.stato == Monitor.Stato.OK ? new Casa(m.titolo, "", nome(e) + "puoi spegnere", true) : new Casa(m.titolo, m.testo, u, true);
        if (m.stato == Monitor.Stato.OK) return new Casa("Pronta", "", u, false); // "puoi spegnere" l'ha gia' detto il messaggio a tutto schermo
        return new Casa(m.titolo, m.testo, u, m.stato == Monitor.Stato.ATTENZIONE);
    }
    /** In alto a destra fuori stampa: {nome, valore}, solo quello che la stampante ha davvero detto. */
    static List<String[]> misure(JSONObject vivo, boolean collegata) {
        List<String[]> l = new ArrayList<>(); if (!collegata) return l; double u = vivo.optDouble("nozzle_temper", Double.NaN), b = vivo.optDouble("bed_temper", Double.NaN);
        if (!Double.isNaN(u)) l.add(new String[]{"Ugello", Math.round(u) + " °C"}); if (!Double.isNaN(b)) l.add(new String[]{"Piatto", Math.round(b) + " °C"});
        String w = segnale(vivo.optString("wifi_signal")); if (!w.isEmpty()) l.add(new String[]{"Wi-Fi", w}); return l;
    }
    /** "-61dBm" -> "Buono". */
    static String segnale(String s) { Matcher m = Pattern.compile("^(-\\d{1,3})\\s*dBm$").matcher(s.trim()); if (!m.find()) return ""; int d = Integer.parseInt(m.group(1)); return d >= -65 ? "Buono" : d >= -75 ? "Medio" : "Debole"; }
    /** Il salvaschermo parte solo se la prima pagina non ha niente da dire: non si stampa, ultima stampa chiusa. Senza caricatore si ferma solo prima che il telefono si spenga. */
    static final int CARICA = 10;
    static boolean riposa(Monitor m, boolean collegata, boolean daDire, boolean inCarica, int batteria) { return !daDire && !m.interrotta && (m.stato == Monitor.Stato.FERMO || collegata && m.stato == Monitor.Stato.OK) && (inCarica || batteria > CARICA); }
    private static String nome(JSONObject e) { String n = e == null ? "" : e.optString("nome"); return n.isEmpty() ? "" : n + ", "; }
    /** "supporto_mensola, finita alle 11:27", con il giorno se non e' oggi. */
    private static String ultima(JSONObject e, ZonedDateTime ora) {
        String s = e.optString("stato"), come = s.equals("completed") ? "finita" : s.equals("failed") ? "interrotta" : "fine non vista", n = nome(e), quando; ZonedDateTime f;
        try { f = Instant.parse(e.optString("fine")).atZone(ora.getZone()); } catch (DateTimeException x) { return n + come; }
        String h = DateTimeFormatter.ofPattern("HH:mm").format(f); LocalDate g = f.toLocalDate(), oggi = ora.toLocalDate();
        quando = g.equals(oggi) ? " alle " + h : g.equals(oggi.minusDays(1)) ? " ieri alle " + h : " il " + DateTimeFormatter.ofPattern("d MMMM", Locale.ITALY).format(f); return (n.isEmpty() ? "Ultima stampa " : n) + come + (s.equals("completed") || s.equals("failed") ? quando : "");
    }

    /** Tutte quelle da mostrare nella prima pagina: prima le aperte, poi scorrendo le nuove. */
    static List<JSONObject> fila(JSONArray magazzino) {
        List<JSONObject> l = aperte(magazzino); for (int i = 0; i < magazzino.length(); i++) { JSONObject x = magazzino.optJSONObject(i); if (x.optDouble("resto", 0) > 0 && !aperta(x)) l.add(x); } return l;
    }
    static boolean aperta(JSONObject x) { double r = x.optDouble("resto", 0); return r > 0 && (r < x.optDouble("totale", 1000) || r < Scheda.POCHI); }
    /** Le bobine gia' aperte, da quella con meno grammi: le quasi finite sono quindi le prime. Le finite non contano. */
    static List<JSONObject> aperte(JSONArray magazzino) {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; i < magazzino.length(); i++) { JSONObject x = magazzino.optJSONObject(i); if (aperta(x)) l.add(x); }
        l.sort(Comparator.comparingDouble(x -> x.optDouble("resto"))); return l;
    }
    /** Fra quelle mostrate ce n'e' un'altra uguale: solo il codice le distingue. */
    static boolean doppia(JSONObject x, List<JSONObject> l) { for (JSONObject y : l) if (y != x && y.optString("nome").equals(x.optString("nome")) && y.optString("colore").equalsIgnoreCase(x.optString("colore"))) return true; return false; }
    /** Se di bobine da mostrare non ce ne sono, perche'. */
    static String nessuna(JSONArray magazzino, boolean dispositivo) { return magazzino.length() > 0 ? "Nessuna bobina aperta" : dispositivo ? "Nessuna bobina in magazzino" : "Le bobine compaiono appena il dispositivo è raggiungibile"; }

    /** Luce dello schermo a riposo, da 0 a 1. Col vaso nessuno lo sta usando: quasi al minimo. La prima pagina invece puo' avere qualcosa da dire e resta leggibile.
     *  Mai piu' di meta' di quella scelta sul telefono; se il telefono la conta su una scala che non dichiara (MIUI), non se ne tiene conto. */
    static float luce(boolean vaso, boolean notte, int scelta, int massimo) {
        float tetto = vaso ? notte ? .01f : .04f : notte ? .05f : .25f, meta = scelta > 0 && scelta <= massimo ? scelta / (2f * massimo) : 1; return Math.max(vaso ? .01f : .02f, Math.min(tetto, meta));
    }
}
