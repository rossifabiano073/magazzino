package it.magazzino.ponte;

import java.util.Locale;
import org.json.*;

/** Decide che cosa dire a chi sta davanti alla stampante. Nel dubbio non dice mai che si puo' spegnere. */
final class Monitor {
    static final double FREDDO = 50; // gradi dell'ugello
    static final int PROVE = 10;     // letture dei grammi prima di lasciar fare al Mac

    enum Stato { FERMO, STAMPA, ATTESA, ATTENZIONE, OK }
    final Stato stato; final String titolo, testo;
    private Monitor(Stato s, String t, String x) { stato = s; titolo = t; testo = x; }

    static final String INSUFFICIENTE = "Il filamento potrebbe non bastare";
    /** Durante la stampa la mancanza di filamento conta piu' di "Stampa in corso"; una pausa resta in primo piano. */
    Monitor conFilamento(String scarsa) { return scarsa == null || stato != Stato.STAMPA ? this : new Monitor(Stato.ATTENZIONE, INSUFFICIENTE, scarsa + " Non spegnere la stampante."); }

    /** Confronta i grammi previsti con la bobina che verra' scalata (stessa scelta di scala-grammi.mjs). null = basta, o non si puo' sapere. */
    static String scarsa(JSONObject slice, JSONArray magazzino, java.util.function.Function<JSONObject, String> nome) {
        JSONArray f = slice == null ? null : slice.optJSONArray("filamenti"); if (f == null) return null;
        JSONObject t = slice.optJSONObject("taglio"); JSONArray pause = t == null ? null : t.optJSONArray("pause"); boolean conPausa = f.length() == 1 && pause != null && pause.length() > 0 && t.optDouble("mm", 0) > 0;
        for (int i = 0; i < f.length(); i++) {
            JSONObject x = f.optJSONObject(i), b = null; String n = nome.apply(x); double g = x.optDouble("g", 0); if (conPausa) g *= pause.optJSONObject(0).optDouble("mm", 0) / t.optDouble("mm"); // dopo la pausa la bobina puo' cambiare
            for (int j = 0; j < magazzino.length(); j++) {
                JSONObject y = magazzino.optJSONObject(j); double r = y.optDouble("resto", 0); if (r <= 0 || !y.optString("nome").equals(n) || !y.optString("colore").equalsIgnoreCase(x.optString("colore"))) continue;
                boolean iniziata = r < y.optDouble("totale", 1000), gia = b != null && b.optDouble("resto") < b.optDouble("totale", 1000);
                if (b == null || iniziata && (!gia || r < b.optDouble("resto"))) b = y;
            }
            if (b != null && b.optDouble("resto") < g) return String.format(Locale.ITALY, "Servono %.0f g di %s, sulla bobina %s ne risultano %.0f.", Math.ceil(g), n, b.optString("id"), Math.floor(b.optDouble("resto")));
        }
        return null;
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
        if (inCorso || sospesa) return new Monitor(Stato.ATTESA, "Controllo la stampa", "Non spegnere ancora la stampante.");
        if (insicura != null) return insicura.optInt("letture") >= PROVE
                ? new Monitor(Stato.ATTENZIONE, "Grammi non letti", "Lascia accesa la stampante: ci prova il dispositivo appena è raggiungibile.")
                : new Monitor(Stato.ATTESA, "Leggo i grammi", "Non spegnere ancora la stampante.");
        double t = vivo.optDouble("nozzle_temper", Double.NaN);
        boolean freddo = t < FREDDO && vivo.optDouble("nozzle_target_temper", 0) < FREDDO;
        if (e == null) return new Monitor(Stato.FERMO, "Stampante pronta", "Nessuna stampa da salvare.");
        if (!freddo) return new Monitor(Stato.ATTESA, "Salvata, aspetta il raffreddamento", Double.isNaN(t) ? "Attendo la temperatura dell'ugello." : String.format(Locale.ITALY, "Ugello a %.0f °C: si può spegnere sotto i %.0f °C.", t, FREDDO));
        return new Monitor(Stato.OK, "Salvata, puoi spegnere la stampante", "Grammi conservati e ugello freddo.");
    }
}
