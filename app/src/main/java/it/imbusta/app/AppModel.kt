package it.imbusta.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import it.imbusta.app.data.*
import it.imbusta.app.platform.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** Le schermate del primo avvio, senza barra in basso. */
val Screen.starting get() = this == Screen.Setup || this == Screen.Bgg(first = true) || this == Screen.BggGuide(first = true) || this == Screen.BggChoice(first = true) || this is Screen.StartCosts || this is Screen.StartSwipe

@Serializable
sealed interface Screen {
    /** Primo avvio, passo 1: il file del magazzino. Non si salva niente finché non si apre l'app. */
    @Serializable
    data object Setup : Screen
    /** Il file di BoardGameGeek: passo 2 del primo avvio se [first], altrimenti da Impostazioni. */
    @Serializable
    data class Bgg(val first: Boolean) : Screen
    /** Come esportare il file dal sito. */
    @Serializable
    data class BggGuide(val first: Boolean) : Screen
    /** Quali giochi del file aggiungere, e dove. */
    @Serializable
    data class BggChoice(val first: Boolean) : Screen
    /** Passo 3 del primo avvio: calcolare i costi? Con [chosen] si arriva dalla scelta dei giochi, altrimenti si è saltata. */
    @Serializable
    data class StartCosts(val chosen: Boolean) : Screen
    /** L'ultimo passo del primo avvio: segnare i giochi con lo swipe o aprendoli? [chosen] come in [StartCosts]. */
    @Serializable
    data class StartSwipe(val chosen: Boolean) : Screen
    /** Le sleeves in casa, formato per formato. */
    @Serializable
    data object Counts : Screen
    @Serializable
    data object Dashboard : Screen
    @Serializable
    data object Stock : Screen
    @Serializable
    data class Format(val id: String, val from: Screen) : Screen
    @Serializable
    data object Games : Screen
    /** Con [simulate] si calcola solo il costo: niente nome e niente da salvare. */
    @Serializable
    data class Edit(
        val from: Screen, val simulate: Boolean = false,
        /** I giochi da completare uno dopo l'altro (id), quando si parte dalla dashboard. */
        val queue: List<String> = emptyList(),
        /** Il gioco è già imbustato: va dritto in collezione, senza riservare né scalare. */
        val owned: Boolean = false,
    ) : Screen
    /** I giochi già imbustati. */
    @Serializable
    data object Collection : Screen
    /** Corregge il gioco della collezione con questo [id]. */
    @Serializable
    data class Sleeved(val id: String) : Screen
    @Serializable
    data object Settings : Screen
    /** Le soglie formato per formato. */
    @Serializable
    data object Limits : Screen
    /** I prezzi dei pack. */
    @Serializable
    data object Prices : Screen
    /** Crea un formato, o modifica quello con questo [id]. */
    @Serializable
    data class FormatForm(val from: Screen, val id: String? = null) : Screen
}

/** Il gioco che si sta scrivendo. Quantità null = formato scelto ma campo ancora vuoto. */
@Serializable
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

/**
 * Ciò che si stava facendo quando si è usciti dall'app, magari per andare nel browser: se intanto Android la chiude,
 * si riparte da qui. Ci sono il primo avvio, la scelta dei giochi BGG e il gioco che si sta scrivendo.
 */
@Serializable
data class Session(
    val screen: Screen, val draft: Draft = Draft(), val incoming: Incoming? = null,
    val bgg: BggFile? = null, val places: Map<String, BggPlace> = emptyMap(), val different: Set<String> = emptySet(),
    val sleeved: SleevedGame? = null, val costs: Boolean = true, val price: Int? = null, val swipe: Boolean = true,
)

data class Message(val text: String, val undo: ((AppData) -> AppData)? = null, val key: Long = tick())

class AppModel(app: App) : PlatformModel(app) {
    /** null = cancella tutto. Conta solo l'ultimo: un salvataggio in attesa non può tornare dopo una cancellazione. */
    private val saves = Channel<AppData?>(Channel.CONFLATED)

    /** Cambia ricominciando da capo: chi aveva iniziato prima non deve più scrivere. */
    private var round = 0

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

    /** Senza calcolatore l'ordine per prezzo non c'è: se era scelto, si torna a quello di inserimento. */
    val gameSort get() = if (!data.costs && sort.key == SortKey.PRICE) Sort() else sort
    var collectionQuery by mutableStateOf("")
    var collectionSort by mutableStateOf(CollectionSort())
    /** Il gioco della collezione che si sta correggendo, con le modifiche. Zero sleeves = quantità ancora da scrivere. */
    var sleeved by mutableStateOf<SleevedGame?>(null)
        private set

    /** Giochi della collezione da correggere dopo un cambio di prezzo, se l'utente vuole. */
    var collectionFixes by mutableStateOf(emptyList<CollectionFix>())
        private set

    /** I dati di quando si è aperta "Prezzi dei pack". */
    private var beforePrices: AppData? = null

    /** La dashboard mostra i giochi da completare invece delle sleeves. */
    var showBare by mutableStateOf(false)

