package it.magazzino.ponte;

import android.app.*;
import android.content.*;

/** Riparte all'accensione, dopo un aggiornamento e al controllo periodico. */
public class Avvio extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { Servizio.avvia(c, "controllo");
        // Android chiude la schermata durante l'aggiornamento e non lascia riaprirla da soli.
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) c.getSystemService(NotificationManager.class).notify("aggiornata", 4, new Notification.Builder(c, "avvisi").setSmallIcon(R.drawable.ic_notifica).setContentTitle("Magazzino aggiornato alla " + Aggiorna.nome(c))
                .setContentText("Tocca per riaprire il cruscotto").setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, Principale.class), PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build());
    }
}
