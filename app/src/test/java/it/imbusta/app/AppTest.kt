package it.imbusta.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import it.imbusta.app.data.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Prove dell'app vera, dal tocco al file salvato. Le schermate finiscono in build/schermate. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w390dp-h844dp-xhdpi")
class AppTest : ScreenTest() {
    private fun lowFirst(first: String, then: String) {
        ui.waitForIdle()
        fun top(name: String) = ui.onAllNodesWithText(name).fetchSemanticsNodes().last().positionInRoot.y
        assertTrue("$first prima di $then", top(first) < top(then))
    }

    @Test fun ordinaLaDashboard() {
        start(sample().setStock(mapOf("70x120" to 0)))
        ui.onNodeWithText("Per misura ↑").performScrollTo()
        lowFirst("41 × 63", "45 × 68")
        tap("Per misura ↑")
        assertFalse("collezione vuota", shown("Più usate"))
        shot("220-ordina-menu")
        ui.onNodeWithText("Più richieste").performClick()
        saved { it.lowSort == LowSort.REQUESTED }
        lowFirst("45 × 68", "57,5 × 89"); lowFirst("70 × 120", "41 × 63")
        ui.onNodeWithText("266 richieste, 230 possedute").assertExists()
        ui.onNodeWithText("41 × 63").performScrollTo(); shot("221-ordina-richieste")
        scenario!!.close(); start(null)
        assertTrue("resta anche riaprendo", shown("Più richieste"))
        tap("Più richieste"); ui.onNodeWithText("Chiudi").performClick()
        ui.waitForIdle()
        scenario!!.onActivity { it.model.setSwipe(false) }
        tab("Giochi"); tap("Ticket to Ride Europa")
        icon("Imbustato: togli 156 sleeves")
        saved { it.collection.size == 1 }
        tab("Dashboard"); tap("Più richieste"); ui.onNodeWithText("Più usate").performClick()
        saved { it.lowSort == LowSort.USED }
        ui.onNodeWithText("156 usate nei giochi imbustati").assertExists()
        ui.onNodeWithText("41 × 63").performScrollTo(); shot("222-ordina-usate")
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun ordinaConSchermoPiccolo() {
        start(sample().copy(collection = listOf(SleevedGame("c", "Il Faro di Vetro", 1, listOf(CostLine("45 × 68", null, 40)))), lowSort = LowSort.USED))
        ui.onNodeWithText("Ordina per").performScrollTo(); shot("223-piccolo-ordina")
        tap("Più usate"); shot("224-piccolo-ordina-menu")
    }

    @Test fun vistaDettagliata() {
        start(sample())
        assertFalse("all'inizio è come prima", ui.onAllNodes(hasText("possedute") and hasRole(androidx.compose.ui.semantics.Role.RadioButton)).fetchSemanticsNodes().isNotEmpty())
        shot("320-vista-semplice")
        icon("Scegli la vista"); shot("321-vista-scelta")
        ui.onNodeWithText("Dettagliata").performClick()
        saved { it.detailed }
        ui.waitForIdle(); shot("322-vista-libere")
        fun pick(name: String) = ui.onNode(hasText(name) and hasRole(androidx.compose.ui.semantics.Role.RadioButton)).performClick()
        fun picture(name: String) = File("build/schermate/$name.png").readBytes()
        ui.onNode(hasText("libere") and hasRole(androidx.compose.ui.semantics.Role.RadioButton)).assertIsSelected()
        pick("possedute"); shot("323-vista-possedute")
        scenario!!.onActivity { assertEquals(CardCount.OWNED, it.model.cardCount) }
        assertFalse(picture("322-vista-libere").contentEquals(picture("323-vista-possedute")))
        pick("riservate"); shot("324-vista-riservate")
        ui.onNodeWithContentDescription("63,5 × 88: 151 libere, 269 riservate, 420 possedute").assertExists()
        scenario!!.close(); start(null)
        ui.onNode(hasText("libere") and hasRole(androidx.compose.ui.semantics.Role.RadioButton)).assertIsSelected()
        icon("Scegli la vista"); ui.onNodeWithText("Semplice").performClick()
        saved { !it.detailed }
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun vistaDettagliataSuSchermoPiccolo() {
        start(sample().copy(detailed = true))
        shot("325-piccolo-vista")
        icon("Scegli la vista"); shot("326-piccolo-vista-scelta")
        ui.onNodeWithText("Semplice").performClick()
        saved { !it.detailed }
        ui.onNodeWithText("riservate").performScrollTo(); shot("327-piccolo-semplice")
    }

    @Test fun dashboardEMagazzino() {
        start(sample())
        ui.onNodeWithText("2.093").assertIsDisplayed()
        ui.onNodeWithText("3 formati sotto soglia").assertExists()
        shot("03-dashboard")
        tab("Magazzino")
        shot("04-magazzino")
        field("Cerca un formato").performTextInput("63.5x")
        ui.onNodeWithText("63,5 × 88 Perfect Size").assertIsDisplayed()
        ui.onNodeWithText("70 × 70").assertDoesNotExist()
        tap("63,5 × 88")
        shot("05-formato")
        ui.onNodeWithText("Terraforming Mars").assertExists()
    }

    @Test fun caricaScalaCorreggiEAnnulla() {
        start(sample())
        tab("Magazzino"); tap("45 × 68")
        shot("06-formato-negativo")
        tap("Aggiungi 1 pack, 100 sleeves")
        saved { it.formats[2].stock == 330 }
        tap("Annulla")
        saved { it.formats[2].stock == 230 }
        tap("Togli")
        field("Sleeves usate").performTextInput("45")
        tap("Togli 45 sleeves")
        saved { it.formats[2].stock == 185 }
        tap("Correggi")
        field("Sleeves contate in casa").performTextReplacement("0")
        tap("Imposta a 0 sleeves")
        saved { it.formats[2].stock == 0 }
        ui.onNodeWithText("Compra 3 pack").assertExists()
        shot("07-formato-corretto")
    }

    @Test fun nuovoGioco() {
        start(sample())
        tab("Giochi"); tap("Aggiungi gioco")
        tap("Riserva sleeves")
        ui.onNodeWithText("Scrivi il nome del gioco").assertIsDisplayed()
        field("Nome del gioco").performTextInput("Arkham Horror")
        ui.onNodeWithContentDescription("63,5 × 88, 151 libere, aggiungi").performClick()
        ui.waitForIdle()
        field("Sleeves 63,5 × 88 necessarie").assertIsFocused().performTextInput("120")
        ui.onNodeWithContentDescription("41 × 63, 85 libere, aggiungi").performClick()
        ui.onNodeWithText("Ne restano 31 libere").assertExists()
        shot("08-nuovo-gioco")
        tap("Riserva 120 sleeves")
        val g = saved { it.games.size == 5 }.games.last()
        assertEquals(mapOf("63_5x88" to 120), g.needs)
        tap("Annulla")
        saved { it.games.size == 4 }
    }

    @Test fun scalaSubitoNonLasciaIlGiocoSeSiAnnulla() {
        start(sample())
        tab("Giochi"); tap("Aggiungi gioco")
        field("Nome del gioco").performTextInput("Subito")
        ui.onNodeWithContentDescription("50 × 75, 110 libere, aggiungi").performClick()
        field("Sleeves 50 × 75 necessarie").performTextInput("40")
        tap("Imbusta subito")
        saved { it.formats[3].stock == 70 && it.games.size == 4 }
        ui.onAllNodesWithText("Annulla").onLast().performClick()
        val d = saved { it.formats[3].stock == 110 }
        assertEquals(sample(), d)
    }

    @Test fun modificaGioco() {
        start(sample())
        tab("Giochi")
        ui.onNodeWithText("Le case della follia").performScrollTo().performClick()
        shot("09-modifica-gioco")
        assertFalse("con lo swipe acceso niente bottoni", shown("Imbustato", substring = true) || shown("Elimina"))
        ui.onNodeWithContentDescription("Elimina il gioco").assertDoesNotExist()
        field("Sleeves 45 × 68 necessarie").performTextReplacement("50")
        ui.onNodeWithContentDescription("Togli 63,5 × 88").performClick()
        tap("Salva modifiche")
        val d = saved { it.games[3].needs == mapOf("45x68" to 50) }
        assertEquals(sample().games[3].addedAt, d.games[3].addedAt)
    }

    @Test fun swipeEAnnulla() {
        start(sample())
        tab("Giochi")
        shot("10-giochi")
        val mars = ui.onNodeWithText("Terraforming Mars")
        mars.performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(14f, 0f), 30) } }
        ui.onAllNodesWithText("Imbustato").assertCountEquals(2) // indicazione e scheda aperta
        shot("11-swipe")
        mars.performTouchInput { advanceEventTime(300); up() }
        ui.waitForIdle()
        assertEquals("uno scorrimento breve non fa nulla", 4, store.read()!!.games.size)