    /** Solo con la dashboard dettagliata. Riaprendo l'app si riparte dalle libere, da cui dipendono i colori. */
    var cardCount by mutableStateOf(CardCount.FREE)

    /** Il file di BoardGameGeek che si sta guardando. */
    var bgg by mutableStateOf<BggFile?>(null)
        private set
    var bggPlaces by mutableStateOf(emptyMap<String, BggPlace>())
    /** Giochi che sembravano già in Imbusta ma sono altri: l'ha detto chi usa l'app. */
    var bggDifferent by mutableStateOf(emptySet<String>())
    var bggQuery by mutableStateOf("")
    var bggProblem by mutableStateOf<String?>(null)
        private set

    /** Dati letti da un file, in attesa di conferma. Al primo avvio restano qui fino all'ultimo passo. */
    var pendingImport by mutableStateOf<Incoming?>(null)
        private set

    /** Perché il file aggiunto a [pendingImport] non va bene. */
    var importProblem by mutableStateOf<String?>(null)
        private set

    /** Le risposte degli ultimi passi del primo avvio. Il prezzo è quello generale di un pack. */
    var startCosts by mutableStateOf(true)
    var startPrice by mutableStateOf<Int?>(null)
    var startSwipe by mutableStateOf(true)

    /** Il file delle opzioni può rispondere già a queste domande. */
    private val knowsCosts get() = pendingImport?.options?.costs != null
    private val knowsSwipe get() = pendingImport?.options?.swipe != null

    /** I passi del primo avvio. */
    val startSteps get() = 2 + (if (knowsCosts) 0 else 1) + if (knowsSwipe) 0 else 1

    init {
        val saved = store.load()
        if (saved == null) {
            screen = Screen.Setup
            data = AppData(greyUnused = true, customPrices = false)
        } else data = saved.completeCollection()
        store.takeSession()?.let(::resume)
        // Fuori da viewModelScope: chiudendo l'app l'ultimo salvataggio deve comunque finire.
        CoroutineScope(SupervisorJob() + disk).launch {
            for (next in saves) {
                try {
                    if (next == null) store.erase() else store.save(next)
                } catch (_: DiskException) {
                    withContext(Dispatchers.Main) { message = Message("Salvataggio non riuscito: libera spazio sul telefono") }
                }
            }
        }
    }

    /** Il gioco che si sta scrivendo, anche mentre si crea un formato per lui. */
    private val editing get() = screen as? Screen.Edit ?: (screen as? Screen.FormatForm)?.from as? Screen.Edit

    /** Si esce dall'app: mette da parte ciò che non è ancora salvato. */
    fun keepSession() {
        val edit = editing
        val now = screen
        store.keepSession(
            when {
                now.starting || now is Screen.BggChoice || now is Screen.BggGuide -> Session(now, incoming = pendingImport, bgg = bgg, places = bggPlaces, different = bggDifferent, costs = startCosts, price = startPrice, swipe = startSwipe)
                edit != null && draftChanged() -> Session(edit, draft)
                now is Screen.Sleeved && sleevedChanged() -> Session(now, sleeved = sleeved)
                else -> null
            },
        )
    }

    /** L'app è di nuovo aperta e ha ancora tutto in memoria. */
    fun forgetSession() = store.keepSession(null)

    private fun resume(session: Session) {
        val next = session.screen
        // Il primo avvio vale solo finché non c'è niente di salvato, il resto solo dopo.
        if (next.starting != (screen == Screen.Setup) || (next is Screen.BggChoice || next == Screen.StartCosts(chosen = true) || next == Screen.StartSwipe(chosen = true)) && session.bgg == null) return
        val ids = data.formats.map { it.id }.toSet()
        if (next is Screen.Sleeved && (session.sleeved == null || data.collection.none { it.id == next.id })) return
        sleeved = session.sleeved
        if (session.draft.id != null && data.games.none { it.id == session.draft.id }) return
        draft = session.draft.copy(needs = session.draft.needs.filterKeys { it in ids })
        pendingImport = session.incoming
        bgg = session.bgg
        bggPlaces = session.places
        bggDifferent = session.different
        startCosts = session.costs
        startPrice = session.price
        startSwipe = session.swipe
        screen = next
        if (next.typesPrices) beforePrices = data
    }

    override fun onCleared() {
        cleared = true
        saves.close()
    }

    /** [saved] = viene da un file che chi usa l'app ha già: non c'è niente da ricordargli di esportare. */
    private fun update(changed: AppData, notify: Boolean = true, saved: Boolean = false) {
        val before = data
        // Creando, modificando o importando un formato l'ordine può cambiare: si rimette a posto qui, per tutte le schermate.
        val next = changed.copy(formats = changed.formats.bySize()).markOwned()
            // Dove si scrivono i prezzi si salva a ogni cifra: la collezione aspetta che si esca, con il prezzo intero.
            .let { if (screen.typesPrices) it else it.completeCollection() }
            .trackChanges(before, now()).let { if (saved) it.copy(touched = null) else it }
        data = next
        store.latest = next
        store.erased = false
        // Un formato può sparire: filtri e gioco in corso non devono più nominarlo.
        val ids = next.formats.map { it.id }.toSet()
        if (!ids.containsAll(gameFormats)) gameFormats = gameFormats intersect ids
        if (!ids.containsAll(draft.needs.keys)) draft = draft.copy(needs = draft.needs.filterKeys { it in ids })
        saves.trySend(next)
        if (!screen.typesPrices) askCollection(before)
        if (notify && next.notify) newlyLow(before, next).forEach { notifyLow(it) }
    }

