package it.imbusta.app.data

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.UUID

class TransferException(message: String) : Exception(message)

enum class FileKind(val label: String, val extension: String, val mime: String) {
    CSV("CSV", "csv", "text/csv"),
    EXCEL("Excel", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
}

/** Le due metà di un'esportazione: quello che si ha e come è impostata l'app. */
enum class Part(val label: String, private val file: String) {
    DATA("Magazzino", "imbusta"),
    OPTIONS("Opzioni", "imbusta-opzioni");

    fun fileName(kind: FileKind, day: LocalDate = LocalDate.now()) = "$file-$day.${kind.extension}"
}

/** Le opzioni lette da un file; null = il file non ne parla e resta quella di questo telefono. */
@Serializable
data class Options(
    val custom: Boolean? = null,
    val baseThreshold: Int? = null,
    /** Misura e nome del formato con la sua soglia. Si cerca il formato solo dopo aver importato il magazzino. */
    val limits: List<Pair<SleeveFormat, Int>> = emptyList(),
    val buyAtZero: Boolean? = null,
    val notify: Boolean? = null,
    val costs: Boolean? = null,
    val swipe: Boolean? = null,
    val greyUnused: Boolean? = null,
    val customPrices: Boolean? = null,
    val basePrice: Int? = null,
) {
    fun applyTo(data: AppData): AppData {
        val found = limits.mapNotNull { (f, n) -> data.formats.matching(f)?.let { it.id to n } }.toMap()
        return data.copy(
            // Un'esportazione elenca tutte le soglie proprie: chi non c'è usa la generale.
            formats = data.formats.map { f -> if (f.id in found || custom != null) f.copy(threshold = found[f.id]) else f },
            customThresholds = custom ?: data.customThresholds,
            baseThreshold = baseThreshold ?: data.baseThreshold,
            buyAtZero = buyAtZero ?: data.buyAtZero,
            notify = notify ?: data.notify,
            costs = costs ?: data.costs,
            swipe = swipe ?: data.swipe,
            greyUnused = greyUnused ?: data.greyUnused,
            customPrices = customPrices ?: data.customPrices,
            // Un'esportazione dice sempre quale dei due vale: senza il generale vuol dire che non era scritto.
            basePrice = if (customPrices != null) basePrice else basePrice ?: data.basePrice,
        )
    }

    /** I formati con una soglia che in [data] non esistono. */
    fun missingIn(data: AppData): List<String> = limits.map { it.first }.filter { data.formats.matching(it) == null }.map { it.name }
}

/** Quello che si sta per importare, da uno o più file. [files] dice da quale file viene ogni parte. */
@Serializable
data class Incoming(val data: Imported? = null, val options: Options? = null, val files: Map<Part, String> = emptyMap()) {
    /** Le esportazioni di prima della 1.4.5 hanno già le soglie, le tabelle scritte a mano non c'entrano con le opzioni. */
    val lacksOptions get() = options == null && data?.games != null && data.baseThreshold == null

    fun applyTo(to: AppData): AppData = (data?.applyTo(to) ?: to).let { options?.applyTo(it) ?: it }.markOwned().let {
        // I prezzi letti devono contare: qui un prezzo generale non c'è ancora.
        if (data?.priced == true && options?.customPrices == null && it.basePrice == null) it.copy(customPrices = true) else it
    }

    fun named(file: String) = copy(files = buildMap {
        if (data != null) put(Part.DATA, file)
        if (options != null) put(Part.OPTIONS, file)
    })

