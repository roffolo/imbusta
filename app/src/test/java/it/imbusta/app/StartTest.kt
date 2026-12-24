package it.imbusta.app

import androidx.activity.compose.setContent
import android.net.Uri
import androidx.compose.ui.test.*
import it.imbusta.app.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Primo avvio, giochi da BoardGameGeek, giochi da completare. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w390dp-h844dp-xhdpi")
class StartTest : ScreenTest() {
    private fun file(name: String, text: String) = Uri.fromFile(File(app.cacheDir, name).apply { writeText(text) }) to name
    private fun pick(name: String, text: String) = file(name, text).let { f -> scenario!!.onActivity { it.model.readImport(listOf(f)) } }
    private fun pickBgg(name: String = "collection.csv", text: String = BGG) = file(name, text).let { (uri, n) -> scenario!!.onActivity { it.model.readBgg(uri, n) } }
    private fun choose(game: String, place: String) = ui.onNodeWithContentDescription("$game: $place").performClick()

    private fun bare() = sample().addFromBgg(Bgg.decode(BGG.encodeToByteArray(), "").games, mapOf("11" to BggPlace.GAMES, "12" to BggPlace.GAMES, "13" to BggPlace.GAMES), 1_800_000_000_000)

    @Test fun primoAvvioCompleto() {
        start(null)
        shot("110-passo-1")
        pick("mie.csv", "Formato;Sleeves\n45 x 68;120\n60 x 90;80\n59 x 86;0\n")
        waitFor { shown("Aggiungo un formato nuovo: 60 × 90") }
        shot("111-passo-1-file")
        tap("Importa e continua")
        assertNull("non si salva niente prima della fine", store.read())
        shot("112-passo-2")
        pickBgg("spese.csv", "Data;Importo\n1;2")
        waitFor { shown("manca la colonna objectname", substring = true) }
        shot("113-passo-2-errore")
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        choose("Torri di Carta", "In collezione")
        choose("Mercanti d'Acqua", "Da imbustare")
        choose("Wingspan", "Da imbustare")
        choose("Wingspan", "Da imbustare")
        assertTrue(shown("1 in collezione, 1 da imbustare"))
        shot("114-scelta")
        tap("Continua")
        assertNull("non si salva niente prima della fine", store.read())
        assertTrue(shown("Passo 3 di 4") && shown("4,20\u00A0€"))
        field("Quanto paghi un pack?").performTextInput("4")
        assertTrue("l'esempio segue il prezzo", shown("4,80\u00A0€"))
        shot("280-passo-3")
        tap("Continua")
        assertTrue(shown("Passo 4 di 4") && shown("Come segni i giochi imbustati?"))
        shot("299-passo-4")
        tap("Apri Imbusta")
        val d = saved { it.games.size == 1 }
        assertEquals(listOf("Torri di Carta"), d.collection.map { it.name })
        assertEquals(19, d.formats.size)
        assertTrue(d.greyUnused)
        assertEquals(listOf<Any?>(true, 400, false), listOf<Any?>(d.costs, d.basePrice, d.customPrices))
        assertTrue("il file dice che sono finite", shown("Niente da ricomprare").not() && shown("2 formati sotto soglia"))
        shot("115-dashboard")
        tap("Da completare (1)")
        shot("116-da-completare")
    }

    @Test fun primoAvvioSaltandoTutto() {
        start(null)
        tap("Non ho un file")
        tap("Salta"); tap("Continua"); tap("Apri Imbusta")
        saved { it.games.isEmpty() }
        assertTrue(shown("Quante sleeves hai in casa?"))
        shot("117-dashboard-vuota")
        tap("Scrivi le sleeves che hai")
        field("Sleeves 41 × 63 in casa").performTextInput("85")
        shot("118-sleeves-in-casa")
        tap("Salva")
        assertEquals(0, saved { it.formats[0].stock == 85 }.formats[1].stock)
        assertTrue(shown("Un formato sotto soglia"))
        assertFalse(shown("Quante sleeves hai in casa?"))
    }

