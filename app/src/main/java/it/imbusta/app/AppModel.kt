package it.imbusta.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.imbusta.app.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

sealed interface Screen {
    data object Setup : Screen
    data object Dashboard : Screen
    data object Stock : Screen
    data class Format(val id: String, val from: Screen) : Screen
    data object Games : Screen
    data class Edit(val from: Screen) : Screen
    data object Settings : Screen
}

/** Il gioco che si sta scrivendo. Quantità null = formato scelto ma campo ancora vuoto. */
data class Draft(val id: String? = null, val name: String = "", val needs: Map<String, Int?> = emptyMap()) {
    val total get() = needs.values.sumOf { it ?: 0 }
}

data class Message(val text: String, val undo: ((AppData) -> AppData)? = null, val key: Long = System.nanoTime())

class AppModel(app: Application) : AndroidViewModel(app) {
    private val store = (app as ImbustaApplication).store
    private val saves = Channel<AppData>(Channel.CONFLATED)

    var data by mutableStateOf(AppData())
        private set
    var screen by mutableStateOf<Screen>(Screen.Dashboard)
        private set
    var message by mutableStateOf<Message?>(null)
        private set
    var draft by mutableStateOf(Draft())
        private set
    var stockQuery by mutableStateOf("")
    var stockFilters by mutableStateOf(emptySet<StockFilter>())
    var gameQuery by mutableStateOf("")
    var gameFormats by mutableStateOf(emptySet<String>())
    var sort by mutableStateOf(Sort())

    /** Dati letti da un file, in attesa di conferma. */
    var pendingImport by mutableStateOf<Pair<String, Imported>?>(null)
        private set

