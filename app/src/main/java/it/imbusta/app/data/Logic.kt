package it.imbusta.app.data

import it.imbusta.app.platform.*

import it.imbusta.app.it
import kotlin.math.max
import kotlin.math.min

enum class Level { OK, LOW, EMPTY, MISSING }

/** Le sleeves di una marca in un formato. [brand] null = senza marca. */
data class Lot(val brand: Brand?, val stock: Int, val reserved: Int, val pack: Int = brand?.pack ?: PACK) {
    val id get() = brand?.id
    val label get() = brand?.name ?: "Senza marca"
    val free = stock - reserved
    val out get() = free <= 0

    /** Pack per coprire ciò che manca ai giochi; una marca finita e basta non è detto che si ricompri. */
    val packsToBuy get() = packsFor(max(0, -free), pack)
}

/**
 * Somma di marche che non si mescolano: ciò che manca a una non toglie nulla a quelle che ne hanno.
 * Se non ne ha nessuna, si sommano le mancanze.
 */
fun combine(values: List<Int>): Int = if (values.any { it > 0 }) values.sumOf { max(0, it) } else values.sum()

/** Un formato con i conti già fatti. */
data class FormatStatus(
    val format: SleeveFormat, val reserved: Int, val threshold: Int,
    val lots: List<Lot> = listOf(Lot(null, format.stock, reserved, format.pack)),
    val buyAtZero: Boolean = true,
    /** Etichetta per le carte piccole. */
    val label: String = format.short,
    /** Mai avuto e non serve a nessun gioco: è grigio, non finito. */
    val unused: Boolean = false,
) {
    val id get() = format.id
    val split get() = format.brands.isNotEmpty()
    val stock = combine(lots.map { it.stock })
    val free = combine(lots.map { it.free })
    val level = when {
        unused -> Level.OK
        free < 0 -> Level.MISSING
        free == 0 -> Level.EMPTY
        free < threshold -> Level.LOW
        else -> Level.OK
    }

    /** Una marca è finita o non basta, ma almeno un'altra ha sleeves libere. */
    val partlyOut = free > 0 && lots.any { it.out }

    /** A zero si propone un pack solo se [buyAtZero]; se ne mancano ai giochi, sempre. */
    val packsToBuy = lots.sumOf { it.packsToBuy }.let { if (free < 0 || free == 0 && buyAtZero && !unused) max(1, it) else it }
    val needsAttention get() = level != Level.OK || partlyOut

    fun count(which: CardCount) = when (which) {
        CardCount.OWNED -> stock
        CardCount.RESERVED -> reserved
        CardCount.FREE -> free
    }

    /** Quota riservata di ciò che c'è in casa, da 0 a 1. */
    val reservedShare = lots.sumOf { max(0, it.stock) }.let { home ->
        if (home == 0) 0f else lots.sumOf { min(it.reserved, max(0, it.stock)) }.toFloat() / home
    }

    /** Che cosa è finito, per i formati divisi per marca; null = niente da dire. */
    val brandNote: String? get() {
        val out = lots.filter { it.out }
        return when {
            !split || out.isEmpty() -> null
            out.size == lots.size -> if (out.size > 1) "Tutte le marche finite" else "${out[0].label} finita"
            out.size > 1 -> out.joinToString(" e ") { it.label } + " finite"
            out[0].free < 0 -> "${out[0].label}: ne mancano ${(-out[0].free).it()}"
            else -> out[0].label + if (out[0].brand == null) " finite" else " finita"
        }
    }
}

/** Un gioco con la copertura calcolata in ordine di inserimento. */
data class GameStatus(val game: Game, val missing: Int, val packsToBuy: Int)

fun packsFor(sleeves: Int, pack: Int = PACK): Int = (sleeves + pack - 1) / pack

fun AppData.thresholdOf(format: SleeveFormat) = format.threshold?.takeIf { customThresholds } ?: baseThreshold

