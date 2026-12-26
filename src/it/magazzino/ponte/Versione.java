package it.magazzino.ponte;

import org.json.*;

/** Confronto fra versioni e lettura di quelle pubblicate su GitHub. */
final class Versione {
    /** "2.10" e' piu' nuova di "2.9". Un nome che non si capisce non e' mai piu' nuovo. */
    static boolean piuNuova(String a, String b) {
        if (!a.matches("\\d{1,6}(\\.\\d{1,6}){0,3}") || !b.matches("\\d{1,6}(\\.\\d{1,6}){0,3}")) return false; String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) { int p = i < x.length ? Integer.parseInt(x[i]) : 0, q = i < y.length ? Integer.parseInt(y[i]) : 0; if (p != q) return p > q; } return false;
    }
    /** L'avviso a tutto schermo compare per ogni versione nuova; con "Più tardi" torna dopo un giorno. */
    static boolean daAvvisare(String nuova, String rimandata, long quando, long ora) { return !nuova.isEmpty() && (!nuova.equals(rimandata) || ora - quando >= 24 * 3600000L || ora < quando); }
    /** Dalla risposta di GitHub: nome, indirizzo e impronta della versione nuova, o null se non c'e' nulla da installare. */
    static JSONObject leggi(String risposta, String mia, String inizio) throws JSONException {
        JSONObject r = new JSONObject(risposta); String nome = r.optString("tag_name").replaceFirst("^v", ""); JSONArray l = r.optJSONArray("assets"); if (l == null || !piuNuova(nome, mia)) return null;
        for (int i = 0; i < l.length(); i++) { JSONObject a = l.getJSONObject(i); String url = a.optString("browser_download_url"), h = a.optString("digest");
            if (a.optString("name").equals("Magazzino.apk") && url.startsWith(inizio) && h.matches("sha256:[0-9a-f]{64}")) return new JSONObject().put("nome", nome).put("url", url).put("sha256", h.substring(7)); }
        return null;
    }
}