    @Test fun indietroAlPrimoAvvioNonPerdeIlFile() {
        start(null)
        pick("mie.csv", "45 x 68;120")
        waitFor { shown("Importa e continua") }
        tap("Importa e continua")
        icon("Torna al passo 1")
        ui.waitForIdle()
        assertTrue(shown("mie.csv") && shown("Passo 1 di 4"))
        assertTrue("al primo passo non c'è dove tornare", ui.onAllNodesWithContentDescription("Torna al passo 0").fetchSemanticsNodes().isEmpty())
        tap("Importa e continua")
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        choose("Torri di Carta", "In collezione")
        icon("Indietro")
        ui.waitForIdle()
        assertTrue(shown("Passo 2 di 4"))
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        assertTrue("lo stesso file tiene le scelte", shown("1 in collezione, 0 da imbustare"))
        icon("Indietro")
        pickBgg(text = BGG.lines().filterNot { "Wingspan" in it }.joinToString("\n"))
        waitFor { shown("0 in collezione, 0 da imbustare") }
        icon("Indietro")
        ui.waitForIdle()
        icon("Torna al passo 1")
        tap("Togli"); tap("Non ho un file"); tap("Salta"); tap("Continua"); tap("Apri Imbusta")
        assertEquals(0, saved { true }.formats.sumOf { it.stock })
    }

    @Test fun completaUnoDopoLAltro() {
        start(bare())
        tap("Da completare (3)")
        ui.onNodeWithContentDescription("Aggiungi sleeves a Torri di Carta").performClick()
        assertTrue(shown("1 di 3") && shown("Salta al prossimo"))
        shot("120-completa")
        ui.onNodeWithContentDescription("50 × 75, 110 libere, aggiungi").performClick()
        field("Sleeves 50 × 75 necessarie").performTextInput("60")
        tap("Salva e vai al prossimo")
        saved { d -> d.games.first { it.name == "Torri di Carta" }.total == 60 }
        assertTrue(shown("2 di 3"))
        shot("121-completa-prossimo")
        tap("Metti in collezione")
        val d = saved { it.collection.size == 1 }
        assertEquals("non scala nulla", sample().formats.sumOf { it.stock }, d.formats.sumOf { it.stock })
        assertTrue(shown("3 di 3") && shown("Finisci"))
        tap("Finisci")
        assertTrue(shown("Da completare (1)"))
        assertTrue(saved { true }.games.any { it.name == "Mercanti d'Acqua" && it.bare })
    }

    @Test fun giochiECollezioneSenzaSleeves() {
        start(bare().copy(costs = true))
        tab("Giochi")
        seek("Sleeves da indicare")
        shot("122-giochi-da-indicare")
        seek("Torri di Carta")
        ui.onNodeWithText("Torri di Carta").performTouchInput { swipeRight(startX = 10f, endX = 500f) }
        saved { it.collection.size == 1 }
        tab("Collezione")
        assertTrue(shown("Sleeves non indicate"))
        shot("123-collezione-bgg")
        tap("Rimetti da imbustare")
        saved { it.collection.isEmpty() && it.games.count { g -> g.name == "Torri di Carta" } == 1 }
    }