/** Non ha mai avuto sleeves in casa: né adesso, né prima, né in un gioco già imbustato. */
private fun AppData.neverOwned(f: SleeveFormat) = !f.owned && f.stock == 0 && f.brands.all { it.stock == 0 } &&
    collection.none { g -> g.lines.any { it.format == f.name } }

/** Il magazzino è ancora tutto da scrivere. */
val AppData.fresh: Boolean get() = formats.all(::neverOwned) && games.all { it.bare }

/** Ricorda i formati che hanno sleeves, per distinguere quelli finiti da quelli mai avuti. */
fun AppData.markOwned() = copy(formats = formats.map { f -> if (!f.owned && (f.stock > 0 || f.brands.any { it.stock > 0 })) f.copy(owned = true) else f })

fun AppData.setOwned(formatId: String, owned: Boolean) = mapFormat(formatId) { it.copy(owned = owned) }

fun AppData.status(): List<FormatStatus> = formats.map { f ->
    val reserved = games.filter { f.id in it.needs }.groupBy({ it.brandIn(f) }, { it.needs.getValue(f.id) }).mapValues { it.value.sum() }
    val loose = Lot(null, f.stock, reserved[null] ?: 0, f.pack)
    val lots = f.brands.map { Lot(it, it.stock, reserved[it.id] ?: 0) }
    // In un formato diviso, "Senza marca" si vede solo finché serve.
    val shown = if (lots.isEmpty() || loose.stock != 0 || loose.reserved != 0) lots + loose else lots
    FormatStatus(f, reserved.values.sum(), thresholdOf(f), shown, buyAtZero, formats.labelOf(f), greyUnused && reserved.isEmpty() && neverOwned(f))
}

fun AppData.gameStatus(): List<GameStatus> {
    val byId = formats.associateBy { it.id }
    val left = HashMap<Pair<String, String?>, Int>()
    formats.forEach { f ->
        left[f.id to null] = max(0, f.stock)
        f.brands.forEach { left[f.id to it.id] = max(0, it.stock) }
    }
    return games.map { game ->
        var missing = 0
        var packs = 0
        game.needs.forEach { (id, need) ->
            val brand = byId[id]?.let(game::brandIn)
            val available = left[id to brand] ?: 0
            val short = max(0, need - available)
            missing += short
            packs += packsFor(short, byId[id]?.packOf(brand) ?: PACK)
            left[id to brand] = max(0, available - need)
        }
        GameStatus(game, missing, packs)
    }
}

/** Sleeves in un pack di questa marca, o di quelle senza marca. */
fun SleeveFormat.packOf(brandId: String?): Int = brands.firstOrNull { it.id == brandId }?.pack ?: pack

private fun clampStock(v: Int) = v.coerceIn(-MAX_STOCK, MAX_STOCK)

private fun AppData.mapFormat(formatId: String, change: (SleeveFormat) -> SleeveFormat): AppData =
    copy(formats = formats.map { if (it.id == formatId) change(it) else it })

/** Cambia lo stock di una marca, o delle sleeves senza marca se [brandId] è null. */
private fun AppData.changeStock(formatId: String, brandId: String?, change: (Int) -> Int) = mapFormat(formatId) { f ->
    if (brandId == null) f.copy(stock = clampStock(change(f.stock)))
    else f.copy(brands = f.brands.map { if (it.id == brandId) it.copy(stock = clampStock(change(it.stock))) else it })
}

fun AppData.addPacks(formatId: String, packs: Int, brandId: String? = null): AppData {
    val size = formats.firstOrNull { it.id == formatId }?.packOf(brandId) ?: PACK
    return changeStock(formatId, brandId) { it + packs * size }
}

fun AppData.addSleeves(formatId: String, count: Int, brandId: String? = null) = changeStock(formatId, brandId) { it + count }

fun AppData.takeSleeves(formatId: String, count: Int, brandId: String? = null) = changeStock(formatId, brandId) { it - count }

fun AppData.setStock(formatId: String, count: Int, brandId: String?) = changeStock(formatId, brandId) { count }

