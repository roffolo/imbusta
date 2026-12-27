# Imbusta: contesto per Claude

App Android che gestisce le sleeves (bustine per carte) dei giochi da tavolo. Presentazione, formato
dei file e comandi sono nel [README](README.md); qui c'è ciò che serve per modificarla senza rompere
regole o scelte già fatte.

Rispondi in italiano. Anche interfaccia, commenti e nomi dei test sono in italiano.

## Stato

- I mockup vanno mostrati prima di sviluppare una funzione nuova.
- Le versioni di prova dal ramo sono 1.4.x; la 1.5 esce quando il ramo entra in `main`. Gli APK di prova non
  vanno in `apk/`.
- Ramo `marche`: marche, legenda, formati modificabili e soglie, in attesa di altre funzioni prima della prossima versione. `main`
  corrisponde alla 1.4 pubblicata.
- Ramo `calcolatore`, nato da `marche`: costo dei giochi, simulazione e collezione (1.4.9), swipe invertiti (1.4.10), prezzi mancanti
  aggiunti alla collezione (1.4.11) e correggibili (1.4.12).
- Ramo `importa-collezione`, nato da `calcolatore`: primo avvio in due passi, giochi da BoardGameGeek, giochi da completare,
  formati mai usati (1.4.11), "Ricomincia da capo" (1.4.12).
- Ramo `unione`: unisce `calcolatore` e `importa-collezione` (1.4.13), correzioni (1.4.14), codici BGG (1.4.15), avviso sui doppioni e giochi già imbustati aggiunti a mano (1.4.16), guida per esportare da BGG (1.4.17, testi 1.4.18), una parte delle sleeves senza marca passa a una marca nuova (1.4.19), donazioni (1.4.20), sondaggio (1.4.21), ordine in dashboard (1.4.22), freccia per tornare al passo prima nel primo avvio (1.4.23), sleeves senza marca assegnate a una marca che c'è già (1.4.24), giochi in ordine di prezzo al posto di "Carte" (1.4.25), costo fisso in fondo ai giochi e prezzo generale dei pack (1.4.26), scelta di dove vale un prezzo cambiato in un gioco e giochi della collezione da correggere o togliere (1.4.27), costi chiesti al primo avvio e accesi per chi ha già l'app (1.4.28), importazione da BGG divisa in nuovi, lasciati fuori e già in Imbusta (1.4.29), swipe meno sensibile e disattivabile (1.4.30), bottoni in Modifica gioco solo con lo swipe spento (1.4.31), marca nuova che chiede se le sleeves sono altre o quelle già in casa (1.4.32), avviso di esportare e copia automatica (1.4.33), "Aggiungi" e "Togli" al posto di "Carica" e "Scala" (1.4.34), dashboard semplice o dettagliata (1.4.35). Si continua da qui.
- Ramo `web`: parte da `unione` e aggiunge in `web/` la web app per iPhone, per ora una prova. Non è ancora online: prima di metterla su un sito si chiede.
- Versione in `app/build.gradle.kts`: alza `versionCode` e `versionName` a ogni APK consegnato.
- Finora provata solo con test simulati (Robolectric), mai verificata su un telefono da chi l'ha scritta.
- App autonoma: niente Home Assistant, Telegram o Bring!. Sono stati esclusi di proposito.

## Regole del dominio

- 18 formati di base (`defaultFormats()` in `Model.kt`). Gli id (`57_5x89`, `63_5x88_perfect`) stanno
  nei dati salvati: non cambiarli. Un formato di base nuovo va al suo posto per dimensione e in
  `laterFormats`: `Backup.decode` lo aggiunge a chi ha già l'app, ma non riporta quelli eliminati
  (`AppData.offered` ricorda quali sono già stati proposti).
- Tutti i formati si creano, modificano ed eliminano, anche quelli di base; l'ultimo rimasto no. Due formati
  della stessa misura devono avere nomi diversi (`SleeveFormat.title`). Il lato corto è sempre il primo.