    /** Con le animazioni spente le figure mostrano il punto da toccare. */
    private fun still() = android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        .also { org.robolectric.util.ReflectionHelpers.callStaticMethod<Unit>(android.animation.ValueAnimator::class.java, "setDurationScale", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, 0f)) }

    @Test fun guidaDalPrimoAvvio() {
        still()
        start(null)
        tap("Non ho un file")
        tap("Guida passo passo")
        shot("170-guida")
        ui.onNodeWithText("4. Aspetta l'email").performScrollTo()
        shot("171-guida-owned")
        tap("Apri il sito")
        val opened = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
        assertEquals("https://boardgamegeek.com", opened.dataString)
        // Android chiude l'app mentre si è nel browser: si ritrova la guida.
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        waitFor { File(app.noBackupFilesDir, "in-corso.json").exists() }
        scenario!!.close()
        start(null)
        assertTrue(shown("Come avere il file") && shown("1. Tocca il tuo avatar"))
        tap("Qualcosa non torna?")
        ui.onNodeWithText("Hai toccato “all”").performScrollTo()
        shot("172-guida-aiuto")
        ui.onNodeWithText("5. Tocca il link nell'email").performScrollTo()
        shot("173-guida-email")
        pickBgg("spese.csv", "Data;Importo\n1;2")
        waitFor { shown("manca la colonna objectname", substring = true) }
        tap("Guida passo passo")
        icon("Indietro")
        assertTrue(shown("Aggiungi i giochi da BoardGameGeek"))
        tap("Guida passo passo")
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        assertNull("non si salva niente prima della fine", store.read())
    }

    @Test fun guidaDaImpostazioni() {
        start(sample())
        tab("Impostazioni"); tap("Importa la collezione da BGG"); tap("Guida passo passo")
        ui.onNodeWithText("4. Aspetta l'email").performScrollTo()
        shot("174-guida-animata")
        icon("Indietro")
        assertTrue(shown("Giochi da BoardGameGeek"))
    }

    @Test fun laFiguraDellaGuidaSiSpostaFinoAOwned() {
        start(sample())
        // Nelle prove le animazioni senza fine non girano: il momento si sceglie a mano.
        val clock = androidx.compose.runtime.mutableFloatStateOf(.17f)
        val nothing = it.imbusta.app.ui.SystemActions({ _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {})
        scenario!!.onActivity { a -> a.setContent { it.imbusta.app.ui.BggGuide(a.model, nothing, clock) } }
        ui.onNodeWithText("4. Aspetta l'email").performScrollTo()
        listOf(.17f to "177-guida-scorri", .32f to "178-guida-meta", .9f to "179-guida-fine").forEach { (time, name) ->
            clock.floatValue = time
            shot(name)
        }
        fun picture(name: String) = File("build/schermate/$name.png").readBytes()
        assertFalse(picture("177-guida-scorri").contentEquals(picture("179-guida-fine")))
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun guidaSuSchermoPiccolo() {
        still()
        start(null)
        tap("Non ho un file"); tap("Guida passo passo")
        shot("175-piccolo-guida")
        ui.onNodeWithText("6. Scarica il file").performScrollTo()
        shot("176-piccolo-guida-file")
    }

    @Test fun daImpostazioniSoloINuovi() {
        start(sample())
        tab("Impostazioni"); tap("Importa la collezione da BGG")
        shot("124-bgg-da-impostazioni")
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        assertTrue(shown("4 giochi nel file, 3 non li hai ancora visti.", substring = true))
        assertFalse("quello che c'è già sta nel suo gruppo", shown("Wingspan"))
        ui.onNodeWithContentDescription("Metti tutti quelli che restano: Da imbustare").performClick()
        shot("125-scelta-da-impostazioni")
        tap("Già in Imbusta")
        assertTrue(shown("Wingspan") && shown("Già da imbustare") && !shown("Mercanti d'Acqua"))
        tap("Aggiungi 3 giochi")
        saved { it.games.size == 7 }
        tap("Annulla")
        saved { it.games.size == 4 }
    }

    @Test fun riconosciutoPerSbaglio() {
        start(sample().addFromBgg(listOf(BggGame("x", "torri di carta")), mapOf("x" to BggPlace.COLLECTION), 1_000))
        tab("Impostazioni"); tap("Importa la collezione da BGG")
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        ui.onNodeWithContentDescription("Metti tutti quelli che restano: Da imbustare").performClick()
        assertTrue("quelli già presenti non si scelgono in blocco", shown("Aggiungi 2 giochi"))
        tap("Già in Imbusta")
        assertTrue(shown("Già in collezione come «torri di carta»"))
        shot("128-gia-presenti")
        ui.onNodeWithContentDescription("Torri di Carta: è un altro gioco").performClick()
        choose("Torri di Carta", "In collezione")
        shot("129-e-un-altro")
        tap("Aggiungi 3 giochi")
        assertEquals(listOf("torri di carta", "Torri di Carta"), saved { it.collection.size == 2 }.collection.map { it.name })
    }

    @Test fun rinominatoDopoLImportazioneSiRiconosceAncora() {
        start(sample())
        tab("Impostazioni"); tap("Importa la collezione da BGG")
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        // Nessuna scelta: Wingspan prende comunque il suo codice.
        tap("Chiudi")
        val linked = saved { d -> d.games.any { it.bgg == "14" } }
        assertEquals("Wingspan", linked.games.single { it.bgg != null }.name)
        tab("Giochi")
        ui.onNodeWithText("Wingspan").performClick()
        ui.onNodeWithContentDescription("Nome del gioco").performTextReplacement("Uccelli")
        ui.onNodeWithContentDescription("Sleeves 57,5 × 89 necessarie").performTextReplacement("10000")
        shot("152-diecimila")
        tap("Salva modifiche")
        assertEquals(10_000, saved { d -> d.games.any { it.name == "Uccelli" && it.bgg == "14" } }.games.first { it.bgg == "14" }.total)
        shot("153-diecimila-giochi")
        tab("Impostazioni"); tap("Importa la collezione da BGG")
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        tap("Già in Imbusta")
        assertTrue(shown("Già da imbustare come «Uccelli»"))
    }

    @Test fun ricominciaDaCapo() {
        val before = sample().copy(costs = true, baseThreshold = 70)
        start(before)
        tab("Impostazioni")
        ui.onNodeWithText("Ricomincia da capo").performScrollTo()
        shot("140-i-tuoi-dati")
        tap("Offri un pack su Ko-fi")
        assertEquals("https://ko-fi.com/roffolo", org.robolectric.Shadows.shadowOf(app).nextStartedActivity.dataString)
        tap("Ricomincia da capo")
        assertTrue(shown("Non si può annullare.") && shown("Non hai ancora esportato una copia."))
        shot("141-ricomincia")
        tap("Annulla")
        ui.waitForIdle()
        assertEquals("annullando non cambia niente", before, store.read())

        tap("Ricomincia da capo"); tap("Prima esporta una copia")
        assertTrue(shown("Salva 2 file"))
        tap("Annulla")
        assertTrue("dopo l'esportazione si torna alla domanda", shown("Ricominciare da capo?"))
        val copy = File.createTempFile("copia", ".csv")
        scenario!!.onActivity { it.model.export(FileKind.CSV, setOf(Part.DATA)) { Uri.fromFile(copy) } }
        waitFor { shown("File esportato") }
        saved { it.lastExport != null }

        tap("Cancella tutto e ricomincia")
        waitFor { store.read() == null }
        assertTrue(shown("Passo 1 di 4") && !shown("Dashboard"))
        assertNull("riaprendo l'app si riparte dal primo avvio", store.load())
        scenario!!.recreate()
        assertTrue(shown("Passo 1 di 4"))

        // La copia riporta tutto, comprese le quantità.
        scenario!!.onActivity { it.model.readImport(listOf(Uri.fromFile(copy) to "copia.csv")) }
        waitFor { shown("Importa e continua") }
        tap("Importa e continua"); tap("Salta"); tap("Continua"); tap("Apri Imbusta")
        val d = saved { true }
        assertEquals(before.games.map { it.name }, d.games.map { it.name })
        assertEquals(before.formats.sumOf { it.stock }, d.formats.sumOf { it.stock })
        assertEquals("le opzioni tornano quelle di una nuova installazione", listOf(100, true, true), listOf(d.baseThreshold, d.costs, d.greyUnused))
    }

    @Test fun unSalvataggioInAttesaNonTornaDopoLaCancellazione() {
        start(sample())
        scenario!!.onActivity {
            it.model.setBase(33)
            it.model.export(FileKind.CSV, setOf(Part.DATA)) { Uri.fromFile(File.createTempFile("copia", ".csv")) }
            it.model.startOver()
        }
        waitFor { shown("File esportato") }
        waitFor { store.read() == null }
        assertNull(store.load())
    }

    @Test fun formatiMaiUsatiNelleImpostazioni() {
        start(AppData().setStock(mapOf("45x68" to 300)))
        assertTrue(shown("17 formati sotto soglia"))
        tab("Impostazioni")
        ui.onNodeWithText("Grigi").performScrollTo()
        shot("126-mai-usati")
        tap("Grigi")
        saved { it.greyUnused }
        tab("Dashboard")
        assertTrue(shown("Niente da ricomprare"))
        ui.onNodeWithContentDescription("Cosa significano i colori").performClick()
        shot("127-legenda-grigia")
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun ricominciaSuSchermoPiccolo() {
        start(sample())
        tab("Impostazioni"); tap("Ricomincia da capo")
        shot("142-piccolo-ricomincia")
        ui.onNodeWithText("Cancella tutto e ricomincia").performScrollTo()
        shot("143-piccolo-ricomincia-fondo")
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun schermoPiccolo() {
        start(null)
        shot("130-piccolo-passo-1")
        tap("Non ho un file")
        shot("131-piccolo-passo-2")
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        shot("132-piccolo-scelta")
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Torri di Carta: Ponti: In collezione"))
        shot("133-piccolo-scelta-righe")
        ui.onNode(hasScrollToNodeAction()).performScrollToIndex(0)
        ui.onNodeWithContentDescription("Metti tutti quelli che restano: Da imbustare").performScrollTo().performClick()
        tap("Continua")
        shot("284-piccolo-passo-3")
        tap("Continua")
        shot("300-piccolo-passo-4")
        tap("Apri Imbusta")
        saved { it.games.size == 4 }
        shot("134-piccolo-dashboard")
        tap("Da completare (4)")
        shot("135-piccolo-da-completare")
    }

    /** Un gioco in collezione con un prezzo aggiunto dopo, diverso da quello di oggi. */
    private fun late() = priced().copy(collection = listOf(SleevedGame("a", "Torri di Carta", 1_000, listOf(CostLine("45 × 68", null, 100, 3000, late = true)))))

    @Test fun unFileConPrezziAggiuntiDopoNonChiedeNiente() {
        val copy = Transfer.encode(late(), FileKind.CSV, setOf(Part.DATA)).values.single().decodeToString()
        start(null)
        pick("copia.csv", copy)
        waitFor { shown("Importa e continua") }
        tap("Importa e continua"); tap("Salta"); tap("Continua"); tap("Apri Imbusta")
        val d = saved { it.collection.size == 1 }
        ui.waitForIdle()
        assertFalse(shown("Correggo anche la Collezione?"))
        assertEquals(late().collection[0].lines, d.collection[0].lines)
    }

    @Test fun ricominciareToglieAncheLaDomandaSuiPrezzi() {
        start(late())
        scenario!!.onActivity { it.model.setPrice("45x68", null, 450) }
        waitFor { shown("Correggo anche la Collezione?") }
        scenario!!.onActivity { it.model.startOver() }
        waitFor { shown("Passo 1 di 4") }
        assertFalse(shown("Correggo anche la Collezione?"))
        waitFor { store.read() == null }
    }

    /** Come se Android avesse chiuso l'app mentre si era altrove: la memoria è persa. */
    private fun reopen() {
        scenario!!.close()
        scenario = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        ui.waitForIdle()
    }

    @Test fun chiusaMentreSiCercaIlFileBggRiprendeDalPassoDue() {
        start(null)
        pick("mie.csv", "45 x 68;120")
        waitFor { shown("Importa e continua") }
        tap("Importa e continua")
        reopen()
        assertTrue(shown("Passo 2 di 4"))
        assertNull("finché non si finisce non si salva niente", store.read())
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        choose("Torri di Carta", "In collezione")
        reopen()
        assertTrue("anche le scelte restano", shown("1 in collezione, 0 da imbustare"))
        tap("Continua")
        field("Quanto paghi un pack?").performTextInput("3,50")
        reopen()
        assertTrue("anche il prezzo resta", shown("Passo 3 di 4") && shown("4,20\u00A0€"))
        scenario!!.onActivity { assertEquals(350, it.model.startPrice) }
        tap("No, conta solo le sleeves")
        reopen()
        assertTrue(shown("Se cambi idea, li accendi da Impostazioni."))
        tap("Continua"); tap("Aprendo il gioco")
        reopen()
        assertTrue(shown("Passo 4 di 4"))
        icon("Torna al passo 3"); tap("Continua")
        tap("Apri Imbusta")
        val d = saved { it.collection.size == 1 }
        assertEquals("con No il prezzo scritto non conta", listOf<Any?>(false, null), listOf<Any?>(d.costs, d.basePrice))
        assertFalse("la scelta resta anche chiudendo l'app", d.swipe)
        assertEquals(120, d.formats.first { it.id == "45x68" }.stock)
        reopen()
        assertTrue("finito il primo avvio non torna", shown("Dashboard") && !shown("Passo 2 di 4"))
    }

    @Test fun chiusaMentreSiScriveUnGiocoLoRitrova() {
        start(priced())
        tab("Giochi"); tap("Aggiungi gioco")
        field("Nome del gioco").performTextInput("Everdell")
        ui.onNodeWithContentDescription("63,5 × 88,", substring = true).performClick()
        field("Sleeves 63,5 × 88 necessarie").performTextInput("128")
        scenario!!.onActivity { it.model.setDraftPrice("63_5x88", "may", 420) }
        reopen()
        assertTrue(shown("Nuovo gioco") && shown("Everdell"))
        scenario!!.onActivity { assertEquals(mapOf(("63_5x88" to "may") to 420), it.model.draft.prices); assertEquals(128, it.model.draft.total) }
        scenario!!.onActivity { it.model.back() }
        tap("Esci senza salvare")
        reopen()
        assertFalse("uscendo senza salvare non torna", shown("Nuovo gioco"))
    }

    @Test fun unaSessioneIlleggibileNonFermaLApp() {
        File(app.noBackupFilesDir, "in-corso.json").writeText("{rotto")
        start(sample())
        assertTrue(shown("Dashboard"))
        assertFalse(File(app.noBackupFilesDir, "in-corso.json").exists())
    }

    @Test fun tabellaSuFormatoDivisoLoDicePrimaDiImportare() {
        start(priced())
        pick("mie.csv", "Formato;Sleeves\n45 x 68;50\n63,5 x 88;420")
        waitFor { shown("Non cambio 63,5 × 88", substring = true) }
        shot("151-formato-diviso")
        tap("Importa")
        val d = saved { d -> d.formats.first { it.id == "45x68" }.stock == 50 }
        assertEquals(priced().formats.first { it.id == "63_5x88" }, d.formats.first { it.id == "63_5x88" }.copy(owned = priced().formats.first { it.id == "63_5x88" }.owned))
    }

    // --- costi ---

    @Test fun dalPassoTreSiTornaDoveSiEra() {
        start(null)
        tap("Non ho un file"); tap("Salta")
        assertTrue(shown("Vuoi sapere quanto spendi in sleeves?"))
        tap("No, conta solo le sleeves")
        shot("281-passo-3-no")
        icon("Torna al passo 2")
        assertTrue(shown("Passo 2 di 4"))
        pickBgg()
        waitFor { shown("Quali aggiungo?") }
        choose("Torri di Carta", "Da imbustare")
        tap("Continua")
        assertTrue("la risposta resta", shown("Se cambi idea, li accendi da Impostazioni."))
        icon("Torna al passo 2")
        assertTrue(shown("0 in collezione, 1 da imbustare"))
        tap("Continua"); tap("Continua"); tap("Apri Imbusta")
        assertFalse(saved { it.games.size == 1 }.costs)
    }

    @Test fun ilFileDelleOpzioniRispondeGia() {
        start(null)
        val files = Transfer.encode(sample().copy(costs = false, baseThreshold = 70), FileKind.CSV).map { (part, bytes) -> file("$part.csv", bytes.decodeToString()) }
        scenario!!.onActivity { it.model.readImport(files) }
        waitFor { shown("Passo 1 di 2") }
        shot("282-passi-2")
        tap("Importa e continua")
        assertTrue(shown("Passo 2 di 2"))
        tap("Salta")
        val d = saved { it.games.size == 4 }
        assertEquals(listOf<Any?>(false, 70), listOf<Any?>(d.costs, d.baseThreshold))
    }

    @Test fun unFileVecchioNonDiceDelloSwipe() {
        start(null)
        val old = Transfer.encode(sample().copy(costs = false), FileKind.CSV).map { (part, bytes) -> file("$part.csv", bytes.decodeToString().lines().filter { "Swipe" !in it }.joinToString("\n")) }
        scenario!!.onActivity { it.model.readImport(old) }
        waitFor { shown("Passo 1 di 3") }
        tap("Importa e continua"); tap("Salta")
        assertTrue(shown("Passo 3 di 3") && shown("Come segni i giochi imbustati?"))
        icon("Torna al passo 2")
        assertTrue(shown("Passo 2 di 3"))
        tap("Salta"); tap("Aprendo il gioco"); tap("Apri Imbusta")
        val d = saved { it.games.size == 4 }
        assertEquals(listOf(false, false), listOf(d.costs, d.swipe))
    }

    /** I dati di una versione che non chiedeva dei costi. */
    private fun updated(d: AppData = sample()) = Backup.decode(Backup.encode(d).lines().filter { "costsAsked" !in it }.joinToString("\n"))

    @Test fun chiHaGiaLAppHaICostiAccesi() {
        val d = updated()
        assertTrue(d.costs && d.asksPrice)
        assertEquals("si accende una volta sola", d.copy(costs = false, costsAsked = true), Backup.decode(Backup.encode(d.copy(costs = false, costsAsked = true))))
        assertFalse("chi ha già dei prezzi non vede l'avviso", updated(priced()).asksPrice)
        assertFalse(updated(sample().copy(basePrice = 300)).asksPrice)
        assertFalse("senza giochi non c'è niente da calcolare", updated(AppData()).asksPrice)

        start(d)
        tab("Giochi")
        shot("283-giochi-avviso")
        tap("Salva prezzo")
        assertTrue(shown("Scrivi quanto paghi un pack"))
        field("Prezzo di un pack").performTextInput("3,50")
        tap("Salva prezzo")
        saved { it.basePrice == 350 && it.costs }
        assertFalse(shown("Ora vedi quanto costa imbustare"))
        tap("Annulla")
        saved { it.basePrice == null && it.asksPrice }
        tap("Non mi serve")
        saved { !it.costs && it.costsAsked }
        assertFalse(shown("Ora vedi quanto costa imbustare") || shown("Costo per imbustarli"))
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun avvisoSuSchermoPiccolo() {
        start(updated())
        tab("Giochi")
        shot("285-piccolo-avviso")
        tap("Non mi serve")
        saved { !it.costs }
    }

    // --- solo i giochi nuovi ---

    private fun importBgg(text: String = BGG) {
        tab("Impostazioni"); tap("Importa la collezione da BGG")
        pickBgg(text = text)
        waitFor { shown("Quali aggiungo?") }
        ui.waitForIdle()
    }

    @Test fun allaSecondaImportazioneSoloINuovi() {
        val two = BGG.lines().filterNot { "Wingspan" in it || "Mercanti" in it }.joinToString("\n")
        start(AppData())
        importBgg(two)
        assertFalse("la prima volta non c'è niente da dividere", shown("Nuovi"))
        choose("Torri di Carta", "In collezione")
        tap("Aggiungi 1 gioco")
        assertEquals(setOf("12"), saved { it.collection.size == 1 }.leftOut)

        importBgg()
        assertTrue(shown("4 giochi nel file, 2 non li hai ancora visti.", substring = true))
        assertTrue(shown("Wingspan") && shown("Mercanti d'Acqua") && !shown("Torri di Carta") && !shown("Torri di Carta: Ponti"))
        shot("290-bgg-nuovi")
        tap("Lasciati fuori")
        assertTrue(shown("Torri di Carta: Ponti") && !shown("Wingspan"))
        shot("291-bgg-lasciati-fuori")
        field("Cerca un gioco").performTextInput("torri")
        assertTrue("la ricerca guarda ovunque", shown("Torri di Carta") && shown("Torri di Carta: Ponti") && !shown("Nuovi"))
        shot("292-bgg-cerca")
        field("Cerca un gioco").performTextClearance()
        tap("Chiudi")
        assertEquals("chiudendo restano nuovi", setOf("12"), saved { true }.leftOut)

        importBgg()
        choose("Wingspan", "Da imbustare")
        tap("Lasciati fuori")
        choose("Torri di Carta: Ponti", "Da imbustare")
        tap("Aggiungi 2 giochi")
        assertEquals(setOf("13"), saved { it.games.size == 2 }.leftOut)

        importBgg()
        assertTrue(shown("Nessun gioco nuovo") && shown("Chiudi"))
        shot("293-bgg-niente-di-nuovo")
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun gruppiSuSchermoPiccolo() {
        start(sample().copy(leftOut = setOf("12")))
        importBgg()
        shot("294-piccolo-bgg-gruppi")
        tap("Già in Imbusta")
        assertTrue(shown("Wingspan"))
    }
}
