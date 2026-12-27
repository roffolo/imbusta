# Imbusta

App Android per chi imbusta le carte dei giochi da tavolo. Tiene il conto delle sleeves in casa,
formato per formato, le riserva ai giochi ancora da imbustare e dice quanti pack comprare.

Funziona senza rete e senza account.

[![Imbusta è gratis. Ti è utile? Offrimi un pack su Ko-fi](docs/ko-fi.png)](https://ko-fi.com/roffolo)

[![Usi Imbusta? Dimmi cosa ne pensi: vai al sondaggio](docs/sondaggio.png)](https://tally.so/r/OQ0Vr8)

**[Scarica Imbusta 1.4 (APK)](https://github.com/roffolo/imbusta/raw/main/apk/Imbusta-1.4.apk)**

| Dashboard | Magazzino | Giochi | Modifica gioco |
|---|---|---|---|
| ![Dashboard](docs/dashboard.png) | ![Magazzino](docs/magazzino.png) | ![Giochi](docs/giochi.png) | ![Modifica gioco](docs/modifica-gioco.png) |

## Cosa fa

- **Dashboard:** i formati come piccole carte da gioco. Il verde è la parte libera, il giallo
  quella riservata. La carta diventa arancione sotto soglia e rossa a zero o in negativo, con il
  numero di pack da comprare. Dalla prossima versione, con l'occhio in alto le carte possono mostrare anche le sleeves
  possedute o riservate.
- **Magazzino:** ricerca e filtri (libere, riservate, da comprare) che si possono combinare. Dalla
  scheda di un formato si aggiungono pack, si tolgono sleeves anche senza un gioco e si corregge lo stock.
- **Giochi:** l'elenco dei giochi da imbustare, con ricerca, ordinamento e filtro per formato.
  - Scorri a destra, **Imbustato**: il gioco esce dall'elenco e le sue sleeves dal magazzino.
  - Scorri a sinistra, **Elimina**: toglie il gioco e libera le sleeves senza scalarle.
  - Nell'APK 1.4 le due direzioni sono ancora invertite.
  - Gli ultimi 5 swipe si possono annullare.
- **Marche** (dalla prossima versione, non ancora nell'APK 1.4): un formato si può dividere per marca,
  con pack di qualsiasi misura. Creandola puoi darle una parte delle sleeves che hai già. Le marche non si mescolano: per ogni gioco se ne sceglie una e
  l'app dice se basta. Chi non le usa non vede differenze.
- **Legenda** (dalla prossima versione): la "i" in dashboard e magazzino spiega colori e bordi.
- **Formati** (dalla prossima versione): crei quelli che ti mancano, anche mentre aggiungi un gioco, e puoi
  modificare o eliminare quelli di base. Da Impostazioni li ripristini.
- **Pack e sleeves singole** (dalla prossima versione): scegli quante sleeves ha un pack di ogni formato, e aggiungi
  anche sleeves sfuse.
- **Soglia generale o personalizzata** (dalla prossima versione): una per tutti, oppure una per formato.
- **Costo dei giochi** (dalla prossima versione, da accendere in Impostazioni): scrivi quanto paghi un pack e ogni
  gioco mostra quanto costa imbustarlo, sommando formati e marche. **Simula** fa il conto senza creare un gioco.
- **Collezione** (dalla prossima versione): i giochi già imbustati, con le sleeves usate e il prezzo pagato,
  in ordine di data, nome o prezzo. Quelli che avevi già imbustato li aggiungi scrivendo il nome. Se un prezzo mancava, si aggiunge quando lo scrivi.
- **Scorta** (dalla prossima versione): scegli se un formato a zero va ricomprato anche quando nessun gioco
  ne ha bisogno.
- **Soglie:** una generale e, se serve, una per formato, con avviso sul telefono facoltativo.
- **Cambio cellulare:** esporta e importa quantità, giochi e soglie in CSV o Excel. Dalla prossima versione le
  opzioni hanno un file a parte (in Excel, un secondo foglio).

## Installazione

Serve Android 8.0 o successivo.

1. Scarica l'APK dal telefono con il link qui sopra e aprilo.
2. Se Android lo chiede, consenti l'installazione da questa origine.

Per aggiornare, installa la versione nuova sopra quella che hai: i dati restano.

Dalla prossima versione, "Ricomincia da capo" in Impostazioni cancella tutti i dati e ripete il primo avvio: prima esporta una copia.

## Aggiungere i giochi da BoardGameGeek

Dalla prossima versione, al primo avvio o da Impostazioni si può scegliere il CSV esportato dalla propria collezione BGG; una guida passo passo mostra come averlo dal telefono. Per ogni
gioco posseduto si decide se va in collezione o tra quelli da imbustare; quelli non scelti restano fuori, quelli già presenti non cambiano e si riconoscono anche se hai cambiato il loro nome.

## Importare un magazzino

Basta una tabella CSV o Excel con formato e quantità:

```csv
Formato;Sleeves
45 x 68;120
57,5 x 89;300
63,5 x 88 Perfect Size;60
```

Una tabella così aggiorna solo le quantità dei formati elencati. Se un formato è diviso per marca,
aggiungi la colonna `Marca`: dalla prossima versione, senza quella colonna resta com'è. Dalla prossima versione, un formato che
Imbusta non conosce viene aggiunto. Un file esportato dall'app
sostituisce invece quantità, giochi e soglie:

```csv
Tipo;Nome;Formato;Sleeves;Soglia;Inserito
Magazzino;;57,5 x 89;300;50;
Gioco;Wingspan;57,5 x 89;212;;2026-12-09 10:30:00
Soglia generale;;;;100;
```

Dalla prossima versione le soglie passano nel file delle opzioni, che si può importare insieme all'altro o da solo.
I file esportati prima si importano ancora:

```csv
Opzione;Formato;Valore
Soglia;;Personalizzata
Soglia generale;;100
Soglia per formato;57,5 x 89;50
Tieni sempre una scorta;;Sì
Avvisami sul telefono;;No
Calcola il costo dei giochi;;Sì
```

Con le marche (dalla prossima versione) si aggiungono le colonne `Marca` e `Sleeves per pack`. Una riga senza marca riguarda solo le sleeves senza marca.
`Sleeves per pack` vale anche per un formato senza marche:

```csv
Formato;Sleeves;Marca;Sleeves per pack
63,5 x 88;180;Mayday;100
63,5 x 88;240;Gamegenic;50
```

Con il calcolatore dei costi (dalla prossima versione) si aggiunge anche `Prezzo pack`, in euro. Sulla riga di un gioco è un
prezzo valido solo per lui. Le righe `Imbustato` sono la collezione:

```csv
Tipo;Nome;Formato;Sleeves;Inserito;Marca;Sleeves per pack;Prezzo pack
Magazzino;;45 x 68;120;;;100;3,00
Imbustato;Azul;45 x 68;100;2026-12-09 10:30:00;;100;3,00
```

`Prezzo aggiunto dopo` compare solo se serve: `Sì` indica un prezzo scritto dopo avere imbustato il gioco.

Un file senza la colonna `Prezzo pack` lascia prezzi e collezione come sono.

Formati riconosciuti: 41x63, 43x65, 45x68, 50x75, 56x87, 57,5x89, 59x86, 59x92, 61x112, 63,5x88,
63,5x88 Perfect Size, 65x100, 70x70, 70x120, 80x120, 92x146, 54x80, 75x105 (gli ultimi tre dalla
prossima versione).

## Sviluppo

Kotlin e Jetpack Compose. Servono un JDK 17 o successivo e l'SDK Android 36, indicato in
`local.properties` (`sdk.dir=...`) o in `ANDROID_HOME`.

Test, che girano senza telefono né emulatore:

```bash
./gradlew testDebugUnitTest
```

APK di prova:

```bash
./gradlew assembleDebug
```

APK firmato, in `app/build/outputs/apk/release/`:

```bash
./gradlew assembleRelease
```

Aggiungi `-Pdonazioni=false` per toglierne i banner delle donazioni.

Per firmare servono, nella cartella principale, la chiave e un file `keystore.properties` con
`storeFile`, `storePassword`, `keyAlias` e `keyPassword`. Entrambi sono esclusi dal repository.

Regole dell'app, struttura del codice e scelte di design sono in [CLAUDE.md](CLAUDE.md).

## Contribuire

Idee, segnalazioni e modifiche sono benvenute. Per un problema o una proposta apri una
[issue](https://github.com/roffolo/imbusta/issues). Per una modifica:

1. Fai un fork e crea un ramo.
2. Leggi le regole e le scelte di design in [CLAUDE.md](CLAUDE.md).
3. Aggiungi o aggiorna i test e controlla che passino tutti.
4. Apri una pull request spiegando cosa cambia, con una schermata se tocca l'interfaccia.

I contributi sono pubblicati con la stessa licenza del progetto.

## Licenze

Il codice è distribuito con licenza [MIT](LICENSE).

Il carattere Archivo è distribuito con licenza [SIL OFL](licenses/Archivo-OFL.txt).