/** Quantità senza marca di più formati insieme. */
fun AppData.setStock(values: Map<String, Int>) =
    copy(formats = formats.map { f -> values[f.id]?.let { f.copy(stock = clampStock(it)) } ?: f })

/** Scala ([sign] = -1) o rimette ([sign] = 1) le sleeves di un gioco, ognuna nella sua marca. */
private fun AppData.applyGame(game: Game, sign: Int): AppData = formats.fold(this) { d, f ->
    game.needs[f.id]?.let { n -> d.changeStock(f.id, game.brandIn(f)) { it + sign * n } } ?: d
}

// --- formati ---

/** La misura, oppure l'inizio del nome se ce n'è un altro uguale ("Perfect"). */
fun List<SleeveFormat>.labelOf(format: SleeveFormat): String {
    val twins = any { it.id != format.id && it.width == format.width && it.height == format.height }
    if (!twins || format.title.isEmpty()) return format.short
    return format.title.substringBefore(' ').let { if (it.length > 9) it.take(8) + "." else it }
}

/** Il lato corto viene sempre prima. */
fun sized(id: String, a: Double, b: Double, title: String) =
    SleeveFormat(id, min(a, b), max(a, b), title = title.trim().replace(Regex("\\s+"), " "))

fun List<SleeveFormat>.same(format: SleeveFormat, except: String? = null) =
    firstOrNull { it.id != except && it.name.equals(format.name, ignoreCase = true) }

/** Un formato di base che torna riprende il suo id, se è libero. */
fun List<SleeveFormat>.withId(format: SleeveFormat): SleeveFormat {
    val base = defaultFormats().same(format)?.id?.takeIf { id -> none { it.id == id } }
    return format.copy(id = base ?: newId())
}

/** null se si può salvare, altrimenti che cosa sistemare. */
fun AppData.formatProblem(width: Double?, height: Double?, title: String, except: String? = null): String? {
    if (width == null || height == null) return "Scrivi larghezza e altezza."
    if (width !in SIZES || height !in SIZES) return "Scrivi misure tra ${mm(SIZES.start)} e ${mm(SIZES.endInclusive)} mm."
    val same = formats.same(sized("", width, height, title), except) ?: return null
    return "Hai già ${same.name}. Per ${if (except == null) "crearne" else "averne"} un altro della stessa misura " +
        if (title.isBlank()) "dagli un nome." else "cambia nome."
}

/** Cambia misura, nome e pack; sleeves, marche, soglia e giochi restano. */
fun AppData.editFormat(formatId: String, width: Double, height: Double, title: String, pack: Int): AppData {
    val old = formats.firstOrNull { it.id == formatId } ?: return this
    val new = sized(old.id, width, height, title).let { old.copy(width = it.width, height = it.height, title = it.title, pack = pack) }
    return mapFormat(formatId) { new }.renameSleeved { if (it.format == old.name) it.copy(format = new.name) else it }
}

/** Anche la collezione usa il nome nuovo: è da lì che si riconoscono formato e marca di un gioco già imbustato. */
private fun AppData.renameSleeved(change: (CostLine) -> CostLine) = copy(collection = collection.map { g -> g.copy(lines = g.lines.map(change)) })

fun AppData.gamesUsing(formatId: String) = games.filter { formatId in it.needs }

/** Serve chiedere conferma solo se con il formato si perde qualcosa. */
fun AppData.formatInUse(formatId: String): Boolean {
    val f = formats.firstOrNull { it.id == formatId } ?: return false
    return f.stock > 0 || f.brands.any { it.stock > 0 } || gamesUsing(formatId).isNotEmpty()
}

/** Sparisce anche dai giochi; quelli che usavano solo questo formato spariscono del tutto. L'ultimo formato resta. */
fun AppData.removeFormat(formatId: String): AppData {
    if (formats.size < 2 || formats.none { it.id == formatId }) return this
    fun Game.without() = if (formatId !in needs) this
        else copy(needs = needs - formatId, brands = brands - formatId, prices = prices - formatId).takeIf { it.needs.isNotEmpty() }
    return copy(
        formats = formats.filter { it.id != formatId },
        games = games.mapNotNull { it.without() },
        history = history.mapNotNull { e -> e.game.without()?.let { e.copy(game = it) } },
    )
}