    operator fun plus(other: Incoming): Incoming {
        if (data != null && other.data != null) throw TransferException("Hai scelto due file di magazzino e giochi: scegline uno solo.")
        if (options != null && other.options != null) throw TransferException("Hai scelto due file di opzioni: scegline uno solo.")
        return Incoming(data ?: other.data, options ?: other.options, files + other.files)
    }
}

/**
 * Magazzino e giochi letti da un file. [games] null = il file ha solo quantità, quindi giochi e soglie
 * di questo telefono non si toccano. [brands] sono le marche lette, per formato; [created] i formati che
 * su questo telefono non ci sono. [custom] dice se valgono le soglie dei formati, null = il file viene da
 * una versione che non lo scriveva. [complete] = il file elenca tutti i formati, quindi quelli che mancano erano
 * stati eliminati.
 */
@Serializable
data class Imported(
    val stock: Map<String, Int>,
    val thresholds: Map<String, Int?> = emptyMap(),
    val baseThreshold: Int? = null,
    val games: List<Game>? = null,
    val brands: Map<String, List<Brand>> = emptyMap(),
    val created: List<SleeveFormat> = emptyList(),
    val custom: Boolean? = null,
    val complete: Boolean = false,
    /** Formati di [laterFormats] che chi ha esportato aveva eliminato. */
    val removed: Set<String> = emptySet(),
    /** Sleeves per pack dei formati, senza marca. */
    val packs: Map<String, Int> = emptyMap(),
    /** Prezzi dei pack senza marca; null = il file non ha i prezzi, quindi qui restano quelli che ci sono. */
    val prices: Map<String, Int>? = null,
    /** null = il file viene da una versione senza collezione, quindi quella di questo telefono resta. */
    val collection: List<SleevedGame>? = null,
    /** Formati che hanno avuto sleeves in casa, anche se ora sono a zero. */
    val owned: Set<String> = emptySet(),
    /** Formati lasciati com'erano: qui sono divisi per marca e la tabella non dice di quale marca parla. */
    val skipped: List<String> = emptyList(),
) {
    /** Nel file c'è almeno un prezzo di un pack. */
    val priced get() = !prices.isNullOrEmpty() || brands.values.any { list -> list.any { it.price != null } }
    val formatIds: Set<String> get() = stock.keys + brands.keys + created.map { it.id }

    fun applyTo(data: AppData): AppData {
        val next = data.copy(
            formats = (kept(data.formats) + created).map { f ->
                val read = brands[f.id].orEmpty()
                when {
                    f.id !in formatIds -> f
                    // Un'esportazione sostituisce tutto, anche le marche che non contiene.
                    games != null -> f.copy(stock = stock[f.id] ?: 0, brands = read, pack = packs[f.id] ?: PACK, price = if (prices == null) f.price else prices[f.id])
                    else -> f.copy(
                        stock = stock[f.id] ?: f.stock,
                        pack = packs[f.id] ?: f.pack,
                        price = prices?.get(f.id) ?: f.price,
                        brands = f.brands.map { b -> read.firstOrNull { it.id == b.id } ?: b } +
                            read.filter { r -> f.brands.none { it.id == r.id } },
                    )
                }.let { if (f.id in thresholds) it.copy(threshold = thresholds[f.id]) else it }
                    .let { if (f.id in owned) it.copy(owned = true) else it }
            },
            baseThreshold = baseThreshold ?: data.baseThreshold,
            collection = collection ?: data.collection,
            customThresholds = custom ?: (data.customThresholds || thresholds.values.any { it != null }),
        )
        // Gli swipe annullabili si riferiscono ai giochi di prima: con giochi nuovi non valgono più.
        // Una collezione che arriva da un altro telefono non è un traguardo raggiunto adesso.
        val calm = if (collection == null) next else next.closeMilestone().run { copy(surveyed = surveyed || asksSurvey) }
        return if (games == null) calm else calm.copy(games = games, history = emptyList())
    }

    /** I formati vuoti che un'esportazione non contiene erano stati eliminati: spariscono anche qui. */
    private fun kept(formats: List<SleeveFormat>) =
        if (!complete || formatIds.isEmpty()) formats
        else formats.filter { it.id in formatIds || (it.id in laterFormats && it.id !in removed) || it.stock != 0 || it.brands.isNotEmpty() }
}

/**
 * Esporta e importa due tabelle, uguali per CSV (due file) ed Excel (due fogli).
 * Magazzino: una riga per formato, una per ogni marca, una per ogni formato usato da un gioco.
 * Opzioni: una riga per opzione e una per ogni formato con una soglia sua.
 * Fino alla 1.4.4 le soglie stavano nella prima tabella: si leggono ancora.
 * Le colonne Marca, Sleeves per pack e Prezzo pack ci sono solo se servono. Prezzo pack dice anche che il file
 * contiene la collezione, una riga "Imbustato" per ogni formato usato. Un gioco senza sleeves ha una riga sola, senza
 * formato né quantità. Già avuto segna i formati finiti, per non scambiarli con quelli mai usati.
 * Codice BGG fa riconoscere i giochi di BoardGameGeek anche se hanno cambiato nome.
 */
object Transfer {
    private const val TYPE = "Tipo"
    private const val NAME = "Nome"
    private const val FORMAT = "Formato"
    private const val COUNT = "Sleeves"
    private const val LIMIT = "Soglia"
    private const val ADDED = "Inserito"
    private const val BRAND = "Marca"
    private const val PACK_SIZE = "Sleeves per pack"
    private const val PRICE = "Prezzo pack"
    private const val LATE = "Prezzo aggiunto dopo"
    private const val OWNED = "Già avuto"
    private const val CODE = "Codice BGG"

