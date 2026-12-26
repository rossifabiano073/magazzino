package it.magazzino.ponte;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.function.*;
import org.json.*;

/** Bot Telegram, solo nella chat abbinata: chiede le bobine, avvisa, tiene aggiornata la scheda della stampa e risponde a chi chiede. Il codice del bot resta sul telefono e non compare mai in errori o registri. */
final class Telegram {
    static final String BASE = "https://api.telegram.org";
    static final long MAI = 6 * 3600000L; private static final int ATTESA = 50; // secondi di ascolto per giro
    private final String base; private final Domande domande; private final Consumer<String> salva; private final JSONObject s;

    Telegram(String base, String testo, Consumer<String> salva, Domande domande) { this.base = base; this.salva = salva; this.domande = domande; JSONObject x; try { x = new JSONObject(testo); } catch (JSONException e) { x = new JSONObject(); } s = x; }

    static final class Errore extends IOException { final int codice, dopo; Errore(int c, int dopo, String t) { super(t); codice = c; this.dopo = dopo; } }

    private void metti(String k, Object v) { synchronized (s) { try { if (v == null) s.remove(k); else s.put(k, v); } catch (JSONException ignored) { } salva.accept(s.toString()); } }
    private String leggi(String k) { synchronized (s) { return s.optString(k); } }
    private long numero(String k) { synchronized (s) { return s.optLong(k); } }

    boolean attivo() { return !leggi("token").isEmpty(); }
    boolean abbinato() { return attivo() && numero("chat") != 0; }
    /** Codice nuovo del bot: si riparte dall'abbinamento della chat. */
    void collega(String token) { synchronized (s) { for (String k : new String[]{"token", "bot", "chat", "utente", "da", "codice", "scade", "errati", "avvisi", "scheda", "menu", "chieste", "pannello", "detti", "quasi", "giu", "giuStampa", "effimeri"}) s.remove(k); } if (!token.isEmpty()) { metti("token", token); nuovoCodice(); } else salva.accept(s.toString()); }
    void nuovoCodice() { metti("errati", 0); metti("scade", System.currentTimeMillis() + 30 * 60000L); metti("codice", String.format(Locale.ROOT, "%06d", new java.security.SecureRandom().nextInt(1000000))); }
    private boolean codiceValido() { return !leggi("codice").isEmpty() && System.currentTimeMillis() < numero("scade") && numero("errati") < 10; }
    static boolean plausibile(String t) { return t.matches("\\d{5,}:[A-Za-z0-9_-]{30,}"); }
    String descrivi() {
        if (!attivo()) return "Non collegato."; String b = leggi("bot"); if (abbinato()) return "Collegato" + (b.isEmpty() ? "." : " a @" + b + ".");
        if (b.isEmpty()) return "Controllo il codice del bot…"; return codiceValido() ? "Su Telegram apri @" + b + " e scrivigli " + leggi("codice") + "\nVale 30 minuti." : "Numero scaduto. Tocca di nuovo Collega Telegram.";
    }

    /** Sveglia l'ascolto: c'e' qualcosa da mandare subito. Chiude il collegamento in un filo suo, perche' puo' arrivare dallo schermo. */
    void interrompi() { chiamata = true; HttpURLConnection h = ascolto; if (h != null) new Thread(h::disconnect, "telegram-sveglia").start(); }
    private volatile boolean chiamata; private volatile HttpURLConnection ascolto;

