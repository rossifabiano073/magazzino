# Magazzino

App Android per tenere un vecchio telefono accanto a una stampante 3D Bambu Lab A1. Mostra lo stato della stampa e le bobine del magazzino, conserva i grammi usati e li consegna al dispositivo che tiene il magazzino, per esempio il computer di casa, quando è raggiungibile.

![Cruscotto](docs/cruscotto.png)

![Vista da lontano](docs/lontano.png)

## Che cosa fa

- **Stampa**: avanzamento, ora di fine, strato e temperature. Dice "Salvata, puoi spegnere la stampante" solo quando la stampa è finita, i grammi sono salvati e l'ugello è sotto i 50 °C.
- **Da lontano**: durante la stampa lo schermo si accende da solo e, dopo un minuto senza tocchi, mostra a tutto schermo stato, percentuale e ora di fine, con scritte grandi. Un tocco riporta al cruscotto. Di notte abbassa la luce.
- **Filamento**: a inizio stampa avvisa se la bobina potrebbe non bastare.
- **Magazzino**: tutte le bobine con i grammi rimasti, prima quelle quasi finite. Dopo una stampa con cambio bobina chiede quali hai usato: le scegli da una griglia di bobine disegnate con il loro colore e quanto resta.
- **Fine stampa**: "Salvata, puoi spegnere la stampante" compare a tutto schermo finché non lo tocchi.
- **Telegram, se vuoi**: la domanda sulle bobine arriva anche in una chat, con i pulsanti per rispondere. Vale la prima risposta, dal telefono o da Telegram. Senza internet il messaggio parte quando torna la linea.
- **Storico**: le ultime stampe e il loro esito.

- **Comandi**: luce, velocità, pausa, riprendi e ferma. Un comando risulta riuscito solo quando la stampante lo conferma. Prima di fermare o riprendere chiede conferma.

L'app non avvia stampe e non spegne la stampante.

Con i firmware recenti la stampante può rifiutare i comandi delle app non di Bambu Lab: in quel caso l'app lo scrive. Stato, grammi e bobine funzionano lo stesso.

## Installazione

1. Sul telefono (Android 10 o successivo) apri **Releases** in questa pagina e scarica `Magazzino.apk`.
2. Apri il file e consenti l'installazione quando Android lo chiede.
3. Nell'app, sezione **Impostazioni**, scrivi il codice mostrato dal dispositivo e tocca **Abbina**.
4. Scrivi il codice di accesso della stampante e tocca **Salva e collega**.
5. Consenti all'app di restare attiva in background, metti il telefono in carica e lascia aperta l'app: lo schermo si accende da solo quando parte una stampa.

Per funzionare serve la parte sul dispositivo (3DPrintForge e gli script che ricevono le stampe), che per ora non è in questo repo.

## Sicurezza

- L'app pubblicata non contiene password, chiavi o indirizzi. I dati di collegamento arrivano con l'abbinamento e restano sul telefono.
- Il codice di abbinamento vale 10 minuti e per un solo telefono, e non viaggia in rete.
- Il codice del bot Telegram resta solo sul telefono. Il bot risponde a una sola chat, abbinata con un numero a tempo, e invia solo nome della stampa, grammi e bobine.
- L'app accetta solo i certificati già noti del dispositivo e della stampante.

## Compilare

Servono l'SDK Android (piattaforma 36, build-tools 36.0.0) e Java 21. Non serve Gradle.

    ./compila.sh Magazzino.apk

La prima compilazione crea una firma nuova (`firma.jks`, `firma.pass`). Conservala: serve per aggiornare l'app. Le prove si lanciano con `prove/esegui.sh json.jar`.

Progetto personale, non collegato a Bambu Lab.
