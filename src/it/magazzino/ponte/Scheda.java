package it.magazzino.ponte;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import org.json.*;

/** Testi che il bot manda su Telegram: scheda della stampa e risposte a chi chiede. Solo parole, nessun invio. */
final class Scheda {
    static final int POCHI = 150; // grammi sotto cui una bobina e' quasi finita
    private static String ore(long t, ZoneId z) { return DateTimeFormatter.ofPattern("HH:mm").withZone(z).format(Instant.ofEpochMilli(t)); }

    /** @param v stato della stampante mentre stampa, @param ora di questi dati, @param pausaDa inizio della pausa o 0, @param scarsa avviso sul filamento o null */
    static String inCorso(JSONObject v, long ora, String daFare, long pausaDa, String scarsa, ZoneId z) {
        String s = v.optString("gcode_state"), nome = v.optString("subtask_name"); int min = v.optInt("mc_remaining_time"), pc = Math.max(0, Math.min(100, v.optInt("mc_percent")));
        if (s.equals("PAUSE")) return nome + "\nIn pausa al " + pc + "%" + (pausaDa > 0 ? " dalle " + ore(pausaDa, z) : "") + "\n" + daFare;
        if (!s.equals("RUNNING")) return nome + "\nIn preparazione"; // la percentuale e' ancora quella della stampa prima
        return nome + "\n" + pc + "%" + (min > 0 ? ", mancano " + Quadro.durata(min) + "\nFinisce alle " + ore(ora + min * 60000L, z) : "") + (scarsa == null ? "" : "\n" + Monitor.INSUFFICIENTE + ".");
    }
    static String finita(JSONObject e, boolean spegni, String grammi, ZoneId z) {
        String s = e.optString("stato"), q; try { q = " alle " + ore(Instant.parse(e.optString("fine")).toEpochMilli(), z); } catch (RuntimeException x) { q = ""; }
        return e.optString("nome") + "\n" + (s.equals("completed") ? "Finita" + q : s.equals("failed") ? "Interrotta al " + e.optInt("percento") + "%" + q : "Fine non vista") + (grammi.isEmpty() || s.equals("incerta") ? "" : ", " + grammi) + "\n" + (spegni ? "Puoi spegnere la stampante." : "Non spegnere ancora la stampante.");
    }
    static String aggiornata(long ora, ZoneId z) { return "\n\nAggiornata alle " + ore(ora, z); }
    static String offline(long da, long a, ZoneId z) { return "Sono stato senza internet dalle " + ore(da, z) + " alle " + ore(a, z) + "."; }

    static String bobina(JSONObject b) { String c = Pallino.di(b.optString("colore")); return (c.isEmpty() ? "" : c + " ") + String.format(Locale.ITALY, "%s · %.0f g · %s", b.optString("nome"), b.optDouble("resto"), b.optString("id")); }
    static String bobine(JSONArray m, long letto, long ora, ZoneId z) {
        List<JSONObject> l = new ArrayList<>(); for (int i = 0; i < m.length(); i++) if (m.optJSONObject(i).optDouble("resto", 0) > 0) l.add(m.optJSONObject(i)); if (l.isEmpty()) return "Non ho ancora l'elenco delle bobine: arriva quando il dispositivo è acceso.";
        l.sort(Comparator.comparingDouble(x -> x.optDouble("resto"))); StringBuilder b = new StringBuilder(); int n = 0; boolean poche = l.get(0).optDouble("resto") < POCHI, altre = false; if (poche) b.append("Quasi finite\n");
        for (JSONObject x : l) { if (!altre && x.optDouble("resto") >= POCHI) { altre = true; b.append(poche ? "\nLe altre\n" : "Bobine\n"); } if (++n > 50) { b.append("e altre ").append(l.size() - 50).append("\n"); break; } b.append(bobina(x)).append("\n"); }
        return b + (letto > 0 ? "\nGrammi " + giorno(letto, ora, z) : "");
    }
    private static String giorno(long t, long ora, ZoneId z) {
        LocalDate g = Instant.ofEpochMilli(t).atZone(z).toLocalDate(), o = Instant.ofEpochMilli(ora).atZone(z).toLocalDate();
        return (g.equals(o) ? "di oggi" : g.equals(o.minusDays(1)) ? "di ieri" : "del " + g.format(DateTimeFormatter.ofPattern("d/M"))) + " alle " + ore(t, z);
    }
    static String stampe(JSONArray u, long ora, ZoneId z, Function<JSONObject, String> grammi) {
        if (u.length() == 0) return "Non ho ancora registrato nessuna stampa."; StringBuilder b = new StringBuilder("Ultime stampe");
        for (int i = 0; i < u.length() && i < 5; i++) { JSONObject e = u.optJSONObject(i); String q; try { q = giorno(Instant.parse(e.optString("fine")).toEpochMilli(), ora, z).replaceFirst("^(di|del) ", ""); } catch (RuntimeException x) { q = ""; }
            b.append("\n\n").append(e.optString("nome")).append("\n").append(q.isEmpty() ? "" : q.substring(0, 1).toUpperCase(Locale.ITALY) + q.substring(1) + ": ").append(grammi.apply(e)); }
        return b.toString();
    }
    /** Bobine scese sotto la soglia fra due elenchi. */
    static List<String> scese(JSONArray prima, JSONArray dopo) {
        List<String> r = new ArrayList<>(); Map<String, Double> m = new HashMap<>(); for (int i = 0; i < prima.length(); i++) m.put(prima.optJSONObject(i).optString("id"), prima.optJSONObject(i).optDouble("resto", 0));
        for (int i = 0; i < dopo.length(); i++) { JSONObject b = dopo.optJSONObject(i); Double x = m.get(b.optString("id")); double y = b.optDouble("resto", 0); if (x != null && x >= POCHI && y < POCHI && y > 0) r.add(bobina(b)); } return r;
    }
}
