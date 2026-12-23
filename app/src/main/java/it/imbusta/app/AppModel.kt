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
    /** Con [simulate] si calcola solo il costo: niente nome e niente da salvare. */
    data class Edit(val from: Screen, val simulate: Boolean = false) : Screen
    /** I giochi già imbustati. */
    data object Collection : Screen
    data object Settings : Screen
    /** Le soglie formato per formato. */
    data object Limits : Screen
    /** I prezzi dei pack. */
    data object Prices : Screen
    /** Crea un formato, o modifica quello con questo [id]. */
    data class FormatForm(val from: Screen, val id: String? = null) : Screen
}

/** Il gioco che si sta scrivendo. Quantità null = formato scelto ma campo ancora vuoto. */
data class Draft(
    val id: String? = null, val name: String = "", val needs: Map<String, Int?> = emptyMap(),
    /** Marche scelte per formato (null = senza marca). Chi non c'è usa quella proposta. */
    val brands: Map<String, String?> = emptyMap(),
    /** Prezzi di un pack scritti qui, per formato e marca. */
    val prices: Map<Pair<String, String?>, Int> = emptyMap(),
) {
    /** La marca scelta o, se non si è scelto, quella con più sleeves disponibili. */
    fun brandFor(s: FormatStatus, available: Map<String?, Int>): String? =
        if (s.id in brands && brands[s.id] in available) brands[s.id] else s.lots.maxByOrNull { available[it.id] ?: 0 }?.id

    val total get() = needs.values.sumOf { it ?: 0 }
}

