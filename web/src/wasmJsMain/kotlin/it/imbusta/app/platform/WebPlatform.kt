@file:OptIn(ExperimentalWasmJsInterop::class)

package it.imbusta.app.platform

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import it.imbusta.app.data.FormatStatus
import it.imbusta.app.data.Store
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlin.math.roundToLong
import kotlin.random.Random

// Il gemello di platform/Platform.kt dell'app Android: gli stessi nomi, fatti con quello che offre il browser.

const val WEB = true
const val DONATIONS = true

class App { val store = Store() }

/** Un file scelto, già letto. */
class FileRef(val bytes: ByteArray)

/** Il browser conosce solo l'ora di qui. */
object Zone

class DiskException : Exception()

private fun jsNow(): Double = js("Date.now()")
private fun jsTick(): Double = js("performance.now()")

fun now(): Long = jsNow().toLong()
fun tick(): Long = (jsTick() * 1000).toLong()
fun newId(): String {
    val hex = Random.nextBytes(16).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    return listOf(hex.substring(0, 8), hex.substring(8, 12), hex.substring(12, 16), hex.substring(16, 20), hex.substring(20)).joinToString("-")
}

// --- date e ordine alfabetico ---

fun localZone() = Zone

private fun jsStamp(time: Double): String =
    js("{ const d = new Date(time), p = (n) => String(n).padStart(2, '0'); return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate()) + ' ' + p(d.getHours()) + ':' + p(d.getMinutes()) + ':' + p(d.getSeconds()); }")
private fun jsDate(time: Double, year: Boolean): String =
    js("new Intl.DateTimeFormat('it-IT', year ? { day: 'numeric', month: 'short', year: 'numeric' } : { day: 'numeric', month: 'short' }).format(new Date(time))")
/** NaN se il giorno non esiste. */
private fun jsTime(y: Int, m: Int, d: Int, h: Int, min: Int, s: Int): Double =
    js("{ const t = new Date(y, m - 1, d, h, min, s); return t.getMonth() === m - 1 && t.getDate() === d && h < 24 && min < 60 && s < 60 ? t.getTime() : NaN; }")

fun stampOf(time: Long, zone: Zone): String = jsStamp(time.toDouble())
fun today(): String = stampOf(now(), Zone).take(10)
fun shortDate(time: Long): String = jsDate(time.toDouble(), false)
fun dayAndTime(time: Long): String =
    (if (stampOf(time, Zone).take(10) == today()) "oggi" else shortDate(time)) + " alle " + stampOf(time, Zone).substring(11, 16)
fun longDate(time: Long): String = jsDate(time.toDouble(), true)

/** I giorni di Excel, contati dal 30 dicembre 1899. */
fun excelTime(days: Double, zone: Zone): Long {
    val seconds = (days * 86_400).roundToLong()
    val inDay = (seconds % 86_400).toInt()
    // Il giorno si sposta con il mese 1: il browser fa da sé il resto del calendario.
    return jsExcel((seconds / 86_400).toInt(), inDay / 3600, inDay / 60 % 60, inDay % 60).toLong()
}

private fun jsExcel(days: Int, h: Int, min: Int, s: Int): Double = js("new Date(1899, 11, 30 + days, h, min, s).getTime()")

private val isoTime = Regex("""(\d{4})-(\d{2})-(\d{2})(?: (\d{1,2}):(\d{2})(?::(\d{2}))?)?""")
private val italianTime = Regex("""(\d{1,2})/(\d{1,2})/(\d{4})(?: (\d{1,2}):(\d{2})(?::(\d{2}))?)?""")

fun parseTime(text: String, zone: Zone): Long? {
    val iso = isoTime.matchEntire(text)
    val n = (iso ?: italianTime.matchEntire(text) ?: return null).groupValues.drop(1).map { it.toIntOrNull() ?: 0 }
    val time = if (iso != null) jsTime(n[0], n[1], n[2], n[3], n[4], n[5]) else jsTime(n[2], n[1], n[0], n[3], n[4], n[5])
    return if (time.isNaN()) null else time.toLong()
}

private fun jsCompare(a: String, b: String): Int = js("a.localeCompare(b, 'it')")

fun italianOrder(): Comparator<String> = Comparator { a, b -> jsCompare(a, b) }

fun withoutAccents(text: String): String = js("text.normalize('NFD').replace(/\\p{Mn}+/gu, '')")

// --- schermo ---

/** Caricato prima di mostrare l'app. */
internal var archivoBytes = ByteArray(0)

@OptIn(ExperimentalTextApi::class)
fun archivoFont(weight: Int, width: Int): Font = androidx.compose.ui.text.platform.Font(
    "archivo-$weight-$width", { archivoBytes }, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width.toFloat())),
)

fun animationsOn(): Boolean = !window.matchMedia("(prefers-reduced-motion: reduce)").matches

/** La tastiera copre la pagina senza dirlo a Compose: si guarda quanto resta visibile. */
@Composable
fun keyboardOpen(): Boolean = Keyboard.open

/** Il gesto e il tasto "indietro" del browser tornano alla schermata di prima, non alla pagina di prima. */
@Composable
fun BackAction(enabled: Boolean, action: () -> Unit) {
    val latest by rememberUpdatedState(action)
    DisposableEffect(enabled) {
        val mine = if (enabled) BackHistory.take { latest() } else null
        onDispose { mine?.let(BackHistory::release) }
    }
}

@Composable
fun PhoneSection() = it.imbusta.app.web.PhoneSection()

@Composable
fun StartNote() = it.imbusta.app.web.StartNote()

// --- salvataggio, file e avvisi ---

const val EXPORT_FAILED = "Esportazione annullata"

/** La parte di AppModel che parla con il browser. */
abstract class PlatformModel(app: App) {
    protected val store = app.store
    protected val scope: CoroutineScope = MainScope()
    protected val disk: CoroutineDispatcher = Dispatchers.Default

    protected open fun onCleared() {}

    // Gli avvisi a app chiusa avrebbero bisogno di un server.
    protected fun mayNotify() = false
    protected fun notifyLow(status: FormatStatus) {}
    protected fun clearNotices() {}

    protected suspend fun saveFiles(files: List<Pair<String, ByteArray>>, mime: String, create: (String) -> FileRef?): Boolean = giveFiles(files, mime)

    // Un browser non può scrivere da solo in una cartella: le copie automatiche sono solo su Android.
    protected suspend fun saveCopy(folder: String, bytes: ByteArray): Boolean = false
    protected fun leaveFolder(folder: String) {}

    protected suspend fun readFile(file: FileRef, limit: Int): ByteArray? = file.bytes.takeIf { it.size <= limit }
}
