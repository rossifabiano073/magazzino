package it.magazzino.ponte;

/** Il pallino emoji piu' vicino a occhio al colore vero della bobina. Telegram non accetta colori liberi nei pulsanti. Vuoto se il colore manca o non e' valido. */
final class Pallino {
    static final String BIANCO = "\u26AA", NERO = "\u26AB", GRIGIO = "\uD83D\uDD18", ROSSO = "\uD83D\uDD34", ARANCIO = "\uD83D\uDFE0", GIALLO = "\uD83D\uDFE1", VERDE = "\uD83D\uDFE2", BLU = "\uD83D\uDD35", VIOLA = "\uD83D\uDFE3", MARRONE = "\uD83D\uDFE4";

    /** Confronto in OKLCH, che segue l'occhio: luce da 0 a 1, forza del colore, tinta in gradi. */
    static String di(String colore) {
        if (colore == null || !colore.matches("#?[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) return "";
        int c = Integer.parseInt(colore.replace("#", "").substring(0, 6), 16); double r = lineare(c >> 16), g = lineare(c >> 8 & 255), b = lineare(c & 255);
        double l = Math.cbrt(.4122214708 * r + .5363325363 * g + .0514459929 * b), m = Math.cbrt(.2119034982 * r + .6806995451 * g + .1073969566 * b), s = Math.cbrt(.0883024619 * r + .2817188376 * g + .6299787005 * b);
        double luce = .2104542553 * l + .7936177850 * m - .0040720468 * s, x = 1.9779984951 * l - 2.4285922050 * m + .4505937099 * s, y = .0259040371 * l + .7827717662 * m - .8086757660 * s, forza = Math.hypot(x, y), tinta = (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
        if (luce < .24 || forza < .03) return luce < .36 ? NERO : luce > .86 ? BIANCO : GRIGIO;
        if (tinta >= 35 && tinta < 105 && luce > .88 && forza < .06) return BIANCO; // avorio e panna
        if (tinta >= 35 && tinta < 105 && (luce < .62 || forza < .10)) return MARRONE; // marroni, beige, legno
        return tinta < 38 ? ROSSO : tinta < 73 ? ARANCIO : tinta < 112 ? GIALLO : tinta < 185 ? VERDE : tinta < 285 ? BLU : tinta < 345 ? VIOLA : ROSSO;
    }
    private static double lineare(int v) { double x = v / 255.0; return x <= .04045 ? x / 12.92 : Math.pow((x + .055) / 1.055, 2.4); }
}
