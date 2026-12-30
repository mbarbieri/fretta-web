# fretta-web

App web per esercitarsi con la chitarra: lezioni brevi che ascoltano, vanno avanti da sole e si fermano solo sugli errori. Per ora contiene il primo livello, "Prime note": le corde a vuoto e le note naturali sulle corde 6 e 5.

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
node web/check.mjs            # italiano e inglese hanno le stesse voci
node web/lesson.cjs <cartella immagini> [en-GB]   # una lezione intera (serve Playwright)
```

## Regole della lezione

- Il tempo si conta in blocchi di 10 ms di audio, mai con l'orologio. Durante la domanda non si vede.
- Una nota nuova si chiede prima di mostrarla: chi la sa già passa avanti, agli altri la lezione la mostra dopo 6 secondi.
- Una nota torna dopo 1, 3, 7, 14 e 30 giorni. Un errore la riporta al giorno dopo, e una risposta giusta oltre i 6 secondi anche.
- Il punteggio vale solo per le note sulla tastiera già incontrate: 100 punti entro 2 secondi, 50 dai 10 in su, 0 se non è giusta al primo colpo.
- I progressi salvati usano gli `id` di `Item`: non vanno cambiati.
