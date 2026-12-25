package it.magazzino.ponte;

import android.content.*;

/** Riparte all'accensione, dopo un aggiornamento e al controllo periodico. */
public class Avvio extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { Servizio.avvia(c, "controllo"); }
}