- Eliminando un formato sparisce anche dai giochi; chi usava solo quello sparisce. "Ripristina" rimette vuoti
  solo i formati di base che mancano, confrontando misura e nome.
- Soglia generale o personalizzata (`customThresholds`): con la generale le soglie dei formati restano salvate
  ma non contano. Usa `AppData.thresholdOf`, non `format.threshold`.
- L'esportazione ha due parti: magazzino e giochi (con i formati creati ed eliminati) e opzioni (soglie, scorta,
  avvisi). In CSV sono due file, in Excel due fogli. Un'opzione nuova va aggiunta a `Options` e `optionRows`.
- Le esportazioni fino alla 1.4.4 hanno le soglie nella tabella del magazzino e si devono poter importare ancora:
  `app/src/test/resources/esportazione-1.4.4.csv` è un file vero di allora, non rigenerarlo.
- Importando un'esportazione, un formato vuoto che il file non elenca sparisce perché era stato eliminato. Quelli di
  `laterFormats` no, a meno che il file li segni come "Eliminato": le versioni prima non li avevano.
- Una tabella scritta a mano (senza colonna Tipo) aggiorna solo le quantità e crea da sola i formati che non conosce:
  il riepilogo li elenca prima di importare. Senza colonna Marca non tocca i formati divisi per marca (`Imported.skipped`), e lo dice.
- Avvisi importati come accesi ma senza permesso di Android: restano spenti e si chiede il permesso.
- Ogni formato ha la misura del suo pack (`SleeveFormat.pack`, 100 se non si cambia) e ogni marca la sua
  (`Brand.pack`). Per i conti usa `packOf` o `Lot.pack`, non la costante `PACK`.
- "Aggiungi" aggiunge pack o sleeves singole, "Togli" le toglie (fino alla 1.4.33 erano "Carica" e "Scala"). Nei testi dell'app non si usa "scala": non era chiaro.
- `stock` = sleeves in casa, può essere negativo. `libere = stock − riservate`.
- Le riservate sono la somma di ciò che serve ai giochi in elenco.
- La soglia si confronta con le **libere**.
- Livelli: `OK`, `LOW` (sotto soglia), `EMPTY` (libere = 0), `MISSING` (libere < 0). Se mancano
  sleeves si propone sempre almeno 1 pack; a zero solo con l'opzione `buyAtZero`, attiva di default.
- Le sleeves si assegnano ai giochi in ordine di inserimento (`gameStatus()`).
- Imbustato scala lo stock; Elimina libera soltanto. Restano annullabili gli ultimi 5 swipe, in
  qualsiasi ordine: annullando, il gioco torna al suo posto in base ad `addedAt`.
- Marche facoltative (`SleeveFormat.brands`). `SleeveFormat.stock` sono solo le sleeves senza marca: per i
  conti usa `FormatStatus` e i suoi `lots`. In un formato diviso "Senza marca" si vede solo finché ha
  sleeves o giochi.
- Le marche non si mescolano: un gioco ne usa una sola per formato (`Game.brands`) e ciò che manca a una
  non si toglie alle libere delle altre (`combine`). La soglia vale sul totale del formato.
- "Finita" = zero libere o meno. Se ne ha almeno un'altra il formato è `partlyOut`; se sono finite tutte
  è `EMPTY` o `MISSING`. Una marca solo finita non conta tra i pack da comprare, una che manca ai giochi sì.
- Una marca ha nome e misura del pack, niente spessore: chi ne ha due lo scrive nel nome.
- Creando una marca le si possono dare tutte le sleeves senza marca, con i loro giochi e il prezzo, oppure una parte (`addBrand`,
  `part`): allora giochi e prezzo restano alle altre. Il totale non cambia.
- "Assegna una marca" (`assignBrand`), nella scheda del formato con "Senza marca" scelta: stesse regole verso una marca che c'è già. Passando
  tutte, i giochi prendono anche il prezzo della marca.
