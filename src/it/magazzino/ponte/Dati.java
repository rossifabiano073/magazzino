package it.magazzino.ponte;

import android.content.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Impostazioni, coda delle stampe da consegnare e ultime stampe. Tutto resta nell'area privata dell'app. */
final class Dati {
    private static final long DA_SOLO = 10000;

    static final String CONSEGNATA = "Consegnata al dispositivo", DA_TOGLIERE = "Grammi da togliere: aspetto il dispositivo";
    private static Dati uno;
    static synchronized Dati di(Context c) { if (uno == null) uno = new Dati(c.getApplicationContext()); return uno; }

    volatile JSONObject conf;
    final File coda, temp;
    private final File memoria, collegamento;
    /** Ultimo stato ricevuto dalla A1, per il cruscotto. */
    volatile JSONObject vivo = new JSONObject();
    /** Ultimo stato visto mentre stampava, con l'ora: resta in grigio se il collegamento cade. */
    volatile JSONObject ultimoVivo; volatile long ultimoVivoOra;
    /** Perche' la stampante non risponde, se si conosce: Monitor.CODICE, Monitor.RETE o vuoto. */
    volatile String causa = "";
    volatile String esitoAbbina = "", esitoProva = "";
    /** Versione piu' nuova trovata su GitHub, o null. */
    volatile JSONObject nuova; volatile boolean aggiorno; volatile String ultima = "";
    /** Comando in attesa di conferma, e motivo dell'ultimo non riuscito. */
    volatile Comandi comando; volatile String esitoComando = "";
    private final SharedPreferences p;
    final Domande registro; final Telegram telegram; volatile String esitoTelegram = "";
    /** Da quando Telegram da' errore (orologio di sistema), 0 se funziona. Un intoppo breve non si dice. */
    volatile long telegramGiuDa; static final long ZITTO = 10 * 60000L;
    boolean telegramMuto() { long da = telegramGiuDa; return da > 0 && telegram.abbinato() && android.os.SystemClock.elapsedRealtime() - da >= ZITTO; }
    volatile String statoA1 = "In attesa della rete", statoMac = "Non ancora contattato";
    volatile boolean okA1, okMac;

