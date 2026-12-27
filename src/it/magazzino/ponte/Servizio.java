package it.magazzino.ponte;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Con l'hotspot del telefono attivo, o sul Wi-Fi di casa, resta collegato alla A1, registra le stampe finite e le consegna al Mac. */
public class Servizio extends Service {
    static final String CAMBIATO = "it.magazzino.ponte.CAMBIATO";
    private static final String FISSO = "collegamento", AVVISI = "avvisi", FERMA = "ferma", NOTTE = "notte";
    /** Di notte le notifiche restano visibili ma non suonano: per pausa e interruzione suona Telegram. */
    static String canale(String c) { return Quadro.notte(java.time.LocalTime.now()) ? NOTTE : c; }
    private volatile boolean stampa;
    private Dati d;
    private ConnectivityManager cm;
    private PowerManager.WakeLock sveglia, veglia; private ScheduledFuture<?> alleSette; private boolean daRiaccendere;
    private final ExecutorService posta = Executors.newSingleThreadExecutor();
    private final ExecutorService previsioni = Executors.newSingleThreadExecutor(); // legge i grammi a inizio stampa senza fermare l'ascolto
    private String prevista = ""; private int tentativi; private long ultimaPrevisione; private volatile boolean leggo;
    private final ScheduledExecutorService comandi = Executors.newSingleThreadScheduledExecutor(); // a parte: la posta puo' restare ferma a cercare il dispositivo
    private int numero = 40000 + new Random().nextInt(100000);
    private final Object avviso = new Object();
    private volatile Network rete;
    private volatile Thread filo;
    private volatile Mqtt mqtt;
    private boolean chiamato;
    private String mostrato = "";
    private static final long ATTESA_VERSIONE = 60000;
    private long ultimaPosta, ultimaRicercaMac = -600000, ultimaLettura, ultimoSchermo, prossimaVersione;
    private Thread filoTelegram; private final Object codaTelegram = new Object(); private boolean chiamatoTelegram;

    static void avvia(Context c, String azione) {
        try { c.startForegroundService(new Intent(c, Servizio.class).setAction(azione)); }
        catch (RuntimeException e) { android.util.Log.w("Magazzino", "avvio rimandato: " + e.getMessage()); }
    }