- Eliminando una marca i suoi giochi passano alle sleeves senza marca; lo stock ci passa o si perde, a
  scelta. Si chiede solo se la marca ha sleeves o giochi.
- Un gioco senza sleeves (`Game.bare`, `needs` vuoto) arriva da BoardGameGeek: non riserva nulla, sta in Giochi come "Sleeves da
  indicare" e in dashboard sotto "Da completare". Un gioco nuovo scritto a mano deve invece avere le sue sleeves.
- "Metti in collezione" (`collectGame`) non scala niente e lascia `SleevedGame.lines` vuoto; solo questi si possono rimettere da imbustare.
- File BGG (`Bgg.kt`): solo le righe con `own` = 1, espansioni comprese. Un gioco già in Imbusta non cambia e resta in elenco come "Già in
  collezione" o "Già da imbustare" (`matches`). Conta il codice (`Game.bgg`, `SleevedGame.bgg`), che resta anche se il gioco cambia nome;
  chi non ce l'ha si riconosce dal nome, anche originale, senza accenti né punteggiatura, e a fine importazione lo prende (`linkBgg`).
  Copiando un gioco porta sempre con sé `bgg`; nel file esportato è la colonna facoltativa "Codice BGG". Se il
  riconoscimento è sbagliato, "È un altro" lo rende sceglibile. Chi non viene scelto resta fuori: niente "Ignora".
- La scelta BGG si apre sui giochi nuovi (`groupBgg`). Quelli non scelti si ricordano (`AppData.leftOut`) e la volta dopo stanno in "Lasciati
  fuori"; chiudendo senza scegliere restano nuovi. La prima volta l'elenco è intero. La ricerca guarda in tutto il file. `leftOut` non si esporta.
- Formato mai usato (`FormatStatus.unused`): mai avuto sleeves (`SleeveFormat.owned`, che segna `markOwned`), non in un gioco già
  imbustato, e nessun gioco lo usa. Con `greyUnused` è grigio e non c'è niente da comprare. Acceso alle nuove installazioni, spento a chi
  aveva già l'app. Un formato avuto e finito è sempre rosso; in una tabella scritta a mano uno 0 vuol dire finito.
- Limiti: `MAX_STOCK` 10.000, `MAX_NEED` 10.000, `MAX_PACKS` 50.

## Codice

Tutto in `app/src/main/java/it/imbusta/app/`.

| File | Contenuto |
|---|---|
| `data/Model.kt` | dati e formati |
| `data/Logic.kt` | tutte le regole, come funzioni pure su `AppData`; ricerca, filtri, ordinamento |
| `data/Cost.kt` | prezzi, costi, domanda sui prezzi cambiati, collezione |
| `data/Copies.kt`, `ui/Copies.kt` | avviso di esportare e copie automatiche |
| `data/Bgg.kt` | file della collezione di BoardGameGeek |
| `data/Store.kt`, `Backup.kt` | salvataggio atomico in `imbusta.json`, solo interno |
| `data/Transfer.kt` | esporta e importa CSV ed Excel, con errori per riga |
| `data/Xlsx.kt` | lettura e scrittura minima di .xlsx, senza librerie |
| `AppModel.kt` | stato, navigazione, azioni, messaggi con Annulla |
| `ui/Kit.kt` | colori (`C`), testo, icone, bottoni, campi |
| `ui/SleeveCard.kt` | la carta da gioco di un formato |
| `ui/Screens.kt` | schermate |
| `ui/Start.kt` | primo avvio, scelta dei giochi BGG, sleeves in casa |
| `ui/Guide.kt` | guida per esportare da BoardGameGeek, con le figure animate |
| `ui/Support.kt` | banner delle donazioni e del sondaggio |
| `ui/Costs.kt` | prezzi, costo nelle schede, collezione |
| `ui/Sleeved.kt` | scheda, modifica e rimozione di un gioco della collezione |
| `ui/App.kt` | struttura, barra in basso, fogli di esporta e importa |

