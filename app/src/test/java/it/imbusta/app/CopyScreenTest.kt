package it.imbusta.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.test.*
import androidx.lifecycle.Lifecycle
import it.imbusta.app.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** L'avviso di esportare e le copie automatiche. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w390dp-h844dp-xhdpi")
class CopyScreenTest : ScreenTest() {
    private val day = 86_400_000L
    private val now = System.currentTimeMillis()
    private val title = "Salva una copia dei tuoi dati"
    private fun old() = sample().copy(lastExport = now - 34 * day, touched = now - 20 * day, collection = emptyList())

    private fun choose(tree: Uri) {
        scenario!!.onActivity {
            val shadow = org.robolectric.Shadows.shadowOf(it)
            val asked = shadow.nextStartedActivityForResult
            assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, asked.intent.action)
            shadow.receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(tree).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION))
        }
    }

    private val tree = DocumentsContract.buildTreeDocumentUri(FolderProvider.AUTHORITY, "radice")

    @Test fun avvisoEPiuTardi() {
        start(old())
        ui.onNodeWithText("Più tardi").performScrollTo(); shot("310-copia-avviso")
        tap("Più tardi")
        savedAll { it.postponed != null }
        ui.waitForIdle()
        assertTrue(shown("Te lo ricordo tra una settimana") && !shown(title))
        scenario!!.close(); start(null)
        assertFalse("resta zitto anche riaprendo", shown(title))
    }

    @Test fun avvisoEsportaDavvero() {
        start(old().copy(lastExport = null))
        ui.onNodeWithText("Più tardi").performScrollTo(); shot("311-copia-mai")
        tap("Esporta i dati"); tap("Excel"); tap("Salva il file")
        val file = File(app.cacheDir, "copia.xlsx").apply { delete() }
        scenario!!.onActivity {
            val shadow = org.robolectric.Shadows.shadowOf(it)
            shadow.receiveResult(shadow.nextStartedActivityForResult.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        }
        val after = savedAll { it.lastExport != null }
        assertNull(after.touched)
        ui.waitForIdle()
        assertFalse(shown(title))
        // Il conto riparte dalla prima modifica.
        scenario!!.onActivity { it.model.setBuyAtZero(false) }
        assertNotNull(savedAll { !it.buyAtZero }.touched)
    }

    @Test fun ogniQuanto() {
        start(old())
        tab("Impostazioni")
        ui.onNodeWithText("Ricordami di esportare").performScrollTo()
        tap("Ogni mese"); shot("312-copia-menu")
        tap("Mai")
        savedAll { it.remind == Reminder.NEVER }
        tab("Dashboard")
        assertFalse(shown(title))
    }

    @Test fun copiaAutomaticaUscendo() {
        val dir = File(app.cacheDir, "copie").apply { deleteRecursively(); mkdirs() }
        FolderProvider.offer(dir)
        (1..6).forEach { File(dir, "imbusta-copia-2020-01-0$it.xlsx").writeText("vecchia") }
        File(dir, "mio.txt").writeText("mio")
        start(old())
        tab("Impostazioni")
        ui.onNodeWithText("Copia automatica").performScrollTo(); shot("313-copia-impostazioni")
        tap("Copia automatica"); choose(tree)
        savedAll { it.lastCopy != null && !it.toCopy }
        ui.waitForIdle()
        ui.onNodeWithText("Una copia al giorno", substring = true).performScrollTo(); shot("314-copia-accesa")
        assertTrue(shown("Ultima copia: oggi alle", substring = true) && !shown("Ricordami di esportare"))
        val today = File(dir, dir.list()!!.single { it.startsWith("imbusta-copia-") && "2020" !in it })
        assertEquals("ultime 5, gli altri file restano", 6, dir.list()!!.size)
        assertTrue(File(dir, "mio.txt").exists() && !File(dir, "imbusta-copia-2020-01-02.xlsx").exists() && File(dir, "imbusta-copia-2020-01-03.xlsx").exists())

        // Senza modifiche uscire non riscrive niente.
        today.writeText("segno")
        scenario!!.moveToState(Lifecycle.State.CREATED); Thread.sleep(300)
        assertEquals("segno", today.readText())
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        scenario!!.onActivity { it.model.setBase(77) }
        savedAll { it.toCopy }
        scenario!!.moveToState(Lifecycle.State.CREATED)
        waitFor { today.length() > 100 }
        savedAll { !it.toCopy }
        val read = Transfer.decode(today.readBytes(), defaultFormats())
        assertEquals(77, read.options!!.baseThreshold)
        assertEquals(sample().games.size, read.data!!.games!!.size)

        // La cartella sparisce: lo si dice, e si può spegnere.
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        dir.deleteRecursively()
        scenario!!.onActivity { it.model.setBase(78) }
        savedAll { it.toCopy }
        scenario!!.moveToState(Lifecycle.State.CREATED)
        savedAll { it.copyFailed }
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        tab("Dashboard")
        ui.onNodeWithText("Spegnila").performScrollTo(); shot("315-copia-errore")
        tap("Spegnila")
        savedAll { it.copyFolder == null }
        ui.waitForIdle()
        assertFalse(shown("La copia automatica non funziona"))
    }

    @Test fun copiaAccesaInImpostazioni() {
        start(old().copy(copyFolder = tree.toString(), copyPlace = "Documents/Imbusta", lastCopy = now - 9 * day, touched = null))
        tab("Impostazioni")
        ui.onNodeWithText("Una copia al giorno", substring = true).performScrollTo(); shot("318-copia-accesa-pulita")
        assertFalse(shown("Ricordami di esportare"))
        tap("Copia automatica")
        savedAll { it.copyFolder == null }
        ui.waitForIdle()
        assertTrue(shown("Ricordami di esportare") && shown("Copia automatica spenta"))
    }

    @Test fun ricominciandoDaCapoLeCopieRestano() {
        val dir = File(app.cacheDir, "copie2").apply { deleteRecursively(); mkdirs() }
        FolderProvider.offer(dir)
        start(old())
        scenario!!.onActivity { it.model.startCopies(tree.toString(), "Documents/Imbusta") }
        savedAll { it.lastCopy != null }
        val before = dir.listFiles()!!.single().readBytes()
        scenario!!.onActivity { it.model.startOver() }
        scenario!!.moveToState(Lifecycle.State.CREATED); Thread.sleep(300)
        assertArrayEquals(before, dir.listFiles()!!.single().readBytes())
    }

    @Test @Config(qualifiers = "it-w360dp-h640dp-xhdpi", fontScale = 1.5f) fun conSchermoPiccolo() {
        start(old())
        ui.onNodeWithText("Più tardi").performScrollTo(); shot("316-piccolo-copia")
        scenario!!.close(); store.latest = null
        start(old().copy(copyFolder = "content://x/tree/y", copyPlace = "Documents/Imbusta", lastCopy = now, touched = null))
        tab("Impostazioni")
        ui.onNodeWithText("Cambia").performScrollTo(); ui.onNodeWithText("Una copia al giorno", substring = true).performScrollTo(); shot("317-piccolo-accesa")
    }
}