fun AppData.missingDefaults(): List<SleeveFormat> = defaultFormats().filter { formats.same(it) == null }

/** Rimette i formati di base che mancano, vuoti. Quelli presenti non si toccano. */
fun AppData.restoreDefaults(): AppData =
    copy(formats = missingDefaults().fold(formats) { all, f -> all + all.withId(f) }.bySize())

// --- marche ---

/**
 * Con [takeLoose] le sleeves senza marca, e i giochi che le usano, passano a questa marca; anche il prezzo, se non ne ha uno.
 * Con [part] ne passa solo una parte: le altre, i giochi e il prezzo restano senza marca.
 */
fun AppData.addBrand(formatId: String, brand: Brand, takeLoose: Boolean = false, part: Int? = null): AppData {
    val format = formats.firstOrNull { it.id == formatId } ?: return this
    if (!takeLoose) return mapFormat(formatId) { it.copy(brands = it.brands + brand) }
    if (part != null && part < format.stock) {
        val taken = part.coerceAtLeast(0)
        return mapFormat(formatId) { it.copy(stock = it.stock - taken, brands = it.brands + brand.copy(stock = taken)) }
    }
    fun Game.moved() = if (formatId in needs && brandIn(format) == null) copy(brands = brands + (formatId to brand.id)) else this
    return mapFormat(formatId) { it.copy(stock = 0, brands = it.brands + brand.copy(stock = it.stock, price = brand.price ?: it.price)) }
        .copy(games = games.map { it.moved() }, history = history.map { it.copy(game = it.game.moved()) })
}

/**
 * Passa [count] sleeves senza marca a una marca che c'è già. Se passano tutte la seguono anche i giochi che le usano, con il prezzo
 * della marca; altrimenti i giochi restano senza marca. Il totale non cambia.
 */
fun AppData.assignBrand(formatId: String, brandId: String, count: Int): AppData {
    val format = formats.firstOrNull { it.id == formatId } ?: return this
    if (count !in 1..format.stock || format.brands.none { it.id == brandId }) return this
    val next = mapFormat(formatId) { f ->
        f.copy(stock = f.stock - count, brands = f.brands.map { if (it.id == brandId) it.copy(stock = it.stock + count) else it })
    }
    if (count < format.stock) return next
    fun Game.moved() = if (formatId in needs && brandIn(format) == null) copy(brands = brands + (formatId to brandId), prices = prices - formatId) else this
    return next.copy(games = games.map { it.moved() }, history = history.map { it.copy(game = it.game.moved()) })
}

/** Cambia nome, pack e prezzo; lo stock resta quello che è. */
fun AppData.editBrand(formatId: String, brand: Brand): AppData {
    val format = formats.firstOrNull { it.id == formatId } ?: return this
    val old = format.brands.firstOrNull { it.id == brand.id } ?: return this
    return mapFormat(formatId) { f -> f.copy(brands = f.brands.map { if (it.id == brand.id) brand.copy(stock = it.stock) else it }) }
        .renameSleeved { if (it.format == format.name && it.brand.equals(old.name, ignoreCase = true)) it.copy(brand = brand.name) else it }
}

/** Serve chiedere che cosa fare delle sleeves solo se la marca ne ha o se un gioco la usa. */
fun AppData.brandInUse(formatId: String, brandId: String): Boolean {
    val format = formats.firstOrNull { it.id == formatId } ?: return false
    return format.brands.any { it.id == brandId && it.stock != 0 } || gamesUsing(format, brandId).isNotEmpty()
}

fun AppData.gamesUsing(format: SleeveFormat, brandId: String?) = games.filter { format.id in it.needs && it.brandIn(format) == brandId }

