package it.magazzino.ponte;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Bobina vista di fronte: flangia scura, filo del colore del filamento con il suo riflesso, mozzo. Quanto e' spesso il filo dice quanto ne resta. */
final class Bobina extends Drawable {
    private static final float[] PUNTI = {0, .10f, .27f, .42f, .5f, .58f, .76f, .92f, 1};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final int colore; private final float parte, dp; private final boolean ignota;
    private Shader flangia, filo;

    /** @param colore "#RRGGBB"; null per una bobina vuota, testo vuoto o sbagliato se non si conosce, @param parte da 0 (finita) a 1 (piena) */
    Bobina(String colore, double parte, float dp) {
        int c = 0; boolean no = false; if (colore != null) try { c = Color.parseColor(colore) | 0xFF000000; } catch (RuntimeException e) { no = true; }
        this.colore = c; ignota = no; this.dp = dp; this.parte = c == 0 || parte <= 0 ? 0 : (float) (.38 + .62 * Math.min(1, parte)); // mai meno del 38%: il colore si deve vedere
    }

    private int verso(int q, float a) { return Color.rgb(Math.round(Color.red(colore) + (q - Color.red(colore)) * a), Math.round(Color.green(colore) + (q - Color.green(colore)) * a), Math.round(Color.blue(colore) + (q - Color.blue(colore)) * a)); }
    private float luce() { return (.2126f * Color.red(colore) + .7152f * Color.green(colore) + .0722f * Color.blue(colore)) / 255; }

    @Override protected void onBoundsChange(Rect b) {
        float r = Math.min(b.width(), b.height()) / 2f, x = b.exactCenterX(), y = b.exactCenterY(); if (r <= 0) return;
        flangia = new RadialGradient(x, y, r, new int[]{0xFF191D1B, 0xFF191D1B, 0xFF252B28}, new float[]{0, .27f, 1}, Shader.TileMode.CLAMP);
        boolean nera = luce() < .06f; int base = nera ? verso(255, .13f) : verso(0, .04f), chiaro = verso(255, nera ? .42f : .34f), ombra = verso(0, nera ? 0 : .2f);
        filo = new SweepGradient(x, y, new int[]{chiaro, base, ombra, base, chiaro, base, ombra, base, chiaro}, PUNTI); Matrix m = new Matrix(); m.setRotate(-135, x, y); filo.setLocalMatrix(m);
    }
    private void cerchio(Canvas k, Rect b, float r, int c, Shader s) { p.setStyle(Paint.Style.FILL); p.setColor(c); p.setShader(s); k.drawCircle(b.exactCenterX(), b.exactCenterY(), r, p); p.setShader(null); }
    private void giro(Canvas k, Rect b, float r, float spesso, int c) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(spesso); p.setColor(c); k.drawCircle(b.exactCenterX(), b.exactCenterY(), r, p); }

    @Override public void draw(Canvas k) {
        Rect b = getBounds(); float r = Math.min(b.width(), b.height()) / 2f, mozzo = r * .27f; if (r <= 0) return;
        cerchio(k, b, r * .98f, 0xFF000000, flangia);
        if (parte > 0) {
            float fuori = mozzo + (r * .91f - mozzo) * parte, l = luce(), passo = 2.2f * dp; cerchio(k, b, fuori, 0xFF000000, filo);
            for (float s = mozzo + passo; s < fuori - dp; s += passo) giro(k, b, s, .5f * dp, l > .5f ? 0x21000000 : l < .06f ? 0x12FFFFFF : 0x33000000);
            if (l < .2f) giro(k, b, fuori - .6f * dp, 1.2f * dp, verso(255, .5f)); // nero e viola si staccano dalla flangia
        }
        giro(k, b, r * .965f, Math.max(dp, r * .03f), 0xFF59635D);
        if (ignota) { // il colore non si conosce: non se ne inventa uno
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFA3B0A9); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(r); k.drawText("?", b.exactCenterX(), b.exactCenterY() - (p.ascent() + p.descent()) / 2, p); return;
        }
        cerchio(k, b, mozzo, 0xFF2B322E, null); cerchio(k, b, mozzo * .86f, 0xFF1B201D, null); cerchio(k, b, mozzo * .5f, 0xFF000000, null);
    }
    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
