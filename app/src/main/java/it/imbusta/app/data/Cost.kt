package it.imbusta.app.data

import kotlinx.serialization.Serializable

// Prezzi e costi sono sempre in centesimi. Un prezzo null = non scritto, che non vale zero.

/** 999,99 € */
const val MAX_PRICE = 99_999

/** Le sleeves di un formato usate da un gioco, con il prezzo del pack da cui vengono. */
@Serializable
data class CostLine(
    /** "63,5 × 88": scritto per esteso, così resta anche se il formato viene modificato o eliminato. */
    val format: String,
    val brand: String? = null,
    val count: Int,
    val price: Int? = null,
    val pack: Int = PACK,
    /** Il prezzo mancava quando il gioco è stato imbustato, ed è stato aggiunto dopo. */
    val late: Boolean = false,
) {
    val name get() = format + if (brand == null) "" else ", $brand"

    /** Arrotondato al centesimo, metà in su. */
    val cost: Int? get() = price?.let { ((2L * count * it + pack) / (2L * pack)).toInt() }
}

/** Un gioco della collezione: è già imbustato, quindi non cambia più, nemmeno se cambiano i prezzi. */
@Serializable
data class SleevedGame(
    /** Lo stesso id dello swipe, per toglierlo se lo swipe si annulla. */
    val id: String,
    val name: String,
    val at: Long,
    /** Vuoto = messo in collezione da BoardGameGeek, senza dire quali sleeves usa. */
    val lines: List<CostLine>,
    /** Come [Game.bgg]. */
    val bgg: String? = null,
) {
    val bare get() = lines.isEmpty()
    val count get() = lines.sumOf { it.count }
    val cost get() = lines.cost()
}

/** [total] somma i costi già arrotondati, quelli che si vedono. [known] su [lines] righe hanno un prezzo. */
data class Cost(val total: Int, val known: Int, val lines: Int) {
    val complete get() = known == lines
}

fun List<CostLine>.cost() = Cost(sumOf { (it.cost ?: 0).toLong() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), count { it.price != null }, size)

/** 1234 -> "12,34 €", con lo spazio che non va a capo. */
fun euro(cents: Int) = "${decimals(cents)}\u00A0€".let { if (cents < 100_000) it else it.replace(Regex("""\B(?=(\d{3})+,)"""), ".") }

/** 350 -> "3,50" */
fun decimals(cents: Int) = "${cents / 100},${(cents % 100).toString().padStart(2, '0')}"

/** "3,5", "3.50 €" -> 350; null se non è un prezzo. */
fun cents(text: String): Int? {
    val clean = text.filterNot { it.isWhitespace() || it == '\u00A0' || it == '€' }.replace('.', ',')
    if (!Regex("""\d{1,3}(,\d{0,2})?""").matches(clean)) return null
    return clean.substringBefore(',').toInt() * 100 + clean.substringAfter(',', "").padEnd(2, '0').toInt()
}

/** Il costo di una sleeve, fino al centesimo di centesimo: pack da 100 a 3,50 € -> "0,035 €" */
fun single(price: Int, pack: Int): String {
    val parts = (2L * price * 100 + pack) / (2L * pack) // decimillesimi di euro
    val rest = (parts % 10_000).toString().padStart(4, '0').trimEnd('0').padEnd(2, '0')
    return "${parts / 10_000},$rest\u00A0€"
}

/** Il prezzo scritto per i pack di questa marca, o per quelli senza marca. Per sapere quanto costano serve [priceOf]. */
fun SleeveFormat.ownPrice(brandId: String?): Int? = brands.firstOrNull { it.id == brandId }.let { if (it == null) price else it.price }

/** Quanto costa un pack: il suo prezzo o, se non ce l'ha o non conta, quello generale. */
fun AppData.priceOf(format: SleeveFormat, brandId: String?): Int? = format.ownPrice(brandId).takeIf { customPrices } ?: basePrice

/**
 * Un prezzo scritto fuori dalle impostazioni, in una marca, in un formato o in un gioco. Se vale il prezzo generale e questo è
 * diverso si passa ai personalizzati; lasciarlo vuoto vuol dire tenere il generale.
 */
fun AppData.learnPrice(formatId: String, brandId: String?, price: Int?): AppData = when {
    customPrices -> setPrice(formatId, brandId, price)
    price == null || price == basePrice -> this
    else -> copy(customPrices = true).setPrice(formatId, brandId, price)
}

/** C'è almeno un prezzo scritto per un formato o una marca. */
val AppData.hasPrices get() = formats.any { f -> f.price != null || f.brands.any { it.price != null } }

fun AppData.setPrice(formatId: String, brandId: String?, price: Int?) = copy(formats = formats.map { f ->
    when {
        f.id != formatId -> f
        brandId == null -> f.copy(price = price)
        else -> f.copy(brands = f.brands.map { if (it.id == brandId) it.copy(price = price) else it })
    }
})

/** Le righe di un gioco da imbustare: vale il prezzo solo suo, se ce l'ha, altrimenti quello delle impostazioni. */
fun AppData.costLines(game: Game): List<CostLine> = formats.mapNotNull { f ->
    game.needs[f.id]?.let { n -> costLine(f, game.brandIn(f), n, game.prices[f.id]) }
}

fun AppData.costLine(format: SleeveFormat, brandId: String?, count: Int, own: Int? = null) =
    CostLine(format.name, format.brands.firstOrNull { it.id == brandId }?.name, count, own ?: priceOf(format, brandId), format.packOf(brandId))

