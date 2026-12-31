# fretta-web

App web per esercitarsi con la chitarra: lezioni brevi che ascoltano, vanno avanti da sole e si fermano solo sugli errori. Il percorso ha otto livelli: prime note, a tempo, tutta la tastiera, scale, bending, legato, a orecchio, improvvisare. Accanto c'è un percorso a parte sugli accordi: le loro note, progressioni, cambi e arpeggi.

Il sito è su https://fretta.stratodev.org e l’app su https://fretta.stratodev.org/app/. GitHub Pages pubblica `docs/` così com’è; `docs/CNAME` contiene l’indirizzo. Audio e progressi restano sul telefono.

| Cartella | Contiene |
|---|---|
| `core/` | Kotlin: l'ascolto (`audio`, ripreso dall'app Android e regolato su Chrome) e la lezione (`lesson`) |
| `docs/` | Il sito: una pagina in italiano e una in inglese |
| `docs/app/` | Le schermate dell'app. `core/` e l'elenco dei file in `sw.js` sono generati |
| `recordings/` | 14 registrazioni di chitarra con le note suonate, per i test |
| `web/` | I controlli dei testi e di una lezione intera in Chromium |

## Comandi

```sh
./gradlew :core:jvmTest       # i test dell'ascolto e della lezione
./gradlew :core:publishWeb    # dopo ogni modifica: ricompila docs/app/core e aggiorna docs/app/sw.js
node web/tuner.cjs <cartella immagini>   # l'accordatore in Chromium
node web/check.mjs            # italiano e inglese hanno le stesse voci
node web/lesson.cjs <cartella immagini> [en-GB] [ritmo | muto | solo=ABILITÀ]   # una lezione intera (serve Playwright)
```

## Regole della lezione

- Ogni abilità si può suonare da sola, toccandola nel Percorso. Se il percorso non ci è ancora arrivato è una prova: i progressi restano com'erano. Altrimenti conta come sempre, ma la lezione di oggi resta da fare.
- Il tempo si conta in blocchi di 10 ms di audio, mai con l'orologio. Durante la domanda non si vede.
- Una nota nuova si chiede prima di mostrarla: chi la sa già passa avanti, agli altri la lezione la mostra dopo 6 secondi.
- Una nota torna dopo 1, 3, 7, 14 e 30 giorni. Un errore la riporta al giorno dopo, e una risposta giusta oltre i 6 secondi anche.
- Il punteggio vale solo per le note sulla tastiera già incontrate: 100 punti entro 2 secondi, 50 dai 10 in su, 0 se non è giusta al primo colpo.
- La stessa nota su ogni corda è una domanda in sei passi: riesce se riescono tutti, e il suo tempo è quello tipico di un passo. L'ascolto non distingue le corde, quindi si fida.
- Un diesis e il suo bemolle sono la stessa cosa da imparare: la domanda sceglie a caso uno dei due nomi.
- I progressi salvati usano gli `id` di `Item`: non vanno cambiati.

## Regole dei giri a tempo

- Arrivano in fondo alla lezione quando le corde a vuoto sono acquisite: 20 note e 5 giri invece di 30 note.
- Un giro ha 4 clic per entrare e 8 battiti da suonare. Non si ferma a metà: si giudica alla fine, e uno non riuscito si ripete.
- Il clic esce dall'altoparlante e il microfono lo risente: le note si confrontano con quello (`ClickTracker`, `Round`), così il ritardo del telefono non conta. Con le cuffie il clic non si sente, e l'app lo dice.
- Il clic è un sibilo tra 6 e 10 kHz, che il filtro dell'ascolto (`clickLowPassOrder`) toglie prima di cercare le note.
- Una nota è a tempo entro il 10% della distanza tra una nota e l'altra, tra 40 e 60 ms. Il giro riesce con otto note su dieci.
- Si suona sulle corde 5 e 3: sono quelle su cui le registrazioni provano che l'ascolto sente le pennate ripetute in fretta.

## Regole degli accordi

- Una progressione ha quattro triadi in posizioni vicine, sulle corde 3, 2 e 1 o 4, 3 e 2. Nei tasti indicati ogni accordo si suona in un modo solo: lo controlla un test.
- La lezione aspetta l'accordo senza limite e non va in pausa. Mostra le posizioni dopo 6 secondi se la progressione è nuova, dopo 20 se è un ripasso; «Salta» la lascia per un'altra volta.
- `StrumFinder` trova la pennata dal volume. `TriadJudge` confronta lo spettro con ogni triade e con quella attesa spostata di una nota: è giusta se nessun'altra lo spiega meglio e se si sentono tre note. Le stesse note lette un'ottava sotto valgono, se vincono di poco.
- Un suono che nessuna triade spiega sono le dita sulle corde, e si ignora. Anche l'accordo di prima, ripetuto subito, non è un errore.
- Quando si suona solo in una parte della tastiera, `neck` la mostra chiara e bordata di giallo (`zone`).
- Sul manico ogni intervallo ha un colore e una forma, decisi in `INTERVALS` di `app.js`: tonica cerchio verde, terza triangolo giallo, quinta quadrato azzurro. Una nota sbagliata è bianca, tratteggiata di rosso.
- L'app sente le note, non le corde: se le note sono giuste si fida.
- Una progressione imparata torna nella lezione di oggi, una al giorno al massimo.

## Regole degli altri esercizi

- Gli esercizi fatti di più note (`Run`) aspettano senza limite; «Salta» li lascia per un'altra volta. Nella lezione di oggi ce ne sono al massimo due, di cui uno nuovo (`ExtraPlanner`).
- **Sequenze** (`LineRun`: scale, arpeggi, note dell'accordo, legato): si fermano su una nota sbagliata e si riprendono da lì, o da una o due note prima. Negli arpeggi le corde suonano insieme e si può leggere una nota molto più grave: vale se quella attesa è un suo armonico.
- **Legato**: l'app controlla le note e l'ordine, non se sono state suonate senza plettro né quanto sono uniformi.
- **Frasi** (`PhraseRun`): mentre il telefono suona non si ascolta. Dopo due errori si vedono tutte le note.
- **Bending** (`BendRun`): prima si suona la nota d'arrivo, che fa da riferimento, poi si tira la corda. È giusto entro 25 centesimi, tenuto per 350 ms.
- **Clic che sparisce** (`Quiet`): finestra di 80 ms. Lo spostamento è quello alla fine dei silenzi, rispetto alle note suonate con il clic.
- **La terza al cambio** (`Changes`): conta solo la terza sul primo battito di ogni accordo nuovo, entro 200 ms.
- **Tre note** (`Improvise`): conta solo il compito, cioè note permesse, pause e nota finale; non quanto è bella l'improvvisazione.

## Regole dell'accordatore

- Legge l'altezza a ogni blocco di 10 ms con le soglie dell'app Android: mediana di 9 letture, intonata entro 3 centesimi e fino a 5 una volta intonata, La a 440 Hz.
- Si confronta con la corda a vuoto più vicina, in accordatura normale. Una corda prende il segno dopo 400 ms intonata e lo perde se resta fuori per 800 ms.
- Il microfono è acceso solo finché si vede la scheda. Non si salva niente.
