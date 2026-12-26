package it.magazzino.ponte;

import java.io.IOException;
import java.util.function.Consumer;
import org.json.*;

/** Una domanda al dispositivo fatta dalla schermata, con la risposta. La stessa richiesta rimandata vale una volta sola. */
final class Chiamata {
    interface Invio { String manda(String metodo, String indirizzo, String corpo) throws IOException; }
    final String indirizzo; private final JSONObject corpo; private final Consumer<Chiamata> fine;
    /** Risposta, o null: allora il perche' e' in motivo. */
    volatile JSONObject risposta; volatile String motivo = "";

    Chiamata(String indirizzo, JSONObject corpo, Consumer<Chiamata> fine) { this.indirizzo = indirizzo; this.corpo = corpo; this.fine = fine; }

    void esegui(Invio via, long pausa) throws InterruptedException {
        try {
            for (int i = 0; i < 3 && risposta == null; i++) {
                if (i > 0) Thread.sleep(pausa);
                try { risposta = new JSONObject(via.manda(corpo == null ? "GET" : "POST", indirizzo, corpo == null ? null : corpo.toString())); motivo = ""; }
                catch (Rete.Rifiutata e) { if (e.codice != 503) { motivo = e.codice == 404 ? "La parte sul dispositivo va aggiornata." : "Il dispositivo non ha accettato la richiesta."; return; } motivo = "Il magazzino è occupato. Riprova fra poco."; }
                catch (IOException | JSONException e) { motivo = "Il dispositivo non risponde."; }
            }
        } finally { fine.accept(this); }
    }
}
