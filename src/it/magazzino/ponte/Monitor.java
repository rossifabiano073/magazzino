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
                ? new Monitor(Stato.ATTENZIONE, "Grammi non letti", "Lascia accesa la stampante: ci prova il Mac appena è raggiungibile.")
                : new Monitor(Stato.ATTESA, "Leggo i grammi", "Non spegnere ancora la stampante.");
        double t = vivo.optDouble("nozzle_temper", Double.NaN);
        boolean freddo = t < FREDDO && vivo.optDouble("nozzle_target_temper", 0) < FREDDO;
        if (e == null) return new Monitor(Stato.FERMO, "Stampante pronta", "Nessuna stampa da salvare.");
        if (!freddo) return new Monitor(Stato.ATTESA, "Salvata, aspetta il raffreddamento", Double.isNaN(t) ? "Attendo la temperatura dell'ugello." : String.format(Locale.ITALY, "Ugello a %.0f °C: si può spegnere sotto i %.0f °C.", t, FREDDO));
        return new Monitor(Stato.OK, "Salvata, puoi spegnere la stampante", "Grammi conservati e ugello freddo.");
    }
}
