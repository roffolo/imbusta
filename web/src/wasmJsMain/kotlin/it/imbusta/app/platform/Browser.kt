@file:OptIn(ExperimentalWasmJsInterop::class)

package it.imbusta.app.platform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.await
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import org.khronos.webgl.toInt8Array
import kotlin.js.Promise

// I ponti verso telefono.js: lì ci sono i pezzi che in JavaScript si scrivono meglio.

private fun jsGive(names: JsArray<JsString>, all: JsArray<Int8Array>, mime: String): Promise<JsBoolean> = js("telefono.give(names, all, mime)")
private fun jsPick(many: Boolean, file: (String, Int8Array) -> Unit, done: (Boolean) -> Unit): Unit = js("telefono.pick(many, file, done)")
private fun jsLoad(url: String): Promise<Int8Array> = js("fetch(url).then((r) => r.arrayBuffer()).then((b) => new Int8Array(b))")
private fun jsOpen(url: String): Unit = js("{ window.open(url, '_blank', 'noopener'); }")
private fun jsCopyLink(done: (Boolean) -> Unit): Unit = js("telefono.copyLink(done)")
private fun jsOnBack(action: () -> Unit): Unit = js("window.addEventListener('popstate', () => action())")
private fun jsGuard(): Unit = js("{ if (!history.state || !history.state.dentro) history.pushState({ dentro: true }, ''); }")
private fun jsFit(changed: (Boolean) -> Unit): Unit = js("telefono.fit(changed)")
private fun jsVisible(changed: (Boolean) -> Unit): Unit = js("{ document.addEventListener('visibilitychange', () => changed(!document.hidden)); window.addEventListener('pagehide', () => changed(false)); }")
private fun jsIphone(): Boolean = js("telefono.iphone")
private fun jsInstalled(): Boolean = js("telefono.installed")
private fun jsInApp(): Boolean = js("telefono.inApp")

/** Dove sta girando la web app. */
val onIphone = jsIphone()
/** Aperta dall'icona sulla schermata Home. */
val installed = jsInstalled()
/** Nel browser di un'altra app, come Facebook. */
val inOtherApp = jsInApp()

internal suspend fun load(url: String): ByteArray = jsLoad(url).await<Int8Array>().toByteArray()

/** Sul telefono si apre il foglio Condividi, da cui "Salva su File"; sul computer il file si scarica. */
internal suspend fun giveFiles(files: List<Pair<String, ByteArray>>, mime: String): Boolean {
    val names = JsArray<JsString>()
    val all = JsArray<Int8Array>()
    files.forEachIndexed { i, (name, bytes) ->
        names[i] = name.toJsString()
        all[i] = bytes.toInt8Array()
    }
    return jsGive(names, all, mime).await<JsBoolean>().toBoolean()
}

/** Va chiamato mentre si tocca un bottone, altrimenti il browser non apre la scelta. [failed] = file illeggibile. */
internal fun pickFiles(many: Boolean, failed: () -> Unit, picked: (List<Pair<FileRef, String>>) -> Unit) {
    val files = ArrayList<Pair<FileRef, String>>()
    jsPick(many, { name, bytes -> files += FileRef(bytes.toByteArray()) to name }) { fine ->
        if (!fine) failed() else if (files.isNotEmpty()) picked(files)
    }
}

internal fun openPage(url: String) = jsOpen(url)
internal fun copyLink(done: (Boolean) -> Unit) = jsCopyLink(done)

/** [changed] riceve true tornando nell'app, false uscendo. */
internal fun onVisible(changed: (Boolean) -> Unit) = jsVisible(changed)

internal object Keyboard {
    var open by mutableStateOf(false)
        private set

    /** Tiene la pagina alta quanto la parte che si vede. */
    fun follow() = jsFit { open = it }
}

/** Il browser torna indietro di una pagina: se ne tiene sempre una finta davanti, finché c'è dove tornare. */
internal object BackHistory {
    private val actions = ArrayList<() -> Unit>()
    private var listening = false

    fun take(action: () -> Unit): () -> Unit {
        if (!listening) {
            listening = true
            jsOnBack {
                actions.lastOrNull()?.invoke()
                if (actions.isNotEmpty()) jsGuard()
            }
        }
        actions += action
        jsGuard()
        return action
    }

    fun release(action: () -> Unit) {
        actions -= action
    }
}
