package it.magazzino.ponte;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/** Chiede le bobine anche su Telegram, solo nella chat abbinata. Il codice del bot resta sul telefono e non compare mai in errori o registri. */
final class Telegram {
    static final String BASE = "https://api.telegram.org";
    static final long MAI = 6 * 3600000L; private static final int ATTESA = 10; // secondi di ascolto per giro
    private final String base; private final Domande domande; private final Consumer<String> salva; private final JSONObject s;

    Telegram(String base, String testo, Consumer<String> salva, Domande domande) { this.base = base; this.salva = salva; this.domande = domande; JSONObject x; try { x = new JSONObject(testo); } catch (JSONException e) { x = new JSONObject(); } s = x; }

    static final class Errore extends IOException { final int codice, dopo; Errore(int c, int dopo, String t) { super(t); codice = c; this.dopo = dopo; } }

    private void metti(String k, Object v) { synchronized (s) { try { if (v == null) s.remove(k); else s.put(k, v); } catch (JSONException ignored) { } salva.accept(s.toString()); } }
    private String leggi(String k) { synchronized (s) { return s.optString(k); } }
    private long numero(String k) { synchronized (s) { return s.optLong(k); } }

    boolean attivo() { return !leggi("token").isEmpty(); }
    boolean abbinato() { return attivo() && numero("chat") != 0; }
    /** Codice nuovo del bot: si riparte dall'abbinamento della chat. */
    void collega(String token) { synchronized (s) { for (String k : new String[]{"token", "bot", "chat", "utente", "da", "codice", "scade", "errati"}) s.remove(k); } if (!token.isEmpty()) { metti("token", token); nuovoCodice(); } else salva.accept(s.toString()); }
    void nuovoCodice() { metti("errati", 0); metti("scade", System.currentTimeMillis() + 30 * 60000L); metti("codice", String.format(Locale.ROOT, "%06d", new java.security.SecureRandom().nextInt(1000000))); }
    private boolean codiceValido() { return !leggi("codice").isEmpty() && System.currentTimeMillis() < numero("scade") && numero("errati") < 10; }
    static boolean plausibile(String t) { return t.matches("\\d{5,}:[A-Za-z0-9_-]{30,}"); }
    String descrivi() {
        if (!attivo()) return "Non collegato."; String b = leggi("bot"); if (abbinato()) return "Collegato" + (b.isEmpty() ? "." : " a @" + b + ".");
        if (b.isEmpty()) return "Controllo il codice del bot…"; return codiceValido() ? "Su Telegram apri @" + b + " e scrivigli " + leggi("codice") + "\nVale 30 minuti." : "Numero scaduto. Tocca di nuovo Collega Telegram.";
    }

