package it.magazzino.ponte;

import android.content.Context;
import android.graphics.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.*;
import android.os.*;
import android.util.Size;
import android.view.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.function.Consumer;

/** La fotocamera posteriore con lettura dei codici. Le immagini restano in memoria: niente si salva e niente si manda. */
@SuppressWarnings("deprecation") final class Occhio extends TextureView implements TextureView.SurfaceTextureListener {
    private final Consumer<String> letto; private final Consumer<String> guasto; private final Handler ui = new Handler(Looper.getMainLooper()); private final Lettore lettore = new Lettore();
    private HandlerThread filo; private Handler dietro; private CameraDevice camera; private CameraCaptureSession sessione; private ImageReader foto; private Size misura; private boolean vuole; private int giro, verso = -1;

    Occhio(Context c, Consumer<String> letto, Consumer<String> guasto) { super(c); this.letto = letto; this.guasto = guasto; setSurfaceTextureListener(this); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

    void apri() { if (vuole) return; vuole = true; if (isAvailable()) comincia(); }
    void chiudi() {
        vuole = false; giro++; if (sessione != null) try { sessione.close(); } catch (RuntimeException ignored) { } sessione = null; if (camera != null) camera.close(); camera = null;
        ImageReader f = foto; HandlerThread t = filo; foto = null; filo = null; if (t != null) { new Handler(t.getLooper()).post(() -> { if (f != null) f.close(); t.quitSafely(); }); } // si chiude nel suo filo: una lettura a meta' finisce prima
    }
    private void comincia() {
        if (!vuole || camera != null || filo != null) return; final int mio = ++giro; CameraManager m = getContext().getSystemService(CameraManager.class);
        try {
            String id = null; for (String x : m.getCameraIdList()) { Integer v = m.getCameraCharacteristics(x).get(CameraCharacteristics.LENS_FACING); if (id == null || v != null && v == CameraCharacteristics.LENS_FACING_BACK) { id = x; if (v != null && v == CameraCharacteristics.LENS_FACING_BACK) break; } }
            if (id == null) { guasto.accept("Questo telefono non ha una fotocamera utilizzabile."); return; }
            StreamConfigurationMap s = m.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP); misura = scegli(s.getOutputSizes(ImageFormat.YUV_420_888), s.getOutputSizes(SurfaceTexture.class));
            filo = new HandlerThread("occhio"); filo.start(); dietro = new Handler(filo.getLooper()); foto = ImageReader.newInstance(misura.getWidth(), misura.getHeight(), ImageFormat.YUV_420_888, 2); foto.setOnImageAvailableListener(f -> guarda(f, mio), dietro); verso = -1; gira();
            m.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice c) { if (mio != giro) { c.close(); return; } camera = c; mostra(mio); }
                @Override public void onDisconnected(CameraDevice c) { c.close(); perso(mio, "La fotocamera serve a un'altra app."); }
                @Override public void onError(CameraDevice c, int e) { c.close(); perso(mio, "La fotocamera non parte."); }
            }, ui);
        } catch (CameraAccessException | SecurityException | IllegalArgumentException | NullPointerException e) { android.util.Log.w("Magazzino", "fotocamera: " + e); perso(mio, "La fotocamera non parte."); }
    }
    private void perso(int mio, String perche) { if (mio != giro) return; camera = null; chiudi(); guasto.accept(perche); }
    /** Vicina a 1280x720, la stessa per lo schermo e per la lettura. */
    private static Size scegli(Size[] a, Size[] b) {
        List<Size> l = new ArrayList<>(Arrays.asList(a)); l.retainAll(Arrays.asList(b)); if (l.isEmpty()) l = Arrays.asList(a); Size r = null; long d = Long.MAX_VALUE;
        for (Size x : l) { long q = Math.abs((long) x.getWidth() * x.getHeight() - 1280 * 720) + (x.getWidth() * 9 == x.getHeight() * 16 ? 0 : 100000); if (q < d) { d = q; r = x; } } return r;
    }
    private void mostra(int mio) {
        SurfaceTexture t = getSurfaceTexture(); if (t == null || foto == null) { perso(mio, "La fotocamera non parte."); return; } t.setDefaultBufferSize(misura.getWidth(), misura.getHeight()); Surface s = new Surface(t);
        try {
            CaptureRequest.Builder r = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW); r.addTarget(s); r.addTarget(foto.getSurface()); r.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            camera.createCaptureSession(Arrays.asList(s, foto.getSurface()), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession x) { if (mio != giro) return; sessione = x; try { x.setRepeatingRequest(r.build(), null, ui); } catch (CameraAccessException | IllegalStateException e) { perso(mio, "La fotocamera non parte."); } }
                @Override public void onConfigureFailed(CameraCaptureSession x) { perso(mio, "La fotocamera non parte."); }
            }, ui);
        } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) { perso(mio, "La fotocamera non parte."); }
    }
    private void guarda(ImageReader f, int mio) {
        byte[] g; int w, h; try (Image i = f.acquireLatestImage()) {
            if (i == null || mio != giro) return; w = i.getWidth(); h = i.getHeight(); Image.Plane p = i.getPlanes()[0]; ByteBuffer b = p.getBuffer(); int passo = p.getRowStride(); g = new byte[w * h]; for (int y = 0; y < h; y++) { b.position(y * passo); b.get(g, y * w, w); }
        } catch (RuntimeException e) { return; }
        String x = lettore.leggi(g, w, h); if (x != null) ui.post(() -> { if (mio == giro) letto.accept(x); });
    }
    /** L'immagine arriva girata come il sensore: si raddrizza secondo come e' tenuto il telefono, riempiendo il riquadro. */
    private void gira() {
        Display d = getDisplay(); if (d == null || misura == null || getWidth() == 0) return; int v = d.getRotation(); if (v == verso) return; verso = v; Matrix m = new Matrix(); float w = getWidth(), h = getHeight();
        RectF vista = new RectF(0, 0, w, h); if (v == Surface.ROTATION_90 || v == Surface.ROTATION_270) { RectF b = new RectF(0, 0, misura.getHeight(), misura.getWidth()); b.offset(vista.centerX() - b.centerX(), vista.centerY() - b.centerY()); m.setRectToRect(vista, b, Matrix.ScaleToFit.FILL); float s = Math.max(h / misura.getHeight(), w / misura.getWidth()); m.postScale(s, s, vista.centerX(), vista.centerY()); m.postRotate(90 * (v - 2), vista.centerX(), vista.centerY()); }
        else { float r = (float) misura.getWidth() / misura.getHeight(); m.setScale(Math.max(1, h / r / w), Math.max(1, w * r / h), vista.centerX(), vista.centerY()); if (v == Surface.ROTATION_180) m.postRotate(180, vista.centerX(), vista.centerY()); }
        setTransform(m);
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { if (vuole) comincia(); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { verso = -1; gira(); }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { boolean v = vuole; chiudi(); vuole = v; return true; } // se torna, riparte da sola
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { gira(); }
}
