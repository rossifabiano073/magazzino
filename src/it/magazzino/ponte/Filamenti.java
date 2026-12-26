package it.magazzino.ponte;

import java.text.Normalizer;
import java.util.*;
import org.json.*;

/** L'elenco dei filamenti fra cui scegliere: nomi italiani accanto a quelli della scatola, ricerca e filtri per materiale. */
final class Filamenti {
    static final String TUTTI = "Tutti", MIE = "Le mie";
    private static final String[] MATERIALI = {"PLA", "PETG", "TPU", "ABS", "ASA", "PC", "PA", "PET", "PPS"};
    /** Nome sulla scatola=nome italiano|altre parole con cui lo si cerca. */
    private static final String[] TINTE = {
        "Azure=Azzurro", "Bambu Green=Verde Bambu", "Beige=Beige", "Black=Nero", "Blue=Blu", "Lavender=Lavanda|viola", "Mint=Menta|verde", "Navy Blue=Blu navy|scuro marina", "Olive=Oliva|verde", "Orange=Arancione", "Purple=Viola", "Red=Rosso", "Silver=Argento|grigio", "Tangerine Yellow=Giallo mandarino|arancione", "White=Bianco", "Yellow=Giallo",
        "Gray=Grigio", "Grey=Grigio", "Green=Verde", "Brown=Marrone", "Lime=Lime|verde", "Clear Black=Nero trasparente", "Transparent=Trasparente", "Clear=Trasparente", "Blue Gray=Grigio blu", "Gold=Oro|dorato giallo", "Lake Blue=Blu lago|azzurro", "Lime Green=Verde lime", "Nature=Naturale|trasparente", "Cream=Crema|beige bianco", "Dark Gray=Grigio scuro", "Forest Green=Verde foresta|scuro bosco", "Peanut Brown=Marrone arachide|nocciola",
        "Light Blue=Azzurro|blu chiaro", "Pink=Rosa", "Teal=Verde petrolio|blu ottanio", "Brick Red=Rosso mattone", "Indigue Blue=Blu indaco", "Indigo Blue=Blu indaco", "Malachite Green=Verde malachite", "Titan Gray=Grigio titanio", "Violet Purple=Viola violetta",
        "Alpine Green=Verde alpino", "Classic Gold=Oro classico|dorato giallo", "Crimson Red=Rosso cremisi", "Onyx Black=Nero onice", "Royal Purple=Viola reale", "Slate Gray=Grigio ardesia", "Bright Green=Verde brillante|chiaro", "Bronze=Bronzo|marrone", "Cobalt Blue=Blu cobalto", "Cocoa Brown=Marrone cacao", "Cyan=Ciano|azzurro", "Hot Pink=Rosa acceso|fucsia", "Light Gray=Grigio chiaro", "Magenta=Magenta|rosa fucsia", "Pumpkin Orange=Arancione zucca", "Sunflower Yellow=Giallo girasole", "Turquoise=Turchese|azzurro verde", "Jade White=Bianco giada", "Maroon Red=Rosso bordeaux", "Mistletoe Green=Verde vischio", "Indigo Purple=Viola indaco",
        "Nebulae=Nebulosa|viola", "Copper Brown=Marrone rame", "Iridium Gold=Oro iridio|dorato", "Iron Gray=Grigio ferro", "Oxide Green=Verde ossido", "Apple Green=Verde mela|chiaro", "Ash Gray=Grigio cenere", "Bone White=Bianco osso", "Caramel=Caramello|marrone", "Charcoal=Carbone|nero antracite", "Dark Blue=Blu scuro", "Dark Brown=Marrone scuro", "Dark Chocolate=Cioccolato fondente|marrone scuro", "Dark Green=Verde scuro", "Dark Red=Rosso scuro|bordeaux", "Desert Tan=Sabbia del deserto|beige marrone", "Grass Green=Verde erba|prato", "Ice Blue=Blu ghiaccio|azzurro", "Ivory White=Bianco avorio", "Latte Brown=Marrone latte|caffelatte beige", "Lemon Yellow=Giallo limone", "Lilac Purple=Viola lilla", "Mandarin Orange=Arancione mandarino", "Marine Blue=Blu marino|marina", "Nardo Gray=Grigio Nardo", "Plum=Prugna|viola", "Sakura Pink=Rosa sakura|ciliegio", "Scarlet Red=Rosso scarlatto", "Sky Blue=Azzurro cielo|celeste blu", "Terracotta=Terracotta|marrone arancione",
        "Red Granite=Granito rosso", "White Marble=Marmo bianco", "Copper=Rame|marrone", "Baby Blue=Azzurro pastello|celeste blu", "Candy Red=Rosso caramella", "Candy Green=Verde caramella", "Champagne=Champagne|oro beige", "Rose Gold=Oro rosa", "Cherry Pink=Rosa ciliegia", "Light Jade=Giada chiaro|verde", "Mellow Yellow=Giallo tenue|chiaro",
        "Black Walnut=Noce nero|legno marrone", "Classic Birch=Betulla classica|legno beige", "Clay Brown=Marrone argilla|legno", "Ochre Yellow=Giallo ocra|legno", "Rosewood=Palissandro|legno marrone rosso", "White Oak=Rovere bianco|legno quercia", "Burgundy Red=Rosso borgogna|bordeaux", "Iris Purple=Viola iris", "Jeans Blue=Blu jeans", "Lava Gray=Grigio lava", "Matcha Green=Verde matcha", "Royal Blue=Blu reale", "Neon Green=Verde neon|fluo", "Light Cyan=Ciano chiaro|azzurro", "Neon Orange=Arancione neon|fluo"};
    /** Lo stesso colore nelle due lingue: chi cerca "white" trova anche i nomi gia' italiani, e il contrario. */
    private static final String[] UGUALI = {"bianco white", "nero black", "grigio gray grey", "rosso red", "blu blue", "azzurro celeste", "verde green", "giallo yellow", "arancione arancio orange", "viola purple violet", "rosa pink", "marrone brown", "oro gold dorato", "argento silver", "trasparente transparent clear", "scuro dark", "chiaro light"};
    private static final Map<String, String[]> IT = new HashMap<>(); private static final Map<String, String[]> PARI = new HashMap<>();
    static { for (String s : TINTE) { int i = s.indexOf('='); IT.put(s.substring(0, i).toLowerCase(Locale.ROOT), (s.substring(i + 1) + "| ").split("\\|")); } for (String s : UGUALI) for (String x : s.split(" ")) PARI.put(x, s.split(" ")); }

