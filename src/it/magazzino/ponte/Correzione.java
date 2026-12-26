package it.magazzino.ponte;

import java.io.IOException;
import java.util.*;
import org.json.*;

/** Correzione a mano dei grammi di una bobina. Parte dopo qualche secondo, cosi' si puo' annullare, e risulta salvata solo quando lo dice il dispositivo. */
final class Correzione {
    enum Stato { ATTESA, INVIO, SALVATA, CAMBIATA, NON_SALVATA }
    /** Manda la richiesta al dispositivo e ne riporta la risposta. */
    interface Invio { JSONObject manda(JSONObject corpo) throws IOException, JSONException; }

    static final long RIPENSAMENTO = 10000;
    private final String richiesta = UUID.randomUUID().toString();
    final String bobina, nome; final double visto, nuovo; final long dopo;
    private Stato stato = Stato.ATTESA; private String motivo = ""; private double ora; private boolean riprovabile;

    /** @param visto peso che si leggeva mentre si correggeva, @param attesa millisecondi per annullare */
    Correzione(String bobina, String nome, double visto, double nuovo, long attesa) { this.bobina = bobina; this.nome = nome; this.visto = due(visto); this.nuovo = due(nuovo); ora = this.visto; dopo = System.currentTimeMillis() + attesa; }

    synchronized Stato stato() { return stato; }
    synchronized String motivo() { return motivo; }
    synchronized boolean riprovabile() { return riprovabile; }
    /** Peso che la bobina ha adesso sul dispositivo, per quanto se ne sa. */
    synchronized double ora() { return ora; }
    /** Vero una volta sola: chi la prende la manda, e da quel momento non si annulla piu'. */
    synchronized boolean prendi() { if (stato != Stato.ATTESA && !(stato == Stato.NON_SALVATA && riprovabile)) return false; stato = Stato.INVIO; return true; }
    synchronized boolean annulla() { if (stato != Stato.ATTESA) return false; stato = Stato.NON_SALVATA; return true; }
    boolean inCorso() { Stato x = stato(); return x == Stato.ATTESA || x == Stato.INVIO; }

    /** Se la risposta si perde si rimanda la stessa richiesta: il dispositivo la conta una volta sola. */
    void manda(Invio via, long pausa) throws InterruptedException {
        for (int i = 0; i < 3; i++) {
            if (i > 0) Thread.sleep(pausa);
            try {
                JSONObject r = via.manda(new JSONObject().put("id", richiesta).put("bobina", bobina).put("visto", visto).put("nuovo", nuovo));
                switch (r.optString("esito")) {
                    case "salvata": chiudi(Stato.SALVATA, "", r.optDouble("grammi", nuovo), false); return;
                    case "cambiata": chiudi(Stato.CAMBIATA, "", r.optDouble("grammi", visto), false); return;
                    case "troppo": chiudi(Stato.NON_SALVATA, "Questa bobina ne contiene al massimo " + g(r.optDouble("massimo", 1000)) + ".", visto, false); return;
                    case "sconosciuta": chiudi(Stato.NON_SALVATA, "Il dispositivo non trova più questa bobina.", visto, false); return;
                    default: chiudi(Stato.NON_SALVATA, "Il dispositivo ha dato una risposta che non capisco.", visto, true); return;
                }
            } catch (Rete.Rifiutata e) { if (e.codice != 503) { chiudi(Stato.NON_SALVATA, e.codice == 404 ? "La parte sul dispositivo va aggiornata." : "Il dispositivo non ha accettato la correzione.", visto, false); return; }
            } catch (IOException | JSONException ignored) { }
        }
        chiudi(Stato.NON_SALVATA, "Il dispositivo non risponde.", visto, true);
    }
    private synchronized void chiudi(Stato s, String m, double grammi, boolean ancora) { stato = s; motivo = m; ora = grammi; riprovabile = ancora; }

    // ---- Numeri scritti a mano

    static double due(double x) { return Math.round(x * 100) / 100.0; }
    /** Grammi come li scriverebbe una persona: 150 g, 168,16 g. */
    static String g(double x) { return n(x) + " g"; }
    static String n(double x) { return new java.text.DecimalFormat("0.##", new java.text.DecimalFormatSymbols(Locale.ITALY)).format(due(x)); }
    /** Con la virgola o con il punto, al massimo due decimali. NaN se non e' un numero. */
    static double leggi(String s) { s = s.trim().replace(',', '.'); return s.matches("\\d{1,5}(\\.\\d{0,2})?|\\.\\d{1,2}") ? Double.parseDouble(s) : Double.NaN; }
    /** Aggiunge un tasto a quello che c'e' scritto: "<" cancella. I tasti che non portano a un numero non fanno nulla. */
    static String tasto(String s, String t) {
        if (t.equals("<")) return s.isEmpty() ? s : s.substring(0, s.length() - 1);
        if (t.equals(",")) return s.contains(",") ? s : (s.isEmpty() ? "0" : s) + ",";
        String x = s.equals("0") ? t : s + t; return Double.isNaN(leggi(x)) ? s : x;
    }
    /** Perche' questo peso non va bene, o null. */
    static String errore(double x, double visto, double totale) {
        if (Double.isNaN(x)) return "Scrivi quanti grammi restano.";
        if (x < 0) return "Con la bobina vuota pesa più di tutto insieme: ricontrolla i due pesi.";
        if (due(x) > due(totale)) return "Questa bobina ne contiene al massimo " + g(totale) + ".";
        return due(x) == due(visto) ? "È già " + g(visto) + ": non c'è nulla da correggere." : null;
    }
    static String riepilogo(double da, double a) { return "Da " + g(da) + " a " + g(a); }
    /** "PLA Basic Bianco giada, 72KZ": il codice da solo non fa accorgere di aver toccato la bobina sbagliata. */
    String chi() { return nome.isEmpty() ? bobina : nome + ", " + bobina; }
    String cambio() { return chi() + ": da " + g(visto) + " a " + g(nuovo); }
}
