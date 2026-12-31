<div align="center">

<img src="docs/icon.png" width="128" alt="Icona di D Music">

# D Music

**La tua musica da una parte, i tuoi audiolibri dall'altra.**

Un lettore musicale nativo per Android, semplice e pieno di animazioni.

<a href="https://github.com/carellice/d-music/releases/latest"><img src="https://img.shields.io/github/v/release/carellice/d-music?label=Scarica%20APK&style=for-the-badge&color=FFD84D&labelColor=050505" alt="Scarica l'APK"></a>

<img src="https://img.shields.io/badge/Android-8.0%2B-FFB800?style=flat-square&labelColor=050505" alt="Android 8.0+">
<img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-FFB800?style=flat-square&labelColor=050505" alt="Kotlin e Jetpack Compose">

</div>

<p align="center">
  <img src="docs/screenshots/musica.png" width="24%" alt="Musica">
  <img src="docs/screenshots/lettore.png" width="24%" alt="Lettore con il vinile">
  <img src="docs/screenshots/audiolibri.png" width="24%" alt="Audiolibri">
  <img src="docs/screenshots/libro.png" width="24%" alt="Lettore di un audiolibro">
</p>

## Cosa fa

- **Interruzioni degli audiolibri su Android**. Quando il navigatore o una notifica richiedono temporaneamente il controllo dell’audio, il capitolo si ferma e riparte quando Android restituisce il controllo. Una perdita permanente del controllo lascia il libro in pausa. I suoni che non richiedono il focus audio possono sovrapporsi.

- **Due sezioni separate**: Musica e Audiolibri, nella barra in basso insieme a Info, con un indicatore che scorre da una all'altra.
- **Musica**: brani, artisti, album, cartelle e playlist, ricerca istantanea, riproduzione casuale e ripetizione.
- **Coda**: scorri un brano verso destra per farlo partire subito dopo (anche col casuale). Tenendolo premuto: aggiungi in coda, a una playlist, vai all'album o all'artista. Dal lettore apri la coda per saltare a un brano, toglierlo o riordinarla trascinando.
- **Audiolibri**: ogni libro ricorda il capitolo e il punto in cui eri rimasto, con "Continua ad ascoltare", salti di 30 secondi, velocità da 0,8× a 2×, audio boost fino al 200% per le voci troppo basse e timer di spegnimento.
- **Riconoscimento automatico**: sono audiolibri i file nella cartella `Audiobooks` o `Audiolibri` del telefono, i file `.m4b` e quelli marcati come audiolibro. Un album finito nel posto sbagliato si sposta con un tocco («È un audiolibro» / «Sposta nella musica») o tenendolo premuto.
- **Riproduzione in background** con notifica, comandi delle cuffie e schermata di blocco. Si ferma da sola se stacchi le cuffie.
- **Comandi vocali**: «Metti Thriller su D Music» o «Riprendi l'audiolibro su D Music» con Gemini, l'Assistente Google o Android Auto. Info → Comandi vocali spiega cosa dire. Sul telefono è Gemini a decidere se passare la richiesta all'app; in Android Auto serve «Origini sconosciute» nelle sue impostazioni sviluppatore.
- **Modalità server** (facoltativa): collega l'app al tuo server D Music su CasaOS per ascoltare in streaming la musica del server, con gli stessi progressi della versione web e **Salva offline** per album e libri. Info → Server.
- **Aggiornamenti dall'app**: apri Info dalla barra in basso, D Music legge l'ultima release di questa repository, scarica l'APK e lo installa. Quando c'è una versione nuova compare un avviso in Home.

## Animazioni

La D del logo che si disegna onda dopo onda all'apertura, nebulose di sfondo dorate che si muovono, con un pulviscolo che sale, vinile che gira con la copertina mentre suona, barra di avanzamento a onda che ondeggia a tempo, copertina del libro che respira, pulsante play che pulsa e si trasforma in pausa, righe che entrano a cascata, pressioni a molla ovunque. Gli album senza copertina ne ricevono una disegnata con i loro colori.

## Installazione

Scarica `DMusic-x.y.z.apk` dall'[ultima release](https://github.com/carellice/d-music/releases/latest) e aprilo sul telefono (Android 8.0 o successivo). Al primo avvio D Music chiede il permesso di leggere i file audio.

## Versione web per CasaOS

D Music esiste anche come app web (PWA) da installare sul tuo server di casa: stessa grafica, musica e audiolibri in streaming, un account per persona. Istruzioni in [PWA/README.md](PWA/README.md).

## Compilare

Serve JDK 17 e Android SDK. `gradlew assembleRelease` firma con la chiave indicata in `keystore.properties` (escluso da git); senza quel file firma con la chiave di debug. Gli aggiornamenti dall'app funzionano solo se ogni release è firmata con la stessa chiave.

## Licenza

MIT — Flavio Ceccarelli