    private JSONObject chiama(String metodo, JSONObject dati) throws IOException { return chiama(metodo, dati, 0); }
    /** attesa: secondi in cui Telegram puo' tacere, 0 se deve rispondere subito. */
    private JSONObject chiama(String metodo, JSONObject dati, int attesa) throws IOException {
        int c; String t; String token = leggi("token");
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(base + "/bot" + token + "/" + metodo).openConnection();
            try {
                h.setConnectTimeout(8000); h.setReadTimeout((attesa + 20) * 1000); h.setInstanceFollowRedirects(false); h.setDoOutput(true); h.setRequestProperty("Content-Type", "application/json"); h.setRequestProperty("User-Agent", "Magazzino");
                if (attesa > 0) { ascolto = h; if (chiamata) throw new IOException(); }
                try (OutputStream o = h.getOutputStream()) { o.write(dati.toString().getBytes(StandardCharsets.UTF_8)); }
                if (attesa > 0 && chiamata) throw new IOException(); // svegliato mentre si collegava
                c = h.getResponseCode(); InputStream i = c < 400 ? h.getInputStream() : h.getErrorStream(); ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] x = new byte[8192]; int n;
                if (i != null) try { while ((n = i.read(x)) > 0) { b.write(x, 0, n); if (b.size() > 4 << 20) throw new IOException(); } } finally { i.close(); } t = b.toString("UTF-8");
            } finally { if (attesa > 0) ascolto = null; h.disconnect(); }
        } catch (IOException | RuntimeException e) { if (attesa == 0 || !chiamata) giu(); throw new IOException("Telegram non raggiungibile"); } // senza la causa: conterrebbe l'indirizzo con il codice
        su(); JSONObject r; try { r = new JSONObject(t); } catch (JSONException e) { throw new IOException("Telegram non raggiungibile"); }
        if (r.optBoolean("ok")) return r; JSONObject p = r.optJSONObject("parameters");
        throw new Errore(c, p == null ? 0 : p.optInt("retry_after"), c == 401 || c == 404 ? "Codice del bot non valido" : c == 403 ? "Il bot è bloccato su Telegram" : c == 409 ? "Il bot è usato da un altro telefono" : "Telegram ha risposto " + c);
    }

    /** Con la chat abbinata si ascolta sempre: chi scrive al bot si aspetta una risposta. */
    private boolean ascolta() { return abbinato() || codiceValido(); }

    /** Un giro completo. Restituisce quanto aspettare prima del prossimo. */
    long giro() throws IOException, JSONException {
        chiamata = false; if (!attivo()) return MAI;
        if (leggi("bot").isEmpty()) metti("bot", chiama("getMe", new JSONObject()).getJSONObject("result").getString("username"));
        if (abbinato()) manda();
        if (!ascolta()) return MAI;
        int attesa = ATTESA; for (JSONObject x : domande.sospese()) attesa = (int) Math.max(1, Math.min(attesa, (x.optLong("dopo") - System.currentTimeMillis()) / 1000 + 1)); // allo scadere di Annulla il messaggio si chiude
        long poi = prossima(); if (poi > 0) attesa = (int) Math.max(1, Math.min(attesa, (poi - System.currentTimeMillis()) / 1000 + 1)); // e i messaggi che non servono piu' se ne vanno in tempo
        JSONObject q = new JSONObject().put("timeout", attesa).put("allowed_updates", new JSONArray().put("message").put("callback_query")); long da = numero("da"); if (da > 0) q.put("offset", da);
        long inizio = System.nanoTime(); JSONArray u; try { u = chiama("getUpdates", q, attesa).getJSONArray("result"); } catch (Errore e) { throw e; } catch (IOException e) { if (chiamata) return 0; throw e; }
        for (int i = 0; i < u.length(); i++) { JSONObject x = u.getJSONObject(i); try { ricevi(x); } finally { metti("da", x.getLong("update_id") + 1); } }
        if (abbinato()) manda();
        return !ascolta() ? MAI : u.length() == 0 && !chiamata && System.nanoTime() - inizio < 1000000000L ? 1000 : 0; // se Telegram non aspetta, aspettiamo noi
    }
    private void manda() throws IOException, JSONException { menu(); avvisi(); chieste(); pannello(); scheda(); invia(); cancella(); }

    // ---- Messaggi che spariscono quando non servono piu'. Si tolgono con deleteMessage, che Telegram permette per 48 ore: poi restano. Mai quelli scritti da chi usa il bot.

    static final long BREVI = 5 * 60000L; private static final long CANCELLABILE = 48 * 3600000L;
    private static final Set<String> SPARISCE = new HashSet<>(Arrays.asList("pausa", "scollegata", "filamento", "interrotta"));
    /** via = quando toglierlo, 0 se non si sa ancora. */
    private void ricorda(long msg, String tipo, String chiave, String chiuso, long via) {
        synchronized (s) { JSONArray a = s.optJSONArray("effimeri"); if (a == null) a = new JSONArray(); try {
            for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optLong("msg") == msg) { JSONObject x = a.getJSONObject(i); long era = x.optLong("via"); if (via > 0 && (era == 0 || via < era)) metti("effimeri", a.put(i, x.put("via", via))); return; }
            metti("effimeri", a.put(new JSONObject().put("msg", msg).put("tipo", tipo).put("chiave", chiave).put("chiuso", chiuso).put("nato", System.currentTimeMillis()).put("via", via)));
        } catch (JSONException ignored) { } }
    }
    private void dimentica(long msg) { synchronized (s) { JSONArray a = s.optJSONArray("effimeri"), r = new JSONArray(); if (a == null) return; for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optLong("msg") != msg) r.put(a.opt(i)); if (r.length() != a.length()) metti("effimeri", r.length() == 0 ? null : r); } }
    /** Da togliere adesso. certo = si cancella comunque; altrimenti un'interruzione senza domanda sui grammi perde solo il pulsante. Vero se qualcosa cambia. */
    private boolean scade(Predicate<JSONObject> quali, boolean certo) {
        synchronized (s) { JSONArray a = s.optJSONArray("effimeri"); if (a == null) return false; long ora = System.currentTimeMillis(); boolean c = false;
            for (int i = 0; i < a.length(); i++) { JSONObject x = a.optJSONObject(i); long via = x.optLong("via"); if (!quali.test(x) || via > 0 && via <= ora && (!certo || x.optBoolean("certo"))) continue; try { x.put("via", ora); if (certo) x.put("certo", true); c = true; } catch (JSONException ignored) { } }
            if (c) metti("effimeri", a); return c; }
    }
    private long prossima() { long p = 0; synchronized (s) { JSONArray a = s.optJSONArray("effimeri"); for (int i = 0; a != null && i < a.length(); i++) { long v = a.optJSONObject(i).optLong("via"); if (v > 0 && (p == 0 || v < p)) p = v; } } return p; }
    private boolean domanda(String stampa) { for (JSONObject x : domande.tutte()) if (!stampa.isEmpty() && x.optString("ev").equals(stampa)) return true; return false; }
    /** Una domanda senza risposta non si toglie mai. */
    private boolean aperta(long msg) { for (JSONObject x : domande.tutte()) { JSONObject t = x.optJSONObject("tg"); if (t != null && t.optLong("msg") == msg && !x.has("risposta") && !x.optBoolean("chiusa")) return true; } return false; }
    private void cancella() throws IOException, JSONException {
        JSONArray a; synchronized (s) { a = s.optJSONArray("effimeri"); if (a == null) return; a = new JSONArray(a.toString()); } long ora = System.currentTimeMillis();
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.getJSONObject(i); long msg = x.getLong("msg"), via = x.optLong("via"); boolean vecchio = ora - x.optLong("nato") >= CANCELLABILE; if (!vecchio && (via == 0 || via > ora)) continue;
            if (!vecchio && !(x.optString("tipo").equals("domanda") && aperta(msg))) try {
                JSONObject m = new JSONObject().put("chat_id", numero("chat")).put("message_id", msg);
                if (x.optString("tipo").equals("interrotta") && !x.optBoolean("certo") && !domanda(x.optString("chiave"))) chiama("editMessageText", pronto(x.optString("chiuso"), new JSONArray()).put("message_id", msg)); else chiama("deleteMessage", m);
            } catch (Errore e) { if (e.codice != 400) throw e; } // gia' tolto, o troppo vecchio
            dimentica(msg);
        }
    }
    /** Si sta stampando: "puoi spegnere" non vale piu', e la scheda di prima nemmeno. Si chiama a ogni novita' della stampante. */
    void comincia(String chiave) {
        boolean c = false; synchronized (s) {
            if (!abbinato()) return; togli(x -> x.optBoolean("fine")); JSONArray a = s.optJSONArray("avvisi"); long ora = System.currentTimeMillis(); boolean q = false;
            for (int i = 0; a != null && i < a.length(); i++) { JSONObject x = a.optJSONObject(i); if (x.optString("tipo").equals("interrotta") && (x.optLong("scade") == 0 || x.optLong("scade") > ora)) try { x.put("scade", ora); q = true; } catch (JSONException ignored) { } } if (q) metti("avvisi", a);
            JSONObject x = s.optJSONObject("scheda"); if (x != null && (x.optString("stato").equals("fine") || x.optString("stato").equals("spegni"))) { if (x.has("msg")) { ricorda(x.optLong("msg"), "scheda", "", "", ora); c = true; } metti("scheda", null); }
            c |= scade(y -> y.optString("tipo").equals("fine") || y.optString("tipo").equals("filamento") && !y.optString("chiave").equals(chiave), true); c |= scade(y -> y.optString("tipo").equals("interrotta"), false);
        }
        if (c) interrompi();
    }
    /** Non si stampa piu': del filamento che poteva non bastare non serve piu' parlare. */
    void ferma() { if (abbinato() && scade(y -> y.optString("tipo").equals("filamento"), true)) interrompi(); }

    // ---- Internet che va e viene. Senza rete il bot non puo' avvisare: lo dice al ritorno, ma solo se intanto si stampava.

    private static final long ASSENZA = 30 * 60000L;
    private void giu() { if (numero("giu") == 0) metti("giu", System.currentTimeMillis()); }
    private void su() {
        long da = numero("giu"), ora = System.currentTimeMillis(); if (da == 0) return; boolean stampa = numero("giuStampa") > 0;
        metti("giu", null); metti("giuStampa", null); if (stampa && ora - da >= ASSENZA) avvisa("offline", Scheda.offline(da, ora, ZoneId.systemDefault()));
    }

    // ---- Quali avvisi mandare: scelti dal bot o dall'app, tutti accesi finche' non si spengono

    static final String[][] TIPI = {{"pausa", "In pausa o interrotta"}, {"fine", "Finita, puoi spegnere"}, {"filamento", "Filamento che non basta"}, {"scollegata", "Stampante scollegata"}, {"scheda", "Scheda della stampa"}};
    private static String gruppo(String tipo) { return tipo.equals("interrotta") ? "pausa" : tipo.equals("quasi") ? "fine" : tipo.equals("offline") ? "scollegata" : tipo; }
    boolean acceso(String tipo) { synchronized (s) { JSONObject x = s.optJSONObject("spenti"); return x == null || !x.optBoolean(gruppo(tipo)); } }
    void accendi(String tipo, boolean si) { synchronized (s) { JSONObject x = s.optJSONObject("spenti"); if (x == null) x = new JSONObject(); try { if (si) x.remove(tipo); else x.put(tipo, true); } catch (JSONException ignored) { } metti("spenti", x); if (!si) togli(y -> gruppo(y.optString("tipo")).equals(tipo)); } }
    /** Pannello degli avvisi. chiede = tipo di cui si chiede conferma prima di spegnerlo, o vuoto. I pulsanti dicono lo stato voluto: un doppio tocco non lo rimette com'era. */
    private JSONObject testoPannello(String chiede) throws JSONException {
        JSONArray r = new JSONArray(); boolean sicuro = !chiede.isEmpty();
        if (sicuro) { tasto(r, "Spegni", "avvisi:0:" + chiede + "!"); r.getJSONArray(0).getJSONObject(0).put("style", "danger"); tasto(r, "Lascia acceso", "avvisi:1:" + chiede); }
        else for (String[] t : TIPI) tasto(r, (acceso(t[0]) ? "✓ " : "Spento: ") + t[1], "avvisi:" + (acceso(t[0]) ? 0 : 1) + ":" + t[0]);
        return new JSONObject().put("chat_id", numero("chat")).put("text", sicuro ? "Spegnere gli avvisi di pausa e interruzione?\nLa stampante può restare ferma senza che tu lo sappia." : "Quali avvisi vuoi ricevere?\nTocca per cambiare.").put("reply_markup", new JSONObject().put("inline_keyboard", r));
    }
    private String toccoAvvisi(String[] p, long msg) throws JSONException {
        String t = p[2].replace("!", ""); boolean c = false; for (String[] x : TIPI) c |= x[0].equals(t); if (!c) return ""; boolean si = p[1].equals("1"), chiede = !si && t.equals("pausa") && !p[2].endsWith("!") && acceso(t);
        if (!chiede) accendi(t, si); dimentica(msg); ricorda(msg, "risposta", "", "", System.currentTimeMillis() + BREVI); metti("pannello", new JSONObject().put("msg", msg).put("chiede", chiede ? t : "")); return chiede ? "" : si ? "Acceso" : "Spento";
    }
    private void pannello() throws IOException, JSONException {
        JSONObject x; synchronized (s) { x = s.optJSONObject("pannello"); } if (x == null) return;
        try { chiama("editMessageText", testoPannello(x.optString("chiede")).put("message_id", x.getLong("msg"))); } catch (Errore e) { if (e.codice != 400) throw e; } metti("pannello", null);
    }

    // ---- Domande al bot

    /** Risponde a "stato", "bobine" e "stampe". */
    volatile Function<String, String> fonte = x -> "";
    private static final String[][] MENU = {{"stato", "Quanto manca alla stampa"}, {"bobine", "Bobine e grammi rimasti"}, {"stampe", "Ultime stampe"}, {"avvisi", "Scegli gli avvisi"}};
    private void menu() throws IOException, JSONException {
        if (numero("menu") == 1) return; JSONArray c = new JSONArray(); for (String[] x : MENU) c.put(new JSONObject().put("command", x[0]).put("description", x[1]));
        try { chiama("setMyCommands", new JSONObject().put("commands", c)); } catch (Errore e) { if (e.codice != 400 && e.codice != 404) throw e; } metti("menu", 1); // senza menu i comandi si possono comunque scrivere
    }
    /** Si segna prima e si risponde dopo: la stessa domanda fatta piu' volte senza rete ha una risposta sola. */
    private void chiede(String testo) throws JSONException {
        String t = testo.trim().toLowerCase(Locale.ROOT).replaceFirst("^/", "").replaceFirst("@.*$", ""), k = "aiuto"; for (String[] x : MENU) if (x[0].equals(t)) k = t;
        synchronized (s) { JSONArray a = s.optJSONArray("chieste"); if (a == null) a = new JSONArray(); for (int i = 0; i < a.length(); i++) if (a.optString(i).equals(k)) return; metti("chieste", a.put(k)); }
    }
    private void chieste() throws IOException, JSONException {
        while (true) {
            String k; synchronized (s) { JSONArray a = s.optJSONArray("chieste"); if (a == null || a.length() == 0) return; k = a.optString(0); } JSONObject m;
            if (k.equals("avvisi")) m = testoPannello(""); else { StringBuilder b = new StringBuilder("Puoi chiedermi:"); for (String[] x : MENU) b.append("\n/").append(x[0]).append(" · ").append(x[1]); String t = k.equals("aiuto") ? b.toString() : fonte.apply(k); m = new JSONObject().put("chat_id", numero("chat")).put("text", t.isEmpty() ? "Non lo so ancora. Riprova tra poco." : t); }
            ricorda(chiama("sendMessage", m).getJSONObject("result").getLong("message_id"), "risposta", "", "", System.currentTimeMillis() + BREVI); synchronized (s) { JSONArray a = s.optJSONArray("chieste"), r = new JSONArray(); for (int i = 1; a != null && i < a.length(); i++) r.put(a.get(i)); metti("chieste", r.length() == 0 ? null : r); }
        }
    }

    // ---- Scheda della stampa: un messaggio senza suono, sempre lo stesso, modificato mentre la stampa va avanti

    static final long OGNI = 5 * 60000L;
    /** Da chiamare a ogni novita' della stampante. Si manda solo se cambia lo stato, o ogni 5 minuti. stato: prepara, corre, pausa, fine, spegni. */
    void scheda(String chiave, String stato, String testo) {
        synchronized (s) {
            if (!abbinato()) return; boolean finita = stato.equals("fine") || stato.equals("spegni"); JSONObject x = s.optJSONObject("scheda"); boolean stessa = x != null && x.optString("chiave").equals(chiave); String era = stessa ? x.optString("stato") : ""; long ora = System.currentTimeMillis();
            if (numero("giu") > 0 && numero("giuStampa") == 0 && !era.equals("spegni")) metti("giuStampa", 1);
            if (!acceso("scheda") || finita && !stessa || era.equals("spegni") && finita || era.equals("fine") && stato.equals("fine")) return; // una stampa mai vista partire non ha scheda
            if (stessa && !finita && (era.equals("fine") || era.equals("spegni"))) { x = null; era = ""; stessa = false; } // ristampa dello stesso file
            if (stessa && era.equals(stato) && (x.optString("testo").equals(testo) || Math.abs(ora - x.optLong("ora")) < OGNI)) return;
            try { JSONObject y = new JSONObject().put("chiave", chiave).put("stato", stato).put("testo", testo).put("ora", ora).put("sporco", true); if (stessa && x.has("msg")) y.put("msg", x.getLong("msg")); else { JSONObject z = s.optJSONObject("scheda"); if (z != null && z.has("msg")) ricorda(z.getLong("msg"), "scheda", "", "", ora); } metti("scheda", y); } catch (JSONException ignored) { }
        }
        interrompi();
    }
    boolean schedaChiusa(String chiave) { synchronized (s) { JSONObject x = s.optJSONObject("scheda"); return x == null || !x.optString("chiave").equals(chiave) || x.optString("stato").equals("spegni"); } }
    private void scheda() throws IOException, JSONException {
        JSONObject x; synchronized (s) { x = s.optJSONObject("scheda"); if (x == null || !x.optBoolean("sporco") || !acceso("scheda")) return; x = new JSONObject(x.toString()); }
        String st = x.optString("stato"); JSONObject m = new JSONObject().put("chat_id", numero("chat")).put("text", x.optString("testo") + (st.equals("fine") || st.equals("spegni") ? "" : Scheda.aggiornata(x.optLong("ora"), ZoneId.systemDefault()))); long id = x.optLong("msg");
        if (id == 0) id = chiama("sendMessage", m.put("disable_notification", true)).getJSONObject("result").getLong("message_id"); else try { chiama("editMessageText", m.put("message_id", id)); } catch (Errore e) { if (e.codice != 400) throw e; } // cancellata da chi legge: non si ripresenta
        synchronized (s) { JSONObject y = s.optJSONObject("scheda"); if (y == null || !y.optString("chiave").equals(x.optString("chiave"))) { ricorda(id, "scheda", "", "", System.currentTimeMillis()); return; } y.put("msg", id); if (y.optLong("ora") == x.optLong("ora") && y.optString("stato").equals(st)) y.remove("sporco"); metti("scheda", y); }
    }

    // ---- Avvisi senza risposta. Senza rete aspettano, e chi non serve piu' si ritira.

    private static final long VALE = 6 * 3600000L;
    void avvisa(String tipo, String testo) { if (acceso(tipo)) avvisa(tipo, testo, new JSONObject()); }
    /** Prima notizia di un'interruzione: chiuso e' il testo che resta quando il resto non vale piu'. */
    void interrotta(String stampa, String chiuso, String testo) { try { if (acceso("interrotta")) avvisa("interrotta", testo, new JSONObject().put("chiave", stampa).put("chiuso", chiuso)); } catch (JSONException ignored) { } }
    /** Dopo un'interruzione, quando si puo' spegnere: prende il posto del primo avviso. Senza suono, a meno che il primo non sia mai partito. scade = quando la scritta sparisce dal cruscotto. */
    void pronta(String stampa, String titolo, String salvati, long scade) {
        String q; boolean suona = false; synchronized (s) { q = leggi("quasi"); metti("quasi", null); JSONArray a = s.optJSONArray("avvisi"); for (int i = 0; a != null && i < a.length(); i++) suona |= a.optJSONObject(i).optString("tipo").equals("interrotta") && a.optJSONObject(i).optString("chiave").equals(stampa); }
        try { if (acceso("interrotta") || acceso("fine")) avvisa("interrotta", titolo + "\n" + salvati + ", puoi spegnere la stampante.", new JSONObject().put("chiave", stampa).put("chiuso", titolo + "\n" + salvati + ".").put("scade", scade).put("muto", !suona)); } catch (JSONException ignored) { }
        if (!q.isEmpty()) avvisa("quasi", "Bobine quasi finite:\n" + q);
    }
    /** Toglie "Interrotta" dal cruscotto: falso se quella stampa non c'e' gia' piu'. */
    volatile Predicate<String> toglie = x -> false;
    private void avvisa(String tipo, String testo, JSONObject altro) { synchronized (s) { if (!abbinato()) return; togli(x -> x.optString("tipo").equals(tipo)); JSONArray a = s.optJSONArray("avvisi"); try { metti("avvisi", (a == null ? new JSONArray() : a).put(altro.put("tipo", tipo).put("testo", testo).put("ora", System.currentTimeMillis()))); } catch (JSONException ignored) { } } interrompi(); }
    /** Come avvisa, ma una volta sola per la stessa chiave, anche se l'app riparte. ritira() ricomincia da capo. */
    void unaVolta(String tipo, String chiave, String testo) { synchronized (s) { JSONObject x = s.optJSONObject("detti"); if (x == null) x = new JSONObject(); if (!abbinato() || x.optString(tipo).equals(chiave)) return; try { metti("detti", x.put(tipo, chiave)); } catch (JSONException ignored) { } } try { if (acceso(tipo)) avvisa(tipo, testo, new JSONObject().put("chiave", chiave)); } catch (JSONException ignored) { } }
    /** Bobine scese sotto la soglia: una riga nell'avviso di fine se deve ancora partire, altrimenti un messaggio senza suono. */
    void quasiFinite(List<String> b, boolean fineInArrivo) { if (b.isEmpty() || !abbinato()) return; String t = String.join("\n", b); synchronized (s) { String p = leggi("quasi"); if (!p.isEmpty()) t = p + "\n" + t; metti("quasi", fineInArrivo ? t : null); } if (!fineInArrivo) avvisa("quasi", "Bobine quasi finite:\n" + t); }
    void finita(String testo, boolean muto) { String q; synchronized (s) { q = leggi("quasi"); metti("quasi", null); } if (testo.isEmpty() && q.isEmpty()) return; try { if (acceso("fine")) avvisa(muto ? "quasi" : "fine", testo + (q.isEmpty() ? "" : (testo.isEmpty() ? "" : "\n\n") + "Bobine quasi finite:\n" + q), new JSONObject().put("fine", !testo.isEmpty())); } catch (JSONException ignored) { } }
    private static boolean muto(String tipo) { return tipo.equals("quasi") || tipo.equals("offline") || !gruppo(tipo).equals("pausa") && Quadro.notte(LocalTime.now()); }
    void ritira(String tipo) { synchronized (s) { JSONObject d = s.optJSONObject("detti"); if (d != null && d.has(tipo)) { d.remove(tipo); metti("detti", d); } togli(x -> x.optString("tipo").equals(tipo)); } if (!tipo.equals("filamento") && scade(x -> x.optString("tipo").equals(tipo), true)) interrompi(); } // il filamento puo' mancare ancora dopo una pausa
    private boolean togli(Predicate<JSONObject> via) { synchronized (s) { JSONArray a = s.optJSONArray("avvisi"), r = new JSONArray(); if (a == null) return false; for (int i = 0; i < a.length(); i++) if (!via.test(a.optJSONObject(i))) r.put(a.opt(i)); if (r.length() != a.length()) metti("avvisi", r.length() == 0 ? null : r); return r.length() != a.length(); } }
    private void avvisi() throws IOException, JSONException {
        togli(x -> Math.abs(System.currentTimeMillis() - x.optLong("ora")) > VALE);
        while (true) {
            JSONObject x; synchronized (s) { JSONArray a = s.optJSONArray("avvisi"); if (a == null || a.length() == 0) return; x = new JSONObject(a.getJSONObject(0).toString()); }
            String tipo = x.optString("tipo"), chiave = x.optString("chiave"), chiuso = x.optString("chiuso"); long scade = x.optLong("scade"); boolean tardi = scade > 0 && System.currentTimeMillis() >= scade; Predicate<JSONObject> questo = y -> y.optString("tipo").equals(tipo) && y.optLong("ora") == x.optLong("ora");
            if (tardi && domanda(chiave)) { togli(questo); scade(y -> y.optString("tipo").equals(tipo) && y.optString("chiave").equals(chiave), true); continue; } // lo dice gia' la domanda sui grammi
            JSONObject m = new JSONObject().put("chat_id", numero("chat")).put("text", tardi ? chiuso : x.getString("testo")); if (x.has("muto") ? x.optBoolean("muto") : muto(tipo)) m.put("disable_notification", true);
            if (scade > 0 && !tardi) { JSONArray r = new JSONArray(); tasto(r, "Togli dal cruscotto", "casa:0:" + chiave); m.put("reply_markup", new JSONObject().put("inline_keyboard", r)); }
            long id = chiama("sendMessage", m).getJSONObject("result").getLong("message_id"), ora = System.currentTimeMillis(); boolean serve = togli(questo), spegni = x.optBoolean("fine"); // ritirato mentre partiva: si toglie subito
            if (spegni) ricorda(id, "fine", "", "", serve ? 0 : ora); else if (SPARISCE.contains(tipo) && !tardi) ricorda(id, tipo, chiave, chiuso, tipo.equals("interrotta") ? scade : serve ? 0 : ora);
            if (SPARISCE.contains(tipo)) { boolean i = tipo.equals("interrotta"); scade(y -> y.optString("tipo").equals(tipo) && y.optLong("msg") != id && (!i || y.optString("chiave").equals(chiave)), true); if (i) scade(y -> y.optString("tipo").equals(tipo) && y.optLong("msg") != id, false); } // il nuovo prende il posto del vecchio
        }
    }

    private final java.util.concurrent.atomic.AtomicBoolean provo = new java.util.concurrent.atomic.AtomicBoolean(); private volatile long provata = -PAUSA_PROVA; static final long PAUSA_PROVA = 5000;
    boolean inProva() { return provo.get(); }
    /** Messaggio di prova alla sola chat abbinata, fuori dal giro delle domande. Restituisce l'esito da mostrare, o null se un'altra prova e' in corso o appena riuscita: un tocco ripetuto non ne manda due. */
    String prova() {
        if (!abbinato()) return "Non inviato: prima collega Telegram.";
        if (!provo.compareAndSet(false, true)) return null;
        try {
            if (System.nanoTime() / 1000000 - provata < PAUSA_PROVA && provata >= 0) return null;
            chiama("sendMessage", new JSONObject().put("chat_id", numero("chat")).put("text", "Messaggio di prova da Magazzino. Il collegamento funziona: non devi fare nulla."));
            provata = System.nanoTime() / 1000000; return "Messaggio di prova inviato.";
        } catch (Errore e) { return "Non inviato: " + e.getMessage() + "."; }
        catch (IOException | JSONException e) { return "Non inviato: Telegram non raggiungibile. Controlla che il telefono sia su Internet."; }
        finally { provo.set(false); }
    }

    private void ricevi(JSONObject u) throws IOException, JSONException {
        JSONObject m = u.optJSONObject("message"), k = u.optJSONObject("callback_query");
        if (m != null && !abbinato() && codiceValido()) {
            JSONObject c = m.optJSONObject("chat"), da = m.optJSONObject("from"); if (c == null || da == null || !c.optString("type").equals("private") || da.optBoolean("is_bot")) return;
            String t = m.optString("text").replaceFirst("^/start\\b", "").trim(); if (t.isEmpty()) return;
            if (!t.equals(leggi("codice"))) { metti("errati", numero("errati") + 1); return; }
            metti("utente", da.getLong("id")); metti("chat", c.getLong("id")); metti("codice", null);
            chiama("sendMessage", new JSONObject().put("chat_id", c.getLong("id")).put("text", "Collegato. Ti avviso quando una stampa finisce, va in pausa o si interrompe. Dopo le stampe con pausa ti chiedo quali bobine hai usato, dopo quelle interrotte se togliere i grammi.\nPer sapere a che punto è la stampa scrivi /stato, per scegliere gli avvisi /avvisi."));
        } else if (m != null && abbinato()) {
            JSONObject c = m.optJSONObject("chat"), da = m.optJSONObject("from"); if (c != null && da != null && c.optLong("id") == numero("chat") && da.optLong("id") == numero("utente")) chiede(m.optString("text"));
        } else if (k != null) {
            JSONObject msg = k.optJSONObject("message"), da = k.optJSONObject("from"), c = msg == null ? null : msg.optJSONObject("chat");
            if (!abbinato() || c == null || da == null || c.optLong("id") != numero("chat") || da.optLong("id") != numero("utente")) return; // un'altra chat: ignorata
            String avviso = tocco(k.optString("data").split(":", 3), msg.optLong("message_id"));
            try { chiama("answerCallbackQuery", new JSONObject().put("callback_query_id", k.optString("id")).put("text", avviso)); } catch (Errore e) { if (e.codice != 400) throw e; } // tocco vecchio, gia' gestito
        }
    }

    /** dati: domanda, tratto a cui si riferisce il pulsante, scelta. */
    private String tocco(String[] p, long msg) throws JSONException {
        if (p.length == 3 && p[0].equals("avvisi")) return toccoAvvisi(p, msg);
        if (p.length == 3 && p[0].equals("casa")) { boolean si = toglie.test(p[2]); ricorda(msg, "interrotta", p[2], "", 0); scade(y -> y.optLong("msg") == msg, true); return si ? "Tolta dal cruscotto" : "Già tolta"; }
        JSONObject x = p.length == 3 ? domande.una(p[0]) : null; if (x == null) return "Domanda non più valida";
        JSONObject tg = x.optJSONObject("tg"); if (tg == null || tg.optLong("msg") != msg) domande.tg(p[0], t -> { try { JSONArray a = t.optJSONArray("altri"); t.put("altri", (a == null ? new JSONArray() : a).put(msg)).remove("chiuso"); } catch (JSONException ignored) { } }); // doppione da chiudere anche lui
        if (p[2].equals("annulla")) { if (!x.optString("fonte").equals("telegram") || domande.annulla(p[0]) == null) return "Troppo tardi: già registrato"; domande.tg(p[0], t -> { try { t.put("mano", true).remove("scelte"); t.remove("si"); } catch (JSONException ignored) { } }); return "Annullato"; }
        if (x.has("risposta") || x.optBoolean("chiusa")) { domande.tg(p[0], t -> t.remove("chiuso")); return "Già risposto"; }
        JSONArray s = tg == null || tg.optJSONArray("scelte") == null ? new JSONArray() : tg.getJSONArray("scelte"); int n = x.getJSONArray("tratti").length(); String v = p[2].replaceFirst("^si-", "si,"); // "si-": pulsante mandato dalla 2.7
        if (!p[1].equals(String.valueOf(s.length()))) return ""; // pulsante di un passo gia' fatto
        boolean chiede = x.optBoolean("interrotta") && s.length() == 0; // prima "togliere i grammi?", poi le bobine
        if (chiede && v.equals("no")) { String e = conferma(p[0], Domande.niente(n)); return e.equals("Registrato") ? "Non tolgo nulla" : e; }
        if (v.startsWith("si,")) { JSONArray r = new JSONArray(Arrays.asList(v.substring(3).split(","))); if (r.length() != n) return "Domanda cambiata: scegli tu"; for (int i = 0; i < n; i++) if (bobina(r.optString(i)) == null) return "Bobina non più disponibile"; return conferma(p[0], r); } // le bobine sono scritte nel pulsante: vale cio' che si e' letto
        if (v.equals("si") || v.equals("no") || chiede && v.equals("indietro")) { boolean si = v.equals("si"); if (chiede) domande.tg(p[0], t -> { try { t.put("si", si).put("sporco", true).remove("tutte"); } catch (JSONException ignored) { } }); return ""; }
        if (v.equals("io") || v.equals("indietro") && s.length() == 0) { boolean io = v.equals("io"); domande.tg(p[0], t -> { try { t.put("mano", io).put("sporco", true).remove("tutte"); } catch (JSONException ignored) { } }); return ""; }
        if (v.equals("altre") || v.equals("meno")) { if (s.length() < n) domande.tg(p[0], t -> { try { t.put("tutte", v.equals("altre")).put("sporco", true); } catch (JSONException ignored) { } }); return ""; } // cambia solo l'elenco
        if (v.equals("indietro")) s.remove(s.length() - 1);
        else if (v.equals("ok") && s.length() == n) return conferma(p[0], s);
        else if (s.length() < n && (v.equals("nessuna") || bobina(v) != null)) s.put(v); else return "Bobina non più disponibile";
        domande.tg(p[0], t -> { try { t.put("scelte", s).put("sporco", true).remove("tutte"); } catch (JSONException ignored) { } }); return "";
    }
    private String conferma(String id, JSONArray b) { if (!domande.rispondi(id, b, "telegram", Domande.RIPENSAMENTO_TELEGRAM)) return "Già risposto"; domande.tg(id, t -> { try { t.put("sporco", true); } catch (JSONException ignored) { } }); return "Registrato"; }
    private JSONObject bobina(String id) { JSONArray b = domande.bobine(); for (int i = 0; i < b.length(); i++) if (b.optJSONObject(i).optString("id").equals(id)) return b.optJSONObject(i); return null; }

    /** Manda le domande nuove, aggiorna quelle toccate e spegne quelle a cui si e' gia' risposto. */
    private void invia() throws IOException, JSONException {
        for (JSONObject x : domande.tutte()) {
            boolean annullabile = Domande.sospesa(x); if (annullabile && !x.optString("fonte").equals("telegram")) continue; // sul telefono si puo' ancora annullare
            String id = x.getString("id"); JSONObject t = x.optJSONObject("tg"); boolean finita = !annullabile && (x.has("risposta") || x.optBoolean("chiusa")), inviata = t != null && t.has("msg");
            if (!inviata) {
                if (finita || annullabile) continue; JSONObject ora = domande.una(id); if (ora == null || ora.has("risposta") || ora.optBoolean("chiusa")) continue; // risposta arrivata in questo istante
                long m = chiama("sendMessage", messaggio(x)).getJSONObject("result").getLong("message_id"); domande.tg(id, y -> { try { y.put("msg", m); } catch (JSONException ignored) { } });
            } else if (finita ? !t.optBoolean("chiuso") : t.optBoolean("sporco")) {
                List<Long> tutti = new ArrayList<>(Collections.singleton(t.getLong("msg"))); JSONArray a = t.optJSONArray("altri"); for (int i = 0; finita && a != null && i < a.length(); i++) tutti.add(a.getLong(i));
                if (!finita) domande.tg(id, y -> y.remove("sporco"));
                try { for (long m : tutti) try { chiama("editMessageText", messaggio(x).put("message_id", m)); } catch (Errore e) { if (e.codice != 400) throw e; } } // gia' cosi', oppure cancellato
                catch (IOException e) { if (!finita) domande.tg(id, y -> { try { y.put("sporco", true); } catch (JSONException ignored) { } }); throw e; }
                if (finita) { for (long m : tutti) ricorda(m, "domanda", "", "", System.currentTimeMillis() + BREVI); domande.tg(id, y -> { try { y.put("chiuso", true); } catch (JSONException ignored) { } }); }
            }
        }
    }

    private JSONObject messaggio(JSONObject x) throws JSONException {
        JSONArray t = x.getJSONArray("tratti"), r = x.optJSONArray("risposta"), righe = new JSONArray(); JSONObject tg = x.optJSONObject("tg"); boolean finita = r != null || x.optBoolean("chiusa");
        JSONArray s = r != null ? r : tg == null || tg.optJSONArray("scelte") == null ? new JSONArray() : tg.getJSONArray("scelte"); String id = x.getString("id"); int k = s.length(), n = t.length(); boolean interrotta = x.optBoolean("interrotta");
        boolean annullabile = Domande.sospesa(x); String nome = x.optString("nome"), stima = x.optBoolean("stimata") ? "\nStampa interrotta: grammi stimati." : "", titolo = x.optBoolean("stimata") ? nome : "Finita: " + nome;
        if (annullabile) { boolean no = interrotta && Domande.niente(r); StringBuilder b = new StringBuilder("Registrato: " + nome + "\n").append(no ? "\nGrammi non tolti." : ""); for (int i = 0; !no && i < n; i++) b.append(String.format(Locale.ITALY, "\n%.2f g: ", t.getJSONObject(i).optDouble("g"))).append(nome(s.optString(i))); tasto(righe, "Annulla", id + ":" + n + ":annulla"); return pronto(b + "\n\nHai un minuto per annullare.", righe); }
        if (interrotta && (finita ? Domande.niente(r) : k == 0 && (tg == null || !tg.optBoolean("si")))) return togliere(x, t, id, finita);
        if (!finita && !interrotta && k == 0 && (tg == null || !tg.optBoolean("mano"))) { // una proposta per ogni parte: basta un tocco
            JSONArray q = sicure(t); String c = tocco(id, q);
            if (!c.isEmpty()) {
                StringBuilder b = new StringBuilder(titolo + "\nHai usato queste bobine?" + stima + "\n"); for (int i = 0; i < n; i++) b.append("\n").append(Domande.nomeTratto(t, i)).append(String.format(Locale.ITALY, ": %.2f g", t.getJSONObject(i).optDouble("g"))).append("\n   ").append(nome(q.optString(i))).append(poca(t, q, i));
                tasto(righe, "Sì, queste", c); righe.getJSONArray(0).getJSONObject(0).put("style", "primary"); tasto(righe, "Scelgo io", id + ":0:io"); return pronto(b.toString(), righe);
            }
        }
        StringBuilder b = new StringBuilder(!finita ? titolo + "\nQuali bobine hai usato?" : (r == null ? "Già risposto da un'altra parte." : x.optString("fonte").equals("telegram") ? "Risposta registrata." : "Già risposto sul telefono.") + "\n" + nome).append(stima).append("\n");
        for (int i = 0; i < n; i++) b.append("\n").append(!finita && i == k ? "➤ " : "").append(Domande.nomeTratto(t, i)).append(String.format(Locale.ITALY, ": %.2f g", t.getJSONObject(i).optDouble("g"))).append(i < k ? "\n   " + nome(s.optString(i)) + (finita ? "" : poca(t, s, i)) : "");
        if (!finita && k < n) {
            JSONArray m = domande.bobine(); List<JSONObject> l = new ArrayList<>(); for (int i = 0; i < m.length(); i++) l.add(m.getJSONObject(i)); String p = t.getJSONObject(k).optString("proposta"), prima = k > 0 ? s.optString(k - 1) : "";
            ToIntFunction<JSONObject> posto = y -> y.optString("id").equals(p) ? 0 : y.optString("id").equals(prima) ? 1 : y.optDouble("resto") < y.optDouble("totale", 1000) ? 2 : 3; l.sort(Comparator.comparingInt(posto)); // proposta, come prima, iniziate, nuove
            int brevi = 0; for (JSONObject y : l) if (posto.applyAsInt(y) < 3) brevi++; boolean corto = brevi > 0 && brevi < l.size(), tutte = !corto || tg != null && tg.optBoolean("tutte"); // le nuove stanno dietro "Altre bobine"
            for (int i = 0; i < (tutte ? l.size() : brevi) && i < 90; i++) tasto(righe, nome(l.get(i).optString("id")), id + ":" + k + ":" + l.get(i).optString("id")); if (!tutte) tasto(righe, "Altre bobine", id + ":" + k + ":altre");
            tasto(righe, "Non in magazzino", id + ":" + k + ":nessuna"); if (corto && tutte) tasto(righe, "Mostra meno bobine", id + ":" + k + ":meno");
        } else if (!finita) tasto(righe, "Conferma", id + ":" + k + ":ok");
        if (!finita && (k > 0 || interrotta || tg != null && tg.optBoolean("mano") && !tocco(id, sicure(t)).isEmpty())) tasto(righe, "Indietro", id + ":" + k + ":indietro");
        return pronto(b.toString(), righe);
    }
    private JSONObject pronto(String testo, JSONArray righe) throws JSONException { return new JSONObject().put("chat_id", numero("chat")).put("text", testo).put("reply_markup", new JSONObject().put("inline_keyboard", righe)); }
    /** Una bobina proposta per ogni parte, o un elenco vuoto se ne manca una. */
    private JSONArray sicure(JSONArray t) { JSONArray q = new JSONArray(); for (int i = 0; i < t.length(); i++) { String p = t.optJSONObject(i).isNull("proposta") ? "" : t.optJSONObject(i).optString("proposta"); if (p.isEmpty() || bobina(p) == null) return new JSONArray(); q.put(p); } return q; }
    /** Pulsante che accetta tutte le proposte, o vuoto se non si puo': Telegram accetta 64 byte. */
    private static String tocco(String id, JSONArray q) { StringBuilder c = new StringBuilder(id + ":0:si"); for (int i = 0; i < q.length(); i++) c.append(",").append(q.optString(i)); return q.length() == 0 || c.toString().getBytes(StandardCharsets.UTF_8).length > 64 ? "" : c.toString(); }
    /** Stampa interrotta: si puo' anche non togliere nulla. Con le bobine gia' proposte basta un tocco. */
    private JSONObject togliere(JSONObject x, JSONArray t, String id, boolean finita) throws JSONException {
        JSONArray righe = new JSONArray(), q = sicure(t); String g = Domande.somma(t), c = tocco(id, q); int n = t.length();
        StringBuilder b = new StringBuilder(!finita ? "Togliere i grammi usati?" : x.optString("fonte").equals("telegram") ? "Risposta registrata." : "Già risposto sul telefono.").append("\n").append(x.optString("nome")).append("\nStampa interrotta: circa ").append(g).append("."); if (finita) return pronto(b + "\n\nGrammi non tolti.", righe);
        if (!c.isEmpty()) { b.append("\n"); for (int i = 0; i < n; i++) b.append(n == 1 ? "\nBobina: " : "\n" + Domande.nomeTratto(t, i) + String.format(Locale.ITALY, ": %.2f g\n   ", t.getJSONObject(i).optDouble("g"))).append(nome(q.optString(i))).append(poca(t, q, i)); tasto(righe, "Sì, togli " + g, c); }
        tasto(righe, n > 1 ? "Sì, scelgo le bobine" : c.isEmpty() ? "Sì, scelgo la bobina" : "Sì, da un'altra bobina", id + ":0:si"); tasto(righe, "No, non togliere", id + ":0:no"); return pronto(b.toString(), righe);
    }
    private String poca(JSONArray t, JSONArray s, int i) { String x = Domande.poca(t, s, i, domande.bobine()); return x == null ? "" : "\n   " + x; }
    private static void tasto(JSONArray r, String t, String d) throws JSONException { r.put(new JSONArray().put(new JSONObject().put("text", t).put("callback_data", d))); }
    private String nome(String id) { if (id.equals("nessuna")) return "Non in magazzino"; JSONObject b = bobina(id); return b == null ? id : Scheda.bobina(b); }
}