    /** Senza maiuscole, accenti e segni. */
    static List<String> parole(String s) { List<String> l = new ArrayList<>(); for (String x : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) if (!x.isEmpty()) l.add(x); return l; }
    private static String[] tinta(JSONObject t) { String tipo = t.optString("tipo"), n = t.optString("nome"); return tipo.isEmpty() || !n.startsWith(tipo + " ") ? null : IT.get(n.substring(tipo.length() + 1).trim().toLowerCase(Locale.ROOT)); }
    /** "PLA Basic Nero" per "PLA Basic Black". I nomi gia' italiani, o che non si conoscono, restano come sono. */
    static String nome(JSONObject t) { String[] x = tinta(t); return x == null ? t.optString("nome") : t.optString("tipo") + " " + x[0]; }
    /** Il colore come e' scritto sulla scatola, se e' diverso da quello mostrato; altrimenti "". */
    static String scatola(JSONObject t) { String o = t.optString("nome"); return nome(t).equalsIgnoreCase(o) ? "" : o.substring(t.optString("tipo").length() + 1).trim(); }
    /** Solo il colore, senza il tipo. */
    static String colore(JSONObject t) { String n = nome(t), y = t.optString("tipo"); return !y.isEmpty() && n.startsWith(y + " ") ? n.substring(y.length() + 1) : n; }
    static String materiale(JSONObject t) { String m = t.optString("tipo", t.optString("nome")).split("[ -]")[0]; return m.startsWith("PA") ? "PA" : m; }

    static final class Voce { final JSONObject t; final boolean mia; private final Set<String> parole = new HashSet<>();
        Voce(JSONObject t, boolean mia) { this.t = t; this.mia = mia; String[] x = tinta(t); for (String s : parole(t.optString("tipo") + " " + t.optString("nome") + " " + nome(t) + " " + (x == null ? "" : x[1]))) parole.addAll(Arrays.asList(PARI.getOrDefault(s, new String[]{s}))); }
        /** Ogni parola scritta deve essere l'inizio di una delle sue, in qualsiasi ordine. "bianca" vale "bianco". */
        boolean trova(List<String> cerca) { for (String c : cerca) { boolean si = false; for (String s : parole) if (s.startsWith(c) || c.length() > 3 && c.endsWith("a") && s.equals(c.substring(0, c.length() - 1) + "o")) { si = true; break; } if (!si) return false; } return true; } }

    /** Prima i filamenti gia' usati, poi il catalogo, PLA e PETG davanti. */
    static List<Voce> leggi(JSONObject catalogo) {
        List<Voce> l = new ArrayList<>(); for (String k : new String[]{"miei", "altri"}) { JSONArray a = catalogo.optJSONArray(k); for (int i = 0; a != null && i < a.length(); i++) if (a.optJSONObject(i) != null) l.add(new Voce(a.optJSONObject(i), k.equals("miei"))); }
        l.sort(Comparator.comparing((Voce v) -> !v.mia).thenComparingInt(v -> posto(materiale(v.t))).thenComparing(v -> v.t.optString("tipo")).thenComparing(v -> nome(v.t))); return l;
    }
    private static int posto(String m) { int i = Arrays.asList(MATERIALI).indexOf(m); return i < 0 ? 99 : i; }
    static List<String> filtri(List<Voce> l) { TreeSet<String> m = new TreeSet<>(Comparator.comparingInt(Filamenti::posto).thenComparing(Comparator.naturalOrder())); boolean mie = false; for (Voce v : l) { m.add(materiale(v.t)); mie |= v.mia; } List<String> r = new ArrayList<>(); r.add(TUTTI); if (mie) r.add(MIE); r.addAll(m); return r; }
    static List<Voce> scegli(List<Voce> l, String filtro, String cerca) { List<String> p = parole(cerca); List<Voce> r = new ArrayList<>(); for (Voce v : l) if ((filtro.equals(TUTTI) || filtro.equals(MIE) && v.mia || filtro.equals(materiale(v.t))) && v.trova(p)) r.add(v); return r; }
}
