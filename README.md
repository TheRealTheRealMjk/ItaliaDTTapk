# Italia DTT – canali del digitale terrestre per Fire Stick

App minimale: avvio → parte l'ultimo canale visto.

**Telecomando**
- ▲ / ▼ : canale successivo / precedente
- OK (o ◀) : apre la lista canali con loghi e programma in onda, OK per scegliere
- Menu (≡) : apre la guida TV completa: a sinistra i canali, a destra i loro programmi (◀ ▶ per passare da una colonna all'altra)
  - OK su un programma **in onda** → va al canale
  - OK su un programma **futuro** → *Aggiungi promemoria*; 3 minuti prima dell'inizio compare un avviso con «Vuoi andare al canale?» (solo se l'app è aperta)
- ▶ : rimostra il programma in onda e il successivo
- Indietro : chiude la guida (di nuovo: esce)
- Su telefono: tocca lo schermo per aprire la lista canali, tieni premuto per la guida TV completa

I canali vengono dalla lista pubblica [Free-TV/IPTV](https://github.com/Free-TV/IPTV) (flussi ufficiali gratuiti Rai, Mediaset, La7…), scaricata a ogni avvio. Se un flusso non va, l'app prova da sola quello di riserva.

## Come ottenere l'APK
Ogni push su GitHub compila l'APK (tab **Actions**) e lo pubblica in **Releases → latest**:
`https://github.com/TheRealTheRealMjk/ItaliaDTTapk/releases/download/latest/ItaliaDTT.apk`

## Installare sul Fire Stick
1. Impostazioni → La mia Fire TV → Opzioni sviluppatore → *Installa app sconosciute* (o *App da origini sconosciute*) → attiva per **Downloader**.
2. Installa l'app **Downloader** dall'Amazon Appstore.
3. In Downloader scrivi il link qui sopra → Installa.

Dalla versione con auto-aggiornamento in poi, all'apertura l'app avvisa se c'è una versione nuova e la installa (la prima volta Fire TV chiede di consentire a Italia DTT di installare app).
