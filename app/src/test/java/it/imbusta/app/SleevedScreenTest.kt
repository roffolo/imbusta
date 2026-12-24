package it.imbusta.app

import androidx.compose.ui.test.*
import it.imbusta.app.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Correggere e togliere un gioco della collezione, e ritoccare un formato già scelto in un gioco. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w390dp-h844dp-xhdpi")
class SleevedScreenTest : ScreenTest() {
    private val name = "Le case della follia"
    /** 110 × 45 × 68 senza marca e 36 × 63,5 × 88 Mayday. */
    private fun sleeved() = priced().removeGame("g4", true, "s1", 1_797_600_000_000L)
    private fun open(d: AppData = sleeved()) { start(d); tab("Collezione"); tap(name) }
    private fun button(text: String) = ui.onAllNodes(hasText(text) and hasClickAction()).onLast().performScrollToIfNeeded().performClick()
    private fun write(label: String, text: String) = field(label).performScrollToIfNeeded().performTextReplacement(text)

    @Test fun correggePrezzoQuantitaEFormati() {
        val before = sleeved()
        open(before)
        shot("260-collezione-scheda")
        tap("Modifica")
        shot("261-collezione-modifica")
        icon("Cambia il prezzo di un pack 45 × 68")
        write("Quanto l'hai pagato?", "3,20")
        assertFalse("è una spesa fatta: non si chiede dove vale", shown("Dove vale?"))
        shot("262-collezione-prezzo")
        tap("Usa questo prezzo")
        write("Sleeves 45 × 68 usate", "100")
        icon("Togli 63,5 × 88, Mayday")
        tap("Aggiungi un formato")
        shot("263-collezione-formato")
        icon("Aggiungi 63,5 × 88"); tap("Gamegenic")
        tap("Salva modifiche")
        assertTrue("manca la quantità", shown("Scrivi quante sleeves usa, o togli il formato"))
        write("Sleeves 63,5 × 88, Gamegenic usate", "50")
        tap("Salva modifiche")
        val after = saved { it.collection.single().lines.size == 2 && it.collection.single().lines[0].count == 100 }
        assertEquals(listOf(CostLine("45 × 68", null, 100, 320), CostLine("63,5 × 88", "Gamegenic", 50, 499, 50)), after.collection.single().lines)
        assertEquals("il resto non cambia", before.formats to before.games, after.formats to after.games)
        assertTrue(shown("8,19\u00A0€"))
        tap("Annulla")
        saved { it.collection == before.collection }
    }

    @Test fun uscendoSenzaSalvareChiede() {
        open(); tap("Modifica")
        tab("Magazzino")
        assertFalse("senza modifiche si esce e basta", shown("Esci senza salvare?"))
        tab("Collezione"); tap(name); tap("Modifica")
        write("Nome del gioco", "Altro nome")
        icon("Indietro")
        assertTrue(shown("Esci senza salvare?") && shown("Altro nome", substring = true))
        tap("Salva ed esci")
        saved { it.collection.single().name == "Altro nome" }
        assertTrue(shown("I giochi che hai già imbustato"))
    }

    @Test fun toglieERecuperaUnaParte() {
        val before = sleeved()
        open(before); tap("Togli dalla collezione")
        shot("264-collezione-togli")
        assertTrue(shown("146 sleeves tornano in Magazzino", substring = true))
        write("Sleeves 63,5 × 88, Mayday recuperate", "30")
        assertTrue(shown("140 sleeves tornano in Magazzino", substring = true))
        tap("No, sono rovinate o non le ho più")
        assertTrue(shown("Il Magazzino resta com'è.", substring = true))
        shot("265-collezione-togli-senza")
        tap("Sì, tornano in Magazzino")
        button("Togli dalla collezione")
        val after = saved { it.collection.isEmpty() }
        assertEquals(before.formats[2].stock + 110, after.formats[2].stock)
        assertTrue(shown("$name tolto, 140 sleeves di nuovo in casa"))
        shot("266-collezione-tolto")
        tap("Annulla")
        assertEquals(before, saved { it.collection.size == 1 })
    }

    @Test fun rimetteInGiochi() {
        open(sleeved().setStock("45x68", 20, null)); tap("Togli dalla collezione")
        tap("Sì, torna in Giochi")
        shot("267-collezione-torna")
        tap("No, sono rovinate o non le ho più")
        assertTrue(shown("Ne mancano", substring = true))
        shot("268-collezione-torna-mancano")
        tap("Rimetti in Giochi")
        val d = saved { it.collection.isEmpty() }
        assertEquals(mapOf("45x68" to 110, "63_5x88" to 36), d.games.last().needs)
        tab("Giochi"); seek(name)
        assertTrue(shown(name))
    }

    @Test fun marcaEliminataESenzaSleeves() {
        val gone = sleeved().removeBrand("63_5x88", "may", keep = false)
        open(gone.copy(collection = gone.collection + SleevedGame("b", "Isole", 1, emptyList())))
        tap("Togli dalla collezione")
        assertTrue(shown("non c'è più in Magazzino", substring = true) && shown("110 sleeves tornano", substring = true))
        shot("269-collezione-marca-eliminata")
        tap("Annulla")
        // Al centro della riga c'è il bottone "Rimetti da imbustare".
        ui.onNodeWithText("Isole").performTouchInput { click(topLeft + androidx.compose.ui.geometry.Offset(30f, 30f)) }
        tap("Togli dalla collezione")
        assertFalse(shown("Le sleeves che usava le recuperi?"))
        button("Togli dalla collezione")
        saved { d -> d.collection.none { it.name == "Isole" } }
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun conSchermoPiccolo() {
        open(); shot("270-piccolo-scheda")
        tap("Modifica"); shot("271-piccolo-modifica")
        icon("Indietro"); tap(name); tap("Togli dalla collezione"); tap("Sì, torna in Giochi"); shot("272-piccolo-togli")
    }

    /** Toccare un formato già scelto porta alla sua quantità e non lo toglie mai. */
    @Test fun ritoccareUnFormatoVaAllaRiga() {
        start(priced())
        tab("Giochi"); tap(name)
        repeat(3) {
            ui.onNodeWithContentDescription("45 × 68, scelto, vai alla quantità").performScrollTo().performClick()
            ui.waitForIdle()
            field("Sleeves 45 × 68 necessarie").assertIsFocused().assertIsDisplayed().assertTextContains("110")
        }
        ui.onNodeWithContentDescription("80 × 120,", substring = true).performScrollTo().performClick()
        ui.onNodeWithContentDescription("80 × 120, scelto, vai alla quantità").performScrollTo().performClick()
        field("Sleeves 80 × 120 necessarie").assertIsFocused()
        ui.onNodeWithContentDescription("45 × 68, scelto, vai alla quantità").performScrollTo().performClick()
        field("Sleeves 45 × 68 necessarie").assertIsFocused().assertIsDisplayed()
        shot("273-ritocca-formato")
    }
}
