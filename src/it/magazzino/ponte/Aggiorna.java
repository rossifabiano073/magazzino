package it.magazzino.ponte;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Build;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import org.json.*;

/** Aggiorna l'app dalle versioni pubblicate su GitHub, oppure dal Mac sul canale cifrato gia' noto. Si controlla l'impronta del file e Android accetta solo la stessa firma. */
public class Aggiorna extends BroadcastReceiver {
    private static final long MAX = 50L << 20;
    private static final String ULTIMA = "https://api.github.com/repos/rossifabiano073/magazzino/releases/latest", FILE = "https://github.com/rossifabiano073/magazzino/releases/download/";
    /** Sempre l'ultima versione pubblicata. */
    static final String SCARICA = "https://github.com/rossifabiano073/magazzino/releases/latest/download/Magazzino.apk";

    private static void scarica(String url, OutputStream o, long max) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(10000); h.setReadTimeout(20000); h.setRequestProperty("User-Agent", "Magazzino"); if (h.getResponseCode() != 200) throw new IOException("GitHub ha risposto " + h.getResponseCode());
            try (InputStream i = h.getInputStream()) { byte[] b = new byte[16384]; int n; long tot = 0; while ((n = i.read(b)) > 0) { tot += n; if (tot > max) throw new IOException("file troppo grande"); o.write(b, 0, n); } }
        } finally { h.disconnect(); }
    }
    /** Cerca su GitHub una versione piu' nuova e la segna per il cruscotto. */
    static void cerca(Context c, Dati d) throws IOException, JSONException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); scarica(ULTIMA, b, 1 << 20); String s = b.toString("UTF-8"); d.nuova = Versione.leggi(s, nome(c), FILE); d.ultima = new JSONObject(s).optString("tag_name").replaceFirst("^v", "");
    }
    /** Da solo, senza chiedere nulla, solo dove Android lo permette e a schermata chiusa: altrove serve un tocco sul cruscotto. */
    static boolean daSolo(Context c) { return Build.VERSION.SDK_INT >= 31 && !Principale.visibile && c.getPackageManager().canRequestPackageInstalls(); }
    static void daGithub(Context c, Dati d) {
        JSONObject n = d.nuova; if (n == null) return; installa(c, d, n.optString("nome"), n.optString("sha256"), o -> scarica(n.optString("url"), o, MAX));
    }

    static final String SENZA_RETE = "Aggiornamento non riuscito: controlla che il telefono sia su Internet.", RIPROVA = "Aggiornamento non riuscito. Riprova più tardi.";
    private interface Fonte { void scrivi(OutputStream o) throws IOException; }

    static int versione(Context c) { try { return (int) c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode(); } catch (PackageManager.NameNotFoundException e) { return Integer.MAX_VALUE; } }
    static String nome(Context c) { try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return ""; } }

    static void controlla(Context c, Dati d, Rete r, String host, int porta, JSONObject app) {
        int nuova = app == null ? 0 : app.optInt("codice");
        if (nuova <= versione(c) || Principale.visibile || !c.getPackageManager().canRequestPackageInstalls()) return;
        long ora = System.currentTimeMillis(); if (Math.abs(ora - d.tentata(nuova)) < 6 * 3600000L) return;
        if (installa(c, d, app.optString("nome"), app.optString("sha256"), o -> r.http("GET", host, porta, "/app.apk", d.mac("token"), null, o, MAX))) d.tentata(nuova, ora);
    }
    private static boolean installa(Context c, Dati d, String nome, String impronta, Fonte fonte) {
        File f = new File(c.getCacheDir(), "aggiornamento.apk");
        try {
            try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f))) { fonte.scrivi(o); }
            MessageDigest m = MessageDigest.getInstance("SHA-256"); byte[] b = new byte[65536]; int n;
            try (InputStream i = new FileInputStream(f)) { while ((n = i.read(b)) > 0) m.update(b, 0, n); }
            StringBuilder h = new StringBuilder(); for (byte x : m.digest()) h.append(String.format("%02x", x));
            if (!h.toString().equals(impronta)) throw new IOException("aggiornamento non integro");
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            for (PackageInstaller.SessionInfo s : pi.getMySessions()) try { pi.abandonSession(s.getSessionId()); } catch (SecurityException ignored) { }
            PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            p.setAppPackageName(c.getPackageName()); p.setSize(f.length());
            if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            int id = pi.createSession(p);
            try (PackageInstaller.Session s = pi.openSession(id)) {
                try (InputStream i = new FileInputStream(f); OutputStream o = s.openWrite("app", 0, f.length())) { while ((n = i.read(b)) > 0) o.write(b, 0, n); s.fsync(o); }
                s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Aggiorna.class), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
            }
            return true;
        } catch (Exception e) { android.util.Log.w("Magazzino", "aggiornamento: " + e); d.esitoAggiornamento(e instanceof UnknownHostException ? SENZA_RETE : RIPROVA); return false; }
        finally { f.delete(); }
    }

    @Override public void onReceive(Context c, Intent i) {
        int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        android.util.Log.i("Magazzino", "aggiornamento, esito " + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        Dati.di(c).esitoAggiornamento(s == PackageInstaller.STATUS_SUCCESS ? "" : s == PackageInstaller.STATUS_PENDING_USER_ACTION ? "Tocca Aggiorna, poi Installa nella finestra di Android." : RIPROVA);
        if (s != PackageInstaller.STATUS_PENDING_USER_ACTION) return;
        // Alcuni telefoni chiedono comunque una conferma: basta toccare la notifica.
        Intent conferma = i.getParcelableExtra(Intent.EXTRA_INTENT); if (conferma == null) return;
        if (Principale.visibile) { c.startActivity(conferma.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
        c.getSystemService(NotificationManager.class).notify(2, new Notification.Builder(c, Servizio.canale("avvisi")).setSmallIcon(R.drawable.ic_notifica).setContentTitle("Aggiornamento pronto").setContentText("Tocca per installarlo: l'app si chiude per qualche secondo")
                .setContentIntent(PendingIntent.getActivity(c, 2, conferma.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build());
    }
}