    private const val ROW_FORMAT = "Magazzino"
    private const val ROW_GAME = "Gioco"
    private const val ROW_SLEEVED = "Imbustato"
    private const val ROW_REMOVED = "Eliminato"
    private const val ROW_BASE = "Soglia generale"

    private const val OPTION = "Opzione"
    private const val VALUE = "Valore"
    private const val OPTION_LIMIT = "Soglia"
    private const val OPTION_FORMAT_LIMIT = "Soglia per formato"
    private const val OPTION_STOCK = "Tieni sempre una scorta"
    private const val OPTION_NOTIFY = "Avvisami sul telefono"
    private const val OPTION_SWIPE = "Swipe sui giochi"
    private const val OPTION_COSTS = "Calcola il costo dei giochi"

    private const val OPTION_PRICE = "Prezzo dei pack"
    private const val OPTION_BASE_PRICE = "Prezzo generale di un pack"
    private const val PRICE_BASE = "Generale"
    private const val PRICE_CUSTOM = "Personalizzato"
    private const val OPTION_UNUSED = "Formati mai usati"

    private const val UNUSED_GREY = "Grigi"
    private const val UNUSED_RED = "Rossi"
    private const val LIMIT_BASE = "Generale"
    private const val LIMIT_CUSTOM = "Personalizzata"

    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** Il contenuto di ogni file da salvare: con Excel le due parti stanno nello stesso. */
    fun encode(data: AppData, kind: FileKind, parts: Set<Part> = Part.entries.toSet(), zone: ZoneId = ZoneId.systemDefault()): Map<Part, ByteArray> {
        val tables = Part.entries.filter { it in parts }.associateWith { if (it == Part.DATA) dataRows(data, zone) else optionRows(data) }
        return when (kind) {
            FileKind.CSV -> tables.mapValues { Csv.write(it.value) }
            FileKind.EXCEL -> if (tables.isEmpty()) emptyMap() else mapOf(
                tables.keys.first() to Xlsx.write(tables.map { (part, rows) ->
                    Xlsx.Sheet(part.label, if (part == Part.DATA) listOf(18, 34, 24, 10, 22, 24, 16, 14, 22, 12, 14) else listOf(28, 24, 18), rows)
                }),
            )
        }
    }

