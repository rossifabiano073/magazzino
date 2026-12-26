package it.magazzino.ponte;
import org.json.*;
public class ProvaVersione {
    static int no; static void v(String t, boolean ok) { if (!ok) no++; System.out.println((ok ? "ok   " : "NO   ") + t); }
    static final String I = "https://github.com/x/y/releases/download/", H = "sha256:" + "ab".repeat(32);
    static String r(String tag, String nome, String url, String h) { return new JSONObject().put("tag_name", tag).put("assets", new JSONArray().put(new JSONObject().put("name", nome).put("browser_download_url", url).put("digest", h))).toString(); }
    public static void main(String[] z) throws Exception {
        v("ordine", Versione.piuNuova("2.10", "2.9") && Versione.piuNuova("3", "2.9") && Versione.piuNuova("2.6.1", "2.6") && !Versione.piuNuova("2.6", "2.6") && !Versione.piuNuova("2.6.0", "2.6") && !Versione.piuNuova("2.5", "2.6"));
        v("nomi strani", !Versione.piuNuova("", "2.6") && !Versione.piuNuova("beta", "2.6") && !Versione.piuNuova("2.7-beta", "2.6") && !Versione.piuNuova("99999999999", "2.6") && !Versione.piuNuova("2.7", ""));
        JSONObject n = Versione.leggi(r("v2.7", "Magazzino.apk", I + "v2.7/Magazzino.apk", H), "2.6", I); v("nuova", n != null && n.getString("nome").equals("2.7") && n.getString("sha256").length() == 64);
        v("uguale", Versione.leggi(r("v2.6", "Magazzino.apk", I + "a", H), "2.6", I) == null); v("vecchia", Versione.leggi(r("v2.5", "Magazzino.apk", I + "a", H), "2.6", I) == null);
        v("altro sito", Versione.leggi(r("v2.7", "Magazzino.apk", "https://altro.example/Magazzino.apk", H), "2.6", I) == null); v("senza impronta", Versione.leggi(r("v2.7", "Magazzino.apk", I + "a", ""), "2.6", I) == null);
        v("altro file", Versione.leggi(r("v2.7", "altro.apk", I + "a", H), "2.6", I) == null); v("senza file", Versione.leggi("{\"tag_name\":\"v2.7\"}", "2.6", I) == null);
        long g = 24 * 3600000L; v("avviso grande", Versione.daAvvisare("2.9", "", 0, g) && !Versione.daAvvisare("2.9", "2.9", g, g + 60000) && Versione.daAvvisare("2.9", "2.9", g, 2 * g) && Versione.daAvvisare("3.0", "2.9", g, g + 60000) && !Versione.daAvvisare("", "", 0, g));
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no); System.exit(no == 0 ? 0 : 1); }
}
