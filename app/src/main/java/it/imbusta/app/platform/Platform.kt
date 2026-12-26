package it.imbusta.app.platform

import android.animation.ValueAnimator
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.imbusta.app.BuildConfig
import it.imbusta.app.ImbustaApplication
import it.imbusta.app.LowStockNotifier
import it.imbusta.app.R
import it.imbusta.app.data.FileKind
import it.imbusta.app.data.FormatStatus
import it.imbusta.app.data.copyFile
import it.imbusta.app.data.oldCopies
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.Collator
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Date
import java.util.Locale
import java.util.UUID

// Tutto quello che l'app chiede al telefono. La web app ha un file gemello, con gli stessi nomi, in web/src.

const val WEB = false
val DONATIONS = BuildConfig.DONATIONS

typealias App = Application
typealias FileRef = Uri
typealias Zone = ZoneId
typealias DiskException = IOException

fun now(): Long = System.currentTimeMillis()
fun tick(): Long = System.nanoTime()
fun newId(): String = UUID.randomUUID().toString()

// --- date e ordine alfabetico ---

fun localZone(): Zone = ZoneId.systemDefault()
/** 2026-12-22 */
fun today(): String = LocalDate.now().toString()
/** 4 dic */
fun shortDate(time: Long): String = SimpleDateFormat("d MMM", Locale.ITALIAN).format(Date(time))
/** "oggi alle 21:14", "4 dic alle 21:14" */
fun dayAndTime(time: Long): String =
    (if (stampOf(time, localZone()).take(10) == today()) "oggi" else shortDate(time)) + " alle " + stampOf(time, localZone()).substring(11, 16)
/** 4 dic 2026 */
fun longDate(time: Long): String = SimpleDateFormat("d MMM yyyy", Locale.ITALIAN).format(Date(time))

private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

/** 2026-12-22 09:05:00, come si scrive nei file. */
fun stampOf(time: Long, zone: Zone): String = stamp.format(Instant.ofEpochMilli(time).atZone(zone))

/** I giorni di Excel, contati dal 30 dicembre 1899. */
fun excelTime(days: Double, zone: Zone): Long =
    LocalDate.of(1899, 12, 30).atStartOfDay().plusSeconds(Math.round(days * 86_400)).atZone(zone).toInstant().toEpochMilli()

/** Una data scritta come nei file di Imbusta o come la riscrive Excel in italiano. */
fun parseTime(text: String, zone: Zone): Long? {
    for (pattern in listOf("yyyy-MM-dd H:mm:ss", "yyyy-MM-dd H:mm", "d/M/yyyy H:mm:ss", "d/M/yyyy H:mm")) try {
        return LocalDateTime.parse(text, DateTimeFormatter.ofPattern(pattern)).atZone(zone).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
    }
    for (pattern in listOf("yyyy-MM-dd", "d/M/yyyy")) try {
        return LocalDate.parse(text, DateTimeFormatter.ofPattern(pattern)).atStartOfDay(zone).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
    }
    return null
}

fun italianOrder(): Comparator<String> = Collator.getInstance(Locale.ITALIAN).let { c -> Comparator { a, b -> c.compare(a, b) } }

fun withoutAccents(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

// --- schermo ---

@OptIn(ExperimentalTextApi::class)
fun archivoFont(weight: Int, width: Int): Font = Font(
    R.font.archivo, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width.toFloat())),
)

fun animationsOn(): Boolean = ValueAnimator.areAnimatorsEnabled()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun keyboardOpen(): Boolean = WindowInsets.isImeVisible

@Composable
fun BackAction(enabled: Boolean, action: () -> Unit) = androidx.activity.compose.BackHandler(enabled, action)

/** In Impostazioni la web app dice se è già sull'iPhone. */
@Composable
fun PhoneSection() {}

/** Al primo avvio la web app dice che si è aperta dalla sua icona. */
@Composable
fun StartNote() {}

// --- salvataggio, file e avvisi ---

const val EXPORT_FAILED = "Esportazione non riuscita: scegli un'altra cartella"

/** La parte di AppModel che parla con il telefono. */
abstract class PlatformModel(app: App) : AndroidViewModel(app) {
    protected val store = (app as ImbustaApplication).store
    protected val scope get() = viewModelScope
    protected val disk: CoroutineDispatcher = Dispatchers.IO

    protected fun mayNotify() = LowStockNotifier.allowed(getApplication())
    protected fun notifyLow(status: FormatStatus) = LowStockNotifier.show(getApplication(), status)
    protected fun clearNotices() = LowStockNotifier.clear(getApplication())

    /** Scrive tutti i file; [create] prepara ognuno, dato il nome. false se qualcosa non va. */
    protected suspend fun saveFiles(files: List<Pair<String, ByteArray>>, mime: String, create: (String) -> FileRef?): Boolean = try {
        val resolver = getApplication<Application>().contentResolver
        files.all { (name, bytes) ->
            val out = create(name)?.let { resolver.openOutputStream(it, "wt") } ?: return@all false
            out.use { it.write(bytes) }
            true
        }
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) { // la cartella non c'è più
        false
    }

    /** Scrive la copia di oggi nella cartella e toglie le più vecchie. false se la cartella non c'è più o non si può scrivere. */
    protected suspend fun saveCopy(folder: String, bytes: ByteArray): Boolean = try {
        val resolver = getApplication<Application>().contentResolver
        val tree = Uri.parse(folder)
        val root = DocumentsContract.getTreeDocumentId(tree)
        val files = HashMap<String, Uri>()
        resolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, root),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null,
        )?.use { while (it.moveToNext()) files[it.getString(1) ?: continue] = DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0)) } ?: throw IOException()
        val name = copyFile(today())
        val file = files[name] ?: DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, root), FileKind.EXCEL.mime, name) ?: throw IOException()
        (resolver.openOutputStream(file, "wt") ?: throw IOException()).use { it.write(bytes) }
        // La copia nuova c'è: se una vecchia non si riesce a togliere, pazienza.
        oldCopies((files.keys + name).toList()).forEach { old -> files[old]?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } } }
        true
    } catch (_: Exception) { // ogni gestore di file ha i suoi errori
        false
    }

    /** Non si scriverà più in quella cartella: si rende il permesso ad Android. */
    protected fun leaveFolder(folder: String) {
        runCatching {
            getApplication<Application>().contentResolver.releasePersistableUriPermission(Uri.parse(folder), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
    }

    /** null se il file supera [limit]. */
    protected suspend fun readFile(file: FileRef, limit: Int): ByteArray? {
        val input = getApplication<Application>().contentResolver.openInputStream(file) ?: throw IOException()
        return input.use {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > limit) return null
            }
            out.toByteArray()
        }
    }
}