    private fun dataRows(data: AppData, zone: ZoneId) = buildList<List<Any?>> {
        val priced = data.costs || data.collection.isNotEmpty() || data.games.any { it.prices.isNotEmpty() } ||
            data.hasPrices
        val late = data.collection.any { g -> g.lines.any { it.late } }
        val detailed = priced || data.formats.any { it.brands.isNotEmpty() || it.pack != PACK }
        // I formati con sleeves in casa si riconoscono da soli.
        fun finished(f: SleeveFormat) = f.owned && f.stock <= 0 && f.brands.all { it.stock <= 0 }
        val marked = data.formats.any(::finished)
        val coded = data.games.any { it.bgg != null } || data.collection.any { it.bgg != null }
        fun time(at: Long) = stamp.format(Instant.ofEpochMilli(at).atZone(zone))
        fun row(vararg cells: Any?, brand: String? = null, pack: Int? = null, price: Int? = null, added: Boolean = false, owned: Boolean = false, bgg: String? = null) = add(buildList {
            addAll(cells)
            if (detailed) { add(brand); add(pack) }
            if (priced) add(price?.let(::decimals))
            if (late) add(if (added) "Sì" else null)
            if (marked) add(if (owned) "Sì" else null)
            if (coded) add(bgg?.toInt())
        })
        add(listOf(TYPE, NAME, FORMAT, COUNT, ADDED) + listOfNotNull(BRAND.takeIf { detailed }, PACK_SIZE.takeIf { detailed }, PRICE.takeIf { priced }, LATE.takeIf { late }, OWNED.takeIf { marked }, CODE.takeIf { coded }))
        data.formats.forEach { f ->
            row(ROW_FORMAT, null, sizeText(f), f.stock, null, pack = f.pack, price = f.price, owned = finished(f))
            f.brands.forEach { row(ROW_FORMAT, null, sizeText(f), it.stock, null, brand = it.name, pack = it.pack, price = it.price) }
        }
        data.missingDefaults().filter { it.id in laterFormats }.forEach { row(ROW_REMOVED, null, sizeText(it), null, null) }
        data.games.forEach { g ->
            if (g.bare) row(ROW_GAME, g.name, null, null, time(g.addedAt), bgg = g.bgg)
            data.formats.forEach { f ->
                g.needs[f.id]?.let { n ->
                    val brand = g.brandIn(f)
                    row(ROW_GAME, g.name, sizeText(f), n, time(g.addedAt), brand = f.brands.firstOrNull { it.id == brand }?.name, price = g.prices[f.id], bgg = g.bgg)
                }
            }
        }
        data.collection.forEach { g ->
            if (g.bare) row(ROW_SLEEVED, g.name, null, null, time(g.at), bgg = g.bgg)
            g.lines.forEach { row(ROW_SLEEVED, g.name, it.format.replace(" × ", " x "), it.count, time(g.at), brand = it.brand, pack = it.pack, price = it.price, added = it.late, bgg = g.bgg) }
        }
    }

    private fun optionRows(data: AppData): List<List<Any?>> {
        fun yes(on: Boolean) = if (on) "Sì" else "No"
        return listOf(
            listOf(OPTION, FORMAT, VALUE),
            listOf(OPTION_LIMIT, null, if (data.customThresholds) LIMIT_CUSTOM else LIMIT_BASE),
            listOf(ROW_BASE, null, data.baseThreshold),
        ) + data.formats.filter { it.threshold != null }.map { listOf(OPTION_FORMAT_LIMIT, sizeText(it), it.threshold) } + listOf(
            listOf(OPTION_STOCK, null, yes(data.buyAtZero)),
            listOf(OPTION_NOTIFY, null, yes(data.notify)),
            listOf(OPTION_SWIPE, null, yes(data.swipe)),
            listOf(OPTION_COSTS, null, yes(data.costs)),
            listOf(OPTION_PRICE, null, if (data.customPrices) PRICE_CUSTOM else PRICE_BASE),
        ) + listOfNotNull(data.basePrice?.let { listOf(OPTION_BASE_PRICE, null, decimals(it)) }) + listOf(
            listOf(OPTION_UNUSED, null, if (data.greyUnused) UNUSED_GREY else UNUSED_RED),
        )
    }

    private fun sizeText(f: SleeveFormat) = "${mm(f.width)} x ${mm(f.height)} ${f.title}".trim()

