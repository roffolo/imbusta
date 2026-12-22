package it.imbusta.app.data

import kotlin.math.max
import kotlin.math.min

enum class Level { OK, LOW, EMPTY, MISSING }

/** Un formato con i conti già fatti. */
data class FormatStatus(val format: SleeveFormat, val reserved: Int, val threshold: Int) {
    val id get() = format.id
    val stock get() = format.stock
    val free = format.stock - reserved
    val level = when {
        free < 0 -> Level.MISSING
        free == 0 -> Level.EMPTY
        free < threshold -> Level.LOW
        else -> Level.OK
    }

    /** A zero o sotto si propone sempre almeno un pack. */
    val packsToBuy = if (free > 0) 0 else max(1, packsFor(-free))
    val needsAttention get() = level != Level.OK

    /** Quota riservata di ciò che c'è in casa, da 0 a 1. */
    val reservedShare = if (format.stock <= 0) 0f else min(1f, reserved.toFloat() / format.stock)
}

/** Un gioco con la copertura calcolata in ordine di inserimento. */
data class GameStatus(val game: Game, val missing: Int, val packsToBuy: Int)

fun packsFor(sleeves: Int): Int = (sleeves + PACK - 1) / PACK

fun AppData.reserved(formatId: String, except: String? = null): Int =
    games.sumOf { if (it.id == except) 0 else it.needs[formatId] ?: 0 }

fun AppData.status(): List<FormatStatus> =
    formats.map { FormatStatus(it, reserved(it.id), it.threshold ?: baseThreshold) }

fun AppData.gameStatus(): List<GameStatus> {
    val left = formats.associate { it.id to max(0, it.stock) }.toMutableMap()
    return games.map { game ->
        var missing = 0
        var packs = 0
        game.needs.forEach { (id, need) ->
            val available = left[id] ?: 0
            val short = max(0, need - available)
            missing += short
            packs += packsFor(short)
            left[id] = max(0, available - need)
        }
        GameStatus(game, missing, packs)
    }
}

private fun clampStock(v: Int) = v.coerceIn(-MAX_STOCK, MAX_STOCK)

private fun AppData.mapStock(change: (SleeveFormat) -> Int): AppData =
    copy(formats = formats.map { it.copy(stock = clampStock(change(it))) })

fun AppData.addPacks(formatId: String, packs: Int) =
    mapStock { if (it.id == formatId) it.stock + packs * PACK else it.stock }

fun AppData.takeSleeves(formatId: String, count: Int) =
    mapStock { if (it.id == formatId) it.stock - count else it.stock }

fun AppData.setStock(values: Map<String, Int>) = mapStock { values[it.id] ?: it.stock }

/** Aggiunge il gioco in fondo, o lo aggiorna al suo posto se esiste già. */
fun AppData.saveGame(game: Game): AppData =
    if (games.any { it.id == game.id }) copy(games = games.map { if (it.id == game.id) game else it })
    else copy(games = games + game)

/** [used] = imbustato: scala le sleeves. Altrimenti elimina soltanto. */
fun AppData.removeGame(gameId: String, used: Boolean, swipeId: String): AppData {
    val game = games.firstOrNull { it.id == gameId } ?: return this
    val next = if (used) mapStock { it.stock - (game.needs[it.id] ?: 0) } else this
    return next.copy(
        games = games - game,
        history = (listOf(SwipeEntry(swipeId, game, used)) + history).take(MAX_HISTORY),
    )
}

fun AppData.undoSwipe(swipeId: String): AppData {
    val entry = history.firstOrNull { it.id == swipeId } ?: return this
    // Torna al suo posto per data di inserimento, qualunque sia l'ordine in cui si annullano gli swipe.
    val place = games.indexOfFirst { it.addedAt > entry.game.addedAt }.takeIf { it >= 0 } ?: games.size
    val restored = games.toMutableList().apply { add(place, entry.game) }
    val next = if (entry.used) mapStock { it.stock + (entry.game.needs[it.id] ?: 0) } else this
    return next.copy(games = restored, history = history - entry)
}

fun AppData.setThreshold(formatId: String, value: Int?) =
    copy(formats = formats.map { if (it.id == formatId) it.copy(threshold = value) else it })

/** Formati che con questo cambiamento sono appena scesi sotto soglia (o a zero). */
fun newlyLow(before: AppData, after: AppData): List<FormatStatus> {
    val old = before.status().associate { it.id to it.level }
    return after.status().filter { it.needsAttention && (old[it.id] ?: Level.OK) < it.level }
}

// --- ricerca e ordinamento ---

enum class SortKey(val label: String, val firstAscending: Boolean) {
    ADDED("Inserimento", true), NAME("Nome", true), CARDS("Carte", false)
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

/** "63.5 x 88" e "63,5×88" diventano uguali. */
private fun sizeKey(text: String) = text.lowercase()
    .filterNot { it.isWhitespace() }
    .replace('.', ',')
    .replace(Regex("(?<=\\d)[x*]"), "×")

fun List<FormatStatus>.search(query: String): List<FormatStatus> {
    val q = sizeKey(query)
    return filter { sizeKey(it.format.name).contains(q) }
}

fun List<GameStatus>.search(query: String, formats: List<SleeveFormat>): List<GameStatus> {
    val text = query.trim().lowercase()
    if (text.isEmpty()) return this
    val size = sizeKey(query)
    val matching = if (size.any { it.isDigit() }) {
        formats.filter { sizeKey(it.name).contains(size) }.map { it.id }.toSet()
    } else emptySet()
    return filter { it.game.name.lowercase().contains(text) || it.game.needs.keys.any(matching::contains) }
}

/** Con più filtri insieme si vede ciò che ne rispetta almeno uno; senza filtri, tutto. */
fun List<FormatStatus>.keep(filters: Set<StockFilter>) = if (filters.isEmpty()) this else filter { s -> filters.any { it.matches(s) } }

/** I giochi che usano almeno uno di questi formati; senza formati, tutti. */
fun List<GameStatus>.using(formatIds: Set<String>) =
    if (formatIds.isEmpty()) this else filter { g -> g.game.needs.keys.any(formatIds::contains) }

fun List<GameStatus>.sort(sort: Sort): List<GameStatus> {
    val collator = java.text.Collator.getInstance(java.util.Locale.ITALIAN)
    val ordered = when (sort.key) {
        SortKey.ADDED -> this
        SortKey.NAME -> sortedWith { a, b -> collator.compare(a.game.name, b.game.name) }
        SortKey.CARDS -> sortedBy { it.game.total }
    }
    return if (sort.ascending) ordered else ordered.reversed()
}
