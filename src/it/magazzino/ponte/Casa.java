package it.magazzino.ponte;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

/** Che cosa dice la prima pagina quando non si stampa: lo stato in grande, l'ultima stampa e le bobine aperte. */
final class Casa {
    static final int BOBINE = 4;
    final String titolo, dettaglio, ultima; final boolean male;
    private Casa(String t, String d, String u, boolean m) { titolo = t; dettaglio = d; ultima = u; male = m; }

    /** @param collegata la stampante risponde, @param cerca il primo tentativo di collegamento e' ancora in corso, @param ultime la piu' recente per prima */
    static Casa fai(Monitor m, boolean collegata, boolean cerca, JSONArray ultime, ZonedDateTime ora) {
        JSONObject e = ultime.optJSONObject(0); String u = e == null ? "" : ultima(e, ora);
        if (m.stato == Monitor.Stato.FERMO) return collegata ? new Casa("Pronta", "", u, false) : new Casa(cerca ? "Mi collego" : "Non raggiungibile", "", u, false); // spenta non si puo' sapere
        if (m.interrotta) return m.stato == Monitor.Stato.OK ? new Casa(m.titolo, "", nome(e) + "puoi spegnere", true) : new Casa(m.titolo, m.testo, u, true);
        if (m.stato == Monitor.Stato.OK) return new Casa("Pronta", "", u, false); // "puoi spegnere" l'ha gia' detto il messaggio a tutto schermo
        if (m.titolo.equals(Monitor.CALDA)) return new Casa("Si raffredda", m.testo, u, false);
        return new Casa(m.titolo, m.testo, u, m.stato == Monitor.Stato.ATTENZIONE);
    }
    private static String nome(JSONObject e) { String n = e == null ? "" : e.optString("nome"); return n.isEmpty() ? "" : n + ", "; }
    /** "supporto_mensola, finita alle 11:27", con il giorno se non e' oggi. */
    private static String ultima(JSONObject e, ZonedDateTime ora) {
        String s = e.optString("stato"), come = s.equals("completed") ? "finita" : s.equals("failed") ? "interrotta" : "fine non vista", n = nome(e), quando; ZonedDateTime f;
        try { f = Instant.parse(e.optString("fine")).atZone(ora.getZone()); } catch (DateTimeException x) { return n + come; }
        String h = DateTimeFormatter.ofPattern("HH:mm").format(f); LocalDate g = f.toLocalDate(), oggi = ora.toLocalDate();
        quando = g.equals(oggi) ? " alle " + h : g.equals(oggi.minusDays(1)) ? " ieri alle " + h : " il " + DateTimeFormatter.ofPattern("d MMMM", Locale.ITALY).format(f); return (n.isEmpty() ? "Ultima stampa " : n) + come + (s.equals("completed") || s.equals("failed") ? quando : "");
    }

    /** Fino a quattro bobine gia' aperte, da quella con meno grammi: le quasi finite sono quindi le prime. Le finite non contano. */
    static List<JSONObject> aperte(JSONArray magazzino) {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; i < magazzino.length(); i++) { JSONObject x = magazzino.optJSONObject(i); double r = x.optDouble("resto", 0); if (r > 0 && (r < x.optDouble("totale", 1000) || r < Scheda.POCHI)) l.add(x); }
        l.sort(Comparator.comparingDouble(x -> x.optDouble("resto"))); return l.size() > BOBINE ? l.subList(0, BOBINE) : l;
    }
    /** Se di bobine da mostrare non ce ne sono, perche'. */
    static String nessuna(JSONArray magazzino, boolean dispositivo) { return magazzino.length() > 0 ? "Nessuna bobina aperta" : dispositivo ? "Nessuna bobina in magazzino" : "Le bobine compaiono appena il dispositivo è raggiungibile"; }
}
