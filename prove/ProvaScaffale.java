package it.magazzino.ponte;

import java.util.*;
import org.json.*;

/** Filtri e bobine uguali raccolte insieme nella pagina Magazzino. */
public final class ProvaScaffale {
    static int no;
    static void v(String n, boolean x, Object extra) { if (!x) no++; System.out.println((x ? "ok   " : "NO   ") + n + (x ? "" : "  " + extra)); }
    static String b(String id, String nome, String c, double r) { return "{id:'" + id + "',nome:'" + nome + "',colore:'" + c + "',resto:" + r + ",totale:1000}"; }
    static String ids(List<JSONObject> l) { StringBuilder s = new StringBuilder(); for (JSONObject x : l) s.append(x.optString("id")); return s.toString(); }
    static String gr(JSONArray m, String f) { StringBuilder s = new StringBuilder(); for (List<JSONObject> g : Scaffale.gruppi(Scaffale.filtra(m, f))) s.append(ids(g)).append(' '); return s.toString().trim(); }
    public static void main(String[] a) {
        JSONArray m = new JSONArray("[" + String.join(",", b("A", "PETG Matte Nero", "#000000", 1000), b("B", "PLA Basic Bianco giada", "#FFFFFF", 1000), b("C", "PETG Matte Nero", "#000000", 455), b("D", "PLA Basic Bianco giada", "#ffffff", 60), b("E", "PLA Basic Nero", "#000000", 1000), b("F", "PLA Silk Oro", "#D4AF37", 0)) + "]");
        v("uguali insieme, stesso colore ma altro materiale no", gr(m, "Tutte").equals("DB F CA E"), gr(m, "Tutte"));
        v("filtri", Scaffale.filtri(m).toString().equals("{Tutte=6, Aperte=2, Quasi finite=2, PLA=4, PETG=2}"), Scaffale.filtri(m));
        v("materiale", gr(m, "PETG").equals("CA"), gr(m, "PETG")); v("aperte: solo quelle iniziate", gr(m, "Aperte").equals("D C"), gr(m, "Aperte")); v("quasi finite", gr(m, "Quasi finite").equals("D F"), gr(m, "Quasi finite"));
        List<List<JSONObject>> g = Scaffale.gruppi(Scaffale.filtra(m, "Tutte")); v("totale del gruppo", Scaffale.somma(g.get(0), "resto") == 1060, "");
        v("avvisi", Scaffale.avviso(g.get(0)).equals("1 quasi finita") && Scaffale.avviso(g.get(1)).equals("Finita") && Scaffale.avviso(g.get(2)).isEmpty() && Scaffale.avviso(Arrays.asList(new JSONObject("{resto:0}"), new JSONObject("{resto:9}"))).equals("1 quasi finita, 1 finita"), "");
        v("magazzino vuoto", Scaffale.filtri(new JSONArray()).size() == 1 && Scaffale.gruppi(new ArrayList<>()).isEmpty(), ""); v("un solo materiale: niente filtro", Scaffale.filtri(new JSONArray("[" + b("A", "PLA X", "#111111", 1000) + "]")).size() == 1, "");
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no);
    }
}
