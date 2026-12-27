package it.magazzino.ponte;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import org.json.*;

/** Che cosa scrivere durante la stampa: di solito in grande c'e' il tempo che manca, ma se serve qualcuno in grande c'e' lo stato. */
final class Quadro {
    private static final long MIN = 60000L, MEZZORA = 30 * MIN;
    final boolean pausa, vecchio, male; final String titolo, dettaglio, grande, percento, sotto; final int avanzamento;
    private Quadro(boolean pausa, boolean vecchio, boolean male, String titolo, String dettaglio, String grande, int pc, String sotto) { this.pausa = pausa; this.vecchio = vecchio; this.male = male; this.titolo = titolo; this.dettaglio = dettaglio; this.grande = grande; avanzamento = Math.max(0, pc); percento = pc < 0 ? "" : pc + "%"; this.sotto = sotto; }

    /**
     * La vista della stampa si mostra da quando la stampante prepara a quando finisce. Se il collegamento cade a meta' restano gli ultimi dati
     * fino a mezz'ora dopo la fine prevista (due ore se era in pausa o in preparazione): poi non dicono piu' nulla e torna la vista generale.
     */
    static boolean inStampa(JSONObject vivo, boolean collegata, boolean inCorso, JSONObject ultimo, long quando, long ora) {
        String s = vivo.optString("gcode_state"); if (collegata && !s.isEmpty()) return Tracciatore.ATTIVI.contains(s);
        if (!inCorso || ultimo == null) return false; int min = ultimo.optInt("mc_remaining_time");
        return ora - quando < (ultimo.optString("gcode_state").equals("RUNNING") && min > 0 ? min * MIN + MEZZORA : 4 * MEZZORA);
    }

    /** Dalle 22 alle 7 lo schermo si abbassa e la pausa avvisa solo su Telegram. */
    /** Quanto manca alle 7, l'ora in cui finisce la notte. Conta anche il cambio dell'ora. */
    static long allaMattina(java.time.ZonedDateTime t) { java.time.ZonedDateTime m = t.toLocalDate().atTime(7, 0).atZone(t.getZone()); if (!m.isAfter(t)) m = t.toLocalDate().plusDays(1).atTime(7, 0).atZone(t.getZone()); return java.time.Duration.between(t, m).toMillis(); }
    static boolean notte(LocalTime t) { return t.getHour() >= 22 || t.getHour() < 7; }

    /** @param v ultimo stato ricevuto, @param quando l'ho ricevuto, @param causa del collegamento caduto, @param scarsa avviso sul filamento o null, @param daFare in pausa, @param pausaDa inizio della pausa, 0 se non l'ho vista cominciare */
    static Quadro fai(JSONObject v, boolean collegata, long quando, long ora, String causa, String scarsa, String daFare, long pausaDa, ZoneId zona) {
        String s = v.optString("gcode_state"), nome = v.optString("subtask_name"); int min = v.optInt("mc_remaining_time"), pc = Math.max(0, Math.min(100, v.optInt("mc_percent"))); boolean corre = s.equals("RUNNING"), pausa = s.equals("PAUSE");
        DateTimeFormatter f = DateTimeFormatter.ofPattern("HH:mm").withZone(zona); Instant fine = Instant.ofEpochMilli((collegata ? ora : quando) + min * MIN);
        String tempo = min > 0 ? durata(min) : corre ? pc + "%" : "In preparazione";
        boolean passata = fine.toEpochMilli() < ora; String perso = "scollegata dalle " + f.format(Instant.ofEpochMilli(quando)); // i minuti che mancavano invecchiano, l'ora di fine no
        if (!collegata) return new Quadro(false, true, true, causa.isEmpty() ? "Stampante " + perso : causa, (causa.isEmpty() ? "" : "S" + perso.substring(1) + ". ") + "Non spegnere la stampante. " + (causa.equals(Monitor.CODICE) ? "Apri Impostazioni e riscrivi il codice di accesso." : causa.equals(Monitor.RETE) ? "Accendi l'hotspot o collega il Wi-Fi." : "Mi ricollego da solo."),
                pausa ? "In pausa" : !corre ? "In preparazione" : min <= 0 ? tempo : passata ? "Forse finita" : "Fine alle " + f.format(fine), corre || pausa ? pc : -1, corre && min > 0 && passata ? "Doveva finire alle " + f.format(fine) : "");
        if (pausa) { long da = (ora - pausaDa) / MIN; return new Quadro(true, false, true, nome.isEmpty() ? "Stampa in pausa" : nome, daFare, "In pausa", pc, (pausaDa <= 0 ? "" : da < 1 ? "Ferma da poco" : "Ferma da " + durata((int) da)) + (min > 0 ? (pausaDa <= 0 ? "Poi ancora " : "\nPoi ancora ") + durata(min) : "")); }
        if (!corre) return new Quadro(false, false, false, "Sta per cominciare", nome, "In preparazione", -1, "");
        return new Quadro(false, false, scarsa != null, scarsa == null ? "In stampa" : Monitor.INSUFFICIENTE, scarsa == null ? nome : scarsa, tempo, pc, min > 0 ? "Finisce alle " + f.format(fine) : "");
    }
    /** Sotto il tempo in grande: dice che e' quello che manca. Vuoto se in grande c'e' altro. */
    String rimane() { return pausa || vecchio || !grande.endsWith(" min") ? "" : grande.equals("1 min") ? "rimanente" : "rimanenti"; }
    /** "Strato 9 di 12", vuoto se non si sta stampando o la stampante non lo dice. */
    static String strato(JSONObject v) { int n = v.optInt("total_layer_num"); return v.optString("gcode_state").equals("RUNNING") && n > 0 ? "Strato " + Math.min(n, v.optInt("layer_num")) + " di " + n : ""; }
    static String durata(int min) { return (min >= 60 ? min / 60 + " h " : "") + min % 60 + " min"; }

