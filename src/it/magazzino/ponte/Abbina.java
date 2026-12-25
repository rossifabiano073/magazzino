package it.magazzino.ponte;

import java.security.SecureRandom;
import java.util.Locale;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.*;

/** Abbinamento con il Mac tramite il codice mostrato da abbina.mjs. Il codice non viaggia in rete e lega la risposta al certificato visto dal telefono. */
final class Abbina {
    static String pulisci(String c) { return c.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", ""); }

    /** Restituisce i dati di collegamento, oppure lancia un errore. L'impronta e' quella del certificato presentato su questo collegamento. */
    static JSONObject chiedi(Rete.Presa presa, String host, int porta, String codice) throws Exception {
        String f = Rete.impronta(presa, host, porta), sale; byte[] b = new byte[16]; new SecureRandom().nextBytes(b); sale = esa(b);
        byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(codice.toCharArray(), ("magazzino|" + sale).getBytes("UTF-8"), 100000, 256)).getEncoded();
        JSONObject r = new JSONObject(new Rete(f, presa).http("POST", host, porta, "/abbina", "", new JSONObject().put("sale", sale).put("prova", firma(k, "app|" + f)).toString()));
        String dati = r.getString("dati");
        if (!java.security.MessageDigest.isEqual(firma(k, "mac|" + f + "|" + dati).getBytes("UTF-8"), r.getString("prova").getBytes("UTF-8"))) throw new java.io.IOException("risposta non autentica");
        JSONObject c = new JSONObject(dati); if (!c.getJSONObject("mac").getString("impronta").equals(f)) throw new java.io.IOException("risposta non autentica");
        c.getJSONObject("mac").put("ip", host); c.getJSONObject("stampante").getString("seriale"); return c;
    }
    private static String firma(byte[] k, String t) throws Exception { Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(k, "HmacSHA256")); return esa(m.doFinal(t.getBytes("UTF-8"))); }
    private static String esa(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
}
