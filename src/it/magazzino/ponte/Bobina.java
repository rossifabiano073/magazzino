package it.magazzino.ponte;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Bobina vista di fronte: il colore e' quello del filamento, lo spessore dell'avvolgimento quanto ne resta (mai troppo sottile, o il colore non si vede). */
final class Bobina extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final int colore, bordo, fondo; private final float parte;

    /** parte: da 0 (vuota) a 1 (piena). */
    Bobina(String colore, double parte, int bordo, int fondo) {
        int c; try { c = Color.parseColor(colore) | 0xFF000000; } catch (RuntimeException e) { c = 0; parte = 0; }
        this.colore = c; this.bordo = bordo; this.fondo = fondo; this.parte = parte <= 0 ? 0 : (float) (.3 + .7 * Math.min(1, parte));
    }

    @Override public void draw(Canvas k) {
        Rect b = getBounds(); float r = Math.min(b.width(), b.height()) / 2f, x = b.exactCenterX(), y = b.exactCenterY(), mozzo = r * .30f, filo = mozzo + (r * .84f - mozzo) * parte, linea = Math.max(1, r * .035f);
        // flangia
        p.setStyle(Paint.Style.FILL); p.setColor(bordo); p.setAlpha(45); k.drawCircle(x, y, r * .96f, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(linea * 1.4f); p.setColor(bordo); k.drawCircle(x, y, r - linea, p);
        if (parte > 0) {
            p.setStyle(Paint.Style.FILL); p.setColor(colore); k.drawCircle(x, y, filo, p);
            // luce dall'alto e spire
            p.setColor(0xFF000000); p.setShader(new RadialGradient(x - r * .25f, y - r * .3f, r * 1.2f, new int[]{0x40FFFFFF, 0x00FFFFFF, 0x33000000}, new float[]{0, .6f, 1}, Shader.TileMode.CLAMP)); k.drawCircle(x, y, filo, p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, linea * .5f)); boolean scuro = Color.luminance(colore) < .2f;
            for (float s = mozzo + r * .09f; s < filo - linea; s += r * .09f) { p.setColor(scuro ? 0x30FFFFFF : 0x1F000000); k.drawCircle(x, y, s, p); }
            p.setStrokeWidth(linea * .7f); p.setColor(bordo); k.drawCircle(x, y, filo, p); // il bianco resta visibile sul bianco
        }
        // mozzo con quattro razze e foro
        p.setStyle(Paint.Style.FILL); p.setColor(fondo); k.drawCircle(x, y, mozzo, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(linea); p.setColor(bordo); k.drawCircle(x, y, mozzo, p);
        for (int i = 0; i < 4; i++) { double a = Math.PI / 4 + i * Math.PI / 2; float c = (float) Math.cos(a), s = (float) Math.sin(a); k.drawLine(x + c * r * .11f, y + s * r * .11f, x + c * mozzo, y + s * mozzo, p); }
        p.setStyle(Paint.Style.FILL); k.drawCircle(x, y, r * .11f, p);
    }
    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