    fun decode(bytes: ByteArray, formats: List<SleeveFormat>, zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): Incoming {
        fun starts(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
        val tables = when {
            starts(0x50, 0x4B) -> Xlsx.read(bytes)
            starts(0xD0, 0xCF, 0x11, 0xE0) -> throw TransferException("Questo è un vecchio file .xls: aprilo in Excel e salvalo come .xlsx o CSV.")
            else -> {
                val text = decodeText(bytes)
                if (text.trimStart().startsWith("{")) throw TransferException("I file JSON non si usano più: serve un file CSV o Excel.")
                listOf(Csv.read(text))
            }
        }.filter { rows -> rows.any { row -> row.any(String::isNotBlank) } }
        val options = tables.firstOrNull(::isOptions)
        // Degli altri fogli conta solo il primo.
        val data = tables.firstOrNull { !isOptions(it) }
        if (options == null && data == null) throw TransferException("Il file è vuoto.")
        return Incoming(data?.let { Reader(formats, zone, now).read(it) }, options?.let(::readOptions))
    }

    private fun isOptions(rows: List<List<String>>) = rows.any { column(it, OPTION) >= 0 && column(it, VALUE) >= 0 }

    private fun readOptions(rows: List<List<String>>): Options {
        val headerAt = rows.indexOfFirst { column(it, OPTION) >= 0 && column(it, VALUE) >= 0 }
        val (option, size, value) = listOf(OPTION, FORMAT, VALUE).map { column(rows[headerAt], it) }
        var read = Options()
        val seen = HashSet<Any>()
        rows.forEachIndexed { i, cells ->
            fun cell(at: Int) = cells.getOrElse(at) { "" }.trim()
            fun fail(why: String): Nothing = throw TransferException("Opzioni, riga ${i + 1}: $why")
            val name = cell(option)
            val text = cell(value)
            if (i <= headerAt || cells.all(String::isBlank)) return@forEachIndexed
            fun wrong(): Nothing = fail(if (text.isEmpty()) "manca il valore." else "\"${text.take(30)}\" non è un valore valido per \"${name.take(30)}\".")
            fun limit() = (number(text) ?: wrong()).also { if (it !in 0..MAX_STOCK) fail("la soglia deve essere tra 0 e $MAX_STOCK.") }
            fun yes() = when (text.lowercase()) { "sì", "si", "si'" -> true; "no" -> false; else -> wrong() }
            val key: Any = if (!name.equals(OPTION_FORMAT_LIMIT, ignoreCase = true)) name.lowercase() else parse(cell(size))
                ?: fail(if (cell(size).isEmpty()) "manca il formato." else "\"${cell(size).take(30)}\" non è un formato valido.")
            if (!seen.add(key)) fail("${if (key is SleeveFormat) "la soglia di ${key.name}" else "\"${name.take(30)}\""} compare due volte.")
            read = when {
                key is SleeveFormat -> read.copy(limits = read.limits + (key to limit()))
                key == OPTION_LIMIT.lowercase() -> read.copy(custom = when (text.lowercase()) {
                    LIMIT_CUSTOM.lowercase() -> true
                    LIMIT_BASE.lowercase() -> false
                    else -> wrong()
                })
                key == ROW_BASE.lowercase() -> read.copy(baseThreshold = limit())
                key == OPTION_STOCK.lowercase() -> read.copy(buyAtZero = yes())
                key == OPTION_NOTIFY.lowercase() -> read.copy(notify = yes())
                key == OPTION_SWIPE.lowercase() -> read.copy(swipe = yes())
                key == OPTION_COSTS.lowercase() -> read.copy(costs = yes())
                key == OPTION_PRICE.lowercase() -> read.copy(customPrices = when (text.lowercase()) {
                    PRICE_CUSTOM.lowercase() -> true
                    PRICE_BASE.lowercase() -> false
                    else -> wrong()
                })
                key == OPTION_BASE_PRICE.lowercase() -> read.copy(basePrice = cents(text)?.takeIf { it > 0 } ?: wrong())
                key == OPTION_UNUSED.lowercase() -> read.copy(greyUnused = when (text.lowercase()) {
                    UNUSED_GREY.lowercase() -> true
                    UNUSED_RED.lowercase() -> false
                    else -> wrong()
                })
                else -> fail("l'opzione \"${name.take(30)}\" non esiste.")
            }
        }
        if (seen.isEmpty()) throw TransferException("Il file delle opzioni non contiene righe da importare.")
        return read
    }

    /** Excel in italiano salva i CSV in Windows-1252, quasi tutti gli altri programmi in UTF-8. */
    internal fun decodeText(bytes: ByteArray): String {
        val text = when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, Charsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, Charsets.UTF_16BE)
            else -> try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: CharacterCodingException) {
                String(bytes, charset("windows-1252"))
            }
        }
        return text.removePrefix("\uFEFF")
    }

    internal fun column(header: List<String>, vararg names: String) =
        header.indexOfFirst { h -> names.any { it.equals(h.trim(), ignoreCase = true) } }

    private val sizePattern = Regex("""^(\d+(?:[.,]\d+)?)\s*[x×*]\s*(\d+(?:[.,]\d+)?)(.*)$""", RegexOption.IGNORE_CASE)

    private fun parse(text: String): SleeveFormat? {
        val (w, h, rest) = sizePattern.find(text.trim())?.destructured ?: return null
        return sized("", w.replace(',', '.').toDouble(), h.replace(',', '.').toDouble(), rest.trim().take(MAX_FORMAT_NAME))
    }

    private fun number(text: String): Int? {
        val clean = text.replace('−', '-').filterNot { it.isWhitespace() || it == '\u00A0' }
        val plain = if (Regex("""-?\d{1,3}(\.\d{3})+""").matches(clean)) clean.replace(".", "") else clean.replace(',', '.')
        val value = plain.toDoubleOrNull() ?: return null
        return if (value % 1.0 == 0.0 && value in -1e9..1e9) value.toInt() else null
    }

    private class Reader(known: List<SleeveFormat>, private val zone: ZoneId, private val now: Long) {
        private val formats = known.toMutableList()
        private val created = ArrayList<SleeveFormat>()

        fun read(rows: List<List<String>>): Imported {
            val filled = rows.mapIndexed { i, cells -> i + 1 to cells.map(String::trim) }.filter { (_, c) -> c.any(String::isNotEmpty) }

            val headerAt = filled.indexOfFirst { (_, c) -> column(c, FORMAT) >= 0 && column(c, COUNT, "Sleeve", "Bustine", "Quantità", "Quantita") >= 0 }
            val header = if (headerAt >= 0) filled[headerAt].second else {
                // Va bene anche una tabella senza intestazione: formato e quantità nelle prime due colonne.
                if (parse(filled[0].second[0]) == null) {
                    if (isBgg(rows)) throw TransferException("Questo è il file di BoardGameGeek: qui serve quello di Imbusta o uno scritto da te.")
                    throw TransferException("Non trovo le colonne Formato e Sleeves nel file.")
                }
                listOf(FORMAT, COUNT)
            }
            val type = column(header, TYPE)
            val name = column(header, NAME)
            val size = column(header, FORMAT)
            val count = column(header, COUNT, "Sleeve", "Bustine", "Quantità", "Quantita")
            val limit = column(header, LIMIT)
            val added = column(header, ADDED)
            val brand = column(header, BRAND)
            val packSize = column(header, PACK_SIZE, "Pack")
            val price = column(header, PRICE, "Prezzo")
            val late = column(header, LATE)
            val had = column(header, OWNED)
            val code = column(header, CODE)
            val owned = HashSet<String>()

            val stock = LinkedHashMap<String, Int>()
            val limits = LinkedHashMap<String, Int?>()
            val games = ArrayList<Game>()
            val brands = LinkedHashMap<String, MutableList<Brand>>()
            val counted = HashSet<String>()
            val removed = HashSet<String>()
            val packs = HashMap<String, Int>()
            val prices = HashMap<String, Int>()
            val collection = ArrayList<SleevedGame>()
            val skipped = LinkedHashSet<String>()
            var sleevedKey: Pair<String, String>? = null
            var gameKey: Pair<String, String>? = null
            var base: Int? = null
            var custom: Boolean? = null

            filled.drop(headerAt + 1).forEach { (line, cells) ->
                fun cell(i: Int) = cells.getOrElse(i) { "" }
                fun fail(why: String): Nothing = throw TransferException("Riga $line: $why")
                fun known(): String {
                    val text = cell(size)
                    format(text)?.let { return it.id }
                    if (text.isEmpty()) fail("manca il formato.")
                    val new = parse(text) ?: fail("\"${text.take(30)}\" non è un formato valido.")
                    if (new.width !in SIZES || new.height !in SIZES) fail("le misure devono essere tra ${mm(SIZES.start)} e ${mm(SIZES.endInclusive)} mm.")
                    return formats.withId(new).also { formats += it; created += it }.id
                }
                fun int(i: Int, range: IntRange, what: String): Int {
                    val text = cell(i)
                    val n = number(text) ?: fail(if (text.isEmpty()) "manca $what." else "\"${text.take(30)}\" non è un numero valido per $what.")
                    if (n !in range) fail("$what deve essere tra ${range.first} e ${range.last}.")
                    return n
                }
                fun pack() = if (cell(packSize).isEmpty()) null else int(packSize, 1..MAX_PACK_SIZE, "il numero di sleeves per pack")
                fun price(): Int? {
                    val text = cell(price)
                    if (text.isEmpty()) return null
                    val n = cents(text) ?: fail("\"${text.take(30)}\" non è un prezzo valido.")
                    return n.takeIf { it > 0 }
                }
                fun time() = if (cell(added).isEmpty()) now else date(cell(added)) ?: fail("la data \"${cell(added).take(30)}\" non è valida.")
                /** Un codice sbagliato non ferma l'importazione: il gioco si riconosce ancora dal nome. */
                fun bgg() = number(cell(code))?.toString()?.takeIf(::isCode)
                /** La marca scritta nella riga, null se non c'è. */
                fun brandOf(formatId: String): Brand? {
                    val title = cell(brand).take(MAX_BRAND_NAME).trim()
                    if (title.isEmpty()) return null
                    fun List<Brand>.match() = firstOrNull { it.name.equals(title, ignoreCase = true) }
                    val read = brands.getOrPut(formatId) { ArrayList() }
                    return read.match() ?: (formats.first { it.id == formatId }.brands.match()?.copy(stock = 0)
                        ?: Brand(UUID.randomUUID().toString(), title)).also { read += it }
                }
                when (cell(type).lowercase()) {
                    "", ROW_FORMAT.lowercase() -> {
                        val id = known()
                        val own = brandOf(id)
                        // Sommare il totale alle marche conterebbe due volte le stesse sleeves.
                        if (type < 0 && brand < 0 && formats.first { it.id == id }.brands.isNotEmpty()) {
                            int(count, -MAX_STOCK..MAX_STOCK, "il numero di sleeves")
                            if (!skipped.add(formats.first { it.id == id }.name)) fail("il formato ${cell(size)} compare due volte.")
                            return@forEach
                        }
                        // In una tabella scritta a mano chi elenca un formato a zero dice che è finito.
                        if (type < 0 || cell(had).isNotEmpty()) owned += id
                        if (own == null) {
                            if (id in stock) fail("il formato ${cell(size)} compare due volte.")
                            stock[id] = int(count, -MAX_STOCK..MAX_STOCK, "il numero di sleeves")
                            pack()?.let { packs[id] = it }
                            price()?.let { prices[id] = it }
                            if (type >= 0 && limit >= 0) limits[id] = if (cell(limit).isEmpty()) null else int(limit, 0..MAX_STOCK, "la soglia")
                        } else {
                            if (!counted.add(own.id)) fail("la marca ${own.name} compare due volte per il formato ${cell(size)}.")
                            val pack = pack() ?: own.pack
                            val list = brands.getValue(id)
                            list[list.indexOfFirst { it.id == own.id }] = own.copy(stock = int(count, -MAX_STOCK..MAX_STOCK, "il numero di sleeves"), pack = pack, price = price() ?: own.price.takeIf { price < 0 || type < 0 })
                        }
                    }
                    ROW_GAME.lowercase() -> {
                        val title = cell(name).take(80)
                        if (title.isEmpty()) fail("manca il nome del gioco.")
                        if (cell(size).isEmpty() && cell(count).isEmpty()) {
                            games += Game(UUID.randomUUID().toString(), title, emptyMap(), time(), bgg = bgg())
                            gameKey = null
                            return@forEach
                        }
                        val id = known()
                        val need = int(count, 1..MAX_NEED, "il numero di sleeves")
                        val used = brandOf(id)?.let { mapOf(id to it.id) }.orEmpty()
                        val ownPrice = price()?.let { mapOf(id to it) }.orEmpty()
                        val key = title to cell(added)
                        val last = games.lastOrNull()
                        // Righe di seguito con lo stesso nome e la stessa data sono un solo gioco.
                        if (last != null && key == gameKey && id !in last.needs) {
                            games[games.lastIndex] = last.copy(needs = last.needs + (id to need), brands = last.brands + used, prices = last.prices + ownPrice, bgg = last.bgg ?: bgg())
                        } else {
                            games += Game(UUID.randomUUID().toString(), title, mapOf(id to need), time(), used, ownPrice, bgg())
                        }
                        gameKey = key
                    }
                    ROW_SLEEVED.lowercase() -> {
                        val title = cell(name).take(80)
                        if (title.isEmpty()) fail("manca il nome del gioco.")
                        if (cell(size).isEmpty() && cell(count).isEmpty()) {
                            collection += SleevedGame(UUID.randomUUID().toString(), title, time(), emptyList(), bgg())
                            sleevedKey = null
                            return@forEach
                        }
                        // Il formato può non esistere più: qui serve solo il suo nome.
                        val format = parse(cell(size))?.name ?: fail(if (cell(size).isEmpty()) "manca il formato." else "\"${cell(size).take(30)}\" non è un formato valido.")
                        val row = CostLine(format, cell(brand).take(MAX_BRAND_NAME).trim().ifEmpty { null }, int(count, 1..MAX_NEED, "il numero di sleeves"), price(), pack() ?: PACK, late = cell(late).lowercase() in setOf("sì", "si"))
                        val key = title to cell(added)
                        val last = collection.lastOrNull()
                        if (last != null && key == sleevedKey && last.lines.none { it.format == format }) {
                            collection[collection.lastIndex] = last.copy(lines = last.lines + row, bgg = last.bgg ?: bgg())
                        } else collection += SleevedGame(UUID.randomUUID().toString(), title, time(), listOf(row), bgg())
                        sleevedKey = key
                    }
                    ROW_REMOVED.lowercase() -> format(cell(size))?.let { removed += it.id }
                    ROW_BASE.lowercase() -> {
                        base = int(limit, 0..MAX_STOCK, "la soglia generale")
                        custom = when (cell(name).lowercase()) {
                            LIMIT_CUSTOM.lowercase() -> true
                            LIMIT_BASE.lowercase() -> false
                            else -> null
                        }
                    }
                    else -> fail("il tipo \"${cell(type).take(30)}\" non esiste.")
                }
            }
            if (skipped.isNotEmpty() && stock.isEmpty()) throw TransferException("Qui questi formati sono divisi per marca: aggiungi al file la colonna Marca.")
            if (stock.isEmpty() && brands.isEmpty() && games.isEmpty() && collection.isEmpty()) throw TransferException("Il file non contiene righe da importare.")
            return Imported(stock, limits, base, if (type >= 0) games else null, brands, created, custom, complete = type >= 0 && (limit < 0 || custom != null), removed = removed, packs = packs,
                prices = if (price >= 0) prices else null, collection = if (type >= 0 && price >= 0) collection else null, owned = owned, skipped = skipped.toList())
        }

        private fun format(text: String) = parse(text)?.let(formats::matching)

        /** Riconosce anche le date riscritte da Excel, come testo italiano o come numero di giorni. */
        private fun date(text: String): Long? {
            text.replace(',', '.').toDoubleOrNull()?.let { days ->
                if (days !in 1.0..100_000.0) return null
                val start = LocalDate.of(1899, 12, 30).atStartOfDay()
                return start.plusSeconds(Math.round(days * 86_400)).atZone(zone).toInstant().toEpochMilli()
            }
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
    }
}

