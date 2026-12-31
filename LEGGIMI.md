# Walkly

Italiano · [English](README.md)

[Scarica](../../releases/latest) | [Dona con PayPal](https://www.paypal.me/SimonePola92) | [Ko-fi](https://ko-fi.com/simonepola)

Walkly è un'app Android che parla **direttamente con un Redmi Watch 6** via Bluetooth, senza Mi Fitness in funzione. Mostra passi, sonno, battito, stress, ossigeno nel sangue e allenamenti, e manda all'orologio notifiche, meteo e sveglie. Niente account, pubblicità o statistiche d'uso.

> **Non ufficiale.** Walkly è un progetto indipendente, non fatto, approvato o assistito da Xiaomi. Xiaomi, Redmi e Mi Fitness sono marchi dei loro proprietari. Non è un dispositivo medico. Non c'è alcuna garanzia: la usi a tuo rischio.

<p>
  <img src="docs/img/steps.png" width="19%" alt="Pagina Passi: i cerchi e i valori di oggi" />
  <img src="docs/img/cards.png" width="19%" alt="Pagina Passi con le schede da spostare" />
  <img src="docs/img/workout.png" width="19%" alt="Un allenamento con il percorso sulla mappa" />
  <img src="docs/img/alarms.png" width="19%" alt="Pagina Sveglie" />
  <img src="docs/img/watch.png" width="19%" alt="Pagina Orologio con il grafico della batteria" />
</p>

<sub>Schermate con dati di esempio.</sub>

## Cosa fa

- **Oggi:** cerchi per calorie, passi e attività; sonno, battito, distanza, ossigeno, stress, frequenza a riposo; grafici del giorno e degli ultimi 7 giorni.
- **Analisi del sonno:** punteggio della notte, minuti per fase, risvegli, battito e ossigeno nel sonno, regolarità. Le fasi le riconosce l'orologio; il punteggio lo calcola Walkly e può essere diverso da quello di Mi Fitness. Se l'orologio non riconosce un sonno lungo, per esempio di giorno, Walkly ne stima durata e orari.
- **Cronologia:** ogni giorno con tutti i suoi valori, e i grafici di 15 o 30 giorni. Walkly conserva i totali di ogni giorno finché non la disinstalli.
- **Passi del telefono:** quando l'orologio non è al polso contano quelli del telefono. La stessa camminata non entra mai due volte. Distanza, calorie e attività di quei passi si ricavano dalla lunghezza del tuo passo, dal peso e dall'altezza, e sono segnate come stime.
- **Come vuoi tu:** tieni premuta una scheda per spostarla, cambiarne la larghezza o nasconderla.
- **Allenamenti:** l'elenco dall'orologio, con zone del battito e percorso sulla mappa. Puoi provare ad avviarne uno dal telefono.
- **Sveglie:** vedi, aggiungi, cambi ed elimini quelle dell'orologio, anche intelligenti.
- **Monitoraggio:** scegli ogni quanto l'orologio misura battito, stress, sonno e ossigeno.
- **Watchface:** passi da una all'altra tra quelle dell'orologio, disinstalli quelle aggiunte da te, o ne installi di nuove: 97 dalla galleria interna, oppure un file `.face`. Prima di installarla puoi cambiarne i colori e, in molte, usare una tua foto come sfondo. I file non adatti allo schermo del Redmi Watch 6 sono rifiutati, ma una watchface difettosa potrebbe comunque bloccare l'orologio: il rischio è tuo.
- **Sull'orologio:** notifiche delle app che scegli, chiamate, meteo.
- **Aggiornamenti in app:** una nuova versione viene annunciata, scaricata, controllata e passata ad Android per l'installazione.
- **In background:** scegli ogni quanto leggere l'orologio e aggiornare il widget: sempre, oppure ogni 5, 15 o 30 minuti.
- **Widget**, temi chiaro, scuro e Dinamico (colori dello sfondo), italiano e inglese.

## Cosa serve

- Un **Redmi Watch 6** già abbinato al telefono con Mi Fitness. Provata su un solo orologio, con firmware 3.200.087. Gli altri orologi Xiaomi non sono provati.
- **Android 10 o successivo.** Provata su un solo telefono Samsung con Android recente. I passi del telefono chiedono Android 14.
- La **chiave del tuo orologio** (vedi sotto).

Walkly non può aggiornare il firmware dell'orologio. Per quello serve ancora Mi Fitness: tienila installata, ma ferma.

## Installazione

1. Scarica `Walkly.apk` da [Releases](../../releases/latest) e aprilo. Android chiede di consentire le installazioni dal browser.
2. Trova la chiave del tuo orologio.
3. Fai l'**arresto forzato** di Mi Fitness (Impostazioni di Android, App, Mi Fitness). L'orologio parla con un'app alla volta.
4. In Walkly apri **Orologio**, incolla la chiave, salvala e premi **Collega**.
5. Perché Android non interrompa il collegamento, imposta la batteria di Walkly su **Senza restrizioni**.
6. Se l'interruttore dell'accesso alle notifiche è grigio, apri le informazioni dell'app Walkly, tocca i tre puntini e scegli **Consenti impostazioni con limitazioni**.

Per aggiornare, installa la nuova versione sopra la vecchia. Disinstallando perdi la chiave, le impostazioni e gli allenamenti salvati.

### La chiave dell'orologio

L'orologio accetta solo le app che conoscono la sua chiave, creata dai server Xiaomi quando lo hai abbinato. Ci sono due modi per averla, spiegati passo a passo in **Dettagli → Come collegare l'orologio**.

**Automatico:** premi **Trova la chiave**, entri nel tuo account Xiaomi dal browser, e Walkly trova la chiave e la salva. La password la vede solo Xiaomi; Walkly riceve un permesso temporaneo, lo usa solo per cercare l'orologio e lo dimentica subito dopo. Non è una via ufficiale di Xiaomi e può smettere di funzionare.

**A mano:** puoi leggerla con [Xiaomi Cloud Tokens Extractor](https://github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor), un programma indipendente e a codice aperto: accedi con l'account che usi in Mi Fitness e copia i 32 caratteri di **TOKEN** (non *BLE KEY*) sotto il tuo orologio.

Funziona su un computer, oppure sul telefono con [Termux](https://github.com/termux/termux-app). La seconda e la terza riga scaricano una versione controllata e la avviano solo se il file è proprio quello:

```
pkg upgrade -y && pkg install -y python python-pillow python-pycryptodomex && pip install requests==2.32.5 colorama==0.4.6
curl -fLo extractor.py https://raw.githubusercontent.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor/c4db715dace9806e905153c2977608873e8ab7c9/token_extractor.py &&
echo "e4eb8220df0f68c945c21cde5dbc5a0a276e7a035857b568d9423788ef192a30  extractor.py" | sha256sum -c && python extractor.py
```

- **Non dare la chiave a nessuno**, nemmeno in una segnalazione. Chi la ha potrebbe parlare con il tuo orologio.
- **Non scollegare e non ripristinare l'orologio:** la chiave cambierebbe e dovresti leggerla di nuovo.
- Walkly tiene la chiave cifrata sul telefono e non la manda da nessuna parte.

## Privacy

I tuoi dati restano sul telefono. Walkly usa Internet solo per:

- **il meteo**, spento finché non lo attivi: [Open-Meteo](https://open-meteo.com) riceve la città che scegli o la tua posizione. L'elenco delle stazioni meteo degli aeroporti di tutto il mondo arriva da [aviationweather.gov](https://aviationweather.gov), che non riceve la tua posizione;
- **la mappa di un allenamento**, quando ne apri uno con un percorso: [OpenStreetMap](https://www.openstreetmap.org) riceve la zona mostrata, non il percorso;
- **la galleria di watchface**, quando la apri: GitHub riceve la richiesta delle anteprime e dei file che apri;
- **gli aggiornamenti**: circa ogni ora chiede a GitHub qual è l'ultima versione, senza dati tuoi o del telefono; l'APK si scarica solo quando lo chiedi. Il controllo automatico si spegne in Dettagli;
- **trovare la chiave dell'orologio**, solo se scegli il modo automatico: l'accesso avviene nel browser, sul sito di Xiaomi.

Come ogni sito, anche questi vedono il tuo indirizzo IP. Walkly copia soltanto lo storico dell'orologio e non lo cancella mai.

## Qualcosa non va?

Apri una segnalazione (Issue) con modello e firmware dell'orologio e il tuo telefono. In **Dettagli → Informazioni** puoi copiare un registro: non contiene chiavi, indirizzi, valori di salute o testi delle notifiche. Controllalo comunque prima di pubblicarlo.

## Compilarla

JDK 17 e Android SDK, poi `./gradlew assembleDebug`. Un APK compilato da te ha una firma diversa e non si installa sopra quello di Releases.

## Sostieni il progetto

Walkly è gratuita, senza pubblicità e senza tracciamento. Se la trovi utile, puoi sostenere lo sviluppo con una piccola donazione: [PayPal](https://www.paypal.me/SimonePola92) o [Ko-fi](https://ko-fi.com/simonepola). Le donazioni sono volontarie e non sbloccano niente.

## Licenza e crediti

Copyright (C) 2026 gipasipoca-source e, per le parti che ne derivano, gli autori di Gadgetbridge.

Walkly è software libero con licenza **GNU Affero General Public License, versione 3 o successiva**: vedi [LICENSE](LICENSE). Se condividi una versione modificata, devi condividerne il codice con la stessa licenza.

- Il protocollo dell'orologio e i formati dei file vengono da [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) (AGPL-3.0), di José Rebelo, Andreas Shimokawa, Yoran Vulker, Dany Mestas e degli altri autori. I file in `app/src/main/java/it/valori/walkly/watch` ne derivano. Se vuoi usare molti dispositivi diversi, scegli Gadgetbridge.
- Dati meteo di [Open-Meteo](https://open-meteo.com), CC BY 4.0; qualità dell'aria da CAMS ENSEMBLE, Copernicus. Il servizio gratuito è per usi non commerciali. Osservazioni delle stazioni (METAR) da [aviationweather.gov](https://aviationweather.gov), National Weather Service degli Stati Uniti, che non ha rapporti con Walkly.
- Mappa © [autori di OpenStreetMap](https://www.openstreetmap.org/copyright).
- Nomi delle località: [GeoNames](https://www.geonames.org), CC BY 4.0, dentro l'app.
- Galleria: [watchface di Hassan Shakil](https://github.com/hassan-xsf/watchfaces), MIT, scaricate dalle release del suo progetto.
- Watchface di Walkly: sorgenti in [`tools/watchfaces`](tools/watchfaces). Testi disegnati con [Inter](https://github.com/rsms/inter), [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) e [Liberation Serif](https://github.com/liberationfonts/liberation-fonts) (SIL Open Font License 1.1), alcune icone di [Material Icons](https://github.com/google/material-design-icons) (Apache 2.0); la lettura dei dati segue le watchface di Hassan Shakil (MIT).
- Ricerca della chiave: ricavata da [Xiaomi Cloud Tokens Extractor](https://github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor) di Piotr Machowski, MIT.