/** Un prezzo scritto in un gioco e diverso da quello delle impostazioni. */
data class PriceChange(val formatId: String, val brandId: String?, val name: String, val from: Int, val to: Int)

/**
 * I prezzi di [game] su cui chiedere: solo quelli appena cambiati e che nelle impostazioni ci sono già.
 * Con il prezzo generale non si chiede: cambiarlo da un gioco lo cambierebbe a tutti i pack.
 */
fun AppData.priceChanges(game: Game): List<PriceChange> {
    if (!customPrices) return emptyList()
    val old = games.firstOrNull { it.id == game.id }
    return formats.mapNotNull { f ->
        val to = game.prices[f.id]?.takeIf { f.id in game.needs } ?: return@mapNotNull null
        val brand = game.brandIn(f)
        val from = priceOf(f, brand) ?: return@mapNotNull null
        val known = old != null && old.prices[f.id] == to && old.brandIn(f) == brand
        if (from == to || known) null else PriceChange(f.id, brand, costLine(f, brand, 0).name, from, to)
    }
}

/**
 * Salva il gioco con i suoi prezzi. Con [update] quelli cambiati passano nelle impostazioni, altrimenti restano
 * solo del gioco. Un prezzo che nelle impostazioni mancava ci va sempre.
 */
fun AppData.savePriced(game: Game, update: Boolean): AppData {
    val changed = if (update) priceChanges(game).map { it.formatId }.toSet() else emptySet()
    var next = this
    val own = game.prices.filter { (id, price) ->
        val format = formats.firstOrNull { it.id == id }?.takeIf { id in game.needs } ?: return@filter false
        val brand = game.brandIn(format)
        val general = priceOf(format, brand)
        if (general == null || id in changed) {
            next = next.learnPrice(id, brand, price)
            false
        } else general != price
    }
    return next.saveGame(game.copy(prices = own))
}

// --- collezione ---

/**
 * Dà un prezzo alle righe della collezione che non ce l'hanno, se ora quel formato e quella marca ne hanno uno.
 * I prezzi già presenti non si toccano.
 */
fun AppData.completeCollection(): AppData {
    if (collection.all { it.cost.complete }) return this
    return copy(collection = collection.map { g -> g.copy(lines = g.lines.map { if (it.price == null) today(it) ?: it else it }) })
}

/** La riga con il prezzo di oggi, e il pack di oggi, che può avere un'altra misura. null = oggi non c'è un prezzo. */
private fun AppData.today(line: CostLine): CostLine? {
    val format = formats.firstOrNull { it.name == line.format } ?: return null
    val id = if (line.brand == null) null else (format.brands.firstOrNull { it.name.equals(line.brand, ignoreCase = true) } ?: return null).id
    return priceOf(format, id)?.let { line.copy(price = it, pack = format.packOf(id), late = true) }
}

/** Un gioco della collezione che cambierebbe costo. */
data class CollectionFix(val game: SleevedGame, val fixed: SleevedGame)

/**
 * I giochi da correggere dopo che i prezzi sono passati da quelli di [before] a questi: contano solo i prezzi
 * cambiati e solo le righe con un prezzo aggiunto dopo. Quelli del giorno in cui si è imbustato non si toccano.
 */
fun AppData.collectionFixes(before: AppData): List<CollectionFix> {
    if (formats == before.formats && basePrice == before.basePrice && customPrices == before.customPrices) return emptyList()
    return collection.mapNotNull { g ->
        // Prima il formato poteva avere un altro nome.
        val old = before.collection.firstOrNull { it.id == g.id }?.lines
        val lines = g.lines.mapIndexed { i, line ->
            val now = if (line.late) today(line) else null
            if (now == null || now.price == line.price || now.price == before.today(old?.getOrNull(i) ?: line)?.price) line else now
        }
        if (lines == g.lines) null else CollectionFix(g, g.copy(lines = lines))
    }
}

fun AppData.correctCollection(fixes: List<CollectionFix>): AppData {
    val fixed = fixes.associate { it.game.id to it.fixed }
    return copy(collection = collection.map { fixed[it.id] ?: it })
}

enum class CollectionKey(val label: String, val firstAscending: Boolean) {
    DATE("Data", false), NAME("Nome", true), PRICE("Prezzo", false)
}

data class CollectionSort(val key: CollectionKey = CollectionKey.DATE, val ascending: Boolean = key.firstAscending) {
    fun tap(next: CollectionKey) = if (next == key) copy(ascending = !ascending) else CollectionSort(next)
}

fun List<SleevedGame>.named(query: String) = plain(query.trim()).let { q -> filter { plain(it.name).contains(q) } }

/** Per prezzo, chi non ne ha uno resta in fondo in tutti e due i versi. */
fun List<SleevedGame>.sort(sort: CollectionSort): List<SleevedGame> {
    val collator = java.text.Collator.getInstance(java.util.Locale.ITALIAN)
    val order: Comparator<SleevedGame> = when (sort.key) {
        CollectionKey.DATE -> compareBy { it.at }
        CollectionKey.NAME -> Comparator { a, b -> collator.compare(a.name, b.name) }
        CollectionKey.PRICE -> compareBy { it.cost.total }
    }
    val sorted = sortedWith(if (sort.ascending) order else order.reversed())
    return if (sort.key == CollectionKey.PRICE) sorted.partition { it.cost.known > 0 }.let { it.first + it.second } else sorted
}