/** I giochi che la usavano passano alle sleeves senza marca. Con [keep] ci passa anche lo stock, altrimenti si perde. */
fun AppData.removeBrand(formatId: String, brandId: String, keep: Boolean): AppData {
    val brand = formats.firstOrNull { it.id == formatId }?.brands?.firstOrNull { it.id == brandId } ?: return this
    fun Game.moved() = if (brands[formatId] == brandId) copy(brands = brands - formatId, prices = prices - formatId) else this
    return mapFormat(formatId) { f ->
        f.copy(stock = clampStock(f.stock + if (keep) brand.stock else 0), brands = f.brands - brand)
    }.copy(games = games.map { it.moved() }, history = history.map { it.copy(game = it.game.moved()) })
}

fun SleeveFormat.hasBrand(name: String, except: String? = null) =
    brands.any { it.id != except && it.name.equals(name.trim(), ignoreCase = true) }

/** Quante sleeves di ogni marca sono disponibili per un gioco: le libere più quelle già riservate a lui. */
fun FormatStatus.availableFor(game: Game?): Map<String?, Int> =
    lots.associate { it.id to it.free + if (game != null && game.brandIn(format) == it.id) game.needs[id] ?: 0 else 0 }

/** Aggiunge il gioco in fondo, o lo aggiorna al suo posto se esiste già. */
fun AppData.saveGame(game: Game): AppData =
    if (games.any { it.id == game.id }) copy(games = games.map { if (it.id == game.id) game else it })
    else copy(games = games + game)

/** [used] = imbustato: scala le sleeves e passa nella collezione. Altrimenti elimina soltanto. */
fun AppData.removeGame(gameId: String, used: Boolean, swipeId: String, now: Long = now()): AppData {
    val game = games.firstOrNull { it.id == gameId } ?: return this
    val next = if (used) applyGame(game, -1) else this
    return next.copy(
        games = games - game,
        history = (listOf(SwipeEntry(swipeId, game, used)) + history).take(MAX_HISTORY),
        collection = if (used) collection + SleevedGame(swipeId, game.name, now, costLines(game), game.bgg) else collection,
    )
}

fun AppData.undoSwipe(swipeId: String): AppData {
    val entry = history.firstOrNull { it.id == swipeId } ?: return this
    val next = if (entry.used) applyGame(entry.game, 1) else this
    return next.putBack(entry.game).copy(history = history - entry, collection = next.collection.filter { it.id != swipeId })
}

/** Torna al suo posto per data di inserimento, qualunque sia l'ordine in cui si annullano gli swipe. */
private fun AppData.putBack(game: Game): AppData {
    val place = games.indexOfFirst { it.addedAt > game.addedAt }.takeIf { it >= 0 } ?: games.size
    return copy(games = games.toMutableList().apply { add(place, game) })
}

/** È già imbustato: va in collezione senza scalare nulla e senza dire quali sleeves usa. [id] è quello in collezione. */
fun AppData.collectGame(gameId: String, name: String, id: String, now: Long = now()): AppData =
    copy(games = games.filter { it.id != gameId }, collection = collection + SleevedGame(id, name, now, emptyList(), games.firstOrNull { it.id == gameId }?.bgg))

/** Un gioco imbustato prima di avere l'app: entra in collezione con le sleeves di [game], se indicate, senza scalare nulla. */
fun AppData.addSleeved(game: Game, now: Long = now()): AppData =
    copy(collection = collection + SleevedGame(game.id, game.name, now, costLines(game), game.bgg))

/** Un gioco che ha già questo nome. [at] = quando è entrato in collezione, null = è ancora da imbustare. */
data class Twin(val name: String, val at: Long?, val count: Int)

/** Per avvisare dei doppioni mentre si scrive un nome, come per i giochi di BGG: maiuscole, accenti e punteggiatura non contano. */
fun AppData.twin(name: String, except: String? = null): Twin? {
    if (name.isBlank()) return null
    val key = nameKey(name)
    return collection.lastOrNull { nameKey(it.name) == key }?.let { Twin(it.name, it.at, it.count) }
        ?: games.firstOrNull { it.id != except && nameKey(it.name) == key }?.let { Twin(it.name, null, it.total) }
}

