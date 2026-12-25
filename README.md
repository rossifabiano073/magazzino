# Magazzino

App Android per tenere un vecchio telefono accanto a una stampante 3D Bambu Lab A1. Mostra lo stato della stampa e le bobine del magazzino, conserva i grammi usati e li consegna al Mac quando è raggiungibile.

![Cruscotto](docs/cruscotto.png)

## Che cosa fa

- **Stampa**: avanzamento, ora di fine, strato e temperature. Dice "Salvata, puoi spegnere la stampante" solo quando la stampa è finita, i grammi sono salvati e l'ugello è sotto i 50 °C.
- **Magazzino**: tutte le bobine con i grammi rimasti, prima quelle quasi finite. Dopo una stampa con cambio bobina chiede quali hai usato: le scegli da una griglia di bobine disegnate con il loro colore e quanto resta.
- **Storico**: le ultime stampe e il loro esito.

L'app ascolta soltanto: non avvia, non ferma e non spegne la stampante.

## Installazione

1. Sul telefono (Android 10 o successivo) apri **Releases** in questa pagina e scarica `Magazzino.apk`.
2. Apri il file e consenti l'installazione quando Android lo chiede.
3. Nell'app, sezione **Impostazioni**, scrivi il codice mostrato dal Mac e tocca **Abbina**.
4. Scrivi il codice di accesso della A1 e tocca **Salva e collega**.
5. Consenti all'app di restare attiva in background e, se il telefono resta in carica, attiva **Tieni lo schermo acceso**.

Per funzionare serve la parte sul Mac (3DPrintForge e gli script che ricevono le stampe), che non è in questo repo.

## Sicurezza

- L'app pubblicata non contiene password, chiavi o indirizzi. I dati di collegamento arrivano con l'abbinamento e restano sul telefono.
- Il codice di abbinamento vale 10 minuti e per un solo telefono, e non viaggia in rete.
- L'app accetta solo i certificati già noti del Mac e della stampante.

## Compilare

Servono l'SDK Android (piattaforma 36, build-tools 36.0.0) e Java 21. Non serve Gradle.

    ./compila.sh Magazzino.apk

La prima compilazione crea una firma nuova (`firma.jks`, `firma.pass`). Conservala: serve per aggiornare l'app. Le prove si lanciano con `prove/esegui.sh json.jar`.

Progetto personale, non collegato a Bambu Lab.
