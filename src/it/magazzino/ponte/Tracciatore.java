package it.magazzino.ponte;

import java.time.Instant;
import java.util.*;
import org.json.*;

/** Dallo stato della stampante ricava le stampe finite. Lo stato si conserva fra un avvio e l'altro. */
final class Tracciatore {
    static final Set<String> ATTIVI = new HashSet<>(Arrays.asList("PREPARE", "SLICING", "RUNNING", "PAUSE"));
    /** Appena inviata una stampa, la A1 mostra per qualche secondo il nome nuovo ancora con lo stato "finita" di quella prima. */
    private static final long CONFERMA = 3 * 60;
    private JSONObject st = new JSONObject();
    private final JSONObject mem; // corrente: stampa in corso; ultima: ultima gia' registrata; sospetta: finita senza averla mai vista, da confermare
    private boolean ricollegata = true;

    Tracciatore(JSONObject memoria) { mem = memoria; }
    JSONObject memoria() { return mem; }
    void collegata() { st = new JSONObject(); ricollegata = true; }
    boolean inStampa() { return ATTIVI.contains(st.optString("gcode_state")); }
    JSONObject stato() { return st; }

    /** Restituisce le stampe concluse con questo messaggio (di solito nessuna). */
    List<JSONObject> aggiorna(JSONObject p, Instant ora) throws JSONException {
        List<JSONObject> r = new ArrayList<>();
        for (Iterator<String> i = p.keys(); i.hasNext(); ) { String k = i.next(); st.put(k, p.get(k)); }
        // Dopo un collegamento serve lo stato completo: i messaggi parziali non bastano.
        if (!st.has("gcode_state") || !st.has("subtask_name") || !st.has("task_id")) return r;
        String s = st.optString("gcode_state"), nome = st.optString("subtask_name");
        if (nome.isEmpty()) nome = Slice.base(st.optString("gcode_file"));
        String chiave = st.optString("task_id") + "|" + st.optString("subtask_id") + "|" + nome;
        JSONObject c = mem.optJSONObject("corrente");
        boolean ripresa = ricollegata; ricollegata = false;

        JSONObject x = mem.optJSONObject("sospetta");

        if (ATTIVI.contains(s)) {
            if (nome.isEmpty()) { ricollegata = ripresa; return r; }
            // Stessa stampa: stava solo per cominciare. Un'altra: quella sospetta era finita davvero.
            if (x != null) { if (!x.optString("chiave").equals(chiave)) r.add(persa(x, x.optString("esito"))); mem.remove("sospetta"); }
            if (c != null && !c.optString("chiave").equals(chiave)) { r.add(evento(c, "incerta", ora, true)); c = null; }
            if (c == null) c = new JSONObject().put("chiave", chiave).put("nome", nome).put("inizio", ripresa ? JSONObject.NULL : ora.toString()).put("percento", 0);
            if (!st.optString("gcode_file").isEmpty()) c.put("gcode", st.optString("gcode_file"));
            // All'inizio la stampante riporta ancora la percentuale della stampa prima.
            if (s.equals("RUNNING") || s.equals("PAUSE")) c.put("percento", percento());
            mem.put("corrente", c);
        } else if (s.equals("FINISH") || s.equals("FAILED")) {
            if (nome.isEmpty() && c == null) { ricollegata = ripresa; return r; }
            String esito = s.equals("FINISH") ? "completed" : "failed";
            if (c != null && (c.optString("chiave").equals(chiave) || nome.isEmpty())) { r.add(evento(c, esito, ora, ripresa)); chiave = c.optString("chiave"); }
            else {
                if (c != null) r.add(evento(c, "incerta", ora, true));
                // Mai vista: si recupera, tranne al primo avvio (e' una stampa vecchia).
                if (mem.has("ultima") && !mem.optString("ultima").equals(chiave)) {
                    if (x != null && !x.optString("chiave").equals(chiave)) { r.add(persa(x, x.optString("esito"))); x = null; }
                    if (x == null) x = new JSONObject().put("chiave", chiave).put("nome", nome).put("dal", ora.toString());
                    x.put("esito", esito).put("percento", percento()).put("gcode", st.optString("gcode_file"));
                    mem.remove("corrente");
                    if (Instant.parse(x.optString("dal")).plusSeconds(CONFERMA).isAfter(ora)) { mem.put("sospetta", x); return r; }
                    r.add(persa(x, esito));
                }
            }
            mem.remove("sospetta");
            mem.remove("corrente"); mem.put("ultima", chiave);
        } else if (s.equals("IDLE")) {
            if (x != null) { r.add(persa(x, "incerta")); mem.remove("sospetta"); mem.put("ultima", x.optString("chiave")); }
            if (c != null) { r.add(evento(c, ripresa ? "incerta" : "failed", ora, ripresa)); mem.remove("corrente"); mem.put("ultima", c.optString("chiave")); }
            else if (!mem.has("ultima")) mem.put("ultima", "");
        }
        return r;
    }

    private int percento() { return Math.max(0, Math.min(100, st.optInt("mc_percent"))); }

    private static JSONObject persa(JSONObject x, String stato) throws JSONException { return evento(x, stato, Instant.parse(x.optString("dal")), true); }

    private static JSONObject evento(JSONObject c, String stato, Instant ora, boolean recuperata) throws JSONException {
        // Numero di lavoro della A1: uguale per tutti i telefoni che vedono la stessa stampa. Con la microSD vale 0 e non distingue nulla.
        String[] k = c.optString("chiave").split("\\|", 3); boolean lavoro = k.length == 3 && !k[0].isEmpty() && !k[0].equals("0");
        return new JSONObject().put("lavoro", lavoro ? k[0] + "|" + k[1] : JSONObject.NULL).put("id", UUID.randomUUID().toString()).put("nome", c.optString("nome")).put("gcode", c.optString("gcode"))
                .put("stato", stato).put("inizio", c.isNull("inizio") ? JSONObject.NULL : c.get("inizio")).put("fine", ora.toString())
                .put("recuperata", recuperata).put("percento", stato.equals("completed") ? 100 : c.optInt("percento")).put("slice", JSONObject.NULL);
    }
}
