package it.magazzino.ponte;

import java.util.Locale;
import org.json.*;

/** Decide che cosa dire a chi sta davanti alla stampante. Nel dubbio non dice mai che si puo' spegnere. */
final class Monitor {
    static final double FREDDO = 50; // gradi dell'ugello
    static final int PROVE = 10;     // letture dei grammi prima di lasciar fare al Mac

    enum Stato { FERMO, STAMPA, ATTESA, ATTENZIONE, OK }
    final Stato stato; final String titolo, testo; final boolean interrotta; // l'ultima stampa non e' arrivata in fondo
    private Monitor(Stato s, String t, String x) { this(s, t, x, false); }
    private Monitor(Stato s, String t, String x, boolean i) { stato = s; titolo = t; testo = x; interrotta = i; }

    static final String ASPETTA = "Non spegnere ancora", NON_VISTA = "Non ho visto la fine", CODICE = "La stampante non accetta il codice", RETE = "Telefono senza rete";
    /** In chat "qui" sarebbe Telegram: il codice della stampante si scrive solo nell'app. */
    static String perChat(String s) { return s.replace(", poi riscrivilo qui.", ". Riscrivilo nell'app, sul telefono vicino alla stampante. Non mandarlo in chat.").replace("Apri Impostazioni e riscrivi il codice di accesso.", "Riscrivi il codice di accesso nell'app, sul telefono vicino alla stampante. Non mandarlo in chat."); }
    /** Se la stampante non risponde per un motivo che si conosce, il titolo dice quello e non da' la colpa alla stampante. */
    Monitor conCausa(String causa, boolean inCorso) {
        if (causa.isEmpty()) return this; String x = causa.equals(CODICE) ? "Leggilo sulla stampante, in Impostazioni, LAN Only Mode, Access Code, poi riscrivilo qui." : "Accendi l'hotspot di questo telefono o collega il Wi-Fi.";
        return new Monitor(Stato.ATTENZIONE, causa, x + (inCorso ? " Non spegnere la stampante: la stampa può essere in corso." : ""));
    }

    // ---- "Interrotta al 32%" resta in vista per qualche minuto da quando si puo' spegnere, poi basta lo storico

    static final long RESTA = 5 * 60000L;
    /** x = {id, da, tolta}: di quale stampa si sta contando e da quando. Si conserva, cosi' ne' un riavvio ne' la stampante spenta fanno ricominciare il conto. */
    static JSONObject conta(JSONObject x, String id, long ora) {
        try {
            if (!x.optString("id").equals(id)) return new JSONObject().put("id", id).put("da", ora);
            if (!x.optBoolean("tolta") && ora < x.optLong("da")) return new JSONObject().put("id", id).put("da", ora); // orologio tornato indietro
            return x.optBoolean("tolta") || !passata(x, id, ora) ? x : new JSONObject(x.toString()).put("tolta", true);
        } catch (JSONException e) { return x; }
    }
    static boolean passata(JSONObject x, String id, long ora) { return !id.isEmpty() && x.optString("id").equals(id) && (x.optBoolean("tolta") || x.optLong("da") > 0 && ora - x.optLong("da") >= RESTA); }
    Monitor senzaInterrotta(boolean passata) { return interrotta && passata ? new Monitor(Stato.FERMO, "Stampante pronta", "Nessuna stampa da salvare.") : this; }

    static final String INSUFFICIENTE = "Il filamento potrebbe non bastare";
    /** Durante la stampa la mancanza di filamento conta piu' di "Stampa in corso"; una pausa resta in primo piano. */
    Monitor conFilamento(String scarsa) { return scarsa == null || stato != Stato.STAMPA ? this : new Monitor(Stato.ATTENZIONE, INSUFFICIENTE, scarsa); }

    /** Confronta i grammi previsti con la bobina che verra' scalata (stessa scelta di scala-grammi.mjs). null = basta, o non si puo' sapere. */
    static String scarsa(JSONObject slice, JSONArray magazzino, java.util.function.Function<JSONObject, String> nome) {
        JSONArray f = slice == null ? null : slice.optJSONArray("filamenti"); if (f == null) return null;
        for (int i = 0; i < f.length(); i++) {
            JSONObject x = f.optJSONObject(i), b; String n = nome.apply(x); double g = serve(slice, i); b = montata(x, magazzino, nome, g);
            if (b != null && b.optDouble("resto") < g) return String.format(Locale.ITALY, "Servono %.0f g di %s, sulla bobina %s ne risultano %.0f.", Math.ceil(g), n, b.optString("id"), Math.floor(b.optDouble("resto")));
        }
        return null;
    }