    // ---- Pausa e bobina in uso

    private static JSONArray pause(JSONObject slice) { JSONObject t = slice == null ? null : slice.optJSONObject("taglio"); JSONArray p = t == null ? null : t.optJSONArray("pause"); return p == null ? new JSONArray() : p; }
    /** Pausa scritta nel file in cui la stampante si trova adesso, o null: allora l'ha messa qualcuno, oppure c'e' un problema. */
    private static JSONObject prevista(JSONObject slice, int pc) {
        JSONObject m = null; int meglio = 2; JSONArray p = pause(slice);
        for (int i = 0; i < p.length(); i++) { JSONObject x = p.optJSONObject(i); int d = Math.abs(x.optInt("pc", -9) - pc); if (d < meglio) { meglio = d; m = x; } } return m;
    }
    /** Colore che il file chiede dopo una pausa, vuoto se non lo dice o se e' lo stesso della prima bobina. */
    private static String colore(JSONObject slice, JSONObject p) {
        JSONArray f = slice.optJSONArray("filamenti"); String c = p.optString("colore"), primo = f == null || f.length() == 0 ? "" : f.optJSONObject(0).optString("colore"); return c.equalsIgnoreCase(primo) ? "" : c;
    }
    /** Colori del file dal basso in alto, uno per strato del vaso: cambiano dove c'e' una pausa che li cambia. Vuoti se il file non e' stato letto. */
    static String[] colori(JSONObject slice, int strati) {
        String[] r = new String[strati]; JSONArray f = slice == null ? null : slice.optJSONArray("filamenti"), p = pause(slice); String c = f == null || f.length() == 0 ? "" : f.optJSONObject(0).optString("colore");
        for (int i = 0; i < strati; i++) { String x = c; int m = -1; for (int j = 0; j < p.length(); j++) { JSONObject y = p.optJSONObject(j); int pc = y.optInt("pc", 101); if (pc <= i * 100 / strati && pc > m && !y.optString("colore").isEmpty()) { m = pc; x = y.optString("colore"); } } r[i] = x; }
        return r;
    }
    /** L'unico filamento di quel colore in magazzino, null se manca o se ce n'e' piu' d'uno: meglio non dirlo che sbagliare. */
    private static JSONObject conColore(JSONArray magazzino, String colore) {
        JSONObject m = null; if (colore.isEmpty()) return null;
        for (int i = 0; i < magazzino.length(); i++) { JSONObject x = magazzino.optJSONObject(i); if (x.optDouble("resto", 0) <= 0 || !x.optString("colore").equalsIgnoreCase(colore)) continue; if (m != null && !m.optString("nome").equals(x.optString("nome"))) return null; m = x; } return m;
    }
    /** Solo il suggerimento generale: quale bobina montare non lo dice mai. */
    static String daFare(JSONObject slice, int pc) { return prevista(slice, pc) == null ? "Guarda la stampante: aspetta un tuo intervento." : "Pausa prevista: cambia la bobina se serve, poi tocca Riprendi."; }
    /** Bobina che dovrebbe essere montata adesso, con una nota sui grammi, o null se non si puo' sapere o se e' ferma al cambio. */
    static JSONObject bobina(JSONObject slice, JSONObject vivo, JSONArray magazzino, Function<JSONObject, String> nome) throws JSONException {
        JSONArray f = slice == null ? null : slice.optJSONArray("filamenti"), p = pause(slice); if (f == null || f.length() != 1 || slice.optJSONObject("taglio") == null) return null; JSONObject x = f.optJSONObject(0), passata = null; int pc = vivo.optInt("mc_percent"); boolean pausa = vivo.optString("gcode_state").equals("PAUSE");
        for (int i = 0; i < p.length(); i++) { int q = p.optJSONObject(i).optInt("pc"); if (q < pc || q == pc && pausa) passata = p.optJSONObject(i); }
        if (passata == null) { JSONObject b = Monitor.montata(x, magazzino, nome, Monitor.serve(slice, 0)); if (b == null) return null; double dopo = b.optDouble("resto") - x.optDouble("g"); return new JSONObject(b.toString()).put("nota", p.length() > 0 || dopo < 0 ? "" : String.format(Locale.ITALY, "a fine stampa %.0f g", dopo)); }
        if (pausa && prevista(slice, pc) != null) return null; // quale montare lo decide chi stampa
        JSONObject b = conColore(magazzino, colore(slice, passata)); return b == null ? null : new JSONObject(b.toString()).put("nota", "");
    }
}