fun AppData.undoCollect(id: String, game: Game): AppData = copy(collection = collection.filter { it.id != id }).putBack(game)

/** Un gioco messo in collezione senza sleeves torna tra quelli da imbustare. */
fun AppData.uncollect(id: String, now: Long = now()): AppData {
    if (history.any { it.id == id }) return undoSwipe(id)
    val game = collection.firstOrNull { it.id == id && it.bare } ?: return this
    return copy(collection = collection - game, games = games + Game(id, game.name, emptyMap(), now, bgg = game.bgg))
}

fun AppData.setThreshold(formatId: String, value: Int?) =
    copy(formats = formats.map { if (it.id == formatId) it.copy(threshold = value) else it })

/** Formati che con questo cambiamento sono appena scesi sotto soglia (o a zero), anche per una sola marca. */
fun newlyLow(before: AppData, after: AppData): List<FormatStatus> {
    fun Lot.rank() = if (free > 0) 0 else if (free == 0) 1 else 2
    val old = before.status().associateBy { it.id }
    return after.status().filter { s ->
        val was = old[s.id]
        // Un formato mai avuto era già a zero: comprarne poche non è scendere sotto soglia.
        s.level > (if (was?.unused == true) Level.EMPTY else was?.level ?: Level.OK) || s.split && s.lots.any { lot ->
            lot.rank() > (was?.lots?.firstOrNull { it.id == lot.id }?.rank() ?: 0)
        }
    }
}

// --- ricerca e ordinamento ---

enum class SortKey(val label: String, val firstAscending: Boolean) {
    ADDED("Inserimento", true), NAME("Nome", true), PRICE("Prezzo", false)
}

data class Sort(val key: SortKey = SortKey.ADDED, val ascending: Boolean = true) {
    fun tap(next: SortKey) = if (next == key) copy(ascending = !ascending) else Sort(next, next.firstAscending)
}

/** Le voci della legenda del magazzino, che toccate filtrano l'elenco. */
enum class StockFilter(val label: String, val matches: (FormatStatus) -> Boolean) {
    FREE("Libere", { it.free > 0 }),
    RESERVED("Riservate a un gioco", { it.reserved > 0 }),
    BUY("Pack da comprare", { it.packsToBuy > 0 }),
}

/** Per cercare: "Pokémon" e "pokemon" sono uguali. */
fun plain(text: String) = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

/** "63.5 x 88" e "63,5×88" diventano uguali. */
private fun sizeKey(text: String) = plain(text)
    .filterNot { it.isWhitespace() }
    .replace('.', ',')
    .replace(Regex("(?<=\\d)[x*]"), "×")

fun List<FormatStatus>.search(query: String): List<FormatStatus> {
    val q = sizeKey(query)
    return filter { sizeKey(it.format.name).contains(q) }
}

fun List<GameStatus>.search(query: String, formats: List<SleeveFormat>): List<GameStatus> {
    val text = plain(query.trim())
    if (text.isEmpty()) return this
    val size = sizeKey(query)
    val matching = if (size.any { it.isDigit() }) {
        formats.filter { sizeKey(it.name).contains(size) }.map { it.id }.toSet()
    } else emptySet()
    return filter { plain(it.game.name).contains(text) || it.game.needs.keys.any(matching::contains) }
}

/** Con più filtri insieme si vede ciò che ne rispetta almeno uno; senza filtri, tutto. */
fun List<FormatStatus>.keep(filters: Set<StockFilter>) = if (filters.isEmpty()) this else filter { s -> filters.any { it.matches(s) } }

/** I giochi che usano almeno uno di questi formati; senza formati, tutti. */
fun List<GameStatus>.using(formatIds: Set<String>) =
    if (formatIds.isEmpty()) this else filter { g -> g.game.needs.keys.any(formatIds::contains) }