    private Dati(Context c) {
        p = c.getSharedPreferences("dati", Context.MODE_PRIVATE); versione = Aggiorna.versione(c);
        coda = new File(c.getFilesDir(), "coda"); coda.mkdirs();
        temp = new File(c.getCacheDir(), "slice.3mf"); memoria = new File(c.getFilesDir(), "memoria.json");
        collegamento = new File(c.getFilesDir(), "collegamento.json"); JSONObject x = null;
        try { x = leggi(collegamento); } catch (IOException | JSONException e) {
            // Versione personale con i dati gia' dentro (compila.sh con config.json): quella pubblica non ne ha e chiede l'abbinamento.
            try (InputStream i = c.getAssets().open("config.json")) {
                ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[4096]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n);
                x = new JSONObject(o.toString("UTF-8")); scrivi(collegamento, x);
            } catch (IOException | JSONException ignored) { }
        }
        conf = x;
        registro = new Domande(p.getString("registro", "[]"), t -> p.edit().putString("registro", t).commit(), this::magazzino);
        telegram = new Telegram(Telegram.BASE, p.getString("telegram", "{}"), t -> p.edit().putString("telegram", t).commit(), registro);
        telegram.fonte = this::racconta;
        if (!p.contains("telefono")) p.edit().putString("telefono", UUID.randomUUID().toString()).commit();
    }

    boolean abbinata() { return conf != null; }
    void abbina(JSONObject c) throws IOException { scrivi(collegamento, c); conf = c; p.edit().remove("ipA1").remove("ipMac").commit(); }
    String telefono() { return p.getString("telefono", ""); }
    String a1(String k) { JSONObject c = conf; return c == null ? "" : c.optJSONObject("stampante").optString(k); }
    String mac(String k) { JSONObject c = conf; return c == null ? "" : c.optJSONObject("mac").optString(k); }
    int porta() { JSONObject c = conf; return c == null ? 3480 : c.optJSONObject("mac").optInt("porta", 3480); }
    /** Schermo acceso da solo durante la stampa: attivo se non lo si spegne. */
    boolean schermo() { return p.getBoolean("schermoStampa", true); }
    void schermo(boolean v) { p.edit().putBoolean("schermoStampa", v).commit(); }
    /** Vaso animato quando non si stampa: attivo se non lo si spegne. */
    boolean salvaschermo() { return p.getBoolean("salvaschermo", true); }
    void salvaschermo(boolean v) { p.edit().putBoolean("salvaschermo", v).commit(); }
    /** Di notte, quando non si stampa, lo schermo si lascia spegnere. Vale con il salvaschermo: senza, si spegne gia' da solo. */
    boolean notteSpenta() { return p.getBoolean("notteSpenta", true); }
    void notteSpenta(boolean v) { p.edit().putBoolean("notteSpenta", v).commit(); }
    boolean spegneOra() { return salvaschermo() && notteSpenta() && Quadro.notte(java.time.LocalTime.now()); }
    /** Lo schermo si e' riacceso da solo perche' e' finita la notte: si torna al vaso. */
    volatile long mattina = -DA_SOLO;
    boolean riposa(android.content.Context c) {
        android.content.Intent b = c.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
        return b != null && riposa(b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0, 100 * b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, 0) / Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)));
    }
    boolean riposa(boolean inCarica, int batteria) {
        return salvaschermo() && Casa.riposa(monitor(), okA1, !abbinata() || codice().isEmpty() || stampaInCorso() || vistaStampa() || !popup().isEmpty() || correzione != null || telegramMuto() || !registro.aperte().isEmpty(), inCarica, batteria);
    }
    private static final long MEZZORA = 30 * 60000L;
    /** Ultimo momento (orologio di sistema) in cui la stampante stava stampando. */
    volatile long ultimaAttiva = -MEZZORA;
    /** Lo schermo si e' acceso da solo: si apre la vista grande. */
    volatile long accesoDaSolo = -DA_SOLO;
    /** Accendendosi, Android puo' far ripartire la schermata piu' volte: per questo tempo non e' stato nessuno a svegliarla. */
    static boolean daSolo(long quando) { return android.os.SystemClock.elapsedRealtime() - quando < DA_SOLO; }
    /** Durante la stampa, e dopo la fine finche' la stampante e' accesa, al massimo per mezz'ora: serve a leggere "puoi spegnere". */
    boolean tieniAcceso() { return schermo() && android.os.SystemClock.elapsedRealtime() - ultimaAttiva < MEZZORA && monitor().stato != Monitor.Stato.FERMO; }
    String ipA1() { return p.getString("ipA1", a1("ip")); }
    String ipMac() { return p.getString("ipMac", mac("ip")); }
    String codice() { return p.getString("codice", ""); }
    /** Risposta del bot a "stato", "bobine" o "stampe". */
    private String racconta(String k) {
        long ora = System.currentTimeMillis(); java.time.ZoneId z = java.time.ZoneId.systemDefault(); if (k.equals("bobine")) return Scheda.bobine(magazzino(), magazzinoOra(), ora, z); if (k.equals("stampe")) return Scheda.stampe(ultime(), ora, z, this::totale);
        JSONObject v = vivo, u = ultimoVivo; boolean qui = okA1 && v.has("gcode_state"); if (!vistaStampa()) { Monitor m = monitor(); return m.titolo + "\n" + Monitor.perChat(m.testo); }
        if (qui) return racconta(v, ora); Quadro q = quadro(); return q.titolo + "\n" + Monitor.perChat(q.dettaglio) + "\n\n" + racconta(u, ultimoVivoOra);
    }
    /** La stampa in corso, a parole. */
    String racconta(JSONObject v, long ora) { return Scheda.inCorso(v, ora, Quadro.daFare(previsto, v.optInt("mc_percent")).replace("tocca Riprendi.", "tocca Riprendi sul telefono vicino alla stampante."), pausa().optLong("da"), scarsa(), java.time.ZoneId.systemDefault()); }
    /** Bobine del magazzino con l'ora dell'ultima lettura: restano visibili anche a Mac spento. */
    /** Correzione dei grammi in corso o appena finita, null se non c'e'. Resta in memoria: finche' il dispositivo non risponde non e' salvata. */
    volatile Correzione correzione; volatile boolean correzioni, aggiunte; final Queue<Chiamata> chiamate = new java.util.concurrent.ConcurrentLinkedQueue<>(); // aggiunte e correzioni: il dispositivo sa farle
    /** Peso corretto a mano: l'elenco si aggiorna senza l'avviso "quasi finita", che serve a chi non lo sa gia'. */
    void corretta(String id, double grammi) {
        JSONArray b = magazzino(); try { for (int i = 0; i < b.length(); i++) if (b.getJSONObject(i).optString("id").equals(id)) b.getJSONObject(i).put("resto", grammi); } catch (JSONException e) { return; } p.edit().putString("magazzino", b.toString()).commit();
    }
    /** Stampe i cui grammi verranno tolti dopo la correzione, o vuoto. */
    String ancoraDaTogliere(String id) {
        if (stampaInCorso()) { JSONObject b = null; try { b = Quadro.bobina(previsto, vivo, magazzino(), this::nome); } catch (JSONException ignored) { } if (b == null || b.optString("id").equals(id)) return "C'è una stampa in corso: i suoi grammi verranno tolti dopo, dal peso che scrivi adesso."; }
        if (registro.riguarda(id)) return "I grammi di una stampa sono ancora da togliere. Se hai già pesato la bobina, rispondi prima alla domanda.";
        return inCoda().isEmpty() && senzaEsito().isEmpty() ? "" : "L'ultima stampa non è ancora stata tolta: se hai già pesato la bobina, aspetta un paio di minuti.";
    }
    void magazzino(JSONArray b) { if (b == null) return; telegram.quasiFinite(Scheda.scese(magazzino(), b), attendeVia()); p.edit().putString("magazzino", b.toString()).putLong("magazzinoOra", System.currentTimeMillis()).commit(); }
    JSONArray magazzino() { try { return new JSONArray(p.getString("magazzino", "[]")); } catch (JSONException e) { return new JSONArray(); } }
    long magazzinoOra() { return p.getLong("magazzinoOra", 0); }

    /** Filamento previsto dal file della stampa in corso, null se non ancora letto. */
    volatile JSONObject previsto;
    String scarsa() { return Monitor.scarsa(previsto, magazzino(), this::nome); }
    boolean stampaInCorso() { return memoria().has("corrente") || okA1 && Tracciatore.ATTIVI.contains(vivo.optString("gcode_state")); }
    Monitor monitor() { JSONObject m = memoria(); JSONArray u = ultime(); return Monitor.valuta(vivo, okA1, m, u).senzaInterrotta(Monitor.passata(interrotta(), id(u), System.currentTimeMillis())).conFilamento(scarsa()).conCausa(okA1 ? "" : causa, m.has("corrente")); }
    private static String id(JSONArray u) { JSONObject e = u.optJSONObject(0); return e == null ? "" : e.optString("id"); }
    private JSONObject interrotta() { try { return new JSONObject(p.getString("interrotta", "{}")); } catch (JSONException e) { return new JSONObject(); } }
    /** Da chiamare finche' la prima pagina dice "Interrotta" e si puo' spegnere. Vero quando il conto comincia. */
    synchronized boolean contaInterrotta() { JSONObject x = interrotta(), y = Monitor.conta(x, id(ultime()), System.currentTimeMillis()); if (y == x) return false; p.edit().putString("interrotta", y.toString()).commit(); return !y.optBoolean("tolta"); }
    long scadeInterrotta() { return interrotta().optLong("da") + Monitor.RESTA; }
    /** Tolta da Telegram prima del tempo. Falso se non c'e' piu', o se intanto se n'e' interrotta un'altra. */
    synchronized boolean togliInterrotta(String id) {
        JSONObject x = interrotta(); if (!id.equals(id(ultime())) || !id.equals(x.optString("id")) || Monitor.passata(x, id, System.currentTimeMillis())) return false;
        try { p.edit().putString("interrotta", x.put("tolta", true).toString()).commit(); } catch (JSONException e) { return false; } return true;
    }
    /** Fra la fine della stampa e "puoi spegnere". */
    boolean aspetta() { if (!attendeVia()) return false; Monitor.Stato s = monitor().stato; return s == Monitor.Stato.ATTESA || s == Monitor.Stato.ATTENZIONE; }
    boolean vistaStampa() { return Quadro.inStampa(vivo, okA1, memoria().has("corrente"), ultimoVivo, ultimoVivoOra, System.currentTimeMillis()); }
    /** Colori del vaso nella vista di stampa; verde se non si conoscono. */
    int[] coloriStampa() {
        String[] s = Quadro.colori(previsto, Vaso.STRATI); int[] c = new int[s.length];
        for (int i = 0; i < c.length; i++) try { c[i] = Vaso.visibile(android.graphics.Color.parseColor(s[i])); } catch (IllegalArgumentException | StringIndexOutOfBoundsException e) { c[i] = Lontano.VERDE; } return c;
    }
    Quadro quadro() {
        JSONObject v = vivo, u = ultimoVivo; boolean ora = okA1 && v.has("gcode_state"); if (!ora && u != null) v = u;
        return Quadro.fai(v, ora, ultimoVivoOra, System.currentTimeMillis(), okA1 ? "" : causa, scarsa(), Quadro.daFare(previsto, v.optInt("mc_percent")), pausa().optLong("da"), java.time.ZoneId.systemDefault());
    }
    /** Pausa gia' avvisata: stampa, percentuale e inizio. Si conserva, cosi' un riavvio o un ricollegamento non avvisano due volte. */
    JSONObject pausa() { try { return new JSONObject(p.getString("pausa", "{}")); } catch (JSONException e) { return new JSONObject(); } }
    void pausa(JSONObject x) { p.edit().putString("pausa", x.toString()).commit(); }

    void salva(String ipA1, String ipMac, String codice) {
        SharedPreferences.Editor e = p.edit().putString("ipA1", ipA1).putString("ipMac", ipMac);
        if (!codice.isEmpty()) e.putString("codice", codice);
        e.commit();
    }

    void trovato(boolean stampante, String ip) { p.edit().putString(stampante ? "ipA1" : "ipMac", ip).commit(); }

    static JSONObject leggi(File f) throws IOException, JSONException { return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); }
    static void scrivi(File f, JSONObject o) throws IOException {
        File t = new File(f.getPath() + ".tmp");
        try (FileOutputStream s = new FileOutputStream(t)) { s.write(o.toString().getBytes(StandardCharsets.UTF_8)); s.getFD().sync(); }
        Files.move(t.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    JSONObject memoria() { try { return leggi(memoria); } catch (IOException | JSONException e) { return new JSONObject(); } }
    void memoria(JSONObject o) throws IOException { scrivi(memoria, o); }

    void accoda(JSONObject e) throws IOException { scrivi(new File(coda, e.optString("id") + ".json"), e); }
    List<File> inCoda() {
        File[] f = coda.listFiles((d, n) -> n.endsWith(".json"));
        List<File> l = f == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(f)); l.sort(Comparator.comparingLong(File::lastModified)); return l;
    }

    /** Stampe ancora da consegnare di cui mancano grammi o tratti. */
    List<JSONObject> daCompletare() {
        List<JSONObject> l = new ArrayList<>();
        for (File f : inCoda()) try { JSONObject e = leggi(f); if (!Monitor.alSicuro(e) && e.optInt("letture") < Monitor.PROVE) l.add(e); } catch (IOException | JSONException ignored) { }
        return l;
    }

    /** Nomi dei filamenti ricevuti dal Mac, conservati per quando e' spento. */
    void filamenti(JSONArray f) { if (f != null && f.length() > 0) p.edit().putString("filamenti", f.toString()).commit(); }
    String nome(JSONObject f) {
        try {
            JSONArray a = new JSONArray(p.getString("filamenti", "[]"));
            for (int i = 0; i < a.length(); i++) { JSONObject x = a.getJSONObject(i); if (x.optString("idx").equals(f.optString("idx")) && x.optString("colore").equalsIgnoreCase(f.optString("colore"))) return x.optString("nome"); }
        } catch (JSONException ignored) { }
        return f.optString("tipo") + " " + f.optString("colore");
    }
    long tentata(int versione) { return p.getLong("agg" + versione, 0); }
    void tentata(int versione, long quando) { p.edit().putLong("agg" + versione, quando).commit(); }

    /** Domande aperte e bobine fra cui scegliere, per la pagina Magazzino. */
    JSONObject domande() {
        JSONArray q = new JSONArray(); for (JSONObject x : registro.aperte()) { x.remove("tg"); x.remove("assente"); x.remove("mac"); x.remove("ev"); q.put(x); }
        JSONArray s = new JSONArray(); for (JSONObject x : registro.sospese()) s.put(x);
        try { return new JSONObject().put("sospese", s).put("domande", q).put("bobine", registro.bobine()); } catch (JSONException e) { return new JSONObject(); }
    }
    boolean inAttesaDiBobine() { return !registro.aperte().isEmpty() || registro.inAttesa(); }
    /** Fa nascere le domande delle stampe gia' salvate: si puo' ripetere senza creare doppioni. */
    void raccogli() { JSONArray u = ultime(); for (int i = 0; i < u.length(); i++) registro.daStampa(u.optJSONObject(i), this::nome); }
    /** Notifica di fine stampa gia' mostrata: id della stampa, poi "fine" o "via". */
    String notaFine() { return p.getString("notaFine", ""); }
    void notaFine(String s) { p.edit().putString("notaFine", s).commit(); }
    Set<String> avvisate() { return new HashSet<>(p.getStringSet("avvisate", new HashSet<>())); }
    void avvisate(Set<String> v) { p.edit().putStringSet("avvisate", v).commit(); }

    /** Stampa finita di cui si deve ancora dire "puoi spegnere". Si conserva: vale anche se l'app riparte nel mezzo. */
    boolean attendeVia() { return p.getBoolean("attendeVia", false); }
    void attendeVia(boolean v) { if (v != attendeVia()) p.edit().putBoolean("attendeVia", v).commit(); }
    /** Nome della stampa nell'avviso a schermo intero, vuoto se non c'e' nulla da mostrare. Resta finche' non lo si tocca. */
    String popup() { return p.getString("popup", ""); }
    /** Titolo e testo se la stampa si e' interrotta, vuoto se e' riuscita. */
    String popupInterrotta() { return p.getString("popupInterrotta", ""); }
    void popup(String nome, String interrotta) { if (!nome.equals(popup()) || !interrotta.equals(popupInterrotta())) p.edit().putString("popup", nome).putString("popupInterrotta", interrotta).commit(); }

    boolean daAvvisare() { JSONObject n = nuova; return n != null && !stampaInCorso() && !vistaStampa() && Versione.daAvvisare(n.optString("nome"), p.getString("aggRimandato", ""), p.getLong("aggRimandatoOra", 0), System.currentTimeMillis()); }
    void rimandaAggiornamento() { JSONObject n = nuova; if (n != null) p.edit().putString("aggRimandato", n.optString("nome")).putLong("aggRimandatoOra", System.currentTimeMillis()).commit(); }
    /** Vale solo per la versione che l'ha scritto: aggiornata l'app, "Tocca Installa" non deve restare. */
    private final int versione;
    String esitoAggiornamento() { return p.getInt("esitoAggVersione", 0) == versione ? p.getString("esitoAgg", "") : ""; }
    void esitoAggiornamento(String s) { p.edit().putString("esitoAgg", s).putInt("esitoAggVersione", versione).commit(); }

    /** Stampe consegnate negli ultimi 7 giorni di cui manca l'esito. */
    synchronized List<JSONObject> senzaEsito() {
        List<JSONObject> l = new ArrayList<>(); JSONArray v = ultime();
        for (int i = 0; i < v.length(); i++) { JSONObject e = v.optJSONObject(i);
            if ((e.optString("consegna").equals(CONSEGNATA) || e.optString("consegna").equals("Consegnata al Mac")) && !e.has("esito") && System.currentTimeMillis() - java.time.Instant.parse(e.optString("fine")).toEpochMilli() < 7 * 86400000L) l.add(e); }
        return l;
    }

    /** Stampe chiuse da poco di cui non si conoscono i colori delle bobine: l'esito viene da una versione di prima del dispositivo. */
    synchronized List<JSONObject> senzaColori() { List<JSONObject> l = new ArrayList<>(); JSONArray v = ultime(); for (int i = 0; i < v.length(); i++) { JSONObject x = v.optJSONObject(i).optJSONObject("esito"); if (x != null && !x.has("colori")) l.add(v.optJSONObject(i)); } return l; }
    /** Colori per lo storico: le bobine davvero usate, nell'ordine; finche' non si sanno, quelli scritti nel file. Vuoto se non si sa nulla. */
    List<String> colori(JSONObject e) {
        List<String> r = new ArrayList<>(); JSONObject x = e.optJSONObject("esito"), s = e.optJSONObject("slice"); JSONArray a = x == null ? null : x.optJSONArray("colori"), b = magazzino(), f = s == null ? null : s.optJSONArray("filamenti");
        for (int i = 0; a != null && i < a.length(); i++) r.add(a.optString(i));
        if (r.isEmpty()) for (String id : registro.usate(e.optString("id"))) for (int i = 0; i < b.length(); i++) if (b.optJSONObject(i).optString("id").equals(id)) r.add(b.optJSONObject(i).optString("colore"));
        for (int i = 0; f != null && r.isEmpty() && i < f.length(); i++) if (!f.optJSONObject(i).optString("colore").isEmpty()) r.add(f.optJSONObject(i).optString("colore")); return r;
    }

    synchronized JSONArray ultime() { try { return new JSONArray(p.getString("ultime", "[]")); } catch (JSONException e) { return new JSONArray(); } }
    /** Aggiunge o aggiorna una stampa nell'elenco mostrato. */
    synchronized void mostra(JSONObject e, String consegna) throws JSONException {
        JSONArray v = ultime(), n = new JSONArray(); JSONObject x = new JSONObject(e.toString()).put("consegna", consegna); boolean messo = false;
        for (int i = 0; i < v.length(); i++) if (v.getJSONObject(i).optString("id").equals(e.optString("id"))) { n.put(x); messo = true; } else n.put(v.get(i));
        if (!messo) { JSONArray q = new JSONArray().put(x); for (int i = 0; i < n.length() && i < 19; i++) q.put(n.get(i)); n = q; }
        p.edit().putString("ultime", n.toString()).commit();
    }

    /** "circa 27 g", vuoto se i grammi non si conoscono. */
    static String circa(JSONObject e) {
        JSONObject s = e.optJSONObject("slice"); JSONArray f = s == null ? null : s.optJSONArray("filamenti"); if (f == null) return "";
        double g = 0; for (double x : Domande.usati(s, e.optInt("percento"))) g += x; return "circa " + Domande.grammi(g);
    }
    /** Solo il totale, per il cruscotto. */
    String totale(JSONObject e) {
        JSONObject s = e.optJSONObject("slice"); JSONArray f = s == null ? null : s.optJSONArray("filamenti"); if (f == null || e.optString("stato").equals("incerta")) return grammi(e);
        double g = 0; for (double x : Domande.usati(s, e.optInt("percento"))) g += x; return String.format(Locale.ITALY, "%.2f g", g) + (e.optInt("percento") < 100 ? " (interrotta al " + e.optInt("percento") + "%)" : "");
    }
    String grammi(JSONObject e) {
        boolean incerta = e.optString("stato").equals("incerta");
        JSONObject s = e.optJSONObject("slice"); JSONObject x0 = e.optJSONObject("esito");
        if (s == null && x0 != null && x0.optString("stato").equals("non_scalata")) return "Grammi non disponibili";
        if (s == null) return incerta ? "Fine non vista, da verificare" : "Grammi letti dal dispositivo";
        JSONArray f = s.optJSONArray("filamenti"); StringBuilder b = new StringBuilder(); int q = incerta ? 100 : e.optInt("percento"); double[] g = Domande.usati(s, q);
        for (int i = 0; f != null && i < f.length(); i++) { JSONObject x = f.optJSONObject(i); if (i > 0) b.append(" + "); b.append(String.format(Locale.ITALY, "%.2f g · %s", g[i], nome(x))); }
        if (incerta) return b + " previsti, vista fino al " + e.optInt("percento") + "%";
        return b + (q < 100 ? " (interrotta al " + e.optInt("percento") + "%)" : "");
    }
}