        ui.onNodeWithText("Wingspan").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(400f, 0f)) }
        saved { it.games.size == 3 && it.formats[6].stock == 38 }
        ui.onNodeWithText("Terraforming Mars").performTouchInput { swipe(center, center - androidx.compose.ui.geometry.Offset(400f, 0f)) }
        saved { it.games.size == 2 && it.formats[10].stock == 420 }
        ui.onNodeWithText("Ultimi giochi tolti").performScrollTo()
        shot("12-ultimi-swipe")
        ui.onNodeWithContentDescription("Rimetti Wingspan").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Rimetti Terraforming Mars").performScrollTo().performClick()
        val d = saved { it.games.size == 4 }
        assertEquals(sample(), d)
    }

    /** In dp a partire dal centro della scheda, un movimento ogni 10 ms. */
    private fun drag(name: String, vararg steps: Int, pause: Long = 300) = ui.onNodeWithText(name).performTouchInput {
        down(center)
        steps.forEach { total ->
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(total * density / 10, 0f), 10) }
        }
        if (pause > 0) advanceEventTime(pause)
        up()
    }

    @Test fun loSwipeNonSiBloccaMaiAMeta() {
        start(sample())
        tab("Giochi")
        fun left(name: String) = ui.onNodeWithText(name).fetchSemanticsNode().positionInRoot.x
        val home = left("Wingspan")
        // Lasciata prima della soglia, anche dopo avanti e indietro o riprendendola mentre torna.
        listOf(intArrayOf(-60), intArrayOf(60), intArrayOf(-200, 180), intArrayOf(150, -130), intArrayOf(-100, 70)).forEach { steps ->
            drag("Wingspan", *steps)
            ui.waitForIdle()
            assertEquals(steps.joinToString(), home, left("Wingspan"), 0.5f)
        }
        ui.mainClock.autoAdvance = false
        repeat(4) {
            drag("Wingspan", -60)
            ui.mainClock.advanceTimeBy(50)
        }
        ui.mainClock.autoAdvance = true
        ui.waitForIdle()
        assertEquals(home, left("Wingspan"), 0.5f)
        // Un gesto interrotto dal sistema.
        ui.onNodeWithText("Wingspan").performTouchInput {
            down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(-20f, 0f), 10) }; cancel()
        }
        ui.waitForIdle()
        assertEquals("interrotto non fa niente", home, left("Wingspan"), 0.5f)
        assertEquals(4, store.read()!!.games.size)
    }

    @Test fun loSwipeSiCompletaConPocoSpazioOConUnGestoVeloce() {
        start(sample())
        tab("Giochi")
        // Quello che bastava nella 1.4 ora non basta più.
        drag("Wingspan", 100)
        drag("Wingspan", -60, pause = 0)
        // In diagonale si sta scorrendo l'elenco.
        ui.onNodeWithText("Wingspan").performTouchInput {
            down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(20f, 16f) * density, 10) }; up()
        }
        ui.waitForIdle()
        assertEquals(4, store.read()!!.games.size)
        drag("Wingspan", 170)
        saved { it.games.size == 3 && it.formats[6].stock == 38 }
        drag("Terraforming Mars", -110, pause = 0)
        saved { it.games.size == 2 && it.formats[10].stock == 420 }
        ui.onNodeWithText("Da imbustare").assertIsDisplayed()
    }

    @Test fun scorrereInDiagonaleMuoveLElencoENonLaScheda() {
        val many = sample().let { d -> d.copy(games = (1..12).map { d.games[1].copy(id = "g$it", name = "Gioco $it", addedAt = it.toLong()) }) }
        start(many)
        tab("Giochi")
        fun at() = ui.onNodeWithText("Gioco 3").fetchSemanticsNode().positionInRoot
        val before = at()
        ui.onNodeWithText("Gioco 3").performTouchInput {
            down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(15f, -14f) * density, 20) }; advanceEventTime(300); up()
        }
        ui.waitForIdle()
        assertTrue("l'elenco scorre", at().y < before.y - 100)
        assertEquals(before.x, at().x, 0.5f)
        // Un gesto in orizzontale con la mano un po' storta resta uno swipe.
        ui.onNodeWithText("Gioco 3").performTouchInput {
            down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(17f, 6f) * density, 20) }; advanceEventTime(300); up()
        }
        saved { it.collection.any { g -> g.name == "Gioco 3" } && it.games.size == 11 }
    }

    @Test fun conLoSwipeSpentoSiFaTuttoDalGioco() {
        start(sample())
        tab("Impostazioni")
        ui.onNodeWithText("Swipe sui giochi").performScrollTo()
        shot("295-swipe-opzione")
        ui.onNodeWithText("Swipe sui giochi").performClick()
        saved { !it.swipe }
        ui.onNodeWithText("Tocca un gioco per aprirlo").performScrollTo()
        shot("296-swipe-spento")
        tab("Giochi")
        assertTrue(shown("Tocca un gioco per modificarlo, segnarlo imbustato o eliminarlo.") && !shown("Imbustato"))
        shot("297-giochi-senza-swipe")
        drag("Wingspan", 250)
        ui.waitForIdle()
        assertEquals(4, store.read()!!.games.size)
        ui.onNodeWithText("Wingspan").performClick()
        shot("298-modifica-bottoni")
        ui.onNodeWithContentDescription("Imbustato: togli 212 sleeves").performClick()
        saved { it.games.size == 3 && it.formats[6].stock == 38 && it.collection.size == 1 }
        tab("Giochi")
        ui.onNodeWithText("Terraforming Mars").performClick()
        ui.onNodeWithContentDescription("Elimina il gioco").performClick()
        saved { it.games.size == 2 && it.formats[10].stock == 420 }
        tab("Giochi")
        ui.onNodeWithText("Ultimi giochi tolti").performScrollTo()
        ui.onNodeWithContentDescription("Rimetti Wingspan").performScrollTo().performClick()
        saved { it.games.size == 3 }
    }

    @Test fun ordinaECercaGiochi() {
        start(sample())
        tab("Giochi")
        assertFalse("senza calcolatore", shown("Prezzo") || shown("Carte"))
        fun y(name: String) = ui.onNodeWithText(name).fetchSemanticsNode().positionInRoot.y
        tap("Nome")
        assertTrue(y("Le case della follia") < y("Terraforming Mars"))
        field("Cerca un gioco o un formato").performTextInput("45x68")
        ui.onNodeWithText("Wingspan").assertDoesNotExist()
        ui.onNodeWithText("Ticket to Ride Europa").assertExists()
        shot("13-cerca-giochi")
    }

    @Test fun filtriDelMagazzino() {
        start(sample().setStock(mapOf("59x86" to 0)))
        tab("Magazzino")
        fun shown(name: String) = ui.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()
        tap("Pack da comprare")
        assertTrue(shown("45 × 68") && shown("59 × 86") && !shown("41 × 63"))
        shot("22-filtro-pack")
        tap("Riservate a un gioco")
        assertTrue("insieme si sommano", shown("45 × 68") && shown("57,5 × 89") && shown("59 × 86") && !shown("41 × 63"))
        shot("25-due-filtri")
        tap("Pack da comprare")
        assertTrue(shown("45 × 68") && shown("57,5 × 89") && shown("63,5 × 88") && !shown("59 × 86"))
        tap("Riservate a un gioco"); tap("Libere")
        assertTrue(shown("41 × 63") && !shown("45 × 68") && !shown("59 × 86"))
        tap("59 × 92"); ui.onNodeWithContentDescription("Indietro").performClick()
        assertFalse("il filtro resta dopo aver aperto un formato", shown("45 × 68"))
        tap("Libere")
        assertTrue(shown("45 × 68") && shown("59 × 86"))
    }

    @Test fun dalFormatoAlGiocoERitorno() {
        start(sample().copy(swipe = false))
        tab("Magazzino"); tap("45 × 68"); tap("Ticket to Ride Europa")
        ui.onNodeWithText("Modifica gioco").assertIsDisplayed()
        field("Sleeves 45 × 68 necessarie").performTextReplacement("100")
        tap("Salva modifiche")
        saved { it.games[2].needs == mapOf("45x68" to 100) }
        ui.onNodeWithText("Riservate per").assertExists()
        ui.onNodeWithText("100").assertExists()
        tap("Le case della follia"); ui.onNodeWithContentDescription("Elimina il gioco").performClick()
        saved { it.games.size == 3 }
        ui.onNodeWithText("Riservate per").assertExists()
        tap("Ticket to Ride Europa")
        ui.onNodeWithContentDescription("Imbustato: togli 100 sleeves").performClick()
        saved { it.games.size == 2 && it.formats[2].stock == 130 }
        shot("23-dopo-elimina")
    }

    @Test fun filtraIGiochiPerFormato() {
        start(sample())
        tab("Giochi"); tap("Filtra")
        fun shown(name: String) = ui.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()
        ui.onNodeWithContentDescription("45 × 68, 2 giochi").performClick()
        ui.onNodeWithContentDescription("57,5 × 89, 1 gioco").performClick()
        shot("26-filtro-giochi")
        tap("Mostra 3 giochi")
        ui.waitForIdle()
        assertTrue(shown("Wingspan") && shown("Ticket to Ride Europa") && shown("Le case della follia") && !shown("Terraforming Mars"))
        shot("27-giochi-filtrati")
        ui.onNodeWithContentDescription("Togli il filtro 45 × 68").performClick()
        assertTrue(shown("Wingspan") && !shown("Ticket to Ride Europa"))
        tap("Filtra (1)"); tap("Togli i filtri"); tap("Mostra 4 giochi")
        assertTrue(shown("Terraforming Mars") && shown("Filtra"))
    }

    @Test fun soglie() {
        start(sample())
        tab("Impostazioni")
        shot("14-impostazioni")
        tap("Personalizzata")
        shot("50-soglia-menu")
        tap("Generale")
        saved { !it.customThresholds }
        shot("51-soglia-generale")
        field("Soglia generale").performTextReplacement("150")
        saved { it.baseThreshold == 150 }
        tap("Generale"); tap("Personalizzata")
        saved { it.customThresholds }
        assertTrue(shown("1 ha la sua, gli altri 150"))
        tap("Soglie per formato")
        ui.waitForIdle()
        shot("52-soglie-per-formato")
        field("Soglia 70 × 120").performScrollTo().performTextReplacement("")
        saved { it.formats.first { f -> f.id == "70x120" }.threshold == null }
        field("Soglia 41 × 63").performScrollTo().performTextReplacement("20")
        saved { it.formats[0].threshold == 20 }
        ui.onNodeWithContentDescription("Indietro").performScrollTo().performClick()
        ui.waitForIdle()
        assertTrue(shown("Impostazioni") && shown("1 ha la sua, gli altri 150"))
    }

    @Test fun esportaEImporta() {
        start(sample())
        tab("Impostazioni"); tap("Esporta i dati")
        shot("15-esporta")
        ui.onNodeWithText("imbusta-opzioni-", substring = true).assertExists()
        tap("Excel")
        ui.onNodeWithText(".xlsx", substring = true).assertExists()
        assertTrue(shown("18 formati e 4 giochi") && shown("Foglio \"Opzioni\""))
        shot("69-esporta-excel")
        ui.onNodeWithText("Salva il file").assertExists()
        ui.onNodeWithText("Annulla").performClick()

        val file = File(app.cacheDir, "prova.xlsx")
        scenario!!.onActivity { it.model.export(FileKind.EXCEL, Part.entries.toSet()) { Uri.fromFile(file) } }
        saved { it.lastExport != null }

        // Sul "nuovo cellulare" i dati sono diversi.
        tab("Magazzino"); tap("70 × 70"); tap("Aggiungi 1 pack, 100 sleeves")
        saved { it.formats[13].stock == 200 }
        scenario!!.onActivity { it.model.readImport(listOf(Uri.fromFile(file) to "prova.xlsx")) }
        waitFor { ui.onAllNodesWithText("Sostituisci e importa").fetchSemanticsNodes().isNotEmpty() }
        shot("16-importa")
        tap("Sostituisci e importa")
        saved { it.formats[13].stock == 100 && it.games.map { g -> g.name to g.needs } == sample().games.map { g -> g.name to g.needs } }

        file.writeText("Formato\tBustine\n45 x 68\t12\n")
        scenario!!.onActivity { it.model.readImport(listOf(Uri.fromFile(file) to "tabella.csv")) }
        waitFor { ui.onAllNodesWithText("Aggiornerà solo", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("24-importa-tabella")
        tap("Importa")
        saved { it.formats[2].stock == 12 && it.games.size == 4 }

        file.writeText("{\"altro\": 1}")
        scenario!!.onActivity { it.model.readImport(listOf(Uri.fromFile(file) to "prova.xlsx")) }
        waitFor { ui.onAllNodesWithText("I file JSON non si usano più: serve un file CSV o Excel.").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(4, store.read()!!.games.size)
    }

    @Test fun esportaEImportaDueCsv() {
        start(sample().copy(buyAtZero = false, notify = true))
        tab("Impostazioni"); tap("Esporta i dati")
        tap("Opzioni"); tap("Magazzino e giochi")
        shot("70-esporta-niente")
        assertTrue(shown("Scegli almeno una cosa da esportare."))
        tap("Annulla")

        // Una cartella vera di Android, scelta come farebbe la schermata di sistema.
        val dir = File(app.cacheDir, "cartella").apply { deleteRecursively(); mkdirs() }
        FolderProvider.offer(dir)
        tap("Esporta i dati"); tap("Salva 2 file")
        scenario!!.onActivity {
            val shadow = org.robolectric.Shadows.shadowOf(it)
            val asked = shadow.nextStartedActivityForResult
            assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE, asked.intent.action)
            val tree = android.provider.DocumentsContract.buildTreeDocumentUri(FolderProvider.AUTHORITY, "radice")
            shadow.receiveResult(asked.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(tree))
        }
        waitFor { ui.onAllNodesWithText("2 file esportati").fetchSemanticsNodes().isNotEmpty() }
        val files = dir.listFiles()!!.sortedBy { it.name }
        assertEquals(listOf(Part.DATA, Part.OPTIONS).map { it.fileName(FileKind.CSV) }, files.map { it.name })
        assertEquals(1, saved { it.lastExport != null }.let { 1 })

        // Un altro cellulare: magazzino vuoto e opzioni diverse.
        val picked = files.map { Uri.fromFile(it) to it.name }
        scenario!!.onActivity { a ->
            a.model.setBuyAtZero(true); a.model.setNotify(false); a.model.setLimit("70x120", null)
            a.model.readImport(picked.take(1))
        }
        waitFor { ui.onAllNodesWithText("Aggiungi il file delle opzioni").fetchSemanticsNodes().isNotEmpty() }
        shot("71-importa-senza-opzioni")
        scenario!!.onActivity { it.model.addOptions(picked[0]) }
        waitFor { ui.onAllNodesWithText("In questo file non ci sono le opzioni.").fetchSemanticsNodes().isNotEmpty() }
        scenario!!.onActivity { it.model.addOptions(picked[1]) }
        waitFor { ui.onAllNodesWithText("Soglie personalizzate, scorta, avvisi, swipe, calcolo dei costi e prezzi personalizzati").fetchSemanticsNodes().isNotEmpty() }
        shot("72-importa-due-file")
        tap("Sostituisci e importa")
        val after = saved { !it.buyAtZero && it.formats.first { f -> f.id == "70x120" }.threshold == 50 }
        assertFalse("senza permesso gli avvisi aspettano", after.notify)
        scenario!!.onActivity { it.model.importedWithoutNotify() }
        ui.waitForIdle()
        assertTrue(shown("Dati importati. Gli avvisi restano spenti"))
        ui.onNodeWithText("Annulla").performClick()
        saved { it.buyAtZero }

        // Due volte lo stesso tipo di file, poi solo le opzioni con un formato che qui non c'è.
        scenario!!.onActivity { it.model.readImport(listOf(picked[0], picked[0])) }
        waitFor { ui.onAllNodesWithText("Hai scelto due file di magazzino", substring = true).fetchSemanticsNodes().isNotEmpty() }
        files[1].appendText("Soglia per formato;88 x 126 Tarocchi;40\r\n")
        scenario!!.onActivity { it.model.readImport(picked.drop(1)) }
        waitFor { ui.onAllNodesWithText("Cambierà solo le opzioni", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(shown("Salto la soglia di 88 × 126 Tarocchi: qui quel formato non c'è."))
        shot("73-importa-solo-opzioni")
        tap("Importa")
        assertEquals(sample().games, saved { !it.buyAtZero }.games)
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun esportaConSchermoPiccolo() {
        start(sample())
        tab("Impostazioni"); tap("Esporta i dati")
        shot("74-piccolo-esporta")
        ui.onNodeWithText("Salva 2 file").performScrollTo().assertIsDisplayed()
        shot("75-piccolo-esporta-fondo")
    }

    @Test fun ripartendoRitrovaIDatiEConservaIlFileIlleggibile() {
        start(sample())
        scenario!!.close()
        store.latest = null
        start(null)
        ui.onNodeWithText("2.093").assertIsDisplayed()
        scenario!!.close()
        File(app.filesDir, "imbusta.json").writeText("rotto")
        store.latest = null
        start(null)
        ui.onNodeWithText("Passo 1 di 4").assertExists()
        assertEquals("rotto", File(app.filesDir, "imbusta-illeggibile.json").readText())
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun schermoPiccoloETestoGrande() {
        val zeros = sample().copy(swipe = false).setStock(mapOf("59x86" to 0, "70x70" to -40, "80x120" to 1250, "56x87" to -1250))
        start(zeros)
        shot("17-piccolo-dashboard")
        tab("Giochi"); shot("18-piccolo-giochi")
        ui.onNodeWithText("Wingspan").performScrollTo().performClick(); shot("301-piccolo-modifica")
        icon("Indietro")
        tap("Aggiungi gioco"); shot("19-piccolo-nuovo")
    }
    @Test fun finiteENegative() {
        start(sample().setStock(mapOf("59x86" to 0, "70x70" to -40, "80x120" to 1250)))
        shot("20-finite-dashboard")
        tab("Magazzino"); tap("59 × 86"); shot("21-finite-formato")
    }

    @Test fun icona() {
        val icon = app.getDrawable(R.mipmap.ic_launcher)!!
        val b = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, 432, 432)
        icon.draw(android.graphics.Canvas(b))
        assertTrue(icon is android.graphics.drawable.AdaptiveIconDrawable)
        File("build/schermate").mkdirs()
        File("build/schermate/00-icona.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun AppData.brands(i: Int) = formats[i].brands.map { it.name to it.stock }

    @Test fun marcheNellaScheda() {
        start(branded())
        tab("Magazzino")
        ui.onNodeWithText("Gamegenic").performScrollTo()
        shot("30-magazzino-marche")
        tap("63,5 × 88")
        shot("31-formato-marche")
        ui.onNode(hasText("Gamegenic") and hasRole(androidx.compose.ui.semantics.Role.RadioButton)).performClick()
        tap("Aggiungi 1 pack, 50 sleeves Gamegenic")
        saved { it.brands(10) == listOf("Mayday" to 180, "Gamegenic" to 290) }
        ui.onNodeWithText("Annulla").performClick()
        saved { it.brands(10) == listOf("Mayday" to 180, "Gamegenic" to 240) }
        tap("Correggi")
        field("Sleeves contate in casa").performTextReplacement("0")
        tap("Imposta Gamegenic a 0 sleeves")
        saved { it.brands(10)[1].second == 0 }
        ui.onNodeWithText("Gamegenic: ne mancano 233, 5 pack da 50").assertExists()
        shot("32-marca-mancante")
    }

    @Test fun eliminaUnaMarca() {
        start(branded())
        tab("Magazzino"); tap("63,5 × 88")
        fun trash() = ui.onNodeWithContentDescription("Elimina Gamegenic").performClick()
        trash()
        ui.onNodeWithText("Terraforming Mars userà le sleeves senza marca.").assertExists()
        shot("43-elimina-marca")
        tap("Toglile dal magazzino")
        ui.onNodeWithText("Terraforming Mars resta in elenco, ma mancheranno 233 sleeves.").assertExists()
        ui.onNodeWithText("Annulla").performClick()
        ui.waitForIdle()
        assertEquals(branded(), store.read())
        trash(); tap("Elimina marca")
        saved { it.brands(10) == listOf("Mayday" to 180) && it.formats[10].stock == 240 }
        ui.waitForIdle()
        shot("44-marca-eliminata")
        ui.onNodeWithText("Annulla").performClick()
        saved { it == branded() }
        trash(); tap("Toglile dal magazzino"); tap("Elimina marca")
        saved { it.brands(10) == listOf("Mayday" to 180) && it.formats[10].stock == 0 }
    }

    @Test fun aggiungeModificaETogliUnaMarca() {
        start(sample())
        tab("Magazzino"); tap("41 × 63")
        assertFalse("senza marche la scheda resta com'era", shown("Divise per marca"))
        shot("33-formato-senza-marche")
        tap("Aggiungi una marca"); tap("Aggiungi marca")
        ui.onNodeWithText("Scrivi il nome della marca").assertExists()
        field("Marca").performTextInput("Mayday")
        tap("Quelle che ho già")
        ui.onNodeWithText("Passano tutte a questa marca.").assertExists()
        shot("34-aggiungi-marca")
        tap("Aggiungi marca")
        saved { it.brands(0) == listOf("Mayday" to 85) && it.formats[0].stock == 0 }
        tap("Aggiungi una marca")
        field("Marca").performTextInput("Mayday")
        tap("Aggiungi marca")
        ui.onNodeWithText("Questa marca c'è già").assertExists()
        field("Marca").performTextReplacement("Gamegenic")
        field("Sleeves per pack").performTextReplacement("50")
        tap("Aggiungi marca")
        saved { it.brands(0) == listOf("Mayday" to 85, "Gamegenic" to 0) }
        ui.onNodeWithText("Gamegenic finita").assertExists()
        shot("35-marca-finita")
        tap("Modifica marca")
        field("Marca").performTextReplacement("Ultimate Guard"); tap("Salva modifiche")
        saved { it.formats[0].brands[1].name == "Ultimate Guard" }
        ui.waitForIdle()
        ui.onNodeWithContentDescription("Elimina Ultimate Guard").performClick()
        saved { it.brands(0) == listOf("Mayday" to 85) }
    }

    @Test fun soloUnaParteDelleSleevesPassaAllaMarca() {
        start(sample()) // 45 × 68: 230 in casa, 266 riservate; 63,5 × 88: 420 in casa, 269 riservate
        tab("Magazzino"); tap("63,5 × 88")
        tap("Aggiungi una marca")
        field("Marca").performTextInput("Mayday")
        tap("Quelle che ho già")
        ui.onNodeWithText("Altre sleeves").performClick()
        field("Quante ne aggiungi").performTextInput("50")
        ui.onNodeWithText("In casa passi da 420 a 470 sleeves.").assertExists()
        shot("302-marca-altre")
        tap("Quelle che ho già")
        val part = field("Di questa marca")
        part.performTextReplacement("0"); tap("Aggiungi marca")
        ui.onNodeWithText("Scrivi quante sleeves sono di questa marca").assertExists()
        part.performTextReplacement("421"); tap("Aggiungi marca")
        ui.onNodeWithText("Senza marca ne hai solo 420").assertExists()
        part.performTextReplacement("200")
        ui.onNodeWithText("Ne restano 220 senza marca.").assertExists()
        ui.onNodeWithText("ne mancheranno 49.", substring = true).assertExists()
        shot("190-marca-parte-manca")
        part.performTextReplacement("120")
        ui.onNodeWithText("ne mancher", substring = true).assertDoesNotExist()
        shot("191-marca-parte")
        tap("Aggiungi marca")
        saved { it.brands(10) == listOf("Mayday" to 120) && it.formats[10].stock == 300 }
        shot("192-marca-parte-fatta")
        tap("Annulla")
        saved { it == sample() }
    }

    @Test fun leAltreSleevesSiAggiungonoAlTotaleDelFormato() {
        start(loose()) // 420 senza marca, 120 Mayday, 60 Gamegenic
        tab("Magazzino"); tap("63,5 × 88")
        ui.onNodeWithText("Aggiungi una marca").performScrollTo().performClick()
        ui.onNodeWithText("Si aggiungono alle 600 che hai già in casa.").assertExists()
        field("Marca").performTextInput("Sleeve Kings")
        field("Quante ne aggiungi").performTextInput("50")
        ui.onNodeWithText("In casa passi da 600 a 650 sleeves.").assertExists()
        tap("Aggiungi marca")
        saved { it.brands(10) == listOf("Mayday" to 120, "Gamegenic" to 60, "Sleeve Kings" to 50) && it.formats[10].stock == 420 }
    }

    private fun loose() = sample().addBrand("63_5x88", Brand("may", "Mayday", 120)).addBrand("63_5x88", Brand("gam", "Gamegenic", 60))

    private fun pickBrand(name: String) = ui.onNode(hasText(name) and hasRole(androidx.compose.ui.semantics.Role.RadioButton)).performScrollTo().performClick()

    @Test fun assegnaUnaMarcaAlleSleevesInCasa() {
        start(loose()) // 63,5 × 88: 420 senza marca, 269 riservate
        tab("Magazzino"); tap("63,5 × 88")
        pickBrand("Mayday")
        assertFalse("con una marca scelta c'è Modifica", shown("Assegna una marca"))
        pickBrand("Senza marca"); shot("230-assegna-bottone")
        tap("Assegna una marca")
        assertTrue(shown("Da 120 a 540 possedute") && shown("Passano tutte a Mayday, con i giochi che le usano."))
        shot("231-assegna-tutte")
        val count = field("Quante sleeves")
        count.performTextReplacement("0"); tap("Assegna")
        assertTrue(shown("Scrivi quante sleeves"))
        count.performTextReplacement("421"); tap("Assegna")
        assertTrue(shown("Senza marca ne hai solo 420"))
        count.performTextReplacement("200")
        assertTrue(shown("ne mancheranno 49.", substring = true))
        shot("232-assegna-manca")
        count.performTextReplacement("120")
        ui.onAllNodes(hasText("Gamegenic") and hasRole(androidx.compose.ui.semantics.Role.RadioButton)).onLast().performClick()
        tap("Assegna 120 a Gamegenic")
        saved { it.brands(10) == listOf("Mayday" to 120, "Gamegenic" to 180) && it.formats[10].stock == 300 }
        assertTrue(shown("120 sleeves assegnate a Gamegenic"))
        shot("233-assegna-fatto")
        tap("Annulla")
        saved { it == loose() }
        ui.waitForIdle()
        pickBrand("Senza marca"); tap("Assegna una marca"); tap("Assegna 420 a Mayday")
        val d = saved { it.brands(10) == listOf("Mayday" to 540, "Gamegenic" to 60) }
        assertTrue(d.games.filter { "63_5x88" in it.needs }.all { it.brands["63_5x88"] == "may" })
        ui.waitForIdle()
        assertFalse(shown("Senza marca") || shown("Assegna una marca"))
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun assegnaConSchermoPiccolo() {
        start(loose())
        tab("Magazzino"); tap("63,5 × 88"); pickBrand("Senza marca")
        ui.onNodeWithText("Assegna una marca").performScrollTo(); shot("234-piccolo-assegna-bottone")
        tap("Assegna una marca")
        field("Quante sleeves").performScrollTo().performTextReplacement("200"); shot("235-piccolo-assegna")
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun parteDiMarcaConSchermoPiccolo() {
        start(sample())
        tab("Magazzino"); tap("63,5 × 88")
        ui.onNodeWithText("Aggiungi una marca").performScrollTo().performClick()
        tap("Quelle che ho già")
        field("Di questa marca").performScrollTo().performTextReplacement("200")
        shot("193-piccolo-marca-parte")
        ui.onNodeWithText("Annulla").performScrollTo(); shot("194-piccolo-marca-parte-fondo")
    }

    @Test fun marcaPerUnGioco() {
        start(branded())
        tab("Giochi"); tap("Aggiungi gioco")
        field("Nome del gioco").performTextInput("Arkham Horror")
        ui.onNodeWithContentDescription("63,5 × 88, 151 libere, aggiungi").performClick()
        field("Sleeves 63,5 × 88 necessarie").performTextInput("120")
        ui.onNodeWithText("Ne restano 24 libere").assertExists()
        ui.onNodeWithText("Con quale marca?").performScrollTo()
        shot("36-gioco-marca")
        tap("Gamegenic")
        ui.onNodeWithText("Ne mancano 113").assertExists()
        tap("Riserva 120 sleeves")
        saved { it.games.size == 5 && it.games.last().brands == mapOf("63_5x88" to "gam") }
        shot("37-giochi-marche")
        tab("Dashboard")
        ui.onNodeWithText("4 formati da controllare").assertExists()
        ui.onNodeWithText("Gamegenic: ne mancano 113").assertExists()
        shot("38-dashboard-marche")
        tab("Giochi"); tap("Arkham Horror")
        tap("Mayday"); tap("Salva modifiche")
        saved { it.games.last().brands == mapOf("63_5x88" to "may") }
    }

    @Test fun opzionePackAZero() {
        start(sample().setStock(mapOf("59x86" to 0)))
        assertTrue(shown("2 pack da comprare"))
        tab("Impostazioni")
        shot("45-opzione-pack")
        tap("Tieni sempre una scorta")
        saved { !it.buyAtZero }
        assertTrue(shown("Niente da comprare"))
        shot("48-scorta-spenta")
        tab("Dashboard")
        assertTrue(shown("1 pack da comprare"))
        shot("46-zero-senza-pack")
        tab("Magazzino"); tap("59 × 86")
        assertTrue(shown("Sleeves finite") && !shown("Compra 1 pack"))
        shot("47-formato-zero-senza-pack")
    }


    @Test fun creaModificaEliminaUnFormato() {
        start(sample())
        tab("Magazzino"); shot("53-magazzino-formato")
        tap("Formato")
        shot("54-nuovo-formato")
        tap("Crea formato")
        assertTrue(shown("Scrivi larghezza e altezza."))
        field("Larghezza in millimetri").performTextInput("63.5")
        field("Altezza in millimetri").performTextInput("88")
        assertTrue(shown("Hai già 63,5 × 88. Per crearne un altro della stessa misura dagli un nome."))
        shot("55-formato-esiste")
        tap("Crea formato")
        assertEquals(18, store.read()!!.formats.size)
        field("Larghezza in millimetri").performTextReplacement("126")
        field("Altezza in millimetri").performTextReplacement("88")
        field("Nome del formato").performTextInput("Tarocchi")
        field("Sleeves in casa").performScrollTo().performTextInput("50")
        shot("56-formato-compilato")
        tap("Crea formato")
        val made = saved { it.formats.size == 19 }.formats.first { it.title == "Tarocchi" }
        assertEquals(listOf("88 × 126 Tarocchi", 50), listOf(made.name, made.stock))
        ui.waitForIdle()
        shot("57-formato-creato")
        icon("Modifica formato")
        field("Nome del formato").performTextReplacement("Grandi")
        shot("58-modifica-formato")
        tap("Salva modifiche")
        saved { it.formats.any { f -> f.name == "88 × 126 Grandi" } }
        ui.waitForIdle()
        assertTrue(shown("Formato modificato"))
        icon("Elimina formato"); tap("Elimina formato")
        saved { it == sample() }
        ui.onNodeWithText("Annulla").performClick()
        saved { it.formats.any { f -> f.name == "88 × 126 Grandi" } }
        // Annullando la creazione dalla scheda, la scheda si chiude.
        tap("Formato")
        field("Larghezza in millimetri").performTextInput("30")
        field("Altezza in millimetri").performTextInput("30")
        tap("Crea formato")
        saved { it.formats.size == 20 }
        ui.onNodeWithText("Annulla").performClick()
        saved { it.formats.size == 19 }
        ui.waitForIdle()
        assertTrue(shown("Cerca un formato"))
    }

    @Test fun caricaSleevesSingole() {
        start(branded())
        tab("Magazzino"); tap("50 × 75")
        assertTrue(shown("Da 110 a 210 possedute"))
        tap("Singole")
        tap("Scrivi quante sleeves")
        assertTrue(shown("Scrivi una quantità"))
        field("Sleeves da aggiungere").performTextInput("37")
        assertTrue(shown("Da 110 a 147 possedute"))
        shot("76-carica-singole")
        tap("Aggiungi 37 sleeves")
        saved { d -> d.formats.first { it.id == "50x75" }.stock == 147 }
        ui.waitForIdle()
        assertTrue(shown("Aggiunte 37 sleeves") && shown("Scrivi quante sleeves"))
        ui.onNodeWithText("Annulla").performClick()
        saved { d -> d.formats.first { it.id == "50x75" }.stock == 110 }
        icon("Uno in più"); tap("Aggiungi 1 sleeve")
        saved { d -> d.formats.first { it.id == "50x75" }.stock == 111 }
        // Una marca sola.
        tab("Magazzino"); tap("63,5 × 88"); tap("240 possedute, 233 riservate")
        assertTrue(shown("Pack da 50"))
        tap("Singole")
        field("Sleeves da aggiungere").performScrollTo().performTextInput("12")
        shot("77-carica-singole-marca")
        tap("Aggiungi 12 sleeves Gamegenic")
        saved { d -> d.formats.first { it.id == "63_5x88" }.brands.map { it.stock } == listOf(180, 252) }
    }

    @Test fun misuraDelPackDiUnFormato() {
        start(sample())
        tab("Magazzino"); tap("45 × 68")
        icon("Modifica formato")
        field("Sleeves in un pack").performScrollTo().performTextReplacement("")
        tap("Salva modifiche")
        assertTrue(shown("Scrivi quante sleeves ha un pack."))
        field("Sleeves in un pack").performScrollTo().performTextInput("30")
        shot("78-modifica-pack")
        tap("Salva modifiche")
        saved { d -> d.formats.first { it.id == "45x68" }.pack == 30 }
        ui.waitForIdle()
        assertTrue("ne mancano 36: due pack da 30", shown("Compra 2 pack") && shown("ne avrai 24 libere", substring = true))
        shot("79-pack-da-30")
        tap("Aggiungi 2 pack, 60 sleeves")
        saved { d -> d.formats.first { it.id == "45x68" }.stock == 290 }
        tap("Aggiungi una marca")
        ui.onNode(hasSetTextAction() and hasContentDescription("Sleeves per pack")).assertTextContains("30")
        // Il primo è quello del messaggio, dietro il foglio.
        ui.onAllNodesWithText("Annulla").onLast().performClick()
        // Un formato nuovo con il suo pack.
        tab("Magazzino"); tap("Formato")
        field("Larghezza in millimetri").performTextInput("30")
        field("Altezza in millimetri").performTextInput("30")
        field("Sleeves in un pack").performScrollTo().performTextReplacement("60")
        shot("80-nuovo-pack")
        tap("Crea formato")
        assertEquals(60, saved { it.formats.size == 19 }.formats.first().pack)
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun caricaConSchermoPiccolo() {
        start(sample())
        tab("Magazzino"); tap("41 × 63")
        ui.onNodeWithText("Singole").performScrollTo()
        shot("81-piccolo-carica")
        ui.onNodeWithText("Aggiungi una marca").performScrollTo()
        shot("82-piccolo-carica-fondo")
        icon("Modifica formato")
        field("Sleeves in un pack").performScrollTo()
        shot("83-piccolo-pack")
    }

    @Test fun eliminaUnFormatoDiBaseERipristina() {
        start(sample())
        tab("Magazzino"); tap("45 × 68"); icon("Elimina formato")
        assertTrue(shown("Lo usano 2 giochi") && shown("Le 230 sleeves in casa spariscono dal magazzino."))
        assertTrue(shown("Usa solo questo: sparisce dai giochi") && shown("Resta con gli altri formati"))
        shot("59-elimina-formato")
        tap("Annulla")
        ui.waitForIdle()
        assertEquals(sample(), store.read())
        icon("Elimina formato"); tap("Elimina formato")
        saved { d -> d.formats.none { it.id == "45x68" } && d.games.map { it.id } == listOf("g1", "g2", "g4") }
        ui.waitForIdle()
        shot("60-formato-eliminato")
        tab("Impostazioni")
        ui.onNodeWithText("Manca 45\u00A0×\u00A068. Torna vuoto.").performScrollTo()
        shot("61-ripristina")
        tap("Ripristina i formati di base")
        saved { it.formats[2].id == "45x68" && it.formats[2].stock == 0 }
        ui.waitForIdle()
        assertTrue(shown("Ci sono tutti e 18") && shown("45 × 68 ripristinato"))
        shot("62-ripristinato")
    }

    @Test fun formatoNuovoMentreSiAggiungeUnGioco() {
        start(sample())
        tab("Giochi"); tap("Aggiungi gioco")
        field("Nome del gioco").performTextInput("Arkham Horror")
        shot("63-gioco-nuovo-formato")
        icon("Crea un nuovo formato")
        field("Larghezza in millimetri").performTextInput("50")
        field("Altezza in millimetri").performTextInput("100")
        tap("Crea formato")
        ui.waitForIdle()
        assertTrue(shown("50 × 100 creato") && shown("Arkham Horror"))
        ui.onNodeWithText("Annulla").performClick()
        saved { it.formats.size == 18 }
        ui.waitForIdle()
        assertFalse(shown("Quante ne servono?"))
        icon("Crea un nuovo formato")
        field("Larghezza in millimetri").performTextInput("50")
        field("Altezza in millimetri").performTextInput("100")
        tap("Crea formato")
        ui.waitForIdle()
        field("Sleeves 50 × 100 necessarie").performScrollTo().performTextInput("30")
        shot("64-gioco-con-formato-nuovo")
        tap("Riserva 30 sleeves")
        saved { d -> d.games.last().needs == mapOf(d.formats.first { it.name == "50 × 100" }.id to 30) && d.formats.map { it.id } == d.formats.bySize().map { it.id } }
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun formatiConSchermoPiccolo() {
        start(sample())
        tab("Magazzino"); shot("65-piccolo-magazzino")
        tap("Formato"); shot("66-piccolo-nuovo-formato")
        tab("Impostazioni"); shot("67-piccolo-impostazioni")
        tap("Personalizzata"); shot("68-piccolo-menu")
    }

    @Test fun legenda() {
        start(sample())
        ui.onNodeWithContentDescription("Cosa significano i colori").performClick()
        assertTrue(shown("Arancione") && !shown("Bordo rosso tratteggiato"))
        tap("Chiudi")
        ui.waitForIdle()
        assertFalse(shown("Arancione"))
        scenario!!.close()
        store.latest = null
        start(branded())
        tab("Magazzino")
        ui.onNodeWithContentDescription("Cosa significano i colori").performClick()
        assertTrue(shown("Bordo rosso tratteggiato"))
        shot("39-legenda")
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun marcheConSchermoPiccolo() {
        start(branded())
        tab("Magazzino"); tap("63,5 × 88")
        ui.onNodeWithText("Aggiungi una marca").performScrollTo()
        shot("40-piccolo-marche")
        tap("Aggiungi una marca"); shot("41-piccolo-aggiungi")
        ui.onNodeWithText("Annulla").performScrollTo().performClick()
        ui.waitForIdle()
        tab("Dashboard")
        ui.onNodeWithContentDescription("Cosa significano i colori").performClick()
        shot("42-piccolo-legenda")
    }
}

/** Una cartella del telefono, come la offre il selettore di file di Android. */
class FolderProvider : android.provider.DocumentsProvider() {
    override fun onCreate() = true
    override fun isChildDocument(parent: String, id: String) = true
    override fun createDocument(parent: String, mime: String, name: String): String = name.also { check(File(dir, it).createNewFile()) }
    override fun openDocument(id: String, mode: String, signal: android.os.CancellationSignal?): android.os.ParcelFileDescriptor =
        android.os.ParcelFileDescriptor.open(File(dir, id), android.os.ParcelFileDescriptor.parseMode(mode))
    override fun queryRoots(p: Array<out String>?) = android.database.MatrixCursor(p ?: emptyArray())
    override fun queryDocument(id: String, p: Array<out String>?) = android.database.MatrixCursor(p ?: emptyArray())
    override fun queryChildDocuments(id: String, p: Array<out String>?, sort: String?) = android.database.MatrixCursor(p!!).apply {
        // La cartella può essere stata cancellata.
        (dir.listFiles() ?: throw java.io.FileNotFoundException()).forEach { f -> addRow(p.map { f.name }) }
    }
    override fun deleteDocument(id: String) { check(File(dir, id).delete()) }

    companion object {
        const val AUTHORITY = "it.imbusta.prova"
        lateinit var dir: File

        fun offer(folder: File) {
            dir = folder
            org.robolectric.Robolectric.buildContentProvider(FolderProvider::class.java).create(
                android.content.pm.ProviderInfo().apply {
                    authority = FolderProvider.AUTHORITY; exported = true; grantUriPermissions = true
                    readPermission = android.Manifest.permission.MANAGE_DOCUMENTS; writePermission = readPermission
                },
            )
        }
    }
}