    init {
        val saved = store.load()
        if (saved == null) screen = Screen.Setup else data = saved
        // Fuori da viewModelScope: chiudendo l'app l'ultimo salvataggio deve comunque finire.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (next in saves) {
                try {
                    store.save(next)
                } catch (_: IOException) {
                    withContext(Dispatchers.Main) { message = Message("Salvataggio non riuscito: libera spazio sul telefono") }
                }
            }
        }
    }

    override fun onCleared() {
        saves.close()
    }

    private fun update(next: AppData, notify: Boolean = true) {
        val before = data
        data = next
        store.latest = next
        saves.trySend(next)
        if (notify && next.notify) newlyLow(before, next).forEach { LowStockNotifier.show(getApplication(), it) }
    }

    // --- navigazione ---

    fun go(next: Screen) {
        screen = next
        message = null
    }

    fun openFormat(id: String) = go(Screen.Format(id, screen))

    /** true se c'era una schermata a cui tornare. */
    fun back(): Boolean {
        val previous = when (val s = screen) {
            is Screen.Format -> s.from
            is Screen.Edit -> s.from
            Screen.Dashboard, Screen.Setup -> return false
            else -> Screen.Dashboard
        }
        go(previous)
        return true
    }

    fun say(text: String) {
        message = Message(text)
    }

    fun dismiss(shown: Message) {
        if (message == shown) message = null
    }

    fun undo(shown: Message) {
        val action = shown.undo ?: return
        update(action(data), notify = false)
        message = null
    }

    // --- sleeves ---

    fun finishSetup(values: Map<String, Int>) {
        update(data.setStock(values), notify = false)
        go(Screen.Dashboard)
    }

    private fun changeStock(id: String, next: AppData, text: String) {
        val old = data.formats.first { it.id == id }.stock
        update(next)
        message = Message(text, undo = { it.setStock(mapOf(id to old)) })
    }

    fun load(id: String, packs: Int) {
        if (packs > 0) changeStock(id, data.addPacks(id, packs), if (packs == 1) "Caricato 1 pack" else "Caricati $packs pack")
    }

    fun take(id: String, count: Int) {
        if (count > 0) changeStock(id, data.takeSleeves(id, count), if (count == 1) "Scalata 1 sleeve" else "Scalate ${count.it()} sleeves")
    }

    fun correct(id: String, count: Int) = changeStock(id, data.setStock(mapOf(id to count)), "Stock corretto a ${count.it()}")

    // --- giochi ---

    /** Dalla scheda di un gioco si torna da dove la si era aperta. */
    private fun leaveGame() = go((screen as? Screen.Edit)?.from ?: Screen.Games)

    fun newGame() {
        draft = Draft()
        go(Screen.Edit(screen))
    }

    fun editGame(game: Game) {
        draft = Draft(game.id, game.name, game.needs)
        go(Screen.Edit(screen))
    }

    fun changeDraft(next: Draft) {
        draft = next
    }

    private fun draftProblem(): String? = when {
        draft.name.isBlank() -> "Scrivi il nome del gioco"
        draft.total == 0 -> "Scegli un formato e scrivi quante sleeves servono"
        else -> null
    }

    private fun draftGame(): Game {
        val old = data.games.firstOrNull { it.id == draft.id }
        return Game(
            id = old?.id ?: UUID.randomUUID().toString(),
            name = draft.name.trim(),
            needs = draft.needs.mapNotNull { (id, n) -> n?.takeIf { it > 0 }?.let { id to it } }.toMap(),
            addedAt = old?.addedAt ?: System.currentTimeMillis(),
        )
    }

    fun saveDraft() {
        draftProblem()?.let { return say(it) }
        val before = data.games.firstOrNull { it.id == draft.id }
        val game = draftGame()
        update(data.saveGame(game))
        leaveGame()
        message = if (before != null) {
            Message("Modifiche salvate", undo = { it.saveGame(before) })
        } else {
            // Il gioco appena aggiunto si deve vedere.
            gameQuery = ""
            gameFormats = emptySet()
            Message("Sleeves riservate per ${game.name}", undo = { d -> d.copy(games = d.games.filter { it.id != game.id }) })
        }
    }

    /** Già imbustato: salva (anche le modifiche in corso) e scala subito. */
    fun useDraft() {
        draftProblem()?.let { return say(it) }
        val game = draftGame()
        val before = data
        val swipe = UUID.randomUUID().toString()
        val next = data.saveGame(game).removeGame(game.id, used = true, swipeId = swipe)
        update(next)
        leaveGame()
        // Un gioco mai riservato, annullando, non deve comparire tra quelli da imbustare.
        val known = before.games.any { it.id == game.id }
        message = Message(usedText(game), undo = { d ->
            val restored = d.undoSwipe(swipe)
            if (known) restored else restored.copy(games = restored.games.filter { it.id != game.id })
        })
    }

    fun swipe(game: Game, used: Boolean) {
        val id = UUID.randomUUID().toString()
        update(data.removeGame(game.id, used, id))
        if (screen is Screen.Edit) leaveGame()
        message = Message(
            if (used) usedText(game) else "${game.name} eliminato, sleeves di nuovo libere",
            undo = { it.undoSwipe(id) },
        )
    }

    private fun usedText(game: Game) = "${game.name} imbustato, scalate ${game.total.it()} sleeves"

    fun undoSwipe(entry: SwipeEntry) {
        update(data.undoSwipe(entry.id), notify = false)
        message = Message("${entry.game.name} ripristinato")
    }

    // --- impostazioni ---

    fun setBase(value: Int) = update(data.copy(baseThreshold = value), notify = false)
    fun setLimit(id: String, value: Int?) = update(data.setThreshold(id, value), notify = false)
    fun setNotify(on: Boolean) = update(data.copy(notify = on), notify = false)

    fun export(uri: Uri, kind: FileKind) {
        val snapshot = data
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                        ?: return@withContext false
                    out.use { it.write(Transfer.encode(snapshot, kind)) }
                    true
                } catch (_: IOException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            }
            if (ok) update(data.copy(lastExport = System.currentTimeMillis()), notify = false)
            say(if (ok) "File esportato" else "Esportazione non riuscita: scegli un'altra cartella")
        }
    }

    fun readImport(uri: Uri, name: String) {
        val formats = data.formats
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val input = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?: throw TransferException("Non riesco ad aprire il file.")
                    val bytes = input.use { it.readAtMost(MAX_FILE) }
                        ?: throw TransferException("Il file è troppo grande.")
                    Transfer.decode(bytes, formats)
                }
            }
            result.onSuccess { pendingImport = name to it }
                .onFailure { say((it as? TransferException)?.message ?: "Non riesco a leggere il file.") }
        }
    }

    fun cancelImport() {
        pendingImport = null
    }

    fun confirmImport() {
        val (_, incoming) = pendingImport ?: return
        pendingImport = null
        val before = data
        val firstRun = screen == Screen.Setup
        update(incoming.applyTo(before), notify = false)
        if (firstRun) go(Screen.Dashboard)
        message = Message("Dati importati", undo = if (firstRun) null else { _ -> before })
    }

    private companion object {
        const val MAX_FILE = 5_000_000
    }
}

private fun java.io.InputStream.readAtMost(limit: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        out.write(buffer, 0, n)
        if (out.size() > limit) return null
    }
}

/** 1793 -> "1.793", -36 -> "−36" */
fun Int.it(): String {
    val digits = kotlin.math.abs(this).toString().reversed().chunked(3).joinToString(".").reversed()
    return if (this < 0) "−$digits" else digits
}