/** Il formato con la misura e il nome scritti in un file. */
private fun List<SleeveFormat>.matching(read: SleeveFormat): SleeveFormat? {
    fun String.plain() = lowercase().replace('×', 'x')
    val sizes = filter { it.width == read.width && it.height == read.height }
    return sizes.firstOrNull { it.title.plain() == read.title.plain() }
        ?: sizes.firstOrNull { "perfect" in read.title.plain() && it.title == PERFECT }
}

internal object Csv {
    /** Punto e virgola e BOM: così Excel in italiano lo apre già diviso in colonne. */
    fun write(rows: List<List<Any?>>): ByteArray = rows.joinToString("\r\n", "\uFEFF", "\r\n") { row ->
        row.joinToString(";") { cell ->
            val text = cell?.toString() ?: ""
            if (text.any { it in ";,\"\r\n\t" }) "\"" + text.replace("\"", "\"\"") + "\"" else text
        }
    }.encodeToByteArray()

    fun read(source: String): List<List<String>> {
        var text = source
        var separator: Char? = null
        Regex("""^sep=(.)\r?\n""", RegexOption.IGNORE_CASE).find(text)?.let {
            separator = it.groupValues[1][0]
            text = text.substring(it.range.last + 1)
        }
        val sep = separator ?: guess(text)
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() { row.add(cell.toString()); cell.clear() }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' && cell.isBlank() -> { cell.clear(); quoted = true }
                c == sep -> endCell()
                c == '\n' || c == '\r' -> {
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    endCell(); rows.add(row); row = ArrayList()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { endCell(); rows.add(row) }
        return rows
    }

    /** Il separatore è il primo, in quest'ordine, che compare nella prima riga scritta. */
    private fun guess(text: String): Char {
        val first = text.lineSequence().firstOrNull { it.isNotBlank() } ?: ""
        return listOf('\t', ';', ',').firstOrNull { it in first } ?: ';'
    }
}