    private JSONObject chiama(String metodo, JSONObject dati) throws IOException {
        int c; String t; String token = leggi("token");
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(base + "/bot" + token + "/" + metodo).openConnection();
            try {
                h.setConnectTimeout(8000); h.setReadTimeout((ATTESA + 10) * 1000); h.setInstanceFollowRedirects(false); h.setDoOutput(true); h.setRequestProperty("Content-Type", "application/json"); h.setRequestProperty("User-Agent", "Magazzino");
                try (OutputStream o = h.getOutputStream()) { o.write(dati.toString().getBytes(StandardCharsets.UTF_8)); }
                c = h.getResponseCode(); InputStream i = c < 400 ? h.getInputStream() : h.getErrorStream(); ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] x = new byte[8192]; int n;
                if (i != null) try { while ((n = i.read(x)) > 0) { b.write(x, 0, n); if (b.size() > 4 << 20) throw new IOException(); } } finally { i.close(); } t = b.toString("UTF-8");
            } finally { h.disconnect(); }
        } catch (IOException | RuntimeException e) { throw new IOException("Telegram non raggiungibile"); } // senza la causa: conterrebbe l'indirizzo con il codice
        JSONObject r; try { r = new JSONObject(t); } catch (JSONException e) { throw new IOException("Telegram non raggiungibile"); }
        if (r.optBoolean("ok")) return r; JSONObject p = r.optJSONObject("parameters");
        throw new Errore(c, p == null ? 0 : p.optInt("retry_after"), c == 401 || c == 404 ? "Codice del bot non valido" : c == 403 ? "Il bot è bloccato su Telegram" : c == 409 ? "Il bot è usato da un altro telefono" : "Telegram ha risposto " + c);
    }

    /** C'e' qualcosa da ascoltare: una domanda aperta gia' inviata o un abbinamento in corso. */
    private boolean ascolta() { if (!abbinato()) return codiceValido(); for (JSONObject x : domande.aperte()) { JSONObject t = x.optJSONObject("tg"); if (t != null && t.has("msg")) return true; } return false; }

    /** Un giro completo. Restituisce quanto aspettare prima del prossimo. */
    long giro() throws IOException, JSONException {
        if (!attivo()) return MAI;
        if (leggi("bot").isEmpty()) metti("bot", chiama("getMe", new JSONObject()).getJSONObject("result").getString("username"));
        if (abbinato()) invia();
        if (!ascolta()) return MAI;
        JSONObject q = new JSONObject().put("timeout", ATTESA).put("allowed_updates", new JSONArray().put("message").put("callback_query")); long da = numero("da"); if (da > 0) q.put("offset", da);
        JSONArray u = chiama("getUpdates", q).getJSONArray("result");
        for (int i = 0; i < u.length(); i++) { JSONObject x = u.getJSONObject(i); try { ricevi(x); } finally { metti("da", x.getLong("update_id") + 1); } }
        if (abbinato()) invia();
        return ascolta() ? 0 : MAI;
    }

    private void ricevi(JSONObject u) throws IOException, JSONException {
        JSONObject m = u.optJSONObject("message"), k = u.optJSONObject("callback_query");
        if (m != null && !abbinato() && codiceValido()) {
            JSONObject c = m.optJSONObject("chat"), da = m.optJSONObject("from"); if (c == null || da == null || !c.optString("type").equals("private") || da.optBoolean("is_bot")) return;
            String t = m.optString("text").replaceFirst("^/start\\b", "").trim(); if (t.isEmpty()) return;
            if (!t.equals(leggi("codice"))) { metti("errati", numero("errati") + 1); return; }
            metti("utente", da.getLong("id")); metti("chat", c.getLong("id")); metti("codice", null);
            chiama("sendMessage", new JSONObject().put("chat_id", c.getLong("id")).put("text", "Collegato. Dopo le stampe con pausa ti chiederò qui quali bobine hai usato."));
        } else if (k != null) {
            JSONObject msg = k.optJSONObject("message"), da = k.optJSONObject("from"), c = msg == null ? null : msg.optJSONObject("chat");
            if (!abbinato() || c == null || da == null || c.optLong("id") != numero("chat") || da.optLong("id") != numero("utente")) return; // un'altra chat: ignorata
            String avviso = tocco(k.optString("data").split(":", 3), msg.optLong("message_id"));
            try { chiama("answerCallbackQuery", new JSONObject().put("callback_query_id", k.optString("id")).put("text", avviso)); } catch (Errore e) { if (e.codice != 400) throw e; } // tocco vecchio, gia' gestito
        }
    }

    /** dati: domanda, tratto a cui si riferisce il pulsante, scelta. */
    private String tocco(String[] p, long msg) throws JSONException {
        JSONObject x = p.length == 3 ? domande.una(p[0]) : null; if (x == null) return "Domanda non più valida";
        JSONObject tg = x.optJSONObject("tg"); if (tg == null || tg.optLong("msg") != msg) domande.tg(p[0], t -> { try { JSONArray a = t.optJSONArray("altri"); t.put("altri", (a == null ? new JSONArray() : a).put(msg)).remove("chiuso"); } catch (JSONException ignored) { } }); // doppione da chiudere anche lui
        if (x.has("risposta") || x.optBoolean("chiusa")) { domande.tg(p[0], t -> t.remove("chiuso")); return "Già risposto"; }
        JSONArray s = tg == null || tg.optJSONArray("scelte") == null ? new JSONArray() : tg.getJSONArray("scelte"); int n = x.getJSONArray("tratti").length(); String v = p[2];
        if (!p[1].equals(String.valueOf(s.length()))) return ""; // pulsante di un passo gia' fatto
        if (v.equals("indietro")) s.remove(s.length() - 1);
        else if (v.equals("ok") && s.length() == n) return domande.rispondi(p[0], s, "telegram") ? "Registrato" : "Già risposto";
        else if (s.length() < n && (v.equals("nessuna") || bobina(v) != null)) s.put(v); else return "Bobina non più disponibile";
        domande.tg(p[0], t -> { try { t.put("scelte", s).put("sporco", true); } catch (JSONException ignored) { } }); return "";
    }
    private JSONObject bobina(String id) { JSONArray b = domande.bobine(); for (int i = 0; i < b.length(); i++) if (b.optJSONObject(i).optString("id").equals(id)) return b.optJSONObject(i); return null; }

    /** Manda le domande nuove, aggiorna quelle toccate e spegne quelle a cui si e' gia' risposto. */
    private void invia() throws IOException, JSONException {
        for (JSONObject x : domande.tutte()) {
            String id = x.getString("id"); JSONObject t = x.optJSONObject("tg"); boolean finita = x.has("risposta") || x.optBoolean("chiusa"), inviata = t != null && t.has("msg");
            if (!inviata) {
                if (finita) continue; JSONObject ora = domande.una(id); if (ora == null || ora.has("risposta") || ora.optBoolean("chiusa")) continue; // risposta arrivata in questo istante
                long m = chiama("sendMessage", messaggio(x)).getJSONObject("result").getLong("message_id"); domande.tg(id, y -> { try { y.put("msg", m); } catch (JSONException ignored) { } });
            } else if (finita ? !t.optBoolean("chiuso") : t.optBoolean("sporco")) {
                List<Long> tutti = new ArrayList<>(Collections.singleton(t.getLong("msg"))); JSONArray a = t.optJSONArray("altri"); for (int i = 0; finita && a != null && i < a.length(); i++) tutti.add(a.getLong(i));
                if (!finita) domande.tg(id, y -> y.remove("sporco"));
                try { for (long m : tutti) try { chiama("editMessageText", messaggio(x).put("message_id", m)); } catch (Errore e) { if (e.codice != 400) throw e; } } // gia' cosi', oppure cancellato
                catch (IOException e) { if (!finita) domande.tg(id, y -> { try { y.put("sporco", true); } catch (JSONException ignored) { } }); throw e; }
                if (finita) domande.tg(id, y -> { try { y.put("chiuso", true); } catch (JSONException ignored) { } });
            }
        }
    }

    private JSONObject messaggio(JSONObject x) throws JSONException {
        JSONArray t = x.getJSONArray("tratti"), r = x.optJSONArray("risposta"), righe = new JSONArray(); JSONObject tg = x.optJSONObject("tg"); boolean finita = r != null || x.optBoolean("chiusa");
        JSONArray s = r != null ? r : tg == null || tg.optJSONArray("scelte") == null ? new JSONArray() : tg.getJSONArray("scelte"); String id = x.getString("id"); int k = s.length(), n = t.length();
        StringBuilder b = new StringBuilder(!finita ? "Quali bobine hai usato?" : r == null ? "Già risposto da un'altra parte." : x.optString("fonte").equals("telegram") ? "Risposta registrata." : "Già risposto sul telefono.").append("\n").append(x.optString("nome")).append(x.optBoolean("stimata") ? "\nStampa interrotta: grammi stimati." : "").append("\n");
        for (int i = 0; i < n; i++) b.append("\n").append(!finita && i == k ? "➤ " : "").append(Domande.nomeTratto(t, i)).append(String.format(Locale.ITALY, ": %.2f g", t.getJSONObject(i).optDouble("g"))).append(i < k ? "\n   " + nome(s.optString(i)) : "");
        if (!finita && k < n) {
            JSONArray m = domande.bobine(); List<JSONObject> l = new ArrayList<>(); for (int i = 0; i < m.length(); i++) l.add(m.getJSONObject(i)); String p = t.getJSONObject(k).optString("proposta"), prima = k > 0 ? s.optString(k - 1) : "";
            l.sort(Comparator.comparingInt(y -> y.optString("id").equals(p) ? 0 : y.optString("id").equals(prima) ? 1 : y.optDouble("resto") < y.optDouble("totale", 1000) ? 2 : 3)); // proposta, come prima, iniziate, nuove
            for (int i = 0; i < l.size() && i < 90; i++) tasto(righe, nome(l.get(i).optString("id")), id + ":" + k + ":" + l.get(i).optString("id")); tasto(righe, "Non in magazzino", id + ":" + k + ":nessuna");
        } else if (!finita) tasto(righe, "Conferma", id + ":" + k + ":ok");
        if (!finita && k > 0) tasto(righe, "Indietro", id + ":" + k + ":indietro");
        return new JSONObject().put("chat_id", numero("chat")).put("text", b.toString()).put("reply_markup", new JSONObject().put("inline_keyboard", righe));
    }
    private static void tasto(JSONArray r, String t, String d) throws JSONException { r.put(new JSONArray().put(new JSONObject().put("text", t).put("callback_data", d))); }
    private String nome(String id) { if (id.equals("nessuna")) return "Non in magazzino"; JSONObject b = bobina(id); return b == null ? id : String.format(Locale.ITALY, "%s · %.0f g · %s", b.optString("nome"), b.optDouble("resto"), id); }
}