    private final ConnectivityManager.NetworkCallback ascolto = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { rete = n; stacca(); sveglia(); svegliaTelegram(); }
        @Override public void onLost(Network n) { if (n.equals(rete)) { rete = null; stacca(); sveglia(); } }
    };
    private final BroadcastReceiver hotspotCambiato = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { sveglia(); } };

    /** Indirizzi del telefono sulle reti che crea lui (hotspot): Android non le elenca fra i Wi-Fi a cui e' collegato. */
    private List<InterfaceAddress> hotspot() {
        List<InterfaceAddress> l = new ArrayList<>(); Network n = rete;
        LinkProperties lp = n == null ? null : cm.getLinkProperties(n); String mia = lp == null ? null : lp.getInterfaceName();
        try {
            for (NetworkInterface i : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!i.isUp() || i.isLoopback() || i.isPointToPoint() || i.getName().equals(mia) || !i.getName().matches("(ap|swlan|softap|wlan|wifi|wl|br|bridge)[\\w.-]*")) continue;
                for (InterfaceAddress a : i.getInterfaceAddresses()) if (a.getAddress() instanceof Inet4Address && a.getAddress().isSiteLocalAddress() && a.getNetworkPrefixLength() >= 16) l.add(a);
            }
        } catch (SocketException e) { android.util.Log.i("Magazzino", "interfacce: " + e); }
        return l;
    }
    private static boolean vicino(InterfaceAddress i, InetAddress a) {
        byte[] x = i.getAddress().getAddress(), y = a.getAddress(); if (y.length != 4) return false;
        int m = -1 << (32 - i.getNetworkPrefixLength()); return (java.nio.ByteBuffer.wrap(x).getInt() & m) == (java.nio.ByteBuffer.wrap(y).getInt() & m);
    }
    private boolean assente() { return rete == null && hotspot().isEmpty(); }
    /** Reti in cui cercare: prima quella creata dal telefono, poi il Wi-Fi a cui e' collegato. */
    private List<InterfaceAddress> vicine() {
        List<InterfaceAddress> l = hotspot(); Network n = rete; LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
        if (lp != null) try { NetworkInterface i = NetworkInterface.getByName(lp.getInterfaceName()); if (i != null) for (InterfaceAddress a : i.getInterfaceAddresses()) if (a.getAddress() instanceof Inet4Address && a.getAddress().isSiteLocalAddress()) l.add(a); } catch (SocketException ignored) { }
        return l;
    }
    private String cerca(String impronta, int porta) throws Exception {
        for (InterfaceAddress i : vicine()) { String h = rete(impronta).cerca(i.getAddress(), porta); if (h != null) return h; }
        return null;
    }

    @Override public void onCreate() {
        super.onCreate();
        d = Dati.di(this); cm = getSystemService(ConnectivityManager.class);
        sveglia = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "magazzino:stampa"); sveglia.setReferenceCounted(false);
        veglia = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "magazzino:notte"); veglia.setReferenceCounted(false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(FISSO, "Collegamento alla stampante", NotificationManager.IMPORTANCE_LOW));
        nm.deleteNotificationChannel("stampe"); // fino alla 2.8
        nm.createNotificationChannel(new NotificationChannel(AVVISI, "Fine stampa, bobine e aggiornamenti", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(FERMA, "Stampa in pausa o interrotta", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(NOTTE, "Avvisi di notte, senza suono", NotificationManager.IMPORTANCE_LOW));
        stampa = d.memoria().has("corrente");
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notifica(d.statoA1), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE); else startForeground(1, notifica(d.statoA1));
        cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), ascolto);
        IntentFilter h = new IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(hotspotCambiato, h, RECEIVER_EXPORTED); else registerReceiver(hotspotCambiato, h);
        filo = new Thread(this::ciclo, "stampante"); filo.start(); d.raccogli(); avvisaDomande();
        d.telegram.toglie = id -> { boolean si = d.togliInterrotta(id); cambiato(); return si; };
        filoTelegram = new Thread(this::telegram, "telegram"); filoTelegram.start(); persa();
        prossimaVersione = SystemClock.elapsedRealtime() + ATTESA_VERSIONE; comandi.schedule(() -> posta.execute(() -> aggiorna(false)), ATTESA_VERSIONE + 1000, TimeUnit.MILLISECONDS); // prima si sente la stampante: potrebbe essere al lavoro
    }

    /** Chiudere il collegamento cifrato scrive in rete: dal filo principale Android ferma l'app. */
    private void stacca() { Mqtt m = mqtt; if (m != null) new Thread(m::close, "stacca").start(); }

    @Override public int onStartCommand(Intent i, int f, int id) {
        // Controllo ogni 15 minuti anche a telefono fermo: riprende collegamento e consegne.
        getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 15 * 60000L,
                PendingIntent.getBroadcast(this, 0, new Intent(this, Avvio.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        if (i != null && "riprova".equals(i.getAction())) { ultimaRicercaMac = -600000; stacca(); }
        if (i != null && "comando".equals(i.getAction())) { String a = i.getStringExtra("azione"), l = i.getStringExtra("lavoro"); int v = i.getIntExtra("valore", 0); if (a != null) comandi.execute(() -> comanda(a, v, l)); return START_STICKY; }
        if (i != null && "telegram".equals(i.getAction())) { svegliaTelegram(); avvisaDomande(); consegna(true); return START_STICKY; }
        if (i != null && "risposta".equals(i.getAction())) { avvisaDomande(); try { comandi.schedule(() -> { svegliaTelegram(); avvisaDomande(); consegna(true); }, Domande.RIPENSAMENTO + 300, TimeUnit.MILLISECONDS); } catch (RejectedExecutionException ignored) { } return START_STICKY; } // prima si puo' annullare
        if (i != null && "correggi".equals(i.getAction())) { Correzione c = d.correzione; if (c != null) try { comandi.schedule(() -> { try { posta.execute(() -> correggi(c)); } catch (RejectedExecutionException ignored) { } }, Math.max(0, c.dopo - System.currentTimeMillis()), TimeUnit.MILLISECONDS); } catch (RejectedExecutionException ignored) { } return START_STICKY; }
        if (i != null && "chiama".equals(i.getAction())) { try { posta.execute(this::chiamate); } catch (RejectedExecutionException ignored) { } return START_STICKY; }
        if (i != null && "prova".equals(i.getAction())) { new Thread(this::provaTelegram, "prova-telegram").start(); return START_STICKY; }
        if (i != null && "abbina".equals(i.getAction())) { String c = i.getStringExtra("codice"); if (c != null) posta.execute(() -> abbina(c)); return START_STICKY; }
        if (i != null && "aggiorna".equals(i.getAction())) { d.aggiorno = true; cambiato(); posta.execute(() -> aggiorna(true)); return START_STICKY; }
        sveglia.acquire(30000); notte(); sveglia(); consegna(true); avvisaDomande(); posta.execute(() -> aggiorna(false));
        return START_STICKY;
    }

    @Override public void onDestroy() {
        filoTelegram = null; svegliaTelegram(); cm.unregisterNetworkCallback(ascolto); unregisterReceiver(hotspotCambiato); Thread t = filo; filo = null; if (t != null) t.interrupt(); stacca();
        comandi.shutdownNow(); posta.shutdownNow(); previsioni.shutdownNow(); if (sveglia.isHeld()) sveglia.release(); if (veglia.isHeld()) veglia.release(); super.onDestroy();
    }
    @Override public IBinder onBind(Intent i) { return null; }

    private void sveglia() { synchronized (avviso) { chiamato = true; avviso.notifyAll(); } }
    private void attendi(long ms) throws InterruptedException { synchronized (avviso) { if (!chiamato) avviso.wait(ms); chiamato = false; } }

    private void abbina(String codice) {
        d.esitoAbbina = "Cerco il dispositivo…"; cambiato(); String esito = "Dispositivo non trovato. Controlla che sia acceso e sulla rete di questo telefono.";
        try {
            Rete.Presa p = presa();
            fuori: for (InterfaceAddress i : vicine()) for (String host : Rete.aperti(i.getAddress(), 3480, h -> true, false)) {
                try { d.abbina(Abbina.chiedi(p, host, 3480, codice)); esito = "Abbinato."; ultimaRicercaMac = -600000; stacca(); sveglia(); break fuori; }
                catch (Rete.Rifiutata x) { esito = x.codice == 403 ? "Codice errato. Controllalo e riprova." : x.codice == 404 ? "Codice scaduto. Creane uno nuovo sul dispositivo." : "Il dispositivo non è pronto (" + x.codice + ")."; }
                catch (Exception x) { android.util.Log.i("Magazzino", "abbinamento: " + x); }
            }
        } catch (InterruptedException x) { Thread.currentThread().interrupt(); return; } catch (Exception x) { esito = "Nessuna rete: accendi l'hotspot o collega il Wi-Fi."; }
        d.esitoAbbina = esito; cambiato(); if (d.abbinata()) consegna(true);
    }

    // ---- Domande sulle bobine: notifica sul telefono e messaggio Telegram

    /** Notifica le domande nuove, toglie quelle chiuse e avvisa il filo di Telegram. */
    private synchronized void avvisaDomande() {
        NotificationManager nm = getSystemService(NotificationManager.class); Set<String> prima = d.avvisate(), ora = new HashSet<>();
        for (JSONObject q : d.registro.aperte()) { String id = q.optString("id"); ora.add(id); if (!prima.contains(id) && !delFine(q)) chiedi(q, canale(AVVISI)); }
        for (JSONObject q : d.registro.sospese()) if (prima.contains(q.optString("id"))) ora.add(q.optString("id")); // annullando torna aperta: niente secondo avviso
        for (String id : prima) if (!ora.contains(id)) nm.cancel("domanda", id.hashCode());
        if (!prima.equals(ora)) { d.avvisate(ora); notaFine(null, false); svegliaTelegram(); cambiato(); }
    }
    private void chiedi(JSONObject q, String canale) {
        getSystemService(NotificationManager.class).notify("domanda", q.optString("id").hashCode(), new Notification.Builder(this, canale).setSmallIcon(R.drawable.ic_notifica).setContentTitle(Avviso.domanda(q)).setContentText(q.optString("nome")).setContentIntent(apri()).setAutoCancel(true).build());
    }
    /** La domanda riguarda la stampa della notifica di fine: la dice gia' quella. */
    private boolean delFine(JSONObject q) { String ev = q.optString("ev"); return !ev.isEmpty() && d.notaFine().startsWith(ev + " ") && fineVisibile(); }
    private boolean fineVisibile() { for (android.service.notification.StatusBarNotification n : getSystemService(NotificationManager.class).getActiveNotifications()) if ("fine".equals(n.getTag())) return true; return false; }
    /**
     * L'unica notifica di fine stampa: prima "Non spegnere ancora", poi "Puoi spegnere". Suona quando compare e quando si puo' spegnere, il resto la aggiorna
     * in silenzio; se e' stata tolta non ritorna. @param e la stampa, null per aggiornare quella mostrata
     */
    private synchronized void notaFine(JSONObject e, boolean via) {
        String k = d.notaFine(); if (e == null) { for (JSONObject x : lista(d.ultime())) if (!x.optString("id").isEmpty() && k.startsWith(x.optString("id") + " ")) e = x; if (e == null) return; }
        String id = e.optString("id"); via |= k.equals(id + " via"); String ora = id + (via ? " via" : " fine"); boolean nuova = !ora.equals(k); if (!nuova && !fineVisibile()) return;
        JSONObject q = null; for (JSONObject x : d.registro.aperte()) if (id.equals(x.optString("ev"))) q = x;
        String[] t = Avviso.fine(e, via, Dati.circa(e), q); if (nuova) d.notaFine(ora);
        getSystemService(NotificationManager.class).notify("fine", 3, new Notification.Builder(this, canale(e.optString("stato").equals("failed") ? FERMA : AVVISI)).setSmallIcon(R.drawable.ic_notifica).setContentTitle(t[0]).setContentText(t[1]).setStyle(new Notification.BigTextStyle().bigText(t[1])).setOnlyAlertOnce(!nuova).setContentIntent(apri()).setAutoCancel(true).build());
        if (q != null) getSystemService(NotificationManager.class).cancel("domanda", q.optString("id").hashCode());
    }
    private static List<JSONObject> lista(JSONArray a) { List<JSONObject> l = new ArrayList<>(); for (int i = 0; i < a.length(); i++) l.add(a.optJSONObject(i)); return l; }
    /** Comincia un'altra stampa: la notifica di quella prima non serve piu', la sua domanda si'. */
    private void viaFine() {
        for (JSONObject q : d.registro.aperte()) if (delFine(q)) chiedi(q, NOTTE); getSystemService(NotificationManager.class).cancel("fine", 3);
    }
    /** In un filo suo: quello delle domande puo' essere in ascolto o riposare per ore. */
    private void provaTelegram() {
        if (d.telegram.inProva()) return;
        synchronized (d.telegram) { d.esitoProva = "Invio in corso…"; cambiato(); String e = d.telegram.prova(); d.esitoProva = e == null ? "Messaggio di prova inviato." : e; cambiato(); } // null: appena inviato
    }
    private void svegliaTelegram() { synchronized (codaTelegram) { chiamatoTelegram = true; codaTelegram.notifyAll(); } d.telegram.interrompi(); }
    private void telegram() {
        while (filoTelegram == Thread.currentThread()) {
            long attesa; String esito = "";
            try { if (d.telegram.abbinato() && !stampa && d.inAttesaDiBobine()) sveglia.acquire(70000); attesa = d.telegram.giro(); }
            catch (Telegram.Errore e) { esito = e.getMessage() + "."; attesa = Math.max(60, e.dopo) * 1000L; }
            catch (Exception e) { esito = "Telegram non raggiungibile: riprovo da solo."; attesa = 60000; }
            boolean cambio = !esito.equals(d.esitoTelegram); d.esitoTelegram = esito;
            if (esito.isEmpty()) d.telegramGiuDa = 0; else if (d.telegramGiuDa == 0) { d.telegramGiuDa = SystemClock.elapsedRealtime(); try { comandi.schedule(this::cambiato, Dati.ZITTO + 500, TimeUnit.MILLISECONDS); } catch (RejectedExecutionException ignored) { } }
            int aperte = d.registro.aperte().size() + d.registro.sospese().size();
            if (cambio || aperte != d.avvisate().size() || !d.telegram.abbinato()) { boolean nuova = aperte != d.avvisate().size() && d.registro.inAttesa(); avvisaDomande(); cambiato(); if (nuova) consegna(true); }
            synchronized (codaTelegram) { try { if (!chiamatoTelegram && attesa > 0) codaTelegram.wait(attesa); } catch (InterruptedException e) { return; } chiamatoTelegram = false; }
        }
    }

    // ---- Comandi: partono solo da un tocco nell'app

    private volatile String chiesta = "", chiestaPer = ""; private volatile long chiestaOra;
    /** Pausa o fine volute da chi e' davanti al telefono: la stampante puo' metterci un po' a obbedire. Vale solo per quella stampa. */
    private boolean chiesta(String azione, String lavoro) { return chiesta.equals(azione) && chiestaPer.equals(lavoro) && SystemClock.elapsedRealtime() - chiestaOra < 90000; }

    private void comanda(String azione, int valore, String lavoro) {
        Mqtt m = mqtt; JSONObject v = d.vivo; if (d.comando != null) return;
        if (m == null || !d.okA1) { d.esitoComando = "Stampante non collegata: comando non inviato."; cambiato(); return; }
        if (!Comandi.ammesso(azione, v) || !azione.equals(Comandi.LUCE) && !Comandi.lavoro(v).equals(lavoro)) { d.esitoComando = "La stampa è cambiata: comando non inviato."; cambiato(); return; }
        Comandi c = new Comandi(azione, valore, ++numero); d.esitoComando = ""; d.comando = c; if (azione.equals(Comandi.PAUSA) || azione.equals(Comandi.FERMA)) { chiestaPer = lavoro; chiestaOra = SystemClock.elapsedRealtime(); chiesta = azione; } cambiato();
        try { m.manda(c.messaggio()); comandi.schedule(() -> chiudi(c, Comandi.MUTA), c.attesa(), TimeUnit.MILLISECONDS); }
        catch (IOException | JSONException e) { chiudi(c, "Collegamento caduto: controlla la stampante prima di riprovare."); }
    }
    private synchronized void chiudi(Comandi c, String esito) { if (d.comando != c) return; d.comando = null; d.esitoComando = esito; cambiato();
        if (!esito.isEmpty()) try { comandi.schedule(() -> { if (d.comando == null && d.esitoComando.equals(esito)) { d.esitoComando = ""; cambiato(); } }, 20, TimeUnit.SECONDS); } catch (RejectedExecutionException ignored) { } }

    private Rete rete(String impronta) throws Exception { return new Rete(impronta, presa()); }
    private Rete.Presa presa() throws IOException {
        final Network n = rete; final List<InterfaceAddress> h = hotspot(); if (n == null && h.isEmpty()) throw new IOException("rete assente");
        return (host, porta) -> {
            IOException ultimo = null;
            for (InetAddress a : n != null ? n.getAllByName(host) : InetAddress.getAllByName(host)) {
                boolean mio = false; for (InterfaceAddress i : h) mio |= vicino(i, a);
                if (!mio && n == null) continue; // mai verso Internet: solo la rete locale
                Socket s = new Socket();
                try { if (!mio) n.bindSocket(s); s.connect(new InetSocketAddress(a, porta), 8000); return s; } catch (IOException e) { s.close(); ultimo = e; }
            }
            throw ultimo != null ? ultimo : new IOException("indirizzo non trovato");
        };
    }

    private void ciclo() {
        Tracciatore t = new Tracciatore(d.memoria()); int errori = 0;
        while (filo == Thread.currentThread()) {
            try {
                if (!d.abbinata()) { stato(false, "Da abbinare"); attendi(0); continue; }
                if (assente()) { stato(false, "In attesa di hotspot o Wi-Fi"); attendi(30000); continue; }
                if (d.codice().isEmpty()) { stato(false, "Inserisci il codice di accesso"); attendi(0); continue; }
                Rete r = rete(d.a1("impronta"));
                try (Mqtt m = new Mqtt(r, d.ipA1(), d.codice(), d.a1("seriale"))) {
                    mqtt = m; t.collegata(); d.vivo = new JSONObject(); errori = 0; stato(true, "Collegata"); ritrovata(); consegna(true);
                    while (filo == Thread.currentThread()) {
                        byte[] b = m.leggi(); if (b == null) continue;
                        JSONObject p; try { p = new JSONObject(new String(b, StandardCharsets.UTF_8)); } catch (JSONException e) { continue; }
                        Comandi c = d.comando; if (c != null) { String no = c.risposta(p); if (no != null) { if (!no.isEmpty()) chiesta = ""; chiudi(c, no); } }
                        p = p.optJSONObject("print"); if (p == null) { if (c != null && c.riuscito(d.vivo)) chiudi(c, ""); continue; }
                        String prima = t.memoria().toString();
                        List<JSONObject> finite = t.aggiorna(p, Instant.now());
                        for (JSONObject e : finite) { e.put("stampante", d.a1("seriale")).put("da", d.telefono()); d.accoda(e); d.mostra(e, Dati.DA_TOGLIERE); if (e.optString("stato").equals("failed") && !chiesta(Comandi.FERMA, Comandi.lavoro(t.stato()))) interrotta(e); }
                        if (!prima.equals(t.memoria().toString())) d.memoria(t.memoria());
                        stampa = t.inStampa() || t.memoria().has("corrente");
                        if (t.inStampa()) { sveglia.acquire(10 * 60000L); accendi(); d.ultimaAttiva = SystemClock.elapsedRealtime(); } // solo mentre stampa
                        stato(true, descrivi(t));
                        JSONObject v = new JSONObject(t.stato().toString()); if (t.inStampa()) { d.ultimoVivo = v; d.ultimoVivoOra = System.currentTimeMillis(); } pausa(d.vivo, v, chiesta(Comandi.PAUSA, Comandi.lavoro(v))); d.vivo = v; if (c != null && c.riuscito(d.vivo)) chiudi(c, "");
                        if (!finite.isEmpty()) { d.attendeVia(true); cambiato(); ultimaLettura = SystemClock.elapsedRealtime(); completa(r, finite); consegna(true); }
                        else if (!t.inStampa() && SystemClock.elapsedRealtime() - ultimaLettura > 60000 && !d.daCompletare().isEmpty()) { ultimaLettura = SystemClock.elapsedRealtime(); completa(r, d.daCompletare()); consegna(true); }
                        else consegna(false);
                        prevedi(r, t.stato()); monitora(); scheda(v);
                    }
                } finally { mqtt = null; d.okA1 = false; persa(); d.vivo = new JSONObject(); Comandi c = d.comando; if (c != null) chiudi(c, "Collegamento caduto: controlla la stampante prima di riprovare."); }
            } catch (InterruptedException e) { return;
            } catch (Mqtt.CodiceErrato e) { stato(false, "Codice di accesso errato"); try { attendi(0); } catch (InterruptedException x) { return; }
            } catch (Exception e) {
                if (filo != Thread.currentThread()) return;
                android.util.Log.i("Magazzino", "stampante: " + e);
                if (assente()) continue;
                stato(false, "La sto cercando");
                try {
                    String ip = cerca(d.a1("impronta"), 8883);
                    if (ip != null && !ip.equals(d.ipA1())) { d.trovato(true, ip); continue; }
                    stato(false, "Non raggiungibile: riprovo da solo"); attendi(++errori < 6 ? 15000 : 5 * 60000L); } catch (InterruptedException x) { return; } catch (Exception x) { android.util.Log.i("Magazzino", "ricerca: " + x); }
            }
        }
    }

    /** Una pausa ferma tutto finche' non arriva qualcuno: notifica con suono e Telegram, una volta sola; di notte solo Telegram. Niente avviso se la pausa l'hai chiesta da qui. */
    private void pausa(JSONObject prima, JSONObject v, boolean mia) throws JSONException {
        String s = v.optString("gcode_state"), k = Comandi.lavoro(v); if (s.isEmpty() || !v.has("task_id")) return; JSONObject x = d.pausa(); NotificationManager nm = getSystemService(NotificationManager.class);
        if (!s.equals("PAUSE")) { if (x.length() > 0) { d.pausa(new JSONObject()); nm.cancel("pausa", 5); d.telegram.ritira("pausa"); } return; }
        int pc = v.optInt("mc_percent"); if (x.optString("chiave").equals(k) && Math.abs(x.optInt("pc") - pc) <= 2) return;
        d.pausa(new JSONObject().put("chiave", k).put("pc", pc).put("da", prima.optString("gcode_state").equals("RUNNING") ? System.currentTimeMillis() : 0)); if (mia) return;
        String nome = v.optString("subtask_name"), fare = Quadro.daFare(d.previsto, pc); illumina();
        if (!Quadro.notte(java.time.LocalTime.now())) nm.notify("pausa", 5, new Notification.Builder(this, canale(FERMA)).setSmallIcon(R.drawable.ic_notifica).setContentTitle("Stampa in pausa").setContentText(fare).setStyle(new Notification.BigTextStyle().bigText(fare + "\n" + nome)).setContentIntent(apri()).setAutoCancel(true).build());
        d.telegram.avvisa("pausa", "In pausa: " + nome + "\n" + fare.replace("tocca Riprendi.", "tocca Riprendi sul telefono vicino alla stampante.")); svegliaTelegram();
    }
    private void interrotta(JSONObject e) {
        String t = "Interrotta al " + e.optInt("percento") + "%", n = t + ": " + e.optString("nome"); illumina();
        notaFine(e, false);
        d.telegram.ritira("pausa"); d.telegram.interrotta(e.optString("id"), n, n + "\nGuarda la stampante. Non spegnerla ancora: devo leggere i grammi."); svegliaTelegram();
    }

    /** Tiene aggiornata la scheda della stampa su Telegram: decide lui quando mandarla davvero. */
    private void scheda(JSONObject v) {
        String s = v.optString("gcode_state"), k = Comandi.lavoro(v); if (Tracciatore.ATTIVI.contains(s)) d.telegram.comincia(k); else if (!s.isEmpty()) d.telegram.ferma();
        if (!d.telegram.abbinato() || !v.has("task_id") || v.optString("subtask_name").isEmpty()) return;
        if (Tracciatore.ATTIVI.contains(s)) d.telegram.scheda(k, s.equals("PAUSE") ? "pausa" : s.equals("RUNNING") ? "corre" : "prepara", d.racconta(v, System.currentTimeMillis()));
        else if ((s.equals("FINISH") || s.equals("FAILED")) && !d.telegram.schedaChiusa(k)) {
            JSONObject e = d.ultime().optJSONObject(0); if (e == null || d.memoria().has("corrente") || !e.optString("nome").equals(v.optString("subtask_name"))) return; Monitor.Stato m = d.monitor().stato; boolean via = m == Monitor.Stato.OK || m == Monitor.Stato.FERMO;
            d.telegram.scheda(k, via ? "spegni" : "fine", Scheda.finita(e, via, Dati.circa(e), java.time.ZoneId.systemDefault()));
        }
    }

    private static final long LONTANA = 10 * 60000L; private volatile long persaDa;
    /** Collegamento caduto: se dopo 10 minuti la stampa era in corso e la stampante non risponde ancora, lo dice una volta. I cambi di rete durano molto meno. */
    private void persa() { long ora = SystemClock.elapsedRealtime(); if (persaDa != 0) return; persaDa = ora; try { comandi.schedule(() -> lontana(ora), LONTANA, TimeUnit.MILLISECONDS); } catch (RejectedExecutionException ignored) { } }
    private void ritrovata() { persaDa = 0; d.telegram.ritira("scollegata"); }
    private void lontana(long da) {
        JSONObject c = d.memoria().optJSONObject("corrente"), u = d.ultimoVivo; if (d.okA1 || persaDa != da || c == null) return;
        d.telegram.unaVolta("scollegata", c.optString("chiave"), "Non raggiungo la stampante\n" + c.optString("nome") + " era al " + c.optInt("percento") + "%" + (u == null ? "" : " alle " + java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(d.ultimoVivoOra).atZone(java.time.ZoneId.systemDefault()))) + ". Dai un'occhiata, ma non spegnerla.");
    }

    private static String descrivi(Tracciatore t) {
        JSONObject s = t.stato();
        switch (s.optString("gcode_state")) {
            case "RUNNING": case "PREPARE": case "SLICING": int m = s.optInt("mc_remaining_time"); return "In stampa" + (s.optString("gcode_state").equals("RUNNING") ? " " + s.optInt("mc_percent") + "%" + (m > 0 ? ", mancano " + (m >= 60 ? m / 60 + " h " : "") + m % 60 + " min" : "") : ", preparazione");
            case "PAUSE": return "In pausa al " + s.optInt("mc_percent") + "%";
            case "FINISH": return "Collegata, stampa finita";
            case "FAILED": return "Collegata, stampa interrotta";
            default: return "Collegata, ferma";
        }
    }

    /** Aggiunge i grammi dello slice; se non ci riesce, li leggera' il Mac dalla stampante. */
    private void completa(Rete r, List<JSONObject> finite) throws InterruptedException, IOException, JSONException {
        for (JSONObject e : finite) {
            for (int i = 0; i < 3; i++) {
                try {
                    JSONObject s = Slice.leggi(r, d.ipA1(), d.codice(), e.optString("nome"), e.optString("gcode"), d.temp);
                    if (s != null) { e.put("slice", s); if (s.isNull("taglio")) e.put("letture", Monitor.PROVE); } // file di un altro programma: rileggerlo non cambia nulla
                    break;
                }
                catch (IOException x) { android.util.Log.i("Magazzino", "slice: " + x); Thread.sleep(4000); }
            }
            boolean prima = !e.optBoolean("tentato"); e.put("tentato", true).put("letture", Math.min(Monitor.PROVE, e.optInt("letture") + 1));
            if (new File(d.coda, e.optString("id") + ".json").exists()) { d.accoda(e); d.mostra(e, Dati.DA_TOGLIERE); }
            if ((prima || !e.isNull("slice")) && !stampa) notaFine(e, false);
        }
        d.raccogli(); avvisaDomande(); cambiato();
    }

    /** A stampa appena partita legge quanto filamento serve, per avvisare se la bobina non basta. Al massimo tre tentativi. */
    private void prevedi(Rete r, JSONObject v) {
        String s = v.optString("gcode_state"); if (s.equals("PAUSE")) return;
        if (!s.equals("RUNNING")) { if (!prevista.isEmpty() && !leggo) { prevista = ""; d.previsto = null; getSystemService(NotificationManager.class).cancel("filamento", 4); d.telegram.ritira("filamento"); } return; }
        String nome = v.optString("subtask_name"), gcode = v.optString("gcode_file"), k = nome + "|" + v.optString("task_id") + "|" + v.optString("subtask_id"); long ora = SystemClock.elapsedRealtime();
        if (leggo || nome.isEmpty() && gcode.isEmpty()) return;
        if (!k.equals(prevista)) { prevista = k; tentativi = 0; d.previsto = null; } else if (d.previsto != null || tentativi >= 3 || ora - ultimaPrevisione < 60000) return;
        leggo = true; tentativi++; ultimaPrevisione = ora;
        try { previsioni.execute(() -> {
            try {
                JSONObject x = Slice.leggi(r, d.ipA1(), d.codice(), nome, gcode, new File(getCacheDir(), "previsione.3mf")); if (x == null) return;
                d.previsto = x; String scarsa = d.scarsa(); if (scarsa != null) d.telegram.unaVolta("filamento", Comandi.lavoro(v), Monitor.INSUFFICIENTE + "\n" + nome + ": " + scarsa.substring(0, 1).toLowerCase(Locale.ITALY) + scarsa.substring(1));
                if (scarsa != null) getSystemService(NotificationManager.class).notify("filamento", 4, new Notification.Builder(this, canale(AVVISI)).setSmallIcon(R.drawable.ic_notifica).setContentTitle(Monitor.INSUFFICIENTE).setContentText(scarsa).setStyle(new Notification.BigTextStyle().bigText(scarsa)).setContentIntent(apri()).setAutoCancel(true).build());
                cambiato();
            } catch (Exception e) { android.util.Log.i("Magazzino", "previsione: " + e); } finally { leggo = false; }
        }); } catch (RejectedExecutionException e) { leggo = false; }
    }

    private void consegna(boolean subito) {
        long ora = SystemClock.elapsedRealtime();
        if (!d.abbinata() || !subito && (ora - ultimaPosta < 60000 || (!Principale.visibile && !d.inAttesaDiBobine() && d.inCoda().isEmpty() && d.senzaEsito().isEmpty()))) return;
        ultimaPosta = ora;
        try { posta.execute(this::spedisci); } catch (RejectedExecutionException ignored) { }
    }

    private String chiedi(String metodo, String indirizzo, String corpo) throws IOException {
        if (assente()) throw new IOException("senza rete"); IOException no = null;
        for (String host : new LinkedHashSet<>(Arrays.asList(d.ipMac(), d.mac("host")))) if (!host.isEmpty()) try { return rete(d.mac("impronta")).http(metodo, host, d.porta(), indirizzo, d.mac("token"), corpo); } catch (Rete.Rifiutata e) { throw e; } catch (IOException e) { no = e; } catch (Exception e) { no = new IOException(e); }
        throw no == null ? new IOException("senza indirizzo") : no;
    }
    private void chiamate() { Chiamata c; while ((c = d.chiamate.poll()) != null) { try { c.esegui(this::chiedi, 1500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; } if (c.indirizzo.equals("/aggiungi")) consegna(true); } }

    /** Nello stesso filo della posta: l'elenco delle bobine non si rilegge a meta' di una correzione. */
    private void correggi(Correzione c) {
        if (d.correzione != c || !c.prendi()) return; cambiato();
        try { c.manda(x -> new JSONObject(chiedi("POST", "/correggi", x.toString())), 2000); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        if (c.stato() == Correzione.Stato.SALVATA || c.stato() == Correzione.Stato.CAMBIATA) d.corretta(c.bobina, c.ora()); cambiato(); consegna(true);
    }

    private final Set<String> riletti = new HashSet<>();
    private void spedisci() {
        if (assente()) { d.okMac = false; mac("In attesa di hotspot o Wi-Fi"); return; }
        int porta = d.porta(); String errore = "";
        for (String host : new LinkedHashSet<>(Arrays.asList(d.ipMac(), d.mac("host")))) {
            if (host.isEmpty()) continue;
            try {
                Rete r = rete(d.mac("impronta"));
                JSONObject s = new JSONObject(r.http("GET", host, porta, "/stato", d.mac("token"), null));
                for (File f : d.inCoda()) {
                    JSONObject e = Dati.leggi(f);
                    // Meglio aspettare i grammi: forse il telefono li sta ancora leggendo.
                    long eta = System.currentTimeMillis() - Instant.parse(e.optString("fine")).toEpochMilli();
                    if (!Monitor.alSicuro(e) && (!e.optBoolean("tentato") && eta < 120000 || d.okA1 && e.optInt("letture") < Monitor.PROVE && eta < 10 * 60000L)) continue;
                    try { r.http("POST", host, porta, "/stampa", d.mac("token"), e.toString()); d.mostra(e, Dati.CONSEGNATA); f.delete(); }
                    catch (Rete.Rifiutata x) { if (x.codice != 400) throw x; d.mostra(e, "Rifiutata dal dispositivo"); f.renameTo(new File(f.getPath() + ".rifiutata")); }
                }
                d.filamenti(s.optJSONArray("filamenti")); d.correzioni = s.optBoolean("correzioni"); d.aggiunte = s.optBoolean("aggiunte"); d.magazzino(s.optJSONArray("magazzino"));
                d.registro.dalDispositivo(s.optJSONArray("domande")); List<JSONObject> ris = d.registro.daConsegnare();
                for (JSONObject x : ris) {
                    try { r.http("POST", host, porta, "/risposta", d.mac("token"), new JSONObject().put("id", x.getString("mac")).put("bobine", x.getJSONArray("risposta")).toString()); }
                    catch (Rete.Rifiutata y) { if (y.codice != 400) throw y; } // non valida: il dispositivo la richiede
                    d.registro.consegnata(x.getString("id"));
                }
                if (!ris.isEmpty()) d.registro.dalDispositivo(new JSONObject(r.http("GET", host, porta, "/stato", d.mac("token"), null)).optJSONArray("domande"));
                for (JSONObject e : d.senzaEsito()) {
                    JSONObject x = new JSONObject(r.http("GET", host, porta, "/esito/" + e.optString("id"), d.mac("token"), null)).optJSONObject("esito");
                    if (x == null) continue;
                    d.mostra(e.put("esito", x), e.optString("consegna")); d.registro.chiudi(e.optString("id"));
                    if (x.optString("stato").equals("non_scalata")) getSystemService(NotificationManager.class).notify(e.optString("id").hashCode(), new Notification.Builder(this, canale(AVVISI)).setSmallIcon(R.drawable.ic_notifica)
                            .setContentTitle("Grammi da controllare").setContentText(e.optString("nome") + ": " + x.optString("testo")).setStyle(new Notification.BigTextStyle().bigText(e.optString("nome") + "\n" + x.optString("testo"))).setContentIntent(apri()).setAutoCancel(true).build());
                }
                for (JSONObject e : d.senzaColori()) { // esiti di prima: si rileggono una volta per sapere i colori delle bobine
                    if (!riletti.add(e.optString("id"))) continue; JSONObject x = new JSONObject(r.http("GET", host, porta, "/esito/" + e.optString("id"), d.mac("token"), null)).optJSONObject("esito");
                    if (x != null && x.has("colori")) d.mostra(e.put("esito", x), e.optString("consegna"));
                }
                d.raccogli(); avvisaDomande();
                if (!stampa && d.inCoda().isEmpty()) Aggiorna.controlla(this, d, r, host, porta, s.optJSONObject("app"));
                d.okMac = true; mac("Raggiungibile" + (s.optString("modalita").equals("prova") ? " (scalo grammi in prova)" : "")); return;
            } catch (Exception e) { errore = String.valueOf(e); avvisaDomande(); }
        }
        android.util.Log.i("Magazzino", "mac: " + errore);
        if (SystemClock.elapsedRealtime() - ultimaRicercaMac > 5 * 60000L) {
            ultimaRicercaMac = SystemClock.elapsedRealtime();
            try { String ip = cerca(d.mac("impronta"), porta); if (ip != null && !ip.equals(d.ipMac())) { d.trovato(false, ip); spedisci(); return; } }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return; } catch (Exception e) { android.util.Log.i("Magazzino", "ricerca mac: " + e); }
        }
        d.okMac = false; mac("Non raggiungibile: consegno appena si sveglia");
    }

    /** Cerca una versione nuova ogni 6 ore. Mai durante una stampa: l'aggiornamento chiude l'app per qualche secondo. Da solo aspetta anche le consegne. */
    private void aggiorna(boolean chiesto) {
        try {
            if (d.stampaInCorso()) { if (chiesto) d.esitoAggiornamento("Aggiornamento rimandato: c'è una stampa in corso."); return; }
            long ora = SystemClock.elapsedRealtime(); if (!chiesto && ora < prossimaVersione) return;
            try { Aggiorna.cerca(this, d); prossimaVersione = ora + 6 * 3600000L; }
            catch (Exception e) { prossimaVersione = ora + 30 * 60000L; android.util.Log.i("Magazzino", "versione nuova: " + e); if (chiesto) d.esitoAggiornamento(Aggiorna.SENZA_RETE); return; }
            if (d.nuova != null && !d.stampaInCorso() && (chiesto || d.inCoda().isEmpty() && Aggiorna.daSolo(this))) Aggiorna.daGithub(this, d);
        } finally { d.aggiorno = false; cambiato(); }
    }

    /** All'inizio di una stampa accende lo schermo; poi lo tiene acceso la schermata. Funziona se l'app era l'ultima aperta. */
    private void accendi() {
        if (SystemClock.elapsedRealtime() - d.ultimaAttiva >= 60000) illumina(); }
    @SuppressWarnings("deprecation") private void illumina() {
        PowerManager pm = getSystemService(PowerManager.class); if (!d.schermo() || pm.isInteractive()) return;
        d.accesoDaSolo = SystemClock.elapsedRealtime(); pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "magazzino:schermo").acquire(10000);
    }
    /** Di notte lo schermo si spegne ma il telefono resta al lavoro: una stampa che parte si deve vedere subito. Alle 7 lo riaccende. Richiamata ogni 15 minuti. */
    @SuppressWarnings("deprecation") private synchronized void notte() {
        if (d.spegneOra()) {
            veglia.acquire(20 * 60000L); daRiaccendere = true;
            if (alleSette == null || alleSette.isDone()) try { alleSette = comandi.schedule(this::notte, Quadro.allaMattina(java.time.ZonedDateTime.now()) + 1000, TimeUnit.MILLISECONDS); } catch (RejectedExecutionException ignored) { }
            return;
        }
        if (daRiaccendere) { daRiaccendere = false; PowerManager pm = getSystemService(PowerManager.class); if (!pm.isInteractive() && d.riposa(this)) { d.mattina = SystemClock.elapsedRealtime(); pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "magazzino:schermo").acquire(10000); } }
        if (veglia.isHeld()) veglia.release();
    }
    private void cambiato() { sendBroadcast(new Intent(CAMBIATO).setPackage(getPackageName())); }
    /** Aggiorna il cruscotto e avvisa una volta sola quando la stampante si puo' spegnere. */
    private boolean stampava;
    private void monitora() {
        long ora = SystemClock.elapsedRealtime(); boolean via = false;
        if (!stampa) { Monitor m = d.monitor(); if (m.interrotta && m.stato == Monitor.Stato.OK && d.contaInterrotta()) try { comandi.schedule(this::cambiato, Monitor.RESTA + 500, TimeUnit.MILLISECONDS); } catch (RejectedExecutionException ignored) { } }
        if (stampa && !stampava) viaFine(); stampava = stampa;
        if (stampa) { d.popup("", ""); if (!d.attendeVia()) { d.attendeVia(true); } }
        else if (d.attendeVia()) { Monitor m = d.monitor(); via = m.stato == Monitor.Stato.OK; if (via) {
            JSONObject e = d.ultime().optJSONObject(0); String g = e == null ? "" : Dati.circa(e); d.popup(e == null || e.optString("nome").isEmpty() ? "Stampa" : e.optString("nome"), m.interrotta ? m.titolo + "\n" + (g.isEmpty() ? "Dati salvati. " : "Grammi salvati, " + g + ". ") + "Puoi spegnere la stampante." : m.titolo.equals(Monitor.NON_VISTA) ? m.titolo + "\n" + m.testo : ""); d.attendeVia(false); illumina(); if (e != null) { finita(e, m); notaFine(e, true); } } }
        if (via || Principale.visibile && ora - ultimoSchermo > 1000) { ultimoSchermo = ora; cambiato(); }
    }
    /** Fine su Telegram. Se c'e' la domanda sulle bobine ha gia' avvisato quella: un suono basta. Dopo un'interruzione si dice sempre quando si puo' spegnere. */
    private void finita(JSONObject e, Monitor m) {
        if (m.interrotta) { d.telegram.pronta(e.optString("id"), m.titolo + ": " + e.optString("nome"), Dati.circa(e).isEmpty() ? "Dati salvati" : "Grammi salvati", d.scadeInterrotta()); return; }
        boolean chiesta = false; for (JSONObject x : d.registro.tutte()) chiesta |= x.optString("ev").equals(e.optString("id")); String g = Dati.circa(e), t = (e.optString("stato").equals("completed") ? "Finita" : "Fine non vista") + ": " + e.optString("nome") + "\n" + (g.isEmpty() || e.optString("stato").equals("incerta") ? "" : "Usati " + g + ". ") + "Puoi spegnere la stampante.";
        d.telegram.finita(chiesta && d.telegram.acceso("scheda") ? "" : t, chiesta);
    }
    private void mac(String s) { d.statoMac = s; cambiato(); }
    private synchronized void stato(boolean ok, String s) {
        d.okA1 = ok; d.statoA1 = s; d.causa = s.equals("Codice di accesso errato") ? Monitor.CODICE : s.startsWith("In attesa di hotspot") ? Monitor.RETE : ""; if (s.equals(mostrato)) return; mostrato = s;
        getSystemService(NotificationManager.class).notify(1, notifica(s)); sendBroadcast(new Intent(CAMBIATO).setPackage(getPackageName()));
    }
    private PendingIntent apri() { return PendingIntent.getActivity(this, 0, new Intent(this, Principale.class), PendingIntent.FLAG_IMMUTABLE); }
    private Notification notifica(String s) {
        return new Notification.Builder(this, FISSO).setSmallIcon(R.drawable.ic_notifica).setContentTitle(d.abbinata() ? d.a1("nome") : "Magazzino").setContentText(s).setContentIntent(apri()).setOngoing(true).setOnlyAlertOnce(true).build();
    }
}
