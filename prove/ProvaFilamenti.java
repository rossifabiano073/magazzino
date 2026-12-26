package it.magazzino.ponte;

import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Ricerca e nomi dei filamenti, sull'elenco vero mandato dal dispositivo. */
public final class ProvaFilamenti {
    static int no; static List<Filamenti.Voce> l;
    static void v(String n, boolean x, Object e) { if (!x) no++; System.out.println((x ? "ok   " : "NO   ") + n + (x ? "" : "  " + e)); }
    static List<String> c(String filtro, String q) { List<String> r = new ArrayList<>(); for (Filamenti.Voce x : Filamenti.scegli(l, filtro, q)) r.add(Filamenti.nome(x.t)); return r; }
    static List<String> c(String q) { return c(Filamenti.TUTTI, q); }
    public static void main(String[] a) throws Exception {
        if (a.length == 0 || a[0].isEmpty()) { System.out.println("saltata: serve l'elenco del dispositivo (risposta di /catalogo) come secondo argomento"); return; }
        JSONObject j = new JSONObject(new String(Files.readAllBytes(Path.of(a[0])), "UTF-8")); l = Filamenti.leggi(j); int tutti = j.getJSONArray("miei").length() + j.getJSONArray("altri").length(); v("ci sono tutti", l.size() == tutti && c("").size() == tutti && c("  ").size() == tutti, l.size());
        v("prima le mie", l.get(0).mia && l.get(11).mia && !l.get(12).mia, 0); v("\"bianco pla\" trova PLA Basic Bianco giada, per primo", c("bianco pla").get(0).equals("PLA Basic Bianco giada") && c("PLA  BIANCO").equals(c("bianco pla")), c("bianco pla")); v("white trova anche i nomi italiani", c("white pla").equals(c("bianco pla")), c("white pla"));
        v("nero trova i Black del catalogo", c("nero").contains("PLA-CF Nero") && c("nero").contains("PLA Basic Nero") && c("nero").contains("PLA Matte Carbone"), c("nero")); v("rosa non e' rosso", c("rosa").contains("PLA Basic Rosa") && !c("rosa").contains("PLA Basic Rosso"), c("rosa")); v("rosso trova bordeaux e Scarlet", c("rosso").contains("PLA Basic Rosso bordeaux") && c("rosso").contains("PLA Matte Rosso scarlatto"), c("rosso")); v("al femminile", c("bianca").equals(c("bianco")) && c("nera").equals(c("nero")), c("nera"));
        v("senza accenti e a meta' parola", c("pètg bl").equals(c("PETG bl")) && c("petg bl").contains("PETG Basic Blu navy"), c("petg bl")); v("nome della scatola", c("scarlet").equals(Collections.singletonList("PLA Matte Rosso scarlatto")), c("scarlet")); v("tipo con segni", c("pla-cf").size() == 7 && c("tpu 95a").size() == 6 && c("silk+ verde").contains("PLA Silk+ Verde caramella"), c("pla-cf")); v("nessuno", c("zzz").isEmpty() && c("nero zzz").isEmpty(), 0);
        v("filtri", Filamenti.filtri(l).equals(Arrays.asList("Tutti", "Le mie", "PLA", "PETG", "TPU", "ABS", "ASA", "PC", "PA", "PET", "PPS")), Filamenti.filtri(l)); v("filtro e ricerca insieme", c("PETG", "nero").contains("PETG Matte Nero") && !c("PETG", "nero").contains("PLA Basic Nero") && c(Filamenti.MIE, "nero").size() == 2, c("PETG", "nero"));
        int quanti = 0; List<String> senza = new ArrayList<>(); for (Filamenti.Voce x : l) if (!x.mia) { String n = x.t.getString("nome"); if (Filamenti.scatola(x.t).isEmpty() && !n.matches(".*(Beige|Lime|Magenta|Champagne|Terracotta)$")) senza.add(n); quanti++; } v("ogni colore del catalogo ha il nome italiano", senza.isEmpty() && quanti > 200, senza);
        JSONObject s = new JSONObject().put("tipo", "PLA Basic").put("nome", "PLA Basic Ultrablack"); v("colore mai visto: resta com'e'", Filamenti.nome(s).equals("PLA Basic Ultrablack") && Filamenti.scatola(s).isEmpty() && Filamenti.colore(s).equals("Ultrablack") && Filamenti.nome(new JSONObject().put("nome", "Boh")).equals("Boh"), Filamenti.nome(s));
        System.out.println(no == 0 ? "TUTTO OK" : "ERRORI: " + no); System.exit(no == 0 ? 0 : 1);
    }
}
