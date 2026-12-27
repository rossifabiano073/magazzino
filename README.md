# Magazzino

App Android per tenere un vecchio telefono accanto a una stampante 3D Bambu Lab A1. Mostra lo stato della stampa e le bobine del magazzino, conserva i grammi usati e li consegna al dispositivo che tiene il magazzino, per esempio il computer di casa, quando è raggiungibile.

![Cruscotto](docs/cruscotto.png)

![Vista da lontano](docs/lontano.png)

## Che cosa fa

- **Fuori stampa**: una pagina nera con lo stato, l'ultima stampa, le temperature di ugello e piatto, il segnale Wi-Fi della stampante e le bobine: prima quelle aperte, da quella con meno grammi, poi scorrendo di lato le nuove. Toccane una per correggere i grammi. Domande, aggiornamenti e problemi di collegamento compaiono solo quando servono. Dopo un minuto senza tocchi abbassa la luce e si sposta di poco, per non segnare lo schermo.
- **Durante la stampa**: fondo nero e tempo che manca in grande, con percentuale, ora di fine, strato, temperature e bobina in uso. Compare da sola quando la stampa comincia; a stampante ferma torna la pagina con le bobine. Se il collegamento cade in grande resta l'ora di fine prevista, in grigio, con da quando la stampante è scollegata.
- **Pausa**: in grande c'è lo stato, con che cosa fare. Arriva una notifica con suono e, se lo colleghi, un messaggio Telegram. Avvisa anche se la stampa si interrompe. Dalle 22 alle 7 il telefono non suona: la pausa avvisa solo su Telegram, le altre notifiche restano visibili ma mute.
- **Fine**: dice "Salvata, puoi spegnere la stampante" solo quando i grammi sono salvati e l'ugello è sotto i 50 °C. Prima resta in grande "Non spegnere ancora", con il motivo.
- **Da lontano**: durante la stampa lo schermo si accende da solo e, dopo un minuto senza tocchi, mostra solo tempo o stato, ancora più grandi. Un tocco riporta ai comandi. Di notte abbassa la luce.
- **Filamento**: a inizio stampa avvisa se la bobina potrebbe non bastare.
- **Magazzino**: tutte le bobine con i grammi rimasti, prima quelle quasi finite. Dopo una stampa con cambio bobina chiede quali hai usato: le scegli da una griglia di bobine disegnate con il loro colore e quanto resta. Avvisa se i grammi non bastano, e per 10 secondi puoi annullare. Dopo una stampa interrotta chiede se togliere i grammi usati: finché non rispondi non toglie nulla.
- **Correggere i grammi**: tocca una bobina, nella prima pagina o in Magazzino, e scrivi quanti grammi restano, o quanto pesa sulla bilancia con la bobina. Prima di salvare vedi il cambio, e hai 10 secondi per annullare. Risulta salvata solo quando il dispositivo lo conferma; se intanto il peso è cambiato, chiede di nuovo.
- **Fine stampa**: "Salvata, puoi spegnere la stampante" compare a tutto schermo finché non lo tocchi. Se la stampa si è interrotta lo schermo è diverso e dice a che punto; se la fine non si è vista dice di controllare il pezzo. Sulla prima pagina "Interrotta" resta ancora 5 minuti da quando si può spegnere, poi si trova nello Storico.
- **Vaso in stampa**: nella vista da lontano un vaso cresce con la percentuale vera della stampa e cambia colore dove il file prevede il cambio bobina. Sotto c'è lo strato, per esempio "Strato 148 di 235".
- **Aggiungere bobine**: da Magazzino, con la fotocamera. Il codice di una scatola si abbina una volta sola al suo filamento, poi basta inquadrarlo; l'etichetta di 3DPrintForge apre la bobina già registrata. Il filamento si cerca per nome, in italiano o come è scritto sulla scatola, e si filtra per materiale: prima quelli che hai già. Se un codice è abbinato al filamento sbagliato si corregge con "Non è questo". Le immagini restano sul telefono.
- **Magazzino**: filtri per bobine aperte, quasi finite e materiale. Le bobine uguali stanno in una riga sola con il totale, che si apre a tendina.
- **Aggiornamenti**: quando esce una versione nuova, e non si sta stampando, un avviso a tutto schermo con il tasto Aggiorna. Con Più tardi torna dopo un giorno. In Impostazioni, "Scarica l'ultima versione" apre il file più recente nel browser.
- **Salvaschermo**: quando non si stampa, dopo un minuto senza tocchi, un vaso si stampa da solo strato dopo strato, con i colori delle bobine aperte e l'ora accanto. Usa poca luce, sparisce appena c'è qualcosa da dire e si spegne da Impostazioni. Dalle 22 alle 7, se non si stampa, lo schermo si spegne del tutto; si riaccende da solo se parte una stampa e alle 7. Si può disattivare.
- **Telegram, se vuoi**: avvisa quando una stampa finisce, va in pausa o si interrompe, se il filamento potrebbe non bastare e se la stampante non risponde da 10 minuti. Se è Telegram a non funzionare da più di 10 minuti, lo dicono la prima pagina e la vista di stampa. Una scheda silenziosa per ogni stampa mostra percentuale e ora di fine. La domanda sulle bobine, o se togliere i grammi dopo un'interruzione, arriva con i pulsanti e un pallino del colore: vale la prima risposta, dal telefono o da Telegram, e da Telegram c'è un minuto per annullare. Con `/stato`, `/bobine` e `/stampe` si chiede, con `/avvisi` si sceglie che cosa ricevere. Senza internet il bot non può avvisare: i messaggi partono quando torna la linea.
- **Messaggi Telegram che spariscono**: gli avvisi superati si cancellano da soli, per esempio una pausa quando la stampa riprende. Dopo un'interruzione il pulsante "Togli dal cruscotto" toglie subito la scritta dalla prima pagina. Le domande restano finché non rispondi.
- **Storico**: le ultime stampe, il loro esito e un pallino per ogni bobina usata.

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
- Il codice del bot Telegram resta solo sul telefono. Il bot risponde a una sola chat, abbinata con un numero a tempo, e invia solo nome e stato della stampa, grammi e bobine.
- La fotocamera si accende solo in "Aggiungi bobina" e si spegne quando la chiudi. Nessuna immagine viene salvata o inviata.
- L'app accetta solo i certificati già noti del dispositivo e della stampante.

## Compilare

Servono l'SDK Android (piattaforma 36, build-tools 36.0.0) e Java 21. Non serve Gradle.

    ./compila.sh Magazzino.apk

La prima compilazione crea una firma nuova (`firma.jks`, `firma.pass`). Conservala: serve per aggiornare l'app. Le prove si lanciano con `prove/esegui.sh json.jar`.

I codici si leggono con [ZXing](https://github.com/zxing/zxing) core 3.5.3 (`lib/core-3.5.3.jar`), licenza Apache 2.0: il testo è in `lib/LICENZA-ZXING.txt`.

Progetto personale, non collegato a Bambu Lab.