/** I prezzi cambiati in un gioco, in attesa di sapere se aggiornarli ovunque. [use] = lo si stava segnando come imbustato. */
data class PriceQuestion(val changes: List<PriceChange>, val use: Boolean)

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
    var collectionQuery by mutableStateOf("")
    var collectionSort by mutableStateOf(CollectionSort())
    var priceQuestion by mutableStateOf<PriceQuestion?>(null)
        private set

    /** Giochi della collezione da correggere dopo un cambio di prezzo, se l'utente vuole. */
    var collectionFixes by mutableStateOf(emptyList<CollectionFix>())
        private set

    /** I dati di quando si è aperta "Prezzi dei pack". */
    private var beforePrices: AppData? = null

    /** Dati letti da un file, in attesa di conferma. */
    var pendingImport by mutableStateOf<Incoming?>(null)
        private set

    /** Perché il file aggiunto a [pendingImport] non va bene. */
    var importProblem by mutableStateOf<String?>(null)
        private set

    init {
        val saved = store.load()
        if (saved == null) screen = Screen.Setup else data = saved.completeCollection()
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

    private fun update(changed: AppData, notify: Boolean = true) {
        val before = data
        // Creando, modificando o importando un formato l'ordine può cambiare: si rimette a posto qui, per tutte le schermate.
        val next = changed.copy(formats = changed.formats.bySize())
            // In "Prezzi dei pack" si salva a ogni cifra: la collezione aspetta che si esca, con il prezzo intero.
            .let { if (screen == Screen.Prices) it else it.completeCollection() }
        data = next
        store.latest = next
        // Un formato può sparire: filtri e gioco in corso non devono più nominarlo.
        val ids = next.formats.map { it.id }.toSet()
        if (!ids.containsAll(gameFormats)) gameFormats = gameFormats intersect ids
        if (!ids.containsAll(draft.needs.keys)) draft = draft.copy(needs = draft.needs.filterKeys { it in ids })
        saves.trySend(next)
        if (screen != Screen.Prices) askCollection(before)
        if (notify && next.notify) newlyLow(before, next).forEach { LowStockNotifier.show(getApplication(), it) }
    }

    private fun askCollection(before: AppData) {
        val fixes = data.collectionFixes(before)
        if (fixes.isNotEmpty()) collectionFixes = fixes
    }

    /** [correct] = i prezzi aggiunti dopo seguono quello nuovo, altrimenti restano com'erano. */
    fun answerCollection(correct: Boolean) {
        val fixes = collectionFixes
        collectionFixes = emptyList()
        if (!correct || fixes.isEmpty()) return
        val old = data.collection
        update(data.correctCollection(fixes), notify = false)
        message = Message(if (fixes.size == 1) "Corretto 1 gioco in Collezione" else "Corretti ${fixes.size} giochi in Collezione", undo = { it.copy(collection = old) })
    }

    // --- navigazione ---

    fun go(next: Screen) {
        val priced = screen == Screen.Prices
        screen = next
        if (priced) {
            update(data, notify = false)
            beforePrices?.let(::askCollection)
        }
        beforePrices = if (next == Screen.Prices) data else null
        message = null
        priceQuestion = null
    }

    fun openFormat(id: String) = go(Screen.Format(id, screen))

    /** true se c'era una schermata a cui tornare. */
    fun back(): Boolean {
        val previous = when (val s = screen) {
            is Screen.Format -> s.from
            is Screen.Edit -> s.from
            is Screen.FormatForm -> s.from
            Screen.Limits, Screen.Prices -> Screen.Settings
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
        collectionFixes = emptyList() // annullare non è cambiare un prezzo
        // Annullando la creazione di un formato, la sua scheda non esiste più.
        (screen as? Screen.Format)?.let { s -> if (data.formats.none { it.id == s.id }) screen = s.from }
        message = null
    }

    // --- sleeves ---

    fun finishSetup(values: Map<String, Int>) {
        update(data.setStock(values), notify = false)
        go(Screen.Dashboard)
    }

    private fun format(id: String) = data.formats.first { it.id == id }
    private fun brand(id: String, brand: String?) = format(id).brands.firstOrNull { it.id == brand }

    private fun changeStock(id: String, brand: String?, next: AppData, text: String) {
        val old = brand(id, brand)?.stock ?: format(id).stock
        val of = brand(id, brand)?.let { " ${it.name}" } ?: ""
        update(next)
        message = Message(text + of, undo = { it.setStock(id, old, brand) })
    }

    fun load(id: String, packs: Int, brand: String? = null) {
        if (packs > 0) changeStock(id, brand, data.addPacks(id, packs, brand), if (packs == 1) "Caricato 1 pack" else "Caricati $packs pack")
    }

    /** Sleeves aggiunte una per una, non a pack. */
    fun add(id: String, count: Int, brand: String? = null) {
        if (count > 0) changeStock(id, brand, data.addSleeves(id, count, brand), if (count == 1) "Caricata 1 sleeve" else "Caricate ${count.it()} sleeves")
    }

    fun take(id: String, count: Int, brand: String? = null) {
        if (count > 0) changeStock(id, brand, data.takeSleeves(id, count, brand), if (count == 1) "Scalata 1 sleeve" else "Scalate ${count.it()} sleeves")
    }

    fun correct(id: String, count: Int, brand: String? = null) =
        changeStock(id, brand, data.setStock(id, count, brand), if (brand == null) "Stock corretto a ${count.it()}" else "Corretto a ${count.it()} sleeves")

    // --- formati ---

    fun newFormat() = go(Screen.FormatForm(screen))

    fun createFormat(width: Double, height: Double, title: String, stock: Int, pack: Int, price: Int? = null) {
        val from = (screen as? Screen.FormatForm)?.from ?: return
        val before = data
        val format = data.formats.withId(sized("", width, height, title)).copy(stock = stock, pack = pack, price = price)
        update(data.copy(formats = data.formats + format), notify = false)
        if (from is Screen.Edit) {
            // Creato mentre si aggiungeva un gioco: si torna lì, con il formato già scelto.
            draft = draft.copy(needs = draft.needs + (format.id to null))
            go(from)
        } else go(Screen.Format(format.id, from))
        message = Message("${format.name} creato", undo = { _ -> before })
    }

    fun editFormat(id: String, width: Double, height: Double, title: String, pack: Int, price: Int? = null) {
        val before = data
        update(data.editFormat(id, width, height, title, pack).setPrice(id, null, price), notify = false)
        back()
        message = Message("Formato modificato", undo = { _ -> before })
    }

    fun removeFormat(id: String) {
        val before = data
        val name = format(id).name
        val from = (screen as? Screen.Format)?.from ?: Screen.Stock
        update(data.removeFormat(id), notify = false)
        go(from)
        message = Message("$name eliminato", undo = { _ -> before })
    }

    fun restoreDefaults() {
        val before = data
        val missing = data.missingDefaults()
        if (missing.isEmpty()) return
        update(data.restoreDefaults(), notify = false)
        message = Message(if (missing.size == 1) "${missing[0].name} ripristinato" else "${missing.size} formati ripristinati", undo = { _ -> before })
    }

    // --- marche ---

    /** null se si può salvare, altrimenti che cosa sistemare. */
    fun brandProblem(id: String, name: String, pack: Int?, except: String? = null): String? = when {
        name.isBlank() -> "Scrivi il nome della marca"
        pack == null || pack == 0 -> "Scrivi quante sleeves ha un pack"
        format(id).hasBrand(name, except) -> "Questa marca c'è già"
        else -> null
    }

    /** Restituisce l'id della marca nuova. */
    fun addBrand(id: String, name: String, pack: Int, stock: Int, takeLoose: Boolean, price: Int? = null): String {
        val before = data
        val brand = Brand(UUID.randomUUID().toString(), name.trim(), stock, pack, price)
        update(data.addBrand(id, brand, takeLoose), notify = false)
        message = Message("${brand.name} aggiunta", undo = { _ -> before })
        return brand.id
    }

    fun editBrand(id: String, brand: Brand) {
        val before = data
        update(data.editBrand(id, brand.copy(name = brand.name.trim())), notify = false)
        message = Message("Marca modificata", undo = { _ -> before })
    }

    fun removeBrand(id: String, brand: Brand, keep: Boolean = false) {
        val before = data
        update(data.removeBrand(id, brand.id, keep), notify = false)
        message = Message("${brand.name} eliminata", undo = { _ -> before })
    }

    // --- giochi ---

    /** Dalla scheda di un gioco si torna da dove la si era aperta. */
    private fun leaveGame() = go((screen as? Screen.Edit)?.from ?: Screen.Games)

    fun newGame() {
        draft = Draft()
        go(Screen.Edit(screen))
    }

    fun editGame(game: Game) {
        val used = data.formats.filter { it.id in game.needs }
        draft = Draft(
            game.id, game.name, game.needs, used.associate { it.id to game.brandIn(it) },
            used.mapNotNull { f -> game.prices[f.id]?.let { (f.id to game.brandIn(f)) to it } }.toMap(),
        )
        go(Screen.Edit(screen))
    }

    fun simulate() {
        draft = Draft()
        go(Screen.Edit(screen, simulate = true))
    }

    /** La simulazione diventa un gioco nuovo, a cui manca solo il nome. */
    fun simulationToGame() {
        val from = (screen as? Screen.Edit)?.from ?: return
        if (draft.total == 0) return say("Scegli un formato e scrivi quante sleeves servono")
        go(Screen.Edit(from))
        say("Scrivi il nome e salva il gioco")
    }

    /** Un prezzo uguale a quello delle impostazioni non è un prezzo suo. */
    fun setDraftPrice(formatId: String, brand: String?, price: Int) {
        val key = formatId to brand
        draft = draft.copy(prices = if (price == format(formatId).priceOf(brand)) draft.prices - key else draft.prices + (key to price))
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
        val needs = draft.needs.mapNotNull { (id, n) -> n?.takeIf { it > 0 }?.let { id to it } }.toMap()
        val brands = data.status().filter { it.id in needs }
            .mapNotNull { s -> draft.brandFor(s, s.availableFor(old))?.let { s.id to it } }.toMap()
        return Game(
            id = old?.id ?: UUID.randomUUID().toString(),
            name = draft.name.trim(),
            needs = needs,
            addedAt = old?.addedAt ?: System.currentTimeMillis(),
            brands = brands,
            prices = needs.keys.mapNotNull { id -> draft.prices[id to brands[id]]?.let { id to it } }.toMap(),
        )
    }

    /** true se bisogna prima chiedere che cosa fare dei prezzi cambiati. */
    private fun asksPrices(game: Game, use: Boolean): Boolean {
        val changes = if (data.costs) data.priceChanges(game) else emptyList()
        if (changes.isNotEmpty()) priceQuestion = PriceQuestion(changes, use)
        return changes.isNotEmpty()
    }

    fun closePriceQuestion() {
        priceQuestion = null
    }

    /** La risposta: [update] = cambia i prezzi nelle impostazioni, altrimenti valgono solo per il gioco. */
    fun answerPrices(update: Boolean) {
        val question = priceQuestion ?: return
        if (question.use) useDraft(update) else saveDraft(update)
    }

    /** Rimette i prezzi, anche della collezione, che il salvataggio di [game] può avere cambiato. */
    private fun restorePrices(game: Game): (AppData) -> AppData {
        val old = data.formats.filter { it.id in game.prices }.map { Triple(it.id, game.brandIn(it), it.priceOf(game.brandIn(it))) }
        val collection = data.collection
        return { d -> old.fold(d.copy(collection = collection)) { all, (id, brand, price) -> all.setPrice(id, brand, price) } }
    }

    private fun updatedText(update: Boolean?) = if (update != true) "" else if ((priceQuestion?.changes?.size ?: 0) > 1) ". Prezzi aggiornati" else ". Prezzo aggiornato"

    /** [updatePrices] null = se ci sono prezzi cambiati, chiede. */
    fun saveDraft(updatePrices: Boolean? = null) {
        draftProblem()?.let { return say(it) }
        val before = data.games.firstOrNull { it.id == draft.id }
        val game = draftGame()
        if (updatePrices == null && asksPrices(game, use = false)) return
        val prices = restorePrices(game)
        val more = updatedText(updatePrices)
        update(data.savePriced(game, updatePrices == true))
        leaveGame()
        message = if (before != null) {
            Message("Modifiche salvate$more", undo = { prices(it).saveGame(before) })
        } else {
            // Il gioco appena aggiunto si deve vedere.
            gameQuery = ""
            gameFormats = emptySet()
            Message("Sleeves riservate per ${game.name}$more", undo = { d -> prices(d).copy(games = d.games.filter { it.id != game.id }) })
        }
    }

    /** Già imbustato: salva (anche le modifiche in corso) e scala subito. */
    fun useDraft(updatePrices: Boolean? = null) {
        draftProblem()?.let { return say(it) }
        val game = draftGame()
        if (updatePrices == null && asksPrices(game, use = true)) return
        val prices = restorePrices(game)
        val more = updatedText(updatePrices)
        val before = data
        val swipe = UUID.randomUUID().toString()
        val next = data.savePriced(game, updatePrices == true).removeGame(game.id, used = true, swipeId = swipe)
        update(next)
        leaveGame()
        // Un gioco mai riservato, annullando, non deve comparire tra quelli da imbustare.
        val known = before.games.any { it.id == game.id }
        message = Message(usedText(game, swipe) + more, undo = { d ->
            val restored = prices(d.undoSwipe(swipe))
            if (known) restored else restored.copy(games = restored.games.filter { it.id != game.id })
        })
    }

    fun swipe(game: Game, used: Boolean) {
        val id = UUID.randomUUID().toString()
        update(data.removeGame(game.id, used, id))
        if (screen is Screen.Edit) leaveGame()
        message = Message(
            if (used) usedText(game, id) else "${game.name} eliminato, sleeves di nuovo libere",
            undo = { it.undoSwipe(id) },
        )
    }

    private fun usedText(game: Game, swipe: String): String {
        val cost = data.collection.firstOrNull { it.id == swipe }?.cost?.takeIf { data.costs && it.known > 0 }
        return "${game.name} imbustato, scalate ${game.total.it()} sleeves" + if (cost == null) "" else ". Costo: ${costText(cost)}"
    }

    fun undoSwipe(entry: SwipeEntry) {
        update(data.undoSwipe(entry.id), notify = false)
        message = Message("${entry.game.name} ripristinato")
    }

    // --- impostazioni ---

    fun setBase(value: Int) = update(data.copy(baseThreshold = value), notify = false)
    fun setCustomLimits(on: Boolean) = update(data.copy(customThresholds = on), notify = false)
    fun setLimit(id: String, value: Int?) = update(data.setThreshold(id, value), notify = false)
    fun setCosts(on: Boolean) = update(data.copy(costs = on), notify = false)
    fun setPrice(id: String, brand: String?, price: Int?) = update(data.setPrice(id, brand, price), notify = false)
    fun setBuyAtZero(on: Boolean) = update(data.copy(buyAtZero = on), notify = false)
    fun setNotify(on: Boolean) = update(data.copy(notify = on), notify = false)

    /** [create] prepara il documento in cui scrivere, dato il nome del file. */
    fun export(kind: FileKind, parts: Set<Part>, create: (String) -> Uri?) {
        val snapshot = data
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val files = withContext(Dispatchers.IO) {
                try {
                    val files = Transfer.encode(snapshot, kind, parts)
                    val done = files.all { (part, bytes) ->
                        val out = create(part.fileName(kind))?.let { resolver.openOutputStream(it, "wt") } ?: return@all false
                        out.use { it.write(bytes) }
                        true
                    }
                    if (done) files.size else 0
                } catch (_: IOException) {
                    0
                } catch (_: SecurityException) {
                    0
                } catch (_: IllegalArgumentException) { // la cartella non c'è più
                    0
                }
            }
            if (files > 0 && Part.DATA in parts) update(data.copy(lastExport = System.currentTimeMillis()), notify = false)
            say(
                when (files) {
                    0 -> "Esportazione non riuscita: scegli un'altra cartella"
                    1 -> "File esportato"
                    else -> "$files file esportati"
                },
            )
        }
    }

    private suspend fun read(files: List<Pair<Uri, String>>): Result<Incoming> {
        val formats = data.formats
        return withContext(Dispatchers.IO) {
            runCatching {
                files.map { (uri, name) ->
                    val input = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?: throw TransferException("Non riesco ad aprire il file.")
                    val bytes = input.use { it.readAtMost(MAX_FILE) }
                        ?: throw TransferException("Il file è troppo grande.")
                    Transfer.decode(bytes, formats).named(name)
                }.reduce(Incoming::plus)
            }
        }
    }

    private fun why(e: Throwable) = (e as? TransferException)?.message ?: "Non riesco a leggere il file."

    fun readImport(files: List<Pair<Uri, String>>) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            importProblem = null
            read(files).onSuccess { pendingImport = it }.onFailure { say(why(it)) }
        }
    }

    /** Aggiunge le opzioni a un'importazione che non le ha. */
    fun addOptions(file: Pair<Uri, String>) {
        viewModelScope.launch {
            val result = read(listOf(file))
            val pending = pendingImport ?: return@launch
            val options = result.getOrNull()?.options
            importProblem = result.exceptionOrNull()?.let(::why) ?: if (options == null) "In questo file non ci sono le opzioni." else null
            if (options != null) pendingImport = pending.copy(options = options, files = pending.files + (Part.OPTIONS to file.second))
        }
    }

    fun cancelImport() {
        pendingImport = null
        importProblem = null
    }

    /** true se il file accende gli avvisi ma manca ancora il permesso di Android: restano spenti finché non arriva. */
    fun confirmImport(): Boolean {
        val incoming = pendingImport ?: return false
        cancelImport()
        val before = data
        val firstRun = screen == Screen.Setup
        val next = incoming.applyTo(before)
        val ask = incoming.options?.notify == true && !LowStockNotifier.allowed(getApplication())
        update(if (ask) next.copy(notify = false) else next, notify = false)
        collectionFixes = emptyList() // i prezzi vengono dal file, non da una correzione
        if (firstRun) go(Screen.Dashboard)
        message = Message("Dati importati", undo = if (firstRun) null else { _ -> before })
        return ask
    }

    /** Il permesso per gli avvisi importati non è arrivato. */
    fun importedWithoutNotify() {
        message = Message("Dati importati. Gli avvisi restano spenti", undo = message?.undo)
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

/** "4,56 €", "almeno 4,20 €" se manca qualche prezzo. */
fun costText(cost: Cost) = when {
    cost.known == 0 && cost.lines > 0 -> "manca il prezzo"
    cost.complete -> euro(cost.total)
    else -> "almeno ${euro(cost.total)}"
}

/** 1793 -> "1.793", -36 -> "−36" */
fun Int.it(): String {
    val digits = kotlin.math.abs(this).toString().reversed().chunked(3).joinToString(".").reversed()
    return if (this < 0) "−$digits" else digits
}