/** Per prezzo, chi non ne ha uno resta in fondo in tutti e due i versi. */
fun List<GameStatus>.sort(sort: Sort, data: AppData): List<GameStatus> {
    if (sort.key == SortKey.PRICE) {
        val (known, unknown) = map { it to data.costLines(it.game).cost() }.partition { it.second.known > 0 }
        val ordered = if (sort.ascending) known.sortedBy { it.second.total } else known.sortedByDescending { it.second.total }
        return (ordered + unknown).map { it.first }
    }
    val alphabetical = italianOrder()
    val ordered = when (sort.key) {
        SortKey.NAME -> sortedWith { a, b -> alphabetical.compare(a.game.name, b.game.name) }
        else -> this
    }
    return if (sort.ascending) ordered else ordered.reversed()
}

/** "Più usate" si propone solo con almeno un gioco imbustato di cui si sanno le sleeves. */
val AppData.lowSorts: List<LowSort> get() = LowSort.entries.filter { it != LowSort.USED || sleevedCount() > 0 }

/** L'ordine che vale adesso: se la collezione si svuota, da "Più usate" si torna alla misura. */
val AppData.lowOrder: LowSort get() = lowSort.takeIf { it in lowSorts } ?: LowSort.SIZE

/** Scegliendo di nuovo la misura si inverte. */
fun AppData.sortLow(next: LowSort) = copy(lowSort = next, largestFirst = next == LowSort.SIZE && lowOrder == LowSort.SIZE && !largestFirst)

/** Quante sleeves di ogni formato (per nome, come in [CostLine]) ci sono nei giochi imbustati. */
fun AppData.usedSleeves(): Map<String, Int> = collection.flatMap { it.lines }.groupingBy { it.format }.fold(0) { sum, line -> sum + line.count }

/** I formati da controllare, nell'ordine scelto; a parità, per misura. */
fun AppData.lowStock(all: List<FormatStatus> = status()): List<FormatStatus> {
    val low = all.filter { it.needsAttention }
    return when (lowOrder) {
        LowSort.SIZE -> if (largestFirst) low.reversed() else low
        // Sotto quelle richieste: prima ciò che si compra lo stesso (il +1 a zero), in fondo gli zeri che non servono.
        LowSort.REQUESTED -> low.sortedWith(compareBy({ -it.reserved }, { if (it.packsToBuy > 0) 0 else if (it.free > 0) 1 else 2 }))
        // Può mancare una marca anche se le altre hanno sleeves libere.
        LowSort.MISSING -> low.sortedWith(compareBy({ s -> -s.lots.sumOf { max(0, -it.free) } }, { it.free }))
        LowSort.USED -> usedSleeves().let { used -> low.sortedWith(compareBy({ -(used[it.format.name] ?: 0) }, { -it.reserved })) }
    }
}

// --- traguardi ---

/** [step] è il traguardo raggiunto, [count] quanti sono adesso i giochi imbustati. */
data class Milestone(val step: Int, val count: Int)

/** 10, 25, 50, 100 e poi ogni 100; 0 = nessuno. */
fun milestoneFor(count: Int): Int = if (count >= 100) count / 100 * 100 else listOf(50, 25, 10).firstOrNull { count >= it } ?: 0

/** Contano solo i giochi con le sleeves indicate: importare la collezione da BGG non è un traguardo. */
private fun AppData.sleevedCount() = collection.count { !it.bare }

/** Il traguardo da festeggiare, null se non ce n'è uno nuovo. */
fun AppData.milestone(): Milestone? {
    val count = sleevedCount()
    return milestoneFor(count).takeIf { it > thanked }?.let { Milestone(it, count) }
}

/** Non lo mostra più fino al prossimo; annullare uno swipe e rifarlo non lo riporta. */
fun AppData.closeMilestone(): AppData = copy(thanked = maxOf(thanked, milestoneFor(sleevedCount())))

/** Da quanti giochi imbustati si chiede un parere: prima è presto, e a 10 c'è già il primo traguardo. */
const val SURVEY_AFTER = 5

/** In dashboard c'è l'avviso del sondaggio? */
val AppData.asksSurvey: Boolean get() = !surveyed && sleevedCount() >= SURVEY_AFTER