    private val Screen.typesPrices get() = this == Screen.Prices || this == Screen.Settings

    private fun askCollection(before: AppData) {
        val fixes = data.collectionFixes(before)
        if (fixes.isNotEmpty()) collectionFixes = fixes
    }

    /** I prezzi di adesso non sono una correzione: sulla collezione non si chiede niente. */
    private fun keepCollection() {
        collectionFixes = emptyList()
        if (beforePrices != null) beforePrices = data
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
        // Andando dalle impostazioni all'elenco dei prezzi si sta ancora scrivendo.
        val still = screen == Screen.Settings && next.typesPrices
        val old = beforePrices
        screen = next
        if (old != null && !still) {
            update(data.completeCollection(), notify = false)
            askCollection(old)
        }
        beforePrices = if (!next.typesPrices) null else if (still) old ?: data else data
        message = null
        leaving = null
        after = null
    }

    /** Dove si stava andando lasciando un gioco non salvato, finché non si decide che cosa farne. */
    var leaving by mutableStateOf<Screen?>(null)
        private set

    /** Dove andare dopo aver salvato, se non è da dove si era aperto il gioco. */
    private var after: Screen? = null

    /** Come [go], ma se il gioco che si sta scrivendo si perderebbe prima chiede. */
    fun leave(next: Screen) {
        val edit = editing
        val lost = if (screen is Screen.Sleeved) sleevedChanged() else edit != null && !edit.simulate && next !is Screen.Edit && draftChanged()
        if (lost) leaving = next else go(next)
    }

    fun stay() {
        leaving = null
    }

    fun answerLeave(save: Boolean) {
        val to = leaving ?: return
        if (!save) return go(to)
        leaving = null
        after = to
        if (screen is Screen.Sleeved) saveEdited() else saveDraft()
        after = null
    }

    fun openFormat(id: String) = go(Screen.Format(id, screen))

    private fun beforeQuestions(chosen: Boolean) = if (chosen) Screen.BggChoice(first = true) else Screen.Bgg(first = true)

    /** true se c'era una schermata a cui tornare. */
    fun back(): Boolean {
        val previous = when (val s = screen) {
            is Screen.Format -> s.from
            is Screen.Edit -> s.from
            is Screen.FormatForm -> s.from
            is Screen.Bgg -> if (s.first) Screen.Setup else Screen.Settings
            is Screen.BggChoice -> Screen.Bgg(s.first)
            is Screen.BggGuide -> Screen.Bgg(s.first)
            is Screen.StartCosts -> beforeQuestions(s.chosen)
            is Screen.StartSwipe -> if (knowsCosts) beforeQuestions(s.chosen) else Screen.StartCosts(s.chosen)
            Screen.Limits, Screen.Prices -> Screen.Settings
            is Screen.Sleeved -> Screen.Collection
            Screen.Dashboard, Screen.Setup -> return false
            else -> Screen.Dashboard
        }
        leave(previous)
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
        keepCollection() // annullare non è cambiare un prezzo
        // Annullando la creazione di un formato, la sua scheda non esiste più.
        (screen as? Screen.Format)?.let { s -> if (data.formats.none { it.id == s.id }) screen = s.from }
        message = null
    }

    // --- sleeves ---

    fun saveCounts(values: Map<String, Int>) {
        val before = data
        update(data.setStock(values), notify = false)
        go(Screen.Dashboard)
        if (values.isNotEmpty()) message = Message("Sleeves salvate", undo = { d -> d.copy(formats = before.formats) })
    }

    private fun format(id: String) = data.formats.first { it.id == id }
    private fun brand(id: String, brand: String?) = format(id).brands.firstOrNull { it.id == brand }

    private fun changeStock(id: String, brand: String?, next: AppData, text: String) {
        val old = brand(id, brand)?.stock ?: format(id).stock
        val owned = format(id).owned
        val of = brand(id, brand)?.let { " ${it.name}" } ?: ""
        update(next)
        message = Message(text + of, undo = { it.setStock(id, old, brand).setOwned(id, owned) })
    }

    fun load(id: String, packs: Int, brand: String? = null) {
        if (packs > 0) changeStock(id, brand, data.addPacks(id, packs, brand), if (packs == 1) "Aggiunto 1 pack" else "Aggiunti $packs pack")
    }

    /** Sleeves aggiunte una per una, non a pack. */
    fun add(id: String, count: Int, brand: String? = null) {
        if (count > 0) changeStock(id, brand, data.addSleeves(id, count, brand), if (count == 1) "Aggiunta 1 sleeve" else "Aggiunte ${count.it()} sleeves")
    }

    fun take(id: String, count: Int, brand: String? = null) {
        if (count > 0) changeStock(id, brand, data.takeSleeves(id, count, brand), if (count == 1) "Tolta 1 sleeve" else "Tolte ${count.it()} sleeves")
    }