- Una regola nuova va in `Logic.kt` con un test, non nelle schermate.
- Ogni modifica passa da `AppModel.update`, che salva e controlla gli avvisi.
- `AppData.version` e i nomi dei campi serializzati servono a leggere i dati già sui telefoni: un campo
  nuovo deve avere un valore predefinito.
- Lo swipe (`GameRow`) muove la scheda con uno stato diretto e una sola animazione di rilascio. Prima
  ogni movimento lanciava una coroutine e la scheda restava bloccata a metà: non tornare a quel modo.
  Il gesto (`swipeable`) sta sulla cornice, che non si muove. Vale spostando la scheda di un terzo, o di 64 dp con un gesto deciso; se
  parte in diagonale è uno scorrimento e se il sistema lo interrompe non fa niente. Nella 1.4 bastava meno e partivano swipe per sbaglio.
- La versione release non è minimizzata (R8 spento): attivarlo richiede una prova su un telefono.

## Web app (`web/`)

- Progetto Gradle a parte (Compose Multiplatform, wasmJs) che compila gli stessi file di `app/src/main/java`: regole e schermate si scrivono una volta sola.
- In `data/`, `ui/` e `AppModel.kt` niente `java.*`, `android.*` o altro che esista solo sul telefono. Quello che serve dal sistema sta in `platform/Platform.kt` e `platform/Archive.kt`; ogni nome lì ha un gemello in `web/src/wasmJsMain/kotlin/.../platform/`. Anche `Store` ha un gemello (`WebStore.kt`, memoria del browser).
- Solo web: `web/Install.kt` (come metterla sull'iPhone), `telefono.js` (file, Condividi, tastiera), `sw.js` (uso senza rete). Senza avvisi: con l'app chiusa servirebbe un server. Niente copia automatica: un browser non scrive da solo in una cartella, resta l'avviso di esportare.
- Compilare: `cd web && ../gradlew wasmJsBrowserDistribution`, risultato in `web/build/dist/wasmJs/productionExecutable` (per prove veloci `wasmJsBrowserDevelopmentExecutableDistribution`, che però non funziona senza rete). Dopo un cambio al codice comune compila sia Android sia web.
- Serve iOS 18.2 o successivo. La web app usa Compose 1.13.0 e Kotlin 2.4.20, più nuovi di quelli dell'app Android: con Compose 1.10-1.12 VoiceOver, chiuso un foglio, continuava a leggere quello.
- Le scritture che Archivo non ha (giapponese, cinese, coreano, cirillico, emoji) le scarica Compose da `caratteri/`, solo quando servono; `sw.js` poi le tiene per l'uso senza rete. La cartella (24 MB, Noto, licenza in `licenses/Noto-OFL.txt`) la prepara la compilazione da fonts.gstatic.com e non sta nel repository. Il telefono non contatta Google. Cambiando versione di Compose va cambiata anche in `composeSources`.
- Manca una prova su un iPhone vero, anche con VoiceOver.
- Le icone si rifanno con `node web/icone.cjs`.

## Scelte di design già approvate

- Si scrive "sleeve" al singolare e "sleeves" al plurale, mai "bustina" o "bustine".
- Toccare un formato già scelto in un gioco porta alla sua quantità: per toglierlo c'è solo la ✕.
- Formati come carte da gioco tutte della stessa misura, con meeple. Niente altezze diverse.
- Rosso a zero e in negativo; a zero anche il bordo tratteggiato bianco.
- Bordo rosso tratteggiato quando è finita una marca ma non tutte. La carta è rossa solo se sono finite tutte.
- La "i" in dashboard e magazzino apre la legenda. La voce sulle marche c'è solo per chi le usa.
- Senza marche l'app resta com'era, a parte il bottone "Aggiungi una marca" nella scheda formato.
- Nessun bottone per aggiungere o togliere sleeves in dashboard: si apre il formato.
- I formati si vedono sempre per dimensione (`bySize()`): lato corto, poi lato lungo, poi nome. Li ordina
  `AppModel.update`, e le schermate seguono `data.formats`. Fa eccezione solo l'elenco sotto soglia
  della dashboard, che parte così ma si può riordinare; le carte in alto no.
- Ordine dell'elenco sotto soglia (`LowSort`, `AppData.lowStock`), dalla prima riga della scheda: si ricorda, ma non si esporta. "Più richieste":
  gli zeri che nessun gioco richiede seguono quelle richieste se c'è il +1 (`buyAtZero`), altrimenti vanno in fondo. "Più usate" c'è solo con
  giochi imbustati di cui si sanno le sleeves; se spariscono si torna alla misura. Scegliendo di nuovo "Per misura" si inverte.
- Vista della dashboard, dall'occhio (`AppData.detailed`, spenta di base): semplice, con le libere sulle carte e i totali in fondo, o dettagliata, con i
  totali sopra le carte che scelgono il numero (`CardCount`). Si ricorda, ma non si esporta; riaprendo si riparte dalle libere, da cui dipendono sempre i colori.
- Accanto a un numero si scrive "possedute" (`ownedText`), non "in casa", che resta solo nelle frasi. Ordine: possedute, riservate, libere.
- Magazzino: la legenda fa da filtro, più voci insieme (vale almeno una). Nessun ordinamento.
- Giochi: ricerca, bottone "Filtra" per formato, ordinamento (inserimento, nome e, solo con il calcolatore acceso, prezzo). Toccando il gioco lo si modifica; niente matita.
- Swipe: a destra "Imbustato", a sinistra "Elimina" (invertiti nella 1.4.10; nella 1.4 era il contrario), solo l'etichetta e l'icona, senza quantità. Sopra
  l'elenco due miniature della scheda mostrano il gesto e cosa fa.
- Lo swipe si spegne (`AppData.swipe`, acceso di base, nel file delle opzioni): le schede stanno ferme e si fa tutto aprendo il gioco. In collezione lo swipe non c'è, di proposito.
- Modifica gioco: Imbustato ed Elimina sono due bottoni con la scritta sotto il titolo, solo con lo swipe spento: o lo swipe o i bottoni, mai tutti e due.
- Aggiungi gioco: griglia dei formati, non uno slider, con "Nuovo" in fondo; niente "lib." né "quante?".
- "Riservate per", nella scheda di un formato, apre il gioco.
- Calcolatore (`AppData.costs`, spento all'inizio): spento, l'app resta com'era, tranne la pagina Collezione senza prezzi.
- I prezzi sono in centesimi; null vuol dire "non scritto", mai zero. Il costo conta le sleeves usate, non i pack interi;
  ogni riga si arrotonda al centesimo e il totale somma le righe arrotondate.
- Un prezzo cambiato in un gioco: nel foglio del prezzo si sceglie se vale solo per il gioco (proposto) o anche in Impostazioni, che cambia
  subito (`setPriceEverywhere`). Al salvataggio non si chiede più niente. Un prezzo che manca si scrive subito in Impostazioni.
- Prezzo dei pack generale o personalizzato, come la soglia (`AppData.basePrice`, `customPrices`). Quanto costa un pack lo dice sempre
  `AppData.priceOf`: `SleeveFormat.ownPrice` è solo quello scritto. Formati e marche nuovi restano senza prezzo proprio, quindi seguono il
  generale. Con "Generale" i prezzi propri restano salvati ma non contano; scriverne uno diverso in una marca o in un formato (`learnPrice`) passa ai
  personalizzati, anche da un gioco se si sceglie "Anche in Impostazioni". Una nuova installazione parte da "Generale", chi aveva
  già dei prezzi da "Personalizzato". Il prezzo vale per un pack intero, qualunque sia la sua misura.
- In Impostazioni e in "Prezzi dei pack" si salva a ogni cifra: la collezione si aggiorna, e si chiede, solo uscendo (`typesPrices`).
- "Costo per imbustarli" è una barra fissa in fondo a Giochi (`CostBar`) e segue ricerca e filtri.
- La simulazione non salva niente, nemmeno i prezzi, finché non diventa un gioco.
- Doppioni (`twin`): scrivendo un nome che c'è già, in Collezione o tra i giochi, si avvisa sotto il campo e non si blocca nulla.
- "Aggiungi" in Collezione (`Screen.Edit.owned`, `addSleeved`): un gioco già imbustato, basta il nome. Non riserva, non scala e un prezzo
  cambiato vale solo per lui, senza domande.
- Mockup approvati per una versione futura: lista della spesa, "Imbusta per primo".
- Toccando un gioco in Collezione si corregge (`Screen.Sleeved`, `editSleeved`): nome, formati, quantità e prezzo pagato, senza toccare
  magazzino e impostazioni; un prezzo corretto a mano non è più `late`. Oppure si toglie (`removeSleeved`): si sceglie se il gioco torna in Giochi e
  quante sleeves tornano in casa, e il riquadro "Cosa succede" dice il risultato prima. Lo swipe corrispondente sparisce, altrimenti annullandolo
  le sleeves tornerebbero due volte. Formati e marche eliminati non hanno più un posto (`placeOf`).
- Collezione: le righe sono una copia (nomi, pack e prezzo del giorno) e non cambiano se poi
  cambiano prezzi. Rinominando un formato o una marca seguono il nome nuovo (`renameSleeved`): è il nome che le lega ai prezzi. Solo un prezzo che mancava si aggiunge dopo, quando lo si scrive (`completeCollection`,
  `CostLine.late`), e la scheda lo dice. Se poi quel prezzo cambia, l'app chiede se correggere anche quei giochi
  (`collectionFixes`); i prezzi salvati il giorno stesso non si toccano mai. Importando un file, anche al primo avvio, non si chiede niente. Annullando lo swipe il gioco ne esce.
- Primo avvio: passo 1 il file del magazzino, passo 2 quello di BGG, tutti e due saltabili, passo 3 i costi (`Screen.StartCosts`), con il prezzo generale, passo 4 swipe o no (`Screen.StartSwipe`). Le domande a cui il file delle opzioni risponde già si saltano (`startSteps`). Dal secondo in poi e dalla scelta dei giochi una freccia torna indietro senza perdere il file. Non si salva niente finché non si apre l'app.
- Costi per chi aveva già l'app: aggiornando si accendono una volta (`Backup`, `costsAsked`). Finché non c'è un prezzo in Giochi un avviso
  chiede quello generale (`asksPrice`); "Non mi serve" li spegne. Chi li spegne poi non li ritrova accesi.
- Uscendo dall'app (`onStop`) il primo avvio, la scelta BGG e il gioco non salvato vanno in `in-corso.json` (`Session`): se Android la chiude si
  riprende da lì. Si legge una volta sola. Lasciando un gioco modificato si chiede sempre (`AppModel.leave`), tranne nella simulazione.
- "Guida passo passo" (`Screen.BggGuide`), dal primo avvio e da Impostazioni: ricalca il sito da telefono di dicembre 2026. Le figure sono
  disegni, mai schermate vere (nomi utente e giochi di qualcuno); con le animazioni di Android spente mostrano l'ultimo momento.
- Donazioni (`ui/Support.kt`, ko-fi.com/roffolo): banner in Impostazioni e, in Collezione, a 10, 25, 50, 100 giochi imbustati e poi ogni 100
  (`milestone`). Ogni traguardo si vede una volta sola (`AppData.thanked`); i giochi senza sleeves, come quelli da BGG, non contano e una
  collezione importata non ne fa comparire. Per il Play Store, che può rifiutare il link: `-Pdonazioni=false`. Nel README c'è `docs/ko-fi.png`.
- Sondaggio (tally.so/r/OQ0Vr8, stesso file): banner bianco in Impostazioni, sempre, e avviso in dashboard da 5 giochi imbustati
  (`asksSurvey`), una volta sola (`AppData.surveyed`); vale come per i traguardi con giochi da BGG e collezioni importate. Quando il
  sondaggio chiude vanno tolti tutti e due, e il banner `docs/sondaggio.png` dal README.
- Le ricerche di testo usano `plain`: niente maiuscole né accenti.
- In fondo a Impostazioni: "I tuoi dati" (importa da BGG, importa ed esporta) e, a parte, "Ricomincia da capo" (`startOver`), che cancella tutto e
  torna al primo avvio. Prima dice cosa si perde e propone di esportare. Non si annulla.
- Avviso di esportare (`asksCopy`), in dashboard: dopo un mese dall'ultima esportazione (o 3 mesi, o mai: `Reminder`, nel file delle opzioni) e solo se da
  allora è cambiato qualcosa che si esporta (`touched`, segnato da `AppModel.update` con `trackChanges`). Mai esportato: da 3 giochi, il giorno dopo la prima
  modifica. "Più tardi" lo rimanda di una settimana. Un campo nuovo di `AppData` che non finisce nei file va tolto in `content()`. Un avviso alla volta: prima questo, poi il sondaggio.
- Copia automatica (`Copies.kt`, solo Android, spenta di base): uscendo dall'app (`onStop`), se c'è qualcosa di nuovo (`toCopy`), scrive `imbusta-copia-<giorno>.xlsx` nella
  cartella scelta. Una al giorno, restano le ultime 5; gli altri file della cartella non si toccano mai. Con la copia accesa l'avviso non c'è; se non riesce lo dice in dashboard.
  "Ricomincia da capo" la spegne e lascia i file. La cartella vale solo per questo telefono e non si esporta.
- Dashboard in due sezioni, "Sleeves" (aperta di default) e "Da completare". Da lì i giochi si completano uno dopo l'altro (`Edit.queue`).
- Giochi, Collezione e scelta BGG sono elenchi lunghi: usa `LongPage`, che disegna solo ciò che si vede.
- Esporta e importa: solo CSV ed Excel, il JSON è stato tolto. Si sceglie se includere
  magazzino e giochi, opzioni o entrambi; importando si possono selezionare i due file insieme.

L'aspetto segue la "proposta G" di un canvas di mockup privato: se serve, chiedi il link. Quando cambia
l'interfaccia, chiedi se aggiornare anche i mockup.

## Test

```bash
./gradlew testDebugUnitTest
```

- `LogicTest`: regole. `TransferTest`: file. `CostTest`: costi e collezione. `BggTest`: file BGG e formati mai usati. `AppTest`, `CostScreenTest`, `SleevedScreenTest` e `StartTest`: schermate e gesti con Compose su Robolectric.
- Gli attrezzi comuni sono in `ScreenTest`, che salva le schermate in `app/build/schermate/`: guardale dopo ogni modifica visiva, comprese
  quelle "piccolo" (360 dp, testo al 150%). Sfondo nero dietro i fogli dal basso: è normale nei test.
- `docs/` contiene le schermate del README: aggiornale se l'interfaccia cambia molto.
- Se Maven Central risponde 429, usa un mirror nel proprio `~/.gradle/init.gradle.kts`, non nel progetto.

## Rilascio

- `assembleRelease` firma con `imbusta.jks` e `keystore.properties`, esclusi da git. Non pubblicarli mai:
  il repository è pubblico. Il proprietario ne conserva una copia (`Imbusta-chiave-firma.zip`).
- Serve sempre la stessa chiave, altrimenti l'app non si aggiorna e per reinstallarla si perdono i dati.
  Non crearne una nuova: se manca, chiedila. SHA-256 del certificato:
  `eecedb8f48bb74ccb943e62627b18243953afc26127113fbd5e14e2b8b1f94b2`
- Verifica con `apksigner verify --print-certs` prima di consegnare.
- L'APK da scaricare sta in `apk/Imbusta-<versione>.apk`: a ogni versione sostituisci il file e aggiorna il
  link e il numero nel README.
- Nei test e nei documenti usa dati inventati, non il magazzino reale di qualcuno.
