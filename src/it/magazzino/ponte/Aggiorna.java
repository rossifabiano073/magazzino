package it.magazzino.ponte;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Build;
import java.io.*;
import java.security.MessageDigest;
import org.json.*;

/** Aggiorna l'app dal Mac. Il file arriva dal canale cifrato gia' noto e Android accetta solo la stessa firma. */
public class Aggiorna extends BroadcastReceiver {
    private static final long MAX = 50L << 20;

    static int versione(Context c) { try { return (int) c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode(); } catch (PackageManager.NameNotFoundException e) { return Integer.MAX_VALUE; } }
    static String nome(Context c) { try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return ""; } }

    static void controlla(Context c, Dati d, Rete r, String host, int porta, JSONObject app) {
        int nuova = app == null ? 0 : app.optInt("codice");
        if (nuova <= versione(c) || Principale.visibile || !c.getPackageManager().canRequestPackageInstalls()) return;
        long ora = System.currentTimeMillis(); if (Math.abs(ora - d.tentata(nuova)) < 6 * 3600000L) return;
        File f = new File(c.getCacheDir(), "aggiornamento.apk");
        try {
            try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f))) { r.http("GET", host, porta, "/app.apk", d.mac("token"), null, o, MAX); }
            MessageDigest m = MessageDigest.getInstance("SHA-256"); byte[] b = new byte[65536]; int n;
            try (InputStream i = new FileInputStream(f)) { while ((n = i.read(b)) > 0) m.update(b, 0, n); }
            StringBuilder h = new StringBuilder(); for (byte x : m.digest()) h.append(String.format("%02x", x));
            if (!h.toString().equals(app.optString("sha256"))) throw new IOException("aggiornamento non integro");
            d.tentata(nuova, ora);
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
        } catch (Exception e) { android.util.Log.w("Magazzino", "aggiornamento: " + e); d.esitoAggiornamento("alla " + app.optString("nome") + " non riuscito: " + e.getMessage()); }
        finally { f.delete(); }
    }

    @Override public void onReceive(Context c, Intent i) {
        int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        android.util.Log.i("Magazzino", "aggiornamento, esito " + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        Dati.di(c).esitoAggiornamento(s == PackageInstaller.STATUS_SUCCESS ? "" : s == PackageInstaller.STATUS_PENDING_USER_ACTION ? "in attesa della tua conferma nella notifica" : "non riuscito (" + s + "): " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        if (s != PackageInstaller.STATUS_PENDING_USER_ACTION) return;
        // Alcuni telefoni chiedono comunque una conferma: basta toccare la notifica.
        Intent conferma = i.getParcelableExtra(Intent.EXTRA_INTENT); if (conferma == null) return;
        c.getSystemService(NotificationManager.class).notify(2, new Notification.Builder(c, "avvisi").setSmallIcon(R.drawable.ic_notifica).setContentTitle("Aggiornamento pronto").setContentText("Tocca per installarlo")
                .setContentIntent(PendingIntent.getActivity(c, 2, conferma.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build());
    }
}
