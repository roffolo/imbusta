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

/** Gli attrezzi comuni alle prove delle schermate, che stanno in più classi per girare insieme. */
abstract class ScreenTest {
    @get:Rule val ui = createEmptyComposeRule()
    protected val app = ApplicationProvider.getApplicationContext<ImbustaApplication>()
    protected val store = app.store
    protected var scenario: ActivityScenario<MainActivity>? = null

    @After fun close() { scenario?.close() }

    protected fun start(data: AppData?) {
        data?.let(store::save)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        ui.waitForIdle()
    }

    protected fun waitFor(check: () -> Boolean) = ui.waitUntil(5_000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        check()
    }

    /** Il salvataggio è su un altro thread. */
    protected fun savedAll(check: (AppData) -> Boolean): AppData {
        waitFor { store.read()?.let(check) == true }
        return store.read()!!
    }

    /** Come [savedAll], senza le note su cosa resta da esportare: annullando, i dati tornano uguali e quelle no. */
    protected fun saved(check: (AppData) -> Boolean): AppData = savedAll { check(it.untracked()) }.untracked()
    private fun AppData.untracked() = copy(touched = null, toCopy = false)

    protected fun shot(name: String) {
        ui.waitForIdle()
        val file = File("build/schermate/$name.png").apply { parentFile!!.mkdirs() }
        val root = ui.onAllNodes(isRoot()).onLast().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest
        ui.runOnUiThread {
            val view = root.view.rootView
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(b))
            file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    protected fun tab(name: String) = ui.onNode(hasText(name) and hasRole(androidx.compose.ui.semantics.Role.Tab)).performClick()
    protected fun hasRole(role: androidx.compose.ui.semantics.Role) =
        SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, role)
    protected fun tap(text: String) = seek(text).onNodeWithText(text).performScrollToIfNeeded().performClick()

    /** Negli elenchi lunghi ciò che è fuori dallo schermo non esiste ancora: prima ci si arriva scorrendo. */
    protected fun seek(text: String) = ui.apply {
        if (!shown(text)) runCatching { onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text)) }
    }
    protected fun SemanticsNodeInteraction.performScrollToIfNeeded() = apply { runCatching { performScrollTo() } }
    protected fun field(label: String) = ui.onNode(hasContentDescription(label) and hasSetTextAction())
    protected fun shown(name: String, substring: Boolean = false) = ui.onAllNodesWithText(name, substring).fetchSemanticsNodes().isNotEmpty()
    protected fun icon(label: String) = ui.onNodeWithContentDescription(label).performScrollToIfNeeded().performClick()
}