    /** Grammi che la bobina di partenza deve avere: tutta la stampa, o il primo tratto se c'e' una pausa, perche' dopo la bobina puo' cambiare. */
    static double serve(JSONObject slice, int i) {
        JSONArray f = slice.optJSONArray("filamenti"); JSONObject t = slice.optJSONObject("taglio"); JSONArray p = t == null ? null : t.optJSONArray("pause"); double g = f.optJSONObject(i).optDouble("g", 0);
        if (f.length() != 1 || p == null || p.length() == 0 || !(t.optDouble("mm", 0) > 0)) return g;
        try { JSONArray r = Domande.tratti(t, g, 100); if (r != null) return r.getJSONObject(0).getDouble("g"); } catch (JSONException ignored) { } return g * p.optJSONObject(0).optDouble("mm", 0) / t.optDouble("mm");
    }
    /** Bobina che il dispositivo scalera' per questo filamento (stessa scelta di scala-grammi.mjs): fra quelle uguali la piu' vuota gia' iniziata che basta per tutto; se nessuna basta, quella con piu' peso. */
    static JSONObject montata(JSONObject x, JSONArray magazzino, java.util.function.Function<JSONObject, String> nome, double serve) {
        JSONObject b = null, piena = null; String n = nome.apply(x);
        for (int j = 0; j < magazzino.length(); j++) {
            JSONObject y = magazzino.optJSONObject(j); double r = y.optDouble("resto", 0); if (r <= 0 || !y.optString("nome").equals(n) || !y.optString("colore").equalsIgnoreCase(x.optString("colore"))) continue;
            if (piena == null || r > piena.optDouble("resto")) piena = y;
            if (r < y.optDouble("totale", 1000) && r >= serve && (b == null || r < b.optDouble("resto"))) b = y;
        }
        return b != null ? b : piena;
    }

    /** I dati sono al sicuro se il telefono ha grammi e tratti, oppure se il Mac ha gia' chiuso la stampa. */
    static boolean alSicuro(JSONObject e) {
        if (e.optJSONObject("esito") != null) return true;
        JSONObject s = e.optJSONObject("slice"); return s != null && s.optJSONArray("filamenti") != null && s.optJSONObject("taglio") != null;
    }

    /** @param vivo stato ricevuto dalla A1 con questo collegamento, @param memoria del Tracciatore, @param ultime stampe registrate, la piu' recente per prima */
    static Monitor valuta(JSONObject vivo, boolean collegata, JSONObject memoria, JSONArray ultime) {
        JSONObject e = ultime.optJSONObject(0), insicura = null;
        for (int i = 0; i < ultime.length() && i < 5; i++) { JSONObject x = ultime.optJSONObject(i); if (!alSicuro(x)) insicura = x; }
        boolean inCorso = memoria.has("corrente"), sospesa = memoria.has("sospetta");
        String s = vivo.optString("gcode_state");
        if (!collegata || s.isEmpty()) {
            if (inCorso) return new Monitor(Stato.ATTENZIONE, "Non spegnere la stampante", "Ho perso il collegamento durante la stampa. Mi ricollego da solo.");
            if (sospesa || insicura != null) return new Monitor(Stato.ATTENZIONE, "Tieni accesa la stampante", "Devo ancora leggere i grammi dell'ultima stampa.");
            return new Monitor(Stato.FERMO, "Stampante spenta o non raggiungibile", e == null ? "Nessuna stampa in attesa." : "L'ultima stampa è salvata.");
        }
        if (Tracciatore.ATTIVI.contains(s)) return s.equals("PAUSE")
                ? new Monitor(Stato.ATTENZIONE, "Stampa in pausa", "Controlla la stampante: può servire il cambio bobina.")
                : new Monitor(Stato.STAMPA, "Stampa in corso", "Non spegnere la stampante.");
        if (inCorso || sospesa) return new Monitor(Stato.ATTESA, ASPETTA, "Controllo la stampa.");
        if (insicura != null) return insicura.optInt("letture") >= PROVE
                ? new Monitor(Stato.ATTENZIONE, "Grammi non letti", "Lascia accesa la stampante: ci prova il dispositivo appena è raggiungibile.")
                : new Monitor(Stato.ATTESA, ASPETTA, "Sto salvando i grammi.");
        double t = vivo.optDouble("nozzle_temper", Double.NaN);
        boolean freddo = t < FREDDO && vivo.optDouble("nozzle_target_temper", 0) < FREDDO;
        if (e == null) return new Monitor(Stato.FERMO, "Stampante pronta", "Nessuna stampa da salvare.");
        if (e.optString("stato").equals("failed")) return new Monitor(freddo ? Stato.OK : Stato.ATTESA, "Interrotta al " + e.optInt("percento") + "%", freddo ? "Grammi salvati. Puoi spegnere la stampante." : "Grammi salvati. Aspetta a spegnere: l'ugello è ancora caldo.", true);
        if (!freddo) return new Monitor(Stato.ATTESA, ASPETTA, Double.isNaN(t) ? "Attendo la temperatura dell'ugello." : String.format(Locale.ITALY, "Ugello a %.0f °C, si può sotto i %.0f °C.", t, FREDDO));
        if (e.optString("stato").equals("incerta")) return new Monitor(Stato.OK, NON_VISTA, "Controlla il pezzo. Puoi spegnere la stampante.");
        return new Monitor(Stato.OK, "Salvata, puoi spegnere la stampante", "Grammi conservati e ugello freddo.");
    }
}
