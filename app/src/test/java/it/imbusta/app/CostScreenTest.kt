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

/** Calcolatore del costo, simulazione e collezione. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w390dp-h844dp-xhdpi")
class CostScreenTest : ScreenTest() {
    private fun change(name: String) = ui.onNodeWithContentDescription("Cambia il prezzo di un pack $name").performScrollToIfNeeded().performClick()

    @Test fun accendeIlCalcolatoreEScriveIPrezzi() {
        start(sample())
        tab("Impostazioni")
        tap("Calcola il costo dei giochi")
        saved { it.costs }
        ui.onNodeWithText("Ancora nessuno").assertExists()
        shot("84-impostazioni-costo")
        tap("Prezzi per formato e marca")
        field("Prezzo di un pack 45 × 68").performScrollTo().performTextInput("3.5")
        saved { it.formats[2].price == 350 }
        ui.onNodeWithText("Pack da 100, 0,035\u00A0€ l'una").assertExists()
        shot("85-prezzi")
        field("Prezzo di un pack 45 × 68").performTextReplacement("")
        saved { it.formats[2].price == null }
        field("Prezzo di un pack 45 × 68").performTextInput("3,20")
        saved { it.formats[2].price == 320 }
        ui.onNodeWithContentDescription("Indietro").performScrollToIfNeeded().performClick()
        ui.onNodeWithText("1 su 18").assertExists()
        tab("Magazzino"); tap("45 × 68")
        shot("86-formato-costo")
        tab("Impostazioni")
        tap("Calcola il costo dei giochi")
        saved { !it.costs && it.formats[2].price == 320 }
        tab("Giochi")
        ui.onNodeWithText("Simula").assertDoesNotExist()
        ui.onNodeWithText("Da imbustare").assertExists()
    }

    @Test fun costoNeiGiochiEDomandaSulPrezzo() {
        start(priced())
        tab("Giochi")
        ui.onNodeWithText("Costo per imbustarli").assertExists()
        ui.onNodeWithText("4 giochi, a 1 manca un prezzo").assertExists()
        shot("87-giochi-costo")
        tap("Le case della follia")
        shot("88-gioco-costo")
        change("63,5 × 88, Mayday")
        field("Quanto lo paghi?").performTextReplacement("4")
        shot("89-prezzo-pack")
        tap("Usa questo prezzo")
        ui.onNodeWithText("Prezzo solo per questo gioco. In Impostazioni è 3,50\u00A0€.").assertExists()
        tap("Salva modifiche")
        ui.onNodeWithText("da 3,50\u00A0€ a 4,00\u00A0€").assertExists()
        shot("90-aggiorno-prezzo")
        tap("Solo per questo gioco")
        saved { d -> d.games.any { it.prices == mapOf("63_5x88" to 400) } }
        // Un prezzo già deciso non fa più domande; uno nuovo sì.
        tap("Le case della follia"); tap("Salva modifiche")
        ui.onNodeWithText("Aggiorno il prezzo?").assertDoesNotExist()
        tap("Le case della follia")
        change("63,5 × 88, Mayday")
        field("Quanto lo paghi?").performTextReplacement("4,50")
        tap("Usa questo prezzo"); tap("Salva modifiche"); tap("Aggiorna il prezzo")
        saved { d -> d.formats.first { it.id == "63_5x88" }.brands[0].price == 450 && d.games.all { it.prices.isEmpty() } }
        ui.onNodeWithText("Modifiche salvate. Prezzo aggiornato").assertExists()
        tap("Annulla")
        saved { d -> d.formats.first { it.id == "63_5x88" }.brands[0].price == 350 && d.games.any { it.prices == mapOf("63_5x88" to 400) } }
    }

    @Test fun prezzoCheMancaSiScriveDalGioco() {
        start(priced())
        tab("Giochi"); tap("Wingspan")
        ui.onNodeWithText("Manca il prezzo di 57,5 × 89").assertExists()
        shot("91-manca-prezzo")
        change("57,5 × 89")
        field("Quanto lo paghi?").performTextInput("3")
        tap("Salva prezzo")
        saved { d -> d.formats.first { it.id == "57_5x89" }.price == 300 }
        ui.onNodeWithText("212 × 0,03\u00A0€").assertExists()
        tap("Salva modifiche")
        ui.onNodeWithText("Aggiorno il prezzo?").assertDoesNotExist()
        ui.onNodeWithText("4 giochi").assertExists()
    }

    /** Il bottone in fondo ha lo stesso testo del titolo. */
    private fun add() = ui.onNode(hasText("Aggiungi alla collezione") and hasClickAction()).performClick()
    private fun write(label: String, text: String) = ui.onNodeWithContentDescription(label).performScrollToIfNeeded().performTextReplacement(text)

    @Test fun aggiungeUnGiocoGiaImbustato() {
        val before = priced()
        start(before)
        tab("Collezione")
        shot("160-collezione-vuota")
        ui.onNodeWithContentDescription("Aggiungi un gioco già imbustato").performClick()
        shot("161-aggiungi-imbustato")
        add()
        assertTrue(shown("Scrivi il nome del gioco"))
        write("Nome del gioco", "wingspan")
        assertTrue(shown("Wingspan è già da imbustare") && shown("segnala in Giochi", substring = true))
        shot("162-imbustato-doppione")
        write("Nome del gioco", "Isole")
        assertFalse(shown("è già da imbustare", substring = true))
        ui.onNodeWithContentDescription("63,5 × 88, aggiungi").performClick()
        add()
        assertTrue("un formato scelto vuole la quantità", shown("Scrivi quante sleeves usa, o togli il formato"))
        write("Sleeves 63,5 × 88 usate", "100")
        ui.onNodeWithText("Gamegenic").performScrollTo().performClick()
        change("63,5 × 88, Gamegenic")
        assertTrue(shown("Vale solo per questo gioco. In Impostazioni resta 4,99\u00A0€."))
        write("Quanto lo paghi?", "4,50")
        tap("Usa questo prezzo")
        assertFalse(shown("bastano") || shown("mancano", substring = true))
        shot("163-imbustato-sleeves")
        add()
        assertFalse("il prezzo vale solo per lui, senza chiedere", shown("Aggiorno il prezzo?"))
        val after = saved { it.collection.size == 1 }
        assertEquals("magazzino, prezzi e giochi non cambiano", before.formats to before.games, after.formats to after.games)
        assertEquals(CostLine("63,5 × 88", "Gamegenic", 100, 450, 50), after.collection.single().lines.single())
        assertTrue(shown("Isole è in collezione") && shown("9,00\u00A0€"))
        shot("164-imbustato-aggiunto")
        tap("Annulla")
        saved { it.collection.isEmpty() }
    }

    @Test fun soloIlNomeEUscendoChiede() {
        start(priced())
        tab("Collezione")
        ui.onNodeWithContentDescription("Aggiungi un gioco già imbustato").performClick()
        write("Nome del gioco", "Isole")
        tab("Magazzino")
        assertTrue(shown("Esci senza salvare?"))
        tap("Salva ed esci")
        val after = saved { it.collection.size == 1 }
        assertTrue(after.collection.single().bare && after.games.size == 4)
        tab("Collezione")
        assertTrue(shown("Aggiunto il", substring = true))
        shot("165-imbustato-solo-nome")
        // Un gioco nuovo con lo stesso nome avvisa, ma si può salvare.
        tab("Giochi"); tap("Aggiungi gioco")
        write("Nome del gioco", "ISOLE")
        assertTrue(shown("Hai già Isole in Collezione"))
        shot("166-doppione")
        ui.onNodeWithContentDescription("41 × 63, 85 libere, aggiungi").performClick()
        write("Sleeves 41 × 63 necessarie", "10")
        tap("Riserva 10 sleeves")
        val twin = saved { it.games.size == 5 }
        assertEquals("ISOLE", twin.games.last().name)
        tap("ISOLE")
        assertFalse("riaprendolo non avvisa più", shown("Hai già Isole in Collezione"))
    }

    @Test fun imbustatoDalGiocoChiedeIlPrezzoEFinisceInCollezione() {
        start(priced())
        tab("Collezione")
        ui.onNodeWithText("Ancora nessuno", substring = true).assertExists()
        tab("Giochi"); tap("Terraforming Mars")
        change("63,5 × 88, Gamegenic")
        field("Quanto lo paghi?").performTextReplacement("5,50")
        tap("Usa questo prezzo")
        icon("Imbustato: scala 233 sleeves")
        tap("Aggiorna il prezzo")
        saved { d -> d.collection.singleOrNull()?.cost?.total == 2563 && d.formats.first { it.id == "63_5x88" }.brands[1].price == 550 }
        ui.onAllNodesWithText("Annulla").onLast().performClick() // il messaggio, non "Ultimi swipe"
        saved { d -> d.collection.isEmpty() && d.games.size == 4 && d.formats.first { it.id == "63_5x88" }.brands[1].price == 499 }
    }

    @Test fun simulaSenzaSalvareEPoiCreaIlGioco() {
        start(priced())
        tab("Giochi"); tap("Simula")
        shot("92-simula-vuota")
        ui.onNodeWithContentDescription("45 × 68,", substring = true).performClick()
        field("Sleeves 45 × 68 necessarie").performTextInput("120")
        ui.onNodeWithText("Costo simulato").assertExists()
        change("45 × 68")
        field("Quanto lo paghi?").performTextReplacement("5")
        tap("Usa questo prezzo")
        ui.onNodeWithText("Prezzo solo per questa simulazione.").assertExists()
        shot("93-simula")
        assertEquals(priced().formats, store.read()!!.formats)
        tap("Crea un gioco con queste sleeves")
        ui.onNodeWithText("Nuovo gioco").assertIsDisplayed()
        shot("94-da-simulazione")
        field("Nome del gioco").performTextInput("Azul")
        tap("Riserva 120 sleeves"); tap("Solo per questo gioco")
        saved { d -> d.games.last().let { it.name == "Azul" && it.prices == mapOf("45x68" to 500) } }
    }

    private fun collection(): AppData {
        val day = 86_400_000L
        val at = 1_797_600_000_000L
        return priced().removeGame("g4", true, "s1", at - 9 * day).removeGame("g2", true, "s2", at - 3 * day).removeGame("g1", true, "s3", at)
    }

    private fun many(n: Int) = priced().copy(collection = List(n) { SleevedGame("c$it", "Gioco numero ${it + 1}", 1_797_600_000_000L - it * 86_400_000L, listOf(CostLine("45 × 68", null, 100 + it, 300))) })

    @Test fun giochiPerPrezzoSoloConIlCalcolatore() {
        start(priced())
        fun y(name: String) = ui.onNodeWithText(name).fetchSemanticsNode().positionInRoot.y
        tab("Giochi"); tap("Prezzo")
        assertTrue(shown("Prezzo ↓") && y("Terraforming Mars") < y("Ticket to Ride Europa"))
        shot("240-giochi-prezzo")
        tap("Prezzo ↓")
        assertTrue(y("Le case della follia") < y("Ticket to Ride Europa"))
        scenario!!.onActivity { it.model.setCosts(false) }
        ui.waitForIdle()
        assertTrue("si torna all'inserimento", shown("Inserimento ↑") && !shown("Prezzo", substring = true))
        assertTrue(y("Terraforming Mars") < y("Le case della follia"))
        shot("241-giochi-senza-prezzo")
    }

    @Test fun avvisoDelSondaggioSiChiude() {
        start(many(5))
        assertTrue(shown("Come ti trovi con Imbusta?"))
        ui.onNodeWithText("Rispondi").performScrollTo(); shot("210-sondaggio-dashboard")
        tap("Chiudi")
        saved { it.surveyed }
        ui.waitForIdle()
        assertFalse(shown("Come ti trovi con Imbusta?"))
        tab("Impostazioni")
        ui.onNodeWithText("Offri un pack su Ko-fi").performScrollTo(); shot("211-sondaggio-impostazioni")
        assertTrue("in Impostazioni resta", shown("Rispondi al sondaggio"))
    }

    @Test fun avvisoDelSondaggioApreTally() {
        start(many(5))
        ui.onNodeWithText("Rispondi").performScrollTo(); tap("Rispondi")
        assertEquals("https://tally.so/r/OQ0Vr8", org.robolectric.Shadows.shadowOf(app).nextStartedActivity.dataString)
        saved { it.surveyed }
        ui.waitForIdle()
        assertFalse(shown("Come ti trovi con Imbusta?"))
    }

    @Test fun rispondendoDaImpostazioniLAvvisoNonTorna() {
        start(many(4))
        assertFalse(shown("Come ti trovi con Imbusta?"))
        tab("Impostazioni")
        ui.onNodeWithText("Rispondi al sondaggio").performScrollTo(); tap("Rispondi al sondaggio")
        assertEquals("https://tally.so/r/OQ0Vr8", org.robolectric.Shadows.shadowOf(app).nextStartedActivity.dataString)
        saved { it.surveyed }
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun sondaggioConSchermoPiccolo() {
        start(many(5))
        ui.onNodeWithText("Rispondi").performScrollTo(); shot("212-piccolo-sondaggio")
        tab("Impostazioni")
        ui.onNodeWithText("Rispondi al sondaggio").performScrollTo(); shot("213-piccolo-sondaggio-impostazioni")
    }

    @Test fun nessunTraguardoSottoIDieci() {
        start(many(9))
        tab("Collezione")
        assertFalse(shown("9 giochi imbustati") || shown("Offri su Ko-fi"))
    }

    @Test fun traguardoSiChiude() {
        start(many(10))
        tab("Collezione")
        assertTrue(shown("10 giochi imbustati"))
        shot("200-traguardo")
        tap("Chiudi")
        saved { it.thanked == 10 }
        ui.waitForIdle()
        assertFalse(shown("10 giochi imbustati"))
    }

    @Test fun traguardoSuccessivoApreKofi() {
        start(many(26).copy(thanked = 10))
        tab("Collezione"); shot("201-traguardo-26")
        tap("Offri su Ko-fi")
        assertEquals("https://ko-fi.com/roffolo", org.robolectric.Shadows.shadowOf(app).nextStartedActivity.dataString)
        saved { it.thanked == 25 }
        ui.waitForIdle()
        assertFalse(shown("26 giochi imbustati"))
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun donazioniConSchermoPiccolo() {
        start(many(100))
        tab("Collezione"); shot("202-piccolo-traguardo")
        tab("Impostazioni")
        ui.onNodeWithText("Offri un pack su Ko-fi").performScrollTo(); shot("203-piccolo-banner")
    }

    @Test fun collezione() {
        start(collection())
        tab("Collezione")
        fun top(name: String) = ui.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.top
        assertTrue(top("Terraforming Mars") < top("Wingspan") && top("Wingspan") < top("Le case della follia"))
        ui.onNodeWithText("3 giochi, 1 senza prezzo").assertExists()
        shot("95-collezione")
        tap("Prezzo")
        assertTrue(top("Le case della follia") < top("Wingspan"))
        tap("Nome")
        assertTrue(top("Le case della follia") < top("Terraforming Mars"))
        tap("Le case della follia")
        ui.onNodeWithText("110 × 0,03\u00A0€").assertExists()
        shot("96-collezione-gioco")
        tap("Chiudi")
        field("Cerca nella collezione").performTextInput("wing")
        ui.onNodeWithText("Terraforming Mars").assertDoesNotExist()
    }

    @Test fun ilPrezzoScrittoDopoArrivaInCollezione() {
        start(collection())
        tab("Impostazioni"); tap("Prezzi per formato e marca")
        // Una cifra alla volta: in collezione deve arrivare il prezzo intero, non il primo "3".
        listOf("3", "3,", "3,5").forEach {
            field("Prezzo di un pack 57,5 × 89").performScrollTo().performTextReplacement(it)
            ui.waitForIdle()
        }
        saved { d -> d.formats.first { it.id == "57_5x89" }.price == 350 }
        assertNull(store.read()!!.collection[1].lines[0].price)
        tab("Collezione")
        saved { it.collection[1].cost.total == 742 }
        ui.onNodeWithText("3 giochi").assertExists()
        tap("Wingspan")
        ui.onNodeWithText("212 × 0,035\u00A0€, prezzo aggiunto dopo").assertExists()
        shot("105-prezzo-aggiunto-dopo")
    }

    @Test fun correggeUnPrezzoSbagliatoAncheInCollezione() {
        start(collection().setPrice("57_5x89", null, 3500))
        fun price(text: String) {
            tab("Impostazioni"); tap("Prezzi per formato e marca")
            field("Prezzo di un pack 57,5 × 89").performScrollTo().performTextReplacement(text)
            ui.waitForIdle()
            assertFalse("si chiede solo uscendo", shown("Correggo anche la Collezione?"))
            icon("Indietro")
        }
        price("3,50")
        ui.onNodeWithText("da 74,20\u00A0€ a 7,42\u00A0€").assertExists()
        shot("106-correggo-collezione")
        tap("Correggi anche questo")
        saved { it.collection[1].cost.total == 742 }
        ui.onAllNodesWithText("Annulla").onLast().performClick()
        saved { it.collection[1].cost.total == 7420 && it.formats.first { f -> f.id == "57_5x89" }.price == 350 }
        price("4")
        tap("Lascialo com'è")
        saved { it.collection[1].cost.total == 7420 && it.formats.first { f -> f.id == "57_5x89" }.price == 400 }
        // Aprire e chiudere la pagina senza cambiare nulla non chiede niente.
        price("4")
        assertFalse(shown("Correggo anche la Collezione?"))
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun correggeConSchermoPiccolo() {
        start(collection().setPrice("57_5x89", null, 3500))
        tab("Magazzino"); tap("57,5 × 89"); icon("Modifica formato")
        field("Prezzo di un pack").performScrollTo().performTextReplacement("3,5")
        tap("Salva modifiche")
        shot("107-piccolo-correggo")
        tap("Correggi anche questo")
        saved { it.collection[1].cost.total == 742 }
    }

    @Test fun iPrezziGiaScrittiArrivanoInCollezioneAprendoLApp() {
        start(collection().setPrice("57_5x89", null, 300))
        tab("Collezione")
        ui.onNodeWithText("6,36\u00A0€").assertExists()
    }

    /** Annullando il salvataggio di un gioco torna indietro anche la collezione. */
    @Test fun annullandoIlGiocoIlPrezzoEsceDallaCollezione() {
        start(priced().setPrice("45x68", null, null).removeGame("g3", true, "s1"))
        tab("Giochi"); tap("Simula")
        ui.onNodeWithContentDescription("45 × 68,", substring = true).performClick()
        field("Sleeves 45 × 68 necessarie").performTextInput("10")
        change("45 × 68")
        field("Quanto lo paghi?").performTextInput("5")
        tap("Usa questo prezzo"); tap("Crea un gioco con queste sleeves")
        assertNull(store.read()!!.collection[0].lines[0].price)
        field("Nome del gioco").performTextInput("Azul")
        tap("Riserva 10 sleeves")
        saved { it.collection[0].cost.total == 780 }
        ui.onAllNodesWithText("Annulla").onLast().performClick()
        saved { it.collection[0].lines[0].price == null && it.formats[2].price == null }
    }

    @Test fun collezioneSenzaCalcolatore() {
        start(collection().copy(costs = false))
        tab("Collezione")
        ui.onNodeWithText("Prezzo").assertDoesNotExist()
        ui.onNodeWithText("Prezzo pagato").assertDoesNotExist()
        shot("97-collezione-senza-costi")
        tap("Wingspan")
        ui.onNodeWithText("prezzo", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun costiConSchermoPiccolo() {
        start(collection().let { d -> d.copy(games = priced().games, history = emptyList()) })
        tab("Collezione"); shot("98-piccolo-collezione")
        tab("Giochi"); shot("99-piccolo-giochi-costo")
        tap("Le case della follia"); shot("100-piccolo-gioco-costo")
        change("63,5 × 88, Mayday"); shot("101-piccolo-prezzo")
        field("Quanto lo paghi?").performTextReplacement("123,45")
        tap("Usa questo prezzo"); shot("102-piccolo-gioco-prezzo")
        tap("Salva modifiche"); shot("103-piccolo-domanda")
        tap("Aggiorna il prezzo")
        tab("Impostazioni"); tap("Prezzi per formato e marca"); shot("104-piccolo-prezzi")
    }

    @Test fun uscireDaUnGiocoNonSalvatoChiede() {
        start(priced())
        tab("Giochi"); tap("Aggiungi gioco")
        scenario!!.onActivity { it.model.back() }
        ui.waitForIdle()
        assertTrue("senza modifiche si esce e basta", shown("Aggiungi gioco"))

        tap("Aggiungi gioco")
        field("Nome del gioco").performTextInput("Everdell")
        scenario!!.onActivity { it.model.back() }
        ui.waitForIdle()
        assertTrue(shown("Per salvarlo: scegli un formato", substring = true) && !shown("Salva ed esci"))
        shot("150-esci-incompleto")
        tap("Continua a modificare")
        assertTrue(shown("Everdell"))
        ui.onNodeWithContentDescription("80 × 120,", substring = true).performClick()
        field("Sleeves 80 × 120 necessarie").performTextInput("60")
        tab("Collezione")
        shot("149-esci")
        tap("Salva ed esci")
        saved { d -> d.games.any { it.name == "Everdell" && it.total == 60 } }
        assertTrue("si va dove si voleva andare", shown("I giochi che hai già imbustato"))

        tab("Giochi"); seek("Everdell"); tap("Everdell")
        field("Nome del gioco").performTextReplacement("Altro")
        scenario!!.onActivity { it.model.back() }
        tap("Esci senza salvare")
        assertTrue(saved { true }.games.any { it.name == "Everdell" })
        assertTrue(shown("Aggiungi gioco"))
    }

    @Test fun uscendoConUnPrezzoCambiatoPrimaChiedeDelPrezzo() {
        start(priced())
        tab("Giochi"); seek("Le case della follia"); tap("Le case della follia")
        scenario!!.onActivity { it.model.setDraftPrice("45x68", null, 444) }
        tab("Collezione"); tap("Salva ed esci")
        assertTrue(shown("Aggiorno il prezzo?"))
        tap("Solo per questo gioco")
        saved { d -> d.games.any { it.prices["45x68"] == 444 } }
        assertTrue(shown("I giochi che hai già imbustato"))
    }

    @Test fun prezzoGenerale() {
        start(sample().copy(costs = true, customPrices = false))
        tab("Impostazioni")
        ui.onNodeWithText("Uguale per tutti i pack").assertExists()
        field("Prezzo generale di un pack").performTextInput("4")
        saved { it.basePrice == 400 && !it.customPrices }
        ui.onNodeWithText("4,80\u00A0€").assertExists()
        shot("250-prezzo-generale")
        // In Giochi nessuno è senza prezzo.
        tab("Giochi")
        ui.onNodeWithText("4 giochi").assertExists()
        shot("251-costo-fisso")
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(4)
        ui.onNodeWithText("Costo per imbustarli").assertIsDisplayed()
        tab("Impostazioni")
        ui.onAllNodes(hasText("Generale") and hasClickAction()).onFirst().performScrollToIfNeeded().performClick()
        shot("252-prezzo-menu")
        tap("Personalizzato")
        saved { it.customPrices }
        ui.onNodeWithText("Usano tutti il generale, 4,00\u00A0€").assertExists()
        tap("Prezzi per formato e marca")
        field("Prezzo di un pack 45 × 68").performScrollTo().performTextInput("3")
        saved { it.formats[2].price == 300 }
        shot("253-prezzi-generale")
        icon("Indietro")
        ui.onNodeWithText("1 ha il suo, gli altri 4,00\u00A0€").assertExists()
    }

    @Test fun marcaNuovaParteDalGenerale() {
        start(sample().copy(costs = true, customPrices = false, basePrice = 400))
        tab("Magazzino"); tap("45 × 68"); tap("Aggiungi una marca")
        field("Marca").performTextInput("Ultra Pro")
        ui.onNodeWithText("Se non lo cambi vale il generale").assertExists()
        shot("254-marca-generale")
        tap("Aggiungi marca")
        saved { d -> !d.customPrices && d.formats[2].brands.single().price == null && d.priceOf(d.formats[2], d.formats[2].brands[0].id) == 400 }
        tap("Aggiungi una marca")
        field("Marca").performTextInput("Altra")
        field("Prezzo di un pack").performTextInput("5")
        ui.onNodeWithText("Passi ai prezzi personalizzati").assertExists()
        ui.onAllNodes(hasText("Aggiungi marca") and hasClickAction()).onLast().performClick()
        saved { d -> d.customPrices && d.formats[2].brands.last().price == 500 }
        ui.onAllNodesWithText("Annulla").onLast().performClick()
        saved { d -> !d.customPrices && d.formats[2].brands.size == 1 }
    }

    @Test fun ilGeneraleSiScriveInteroPrimaDellaCollezione() {
        start(collection().copy(customPrices = false))
        val before = store.read()!!.collection
        tab("Impostazioni")
        field("Prezzo generale di un pack").performScrollTo().performTextInput("3")
        saved { it.basePrice == 300 }
        assertEquals("si aspetta che si esca", before, store.read()!!.collection)
        field("Prezzo generale di un pack").performTextReplacement("3,50")
        tab("Collezione")
        saved { d -> d.collection.all { it.cost.complete } }
        assertFalse(shown("Correggo anche la Collezione?"))
        tab("Impostazioni")
        field("Prezzo generale di un pack").performScrollTo().performTextReplacement("4")
        tab("Collezione")
        assertTrue(shown("Correggo anche la Collezione?"))
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun prezzoGeneraleConSchermoPiccolo() {
        start(priced().copy(basePrice = 350))
        tab("Giochi"); shot("255-piccolo-costo-fisso")
        tab("Impostazioni"); tap("Prezzi per formato e marca"); shot("256-piccolo-prezzi")
    }
}
