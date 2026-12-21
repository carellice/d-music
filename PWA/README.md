# D Music sul tuo server (PWA per CasaOS)

La stessa D Music dell'app Android, nel browser: stessi colori, animazioni e testi. La musica e gli
audiolibri stanno sul tuo server di casa (CasaOS, Docker) e si ascoltano in streaming da telefono e
computer. Si installa come app dal browser.

## Interruzioni durante gli audiolibri

D Music 1.6 salva la posizione quando il browser segnala un’interruzione audio. Alla riattivazione della sessione riprende lo stesso capitolo se non hai premuto pausa, cambiato brano o raggiunto il timer. La disponibilità dipende dal browser e dal sistema. Le notifiche e il navigatore che abbassano soltanto il volume possono non generare un evento.

## Installazione

Sul server CasaOS (via SSH o dal terminale di CasaOS):

```bash
curl -fsSL https://raw.githubusercontent.com/carellice/d-music/main/PWA/casaos/installa.sh | sudo bash
```

L'installazione guidata chiede:

- **cartella dei dati** (account e progressi), predefinita `/DATA/AppData/dmusic`;
- **cartella della musica**, predefinita `/DATA/Media/DMusic`: ogni account ha la sua sottocartella
  col nome utente (`/DATA/Media/DMusic/mario/`), creata da sola;
- **porta** (predefinita 8097) e fuso orario;
- **codice di invito**: serve per creare un account, dallo solo a chi vuoi far entrare;
- **aggiornamenti automatici** ogni notte.

D Music compare tra le app della dashboard di CasaOS.

### HTTPS con Tailscale

Per installarla come app sul telefono serve HTTPS. Installa **Tailscale** dall'App Store di CasaOS
(e attiva *HTTPS Certificates* nel pannello di Tailscale, sezione DNS) prima di lanciare lo script:
l'installer collega D Music a un indirizzo `https://<server>.<rete>.ts.net[:porta]`, raggiungibile da
tutti i tuoi dispositivi con Tailscale, anche fuori casa. Senza Tailscale D Music funziona in HTTP
nella rete di casa, ma non si installa come app.

## Musica e audiolibri

- Copia i file nella tua cartella (anche dalla condivisione di rete di CasaOS) oppure caricali
  dall'app: Info → **Carica musica** o **Carica un audiolibro** (chiede il titolo del libro).
- Formati: mp3, m4a, m4b, aac, flac, ogg, opus, wav.
- Sono audiolibri i file in una cartella `Audiobooks`/`Audiolibri`, i `.m4b` e quelli col genere
  "Audiobook"; un album nel posto sbagliato si sposta con un tocco, come sul telefono.
- Una cartella per libro, un file per capitolo: l'ordine è quello del numero di traccia, poi del nome.
- Il server rilegge la cartella all'avvio, ogni ora, dopo ogni caricamento e quando apri l'app.

## Account

Ogni persona crea il suo account con il codice di invito: libreria, progressi e cartella sono
separati. Da Info si cambia la password, si esce o si elimina l'account (i file musicali restano
nella cartella).

## App Android collegata al server

Dalla versione 1.1.0 l'app Android ha una **modalità server**: Info → Server → *Collega un server*,
con lo stesso indirizzo, nome utente e password (o crea l'account col codice di invito). Così:

- la libreria arriva dal server e si ascolta in streaming;
- i progressi degli audiolibri e gli album spostati sono gli stessi della versione web
  (se cambi le stesse cose in due posti, vince l'ultima modifica arrivata al server);
- in un album o libro **Salva offline** lo scarica sul telefono, per ascoltarlo senza rete;
- senza rete l'app usa l'ultima libreria ricevuta; i progressi aspettano sul telefono e partono
  quando il server torna raggiungibile.

*Usa la musica del telefono* torna alla modalità normale (e toglie i brani salvati offline).

## Aggiornamenti

Con gli aggiornamenti automatici, ogni notte verso le 4 il server controlla se su GitHub c'è una
versione nuova, salva una copia dei database e la installa; se non parte, torna a quella di prima.
A mano:

```bash
sudo dmusic-aggiorna             # aggiorna se c'è una versione nuova
sudo dmusic-aggiorna --controlla # dice solo se c'è
```

Nella PWA, Info → *Controlla aggiornamenti* ricarica l'app quando il server è stato aggiornato.

## Differenze dall'app Android

- I file stanno sul server, non sul telefono; nella PWA non c'è ascolto offline (c'è nell'app Android
  in modalità server).
- Gli aggiornamenti sono del server, non un APK.
- Notifica e comandi della schermata di blocco arrivano dal browser (Media Session): su iPhone alcuni
  comandi possono mancare.
- Il timer di spegnimento funziona finché la pagina resta aperta in background.

## Sviluppo

- `shared/`: modello e regole della libreria (TypeScript, usato da server e web).
- `server/`: Node 24 che esegue TypeScript direttamente, `node:http` + `node:sqlite`, una sola
  dipendenza (`music-metadata`). Un database per account in `data/users/<id>/dmusic.db`.
- `web/`: React 18 + Vite + framer-motion; la build finisce in `server/public`.

```bash
cd PWA/web && npm ci && npm run build
cd ../server && npm ci
DATA_DIR=./data MEDIA_DIR=./media INVITE_CODE=prova PORT=8097 node src/main.ts
```

Controlli: `npx tsc -p .` in `server/`, `npm run build` in `web/`.

**Rilasciare una versione**: aumenta `version` in `server/package.json` e fai push su `main`: i server
si aggiornano la notte successiva. Un push senza cambio di versione non viene installato.

L'inventario completo della conversione (schermate, animazioni, colori, stato di ogni pezzo) è in
[PORTING.md](PORTING.md).