    fun correct(id: String, count: Int, brand: String? = null) =
        changeStock(id, brand, data.setStock(id, count, brand), if (brand == null) "Stock corretto a ${count.it()}" else "Corretto a ${count.it()} sleeves")

    // --- formati ---

    fun newFormat() = go(Screen.FormatForm(screen))

    fun createFormat(width: Double, height: Double, title: String, stock: Int, pack: Int, price: Int? = null) {
        val from = (screen as? Screen.FormatForm)?.from ?: return
        val before = data
        val format = data.formats.withId(sized("", width, height, title)).copy(stock = stock, pack = pack)
        update(data.copy(formats = data.formats + format).learnPrice(format.id, null, price), notify = false)
        if (from is Screen.Edit) {
            // Creato mentre si aggiungeva un gioco: si torna lì, con il formato già scelto.
            draft = draft.copy(needs = draft.needs + (format.id to null))
            go(from)
        } else go(Screen.Format(format.id, from))
        message = Message("${format.name} creato", undo = { _ -> before })
    }

    fun editFormat(id: String, width: Double, height: Double, title: String, pack: Int, price: Int? = null) {
        val before = data
        update(data.editFormat(id, width, height, title, pack).learnPrice(id, null, price), notify = false)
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

    /** Quante delle [loose] sleeves senza marca passano alla marca nuova: null se va bene. */
    fun partProblem(part: Int?, loose: Int): String? = when {
        part == null || part == 0 -> "Scrivi quante sleeves sono di questa marca"
        part > loose -> if (loose == 1) "Senza marca ne hai solo 1" else "Senza marca ne hai solo ${loose.it()}"
        else -> null
    }

    /** Restituisce l'id della marca nuova. */
    fun addBrand(id: String, name: String, pack: Int, stock: Int, takeLoose: Boolean, price: Int? = null, part: Int? = null): String {
        val before = data
        val brand = Brand(newId(), name.trim(), stock, pack, price.takeIf { data.customPrices })
        val next = data.addBrand(id, brand, takeLoose, part)
        update(if (price == null) next else next.learnPrice(id, brand.id, price), notify = false)
        message = Message("${brand.name} aggiunta", undo = { _ -> before })
        return brand.id
    }

    /** Perché non si possono passare [count] sleeves senza marca a [brand], null = si può. */
    fun assignProblem(count: Int?, loose: Int, brand: Brand): String? = when {
        count == null || count == 0 -> "Scrivi quante sleeves"
        brand.stock + count > MAX_STOCK -> "Una marca può avere al massimo ${MAX_STOCK.it()} sleeves"
        else -> partProblem(count, loose)
    }

    fun assignBrand(id: String, brand: Brand, count: Int) {
        val before = data
        update(data.assignBrand(id, brand.id, count), notify = false)
        message = Message((if (count == 1) "1 sleeve assegnata a " else "${count.it()} sleeves assegnate a ") + brand.name, undo = { _ -> before })
    }

    fun editBrand(id: String, brand: Brand) {
        val before = data
        // Con il prezzo generale quello scritto per la marca, che ora non conta, non si perde.
        val own = if (data.customPrices) brand.price else format(id).ownPrice(brand.id)
        update(data.editBrand(id, brand.copy(name = brand.name.trim(), price = own)).learnPrice(id, brand.id, brand.price), notify = false)
        message = Message("Marca modificata", undo = { _ -> before })
    }

    fun removeBrand(id: String, brand: Brand, keep: Boolean = false) {
        val before = data
        update(data.removeBrand(id, brand.id, keep), notify = false)
        message = Message("${brand.name} eliminata", undo = { _ -> before })
    }

    // --- giochi ---

    /** Dalla scheda di un gioco si torna da dove la si era aperta. */
    private fun leaveGame() {
        after?.let { return go(it) }
        val edit = screen as? Screen.Edit
        val next = nextBare()
        if (next == null) go(edit?.from ?: Screen.Games) else {
            openDraft(next)
            go(screen)
        }
    }

    /** Il prossimo gioco da completare, se si sta seguendo la fila. */
    private fun nextBare(): Game? {
        val queue = (screen as? Screen.Edit)?.queue ?: return null
        return queue.drop(queue.indexOf(draft.id) + 1).firstNotNullOfOrNull { id -> data.games.firstOrNull { it.id == id && it.bare } }
    }

    val lastInQueue get() = nextBare() == null

    fun newGame() {
        draft = Draft()
        go(Screen.Edit(screen))
    }

    /** Dalla collezione: un gioco già imbustato. */
    fun newSleeved() {
        draft = Draft()
        go(Screen.Edit(screen, owned = true))
    }

    private fun saveSleeved() {
        val game = draftGame()
        update(data.addSleeved(game), notify = false)
        leaveGame()
        // Il gioco appena aggiunto si deve vedere.
        collectionQuery = ""
        message = Message("${game.name} è in collezione", undo = { d -> d.copy(collection = d.collection.filter { it.id != game.id }) })
    }

    fun editGame(game: Game) {
        openDraft(game)
        go(Screen.Edit(screen))
    }

    /** Dalla dashboard: un gioco dopo l'altro, finché ce n'è da completare. */
    fun completeGame(game: Game) {
        openDraft(game)
        go(Screen.Edit(screen, queue = data.games.filter { it.bare }.map { it.id }))
    }

    /** Passa oltre senza scegliere le sleeves; un nome corretto resta. */
    fun skipDraft() {
        val game = data.games.firstOrNull { it.id == draft.id } ?: return leaveGame()
        val name = draft.name.trim()
        if (name.isNotEmpty() && name != game.name) update(data.saveGame(game.copy(name = name)))
        leaveGame()
    }

    private fun openDraft(game: Game) {
        draft = draftOf(game)
    }

    private fun draftOf(game: Game): Draft {
        val used = data.formats.filter { it.id in game.needs }
        return Draft(
            game.id, game.name, game.needs, used.associate { it.id to game.brandIn(it) },
            used.mapNotNull { f -> game.prices[f.id]?.let { (f.id to game.brandIn(f)) to it } }.toMap(),
        )
    }

    /** Un formato scelto ma senza quantità non è ancora una modifica. */
    private fun draftChanged(): Boolean {
        fun Draft.real() = needs.filterValues { (it ?: 0) > 0 }.let { n -> copy(name = name.trim(), needs = n, brands = brands.filterKeys { it in n }, prices = prices.filterKeys { it.first in n }) }
        return draft.real() != (data.games.firstOrNull { it.id == draft.id }?.let(::draftOf) ?: Draft()).real()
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
        draft = draft.copy(prices = if (price == data.priceOf(format(formatId), brand)) draft.prices - key else draft.prices + (key to price))
    }

    /** Un prezzo cambiato in un gioco che diventa quello di tutti: vale subito, non aspetta che si salvi il gioco. */
    fun setPriceEverywhere(id: String, brand: String?, price: Int) {
        val before = data
        draft = draft.copy(prices = draft.prices - (id to brand))
        update(data.learnPrice(id, brand, price), notify = false)
        message = Message("Prezzo aggiornato anche in Impostazioni", undo = { d ->
            d.copy(customPrices = before.customPrices, collection = before.collection).setPrice(id, brand, before.formats.firstOrNull { it.id == id }?.ownPrice(brand))
        })
    }

    fun changeDraft(next: Draft) {
        draft = next
    }

    fun draftProblem(): String? = when {
        draft.name.isBlank() -> "Scrivi il nome del gioco"
        // Le sleeves sono facoltative, ma un formato scelto vuole la sua quantità.
        editing?.owned == true -> if (draft.total == 0 && draft.needs.isNotEmpty()) "Scrivi quante sleeves usa, o togli il formato" else null
        // Un gioco già in elenco può restare senza sleeves indicate.
        draft.total == 0 && (draft.needs.isNotEmpty() || data.games.none { it.id == draft.id }) -> "Scegli un formato e scrivi quante sleeves servono"
        else -> null
    }

    private fun draftGame(): Game {
        val old = data.games.firstOrNull { it.id == draft.id }
        val needs = draft.needs.mapNotNull { (id, n) -> n?.takeIf { it > 0 }?.let { id to it } }.toMap()
        val brands = data.status().filter { it.id in needs }
            .mapNotNull { s -> draft.brandFor(s, s.availableFor(old))?.let { s.id to it } }.toMap()
        return Game(
            id = old?.id ?: newId(),
            name = draft.name.trim(),
            needs = needs,
            addedAt = old?.addedAt ?: now(),
            brands = brands,
            prices = needs.keys.mapNotNull { id -> draft.prices[id to brands[id]]?.let { id to it } }.toMap(),
            bgg = old?.bgg,
        )
    }

    /** Rimette i prezzi, anche della collezione, che il salvataggio di [game] può avere cambiato. */
    private fun restorePrices(game: Game): (AppData) -> AppData {
        val old = data.formats.filter { it.id in game.prices }.map { Triple(it.id, game.brandIn(it), it.ownPrice(game.brandIn(it))) }
        val collection = data.collection
        val general = !data.customPrices
        return { d -> old.fold(d.copy(collection = collection, customPrices = d.customPrices && !general)) { all, (id, brand, price) -> all.setPrice(id, brand, price) } }
    }

    fun saveDraft() {
        draftProblem()?.let { return say(it) }
        if (editing?.owned == true) return saveSleeved()
        val before = data.games.firstOrNull { it.id == draft.id }
        val game = draftGame()
        val prices = restorePrices(game)
        update(data.savePriced(game))
        leaveGame()
        message = if (before != null) {
            Message("Modifiche salvate", undo = { prices(it).saveGame(before) })
        } else {
            // Il gioco appena aggiunto si deve vedere.
            gameQuery = ""
            gameFormats = emptySet()
            Message("Sleeves riservate per ${game.name}", undo = { d -> prices(d).copy(games = d.games.filter { it.id != game.id }) })
        }
    }

    /** Già imbustato: salva (anche le modifiche in corso) e scala subito. */
    fun useDraft() {
        draftProblem()?.let { return say(it) }
        val game = draftGame()
        if (game.bare) return collectDraft()
        val prices = restorePrices(game)
        val before = data
        val swipe = newId()
        val next = data.savePriced(game).removeGame(game.id, used = true, swipeId = swipe)
        update(next)
        leaveGame()
        // Un gioco mai riservato, annullando, non deve comparire tra quelli da imbustare.
        val known = before.games.any { it.id == game.id }
        message = Message(usedText(game, swipe), undo = { d ->
            val restored = prices(d.undoSwipe(swipe))
            if (known) restored else restored.copy(games = restored.games.filter { it.id != game.id })
        })
    }

    fun swipe(game: Game, used: Boolean) {
        val id = newId()
        update(data.removeGame(game.id, used, id))
        if (screen is Screen.Edit) leaveGame()
        message = Message(
            when {
                used && game.bare -> "${game.name} è in collezione"
                used -> usedText(game, id)
                game.bare -> "${game.name} eliminato"
                else -> "${game.name} eliminato, sleeves di nuovo libere"
            },
            undo = { it.undoSwipe(id) },
        )
    }

    /** È già imbustato: va in collezione e le sleeves in casa non cambiano. */
    fun collect(game: Game, name: String = game.name) {
        val id = newId()
        update(data.collectGame(game.id, name, id), notify = false)
        if (screen is Screen.Edit) leaveGame()
        message = Message("$name è in collezione", undo = { it.undoCollect(id, game) })
    }

    fun collectDraft() {
        val game = data.games.firstOrNull { it.id == draft.id } ?: return
        collect(game, draft.name.trim().ifEmpty { game.name })
    }

    fun uncollect(game: SleevedGame) {
        val before = data
        update(data.uncollect(game.id), notify = false)
        message = Message("${game.name} è da imbustare", undo = { d -> d.copy(games = before.games, collection = before.collection, history = before.history) })
    }

    // --- collezione ---

    fun openSleeved(game: SleevedGame) {
        sleeved = game
        go(Screen.Sleeved(game.id))
    }

    fun changeSleeved(next: SleevedGame) {
        sleeved = next
    }

    private fun sleevedChanged() = sleeved?.let { s -> s.copy(name = s.name.trim()) != data.collection.firstOrNull { it.id == s.id } } ?: false

    private fun sleevedProblem(): String? = when {
        sleeved?.name.isNullOrBlank() -> "Scrivi il nome del gioco"
        sleeved?.lines?.any { it.count == 0 } == true -> "Scrivi quante sleeves usa, o togli il formato"
        else -> null
    }

    fun saveEdited() {
        sleevedProblem()?.let { return say(it) }
        val game = sleeved?.let { it.copy(name = it.name.trim()) } ?: return
        val old = data.collection
        update(data.editSleeved(game), notify = false)
        go(after ?: Screen.Collection)
        message = Message("Modifiche salvate", undo = { it.copy(collection = old) })
    }

    /** [back] = quante sleeves tornano in casa, riga per riga; [again] = il gioco torna tra quelli da imbustare. */
    fun removeSleeved(game: SleevedGame, back: List<Int>, again: Boolean) {
        val before = data
        val total = back.sum()
        update(data.removeSleeved(game.id, back, again, newId()), notify = false)
        message = Message(
            game.name + (if (again) " è di nuovo in Giochi" else " tolto") + when (total) {
                0 -> ""
                1 -> ", 1 sleeve di nuovo in casa"
                else -> ", ${total.it()} sleeves di nuovo in casa"
            },
            undo = { _ -> before },
        )
    }

    /** Il nome di ciò che si perderebbe uscendo, e perché non si può ancora salvare. */
    val unsaved get() = if (screen is Screen.Sleeved) (sleeved?.name.orEmpty() to sleevedProblem()) else (draft.name to draftProblem())

    private fun usedText(game: Game, swipe: String): String {
        val cost = data.collection.firstOrNull { it.id == swipe }?.cost?.takeIf { data.costs && it.known > 0 }
        return "${game.name} imbustato, tolte ${game.total.it()} sleeves" + if (cost == null) "" else ". Costo: ${costText(cost)}"
    }

    fun undoSwipe(entry: SwipeEntry) {
        update(data.undoSwipe(entry.id), notify = false)
        message = Message("${entry.game.name} ripristinato")
    }

    // --- impostazioni ---

    fun setBase(value: Int) = update(data.copy(baseThreshold = value), notify = false)
    fun setCustomLimits(on: Boolean) = update(data.copy(customThresholds = on), notify = false)
    fun setLimit(id: String, value: Int?) = update(data.setThreshold(id, value), notify = false)
    fun setCosts(on: Boolean) = update(data.copy(costs = on, costsAsked = true), notify = false)

    /** La risposta all'avviso in Giochi, dopo l'aggiornamento che ha acceso i costi: il prezzo generale, o null = non servono. */
    fun answerCosts(price: Int?) {
        val old = data
        update(data.copy(costs = price != null, costsAsked = true, basePrice = price ?: data.basePrice), notify = false)
        keepCollection()
        message = Message(if (price == null) "Costi spenti. Li riaccendi da Impostazioni" else "Prezzo salvato", undo = {
            it.copy(costs = true, costsAsked = false, basePrice = old.basePrice, collection = old.collection)
        })
    }
    fun setPrice(id: String, brand: String?, price: Int?) = update(data.learnPrice(id, brand, price), notify = false)
    fun setBasePrice(value: Int?) = update(data.copy(basePrice = value), notify = false)
    fun setCustomPrices(on: Boolean) = update(data.copy(customPrices = on), notify = false)
    fun setBuyAtZero(on: Boolean) = update(data.copy(buyAtZero = on), notify = false)
    fun setRemind(next: Reminder) = update(data.copy(remind = next, postponed = null), notify = false)
    fun setSwipe(on: Boolean) = update(data.copy(swipe = on), notify = false)
    fun setGreyUnused(on: Boolean) = update(data.copy(greyUnused = on), notify = false)
    fun setDetailed(on: Boolean) {
        cardCount = CardCount.FREE
        if (on != data.detailed) update(data.copy(detailed = on), notify = false)
    }

    fun sortLow(next: LowSort) = update(data.sortLow(next), notify = false)
    fun closeMilestone() = update(data.closeMilestone(), notify = false)

    fun closeSurvey() {
        if (!data.surveyed) update(data.copy(surveyed = true), notify = false)
    }
    fun setNotify(on: Boolean) = update(data.copy(notify = on), notify = false)

    // --- ricordare di esportare e copie automatiche ---

    private var cleared = false
    /** Fuori da viewModelScope: la copia parte mentre si esce dall'app. */
    private val copying = CoroutineScope(SupervisorJob() + disk)
    private val oneCopy = Mutex()

    fun exportLater() {
        update(data.postponeCopy(now()), notify = false)
        say("Te lo ricordo tra una settimana")
    }

    /** Si è scelta la cartella: la prima copia si fa subito, così si vede se funziona. */
    fun startCopies(folder: String, place: String) {
        data.copyFolder?.takeIf { it != folder }?.let(::leaveFolder)
        update(data.copy(copyFolder = folder, copyPlace = place, lastCopy = null, copyFailed = false, toCopy = true), notify = false)
        copy(tell = true)
    }

    fun stopCopies() {
        data.copyFolder?.let(::leaveFolder)
        update(data.copy(copyFolder = null, copyPlace = "", lastCopy = null, copyFailed = false), notify = false)
        say("Copia automatica spenta")
    }

    /** Si esce dall'app: se è cambiato qualcosa si salva una copia. */
    fun copyOnLeave() {
        if (data.copyFolder != null && data.toCopy) copy(tell = false)
    }

    private fun copy(tell: Boolean) {
        val snapshot = data
        val folder = snapshot.copyFolder ?: return
        copying.launch {
            val done = oneCopy.withLock { saveCopy(folder, Transfer.encode(snapshot, FileKind.EXCEL).values.single()) }
            withContext(Dispatchers.Main) {
                // Intanto si può aver cambiato cartella, spento le copie o ricominciato da capo.
                if (cleared || data.copyFolder != folder) return@withContext
                update(if (done) data.copy(lastCopy = now(), copyFailed = false, toCopy = !data.sameContent(snapshot)) else data.copy(copyFailed = true), notify = false)
                if (tell) say(if (done) "Copia salvata" else "Non riesco a scrivere in questa cartella")
            }
        }
    }

    /** Cancella tutto e torna al primo avvio, come appena installata. Non si può annullare. */
    fun startOver() {
        round++
        data.copyFolder?.let(::leaveFolder)
        data = AppData(greyUnused = true, customPrices = false)
        store.latest = null
        store.erased = true
        saves.trySend(null)
        clearNotices()
        draft = Draft()
        stockQuery = ""
        stockFilters = emptySet()
        gameQuery = ""
        gameFormats = emptySet()
        sort = Sort()
        collectionQuery = ""
        collectionSort = CollectionSort()
        collectionFixes = emptyList()
        beforePrices = null
        showBare = false
        cardCount = CardCount.FREE
        bgg = null
        bggPlaces = emptyMap()
        bggDifferent = emptySet()
        bggQuery = ""
        bggProblem = null
        cancelImport()
        startCosts = true
        startPrice = null
        startSwipe = true
        go(Screen.Setup)
    }

    /** [create] prepara il documento in cui scrivere, dato il nome del file. */
    fun export(kind: FileKind, parts: Set<Part>, create: (String) -> FileRef?) {
        val snapshot = data
        val started = round
        scope.launch {
            val files = withContext(disk) {
                val files = Transfer.encode(snapshot, kind, parts).map { (part, bytes) -> part.fileName(kind) to bytes }
                if (saveFiles(files, kind.mime, create)) files.size else 0
            }
            if (files > 0 && Part.DATA in parts && round == started) update(data.exported(snapshot, now()), notify = false)
            say(
                when (files) {
                    0 -> EXPORT_FAILED
                    1 -> "File esportato"
                    else -> "$files file esportati"
                },
            )
        }
    }

    // --- BoardGameGeek ---

    /** I dati a cui si aggiungono i giochi: al primo avvio anche quelli del file scelto al passo 1. */
    private val base get() = (if (screen.starting) pendingImport?.applyTo(data) else null) ?: data

    /** I giochi del file che sembrano esserci già. */
    fun bggMatches() = bgg?.let { base.matches(it) }.orEmpty()

    /** Quelli che ci sono davvero, quindi da non aggiungere. */
    private fun bggKnown() = bggMatches() - bggDifferent

    fun bggGroups(matched: Set<String>) = bgg?.let { base.groupBgg(it, matched) }.orEmpty()

    fun readBgg(uri: FileRef, name: String) {
        scope.launch {
            val first = screen.starting
            withContext(disk) { runCatching { Bgg.decode(bytes(uri), name) } }.onSuccess {
                // Tornando indietro e riaprendo lo stesso file, le scelte già fatte restano.
                if (it != bgg) {
                    bggPlaces = emptyMap()
                    bggDifferent = emptySet()
                }
                bgg = it
                bggQuery = ""
                bggProblem = null
                go(Screen.BggChoice(first))
            }.onFailure {
                bggProblem = why(it)
                // L'errore si legge nella pagina da cui si è aperta la guida.
                if (screen is Screen.BggGuide) go(Screen.Bgg(first))
            }
        }
    }

    fun openGuide(first: Boolean) = go(Screen.BggGuide(first))

    fun openBgg(first: Boolean) {
        bggProblem = null
        go(Screen.Bgg(first))
    }

    /**
     * Aggiunge i giochi scelti. Al primo avvio passa alle domande su costi e swipe, se il file non risponde già; dopo l'ultima
     * salva tutto e apre l'app, anche senza giochi.
     * true se bisogna chiedere il permesso per gli avvisi, come in [confirmImport].
     */
    fun finishBgg(): Boolean {
        val first = screen.starting
        val before = data
        val now = screen
        val choosing = now is Screen.BggChoice || now is Screen.StartCosts && now.chosen || now is Screen.StartSwipe && now.chosen
        val question = when {
            !first || now is Screen.StartSwipe -> null
            now !is Screen.StartCosts && !knowsCosts -> Screen.StartCosts(choosing)
            !knowsSwipe -> Screen.StartSwipe(choosing)
            else -> null
        }
        if (question != null) {
            go(question)
            return false
        }
        val places = if (choosing) bggPlaces else emptyMap()
        val known = bggKnown()
        val list = bgg?.games.orEmpty().filter { it.id !in known }
        val count = list.count { it.id in places }
        val incoming = pendingImport.takeIf { first }
        val ask = incoming?.options?.notify == true && !mayNotify()
        // Chi c'è già non cambia, ma prende il codice: da ora si riconosce anche se cambia nome.
        val linked = bgg?.takeIf { choosing }?.let { base.linkBgg(it, bggDifferent) } ?: base
        val next = linked.addFromBgg(list, places).leaveOut(list.filter { it.id !in bggDifferent || it.id in places }, places).let {
            if (!first || knowsCosts) it else it.copy(costs = startCosts, basePrice = startPrice.takeIf { startCosts } ?: it.basePrice)
        }.let { if (!first || knowsSwipe) it else it.copy(swipe = startSwipe) }
        if (first) cancelImport()
        if (first || next != before) update(if (ask) next.copy(notify = false) else next, notify = false, saved = incoming?.data?.games != null && count == 0)
        if (first) collectionFixes = emptyList() // i prezzi vengono dal file, non da una correzione
        bgg = null
        bggPlaces = emptyMap()
        go(if (first) Screen.Dashboard else Screen.Settings)
        if (!first && count > 0) message = Message(if (count == 1) "1 gioco aggiunto" else "${count.it()} giochi aggiunti", undo = { _ -> before })
        return ask
    }

    private suspend fun bytes(file: FileRef): ByteArray = readFile(file, MAX_FILE) ?: throw TransferException("Il file è troppo grande.")

    private suspend fun read(files: List<Pair<FileRef, String>>): Result<Incoming> {
        val formats = data.formats
        return withContext(disk) {
            runCatching {
                files.map { (uri, name) ->
                    Transfer.decode(bytes(uri), formats).named(name)
                }.reduce(Incoming::plus)
            }
        }
    }

    private fun why(e: Throwable) = (e as? TransferException)?.message ?: "Non riesco a leggere il file."

    fun readImport(files: List<Pair<FileRef, String>>) {
        if (files.isEmpty()) return
        scope.launch {
            importProblem = null
            read(files).onSuccess { pendingImport = it }.onFailure { say(why(it)) }
        }
    }

    /** Aggiunge le opzioni a un'importazione che non le ha. */
    fun addOptions(file: Pair<FileRef, String>) {
        scope.launch {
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
        val next = incoming.applyTo(before)
        val ask = incoming.options?.notify == true && !mayNotify()
        update(if (ask) next.copy(notify = false) else next, notify = false, saved = incoming.data?.games != null)
        keepCollection() // i prezzi vengono dal file, non da una correzione
        message = Message("Dati importati", undo = { _ -> before })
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
