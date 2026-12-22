package it.imbusta.app.data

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

/**
 * Quello che si è letto da un file. [games] null = il file ha solo quantità, quindi giochi e soglie
 * di questo telefono non si toccano. [brands] sono le marche lette, per formato; [created] i formati che
 * su questo telefono non ci sono. [custom] dice se valgono le soglie dei formati, null = il file viene da
 * una versione che non lo scriveva.
 */
data class Imported(
    val stock: Map<String, Int>,
    val thresholds: Map<String, Int?> = emptyMap(),
    val baseThreshold: Int? = null,
    val games: List<Game>? = null,
    val brands: Map<String, List<Brand>> = emptyMap(),
    val created: List<SleeveFormat> = emptyList(),
    val custom: Boolean? = null,
) {
    val formatIds: Set<String> get() = stock.keys + brands.keys + created.map { it.id }

    fun applyTo(data: AppData): AppData {
        val next = data.copy(
            formats = (kept(data.formats) + created).map { f ->
                val read = brands[f.id].orEmpty()
                when {
                    f.id !in formatIds -> f
                    // Un'esportazione sostituisce tutto, anche le marche che non contiene.
                    games != null -> f.copy(stock = stock[f.id] ?: 0, brands = read)
                    else -> f.copy(
                        stock = stock[f.id] ?: f.stock,
                        brands = f.brands.map { b -> read.firstOrNull { it.id == b.id } ?: b } +
                            read.filter { r -> f.brands.none { it.id == r.id } },
                    )
                }.let { if (f.id in thresholds) it.copy(threshold = thresholds[f.id]) else it }
            },
            baseThreshold = baseThreshold ?: data.baseThreshold,
            customThresholds = custom ?: (data.customThresholds || thresholds.values.any { it != null }),
        )
        // Gli swipe annullabili si riferiscono ai giochi di prima: con giochi nuovi non valgono più.
        return if (games == null) next else next.copy(games = games, history = emptyList())
    }

    /** I formati vuoti che un'esportazione non contiene erano stati eliminati: spariscono anche qui. */
    private fun kept(formats: List<SleeveFormat>) =
        if (custom == null || formatIds.isEmpty()) formats
        else formats.filter { it.id in formatIds || it.stock != 0 || it.brands.isNotEmpty() }
}

/**
 * Esporta e importa tutto in una sola tabella, uguale per CSV ed Excel:
 * una riga per formato, una per ogni marca, una per ogni formato usato da un gioco, una per la soglia generale.
 * Le colonne delle marche ci sono solo se qualche formato è diviso per marca.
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

    private const val ROW_FORMAT = "Magazzino"
    private const val ROW_GAME = "Gioco"
    private const val ROW_BASE = "Soglia generale"

    // Nella riga della soglia generale, sotto Nome: quale delle due vale.
    private const val LIMIT_BASE = "Generale"
    private const val LIMIT_CUSTOM = "Personalizzata"

    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun encode(data: AppData, kind: FileKind, zone: ZoneId = ZoneId.systemDefault()): ByteArray {
        val branded = data.formats.any { it.brands.isNotEmpty() }
        val rows = buildList<List<Any?>> {
            fun row(vararg cells: Any?, brand: Brand? = null, pack: Int? = null) =
                add(if (branded) cells.toList() + listOf(brand?.name, pack) else cells.toList())
            add(listOf(TYPE, NAME, FORMAT, COUNT, LIMIT, ADDED) + if (branded) listOf(BRAND, PACK_SIZE) else emptyList())
            data.formats.forEach { f ->
                row(ROW_FORMAT, null, sizeText(f), f.stock, f.threshold, null)
                f.brands.forEach { row(ROW_FORMAT, null, sizeText(f), it.stock, null, null, brand = it, pack = it.pack) }
            }
            data.games.forEach { g ->
                val added = stamp.format(Instant.ofEpochMilli(g.addedAt).atZone(zone))
                data.formats.forEach { f ->
                    g.needs[f.id]?.let { n ->
                        val brand = g.brandIn(f)
                        row(ROW_GAME, g.name, sizeText(f), n, null, added, brand = f.brands.firstOrNull { it.id == brand })
                    }
                }
            }
            row(ROW_BASE, if (data.customThresholds) LIMIT_CUSTOM else LIMIT_BASE, null, null, data.baseThreshold, null)
        }
        return when (kind) {
            FileKind.CSV -> Csv.write(rows)
            FileKind.EXCEL -> Xlsx.write(rows)
        }
    }

    private fun sizeText(f: SleeveFormat) = "${mm(f.width)} x ${mm(f.height)} ${f.title}".trim()

    fun decode(bytes: ByteArray, formats: List<SleeveFormat>, zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): Imported {
        fun starts(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
        val rows = when {
            starts(0x50, 0x4B) -> Xlsx.read(bytes)
            starts(0xD0, 0xCF, 0x11, 0xE0) -> throw TransferException("Questo è un vecchio file .xls: aprilo in Excel e salvalo come .xlsx o CSV.")
            else -> {
                val text = decodeText(bytes)
                if (text.trimStart().startsWith("{")) throw TransferException("I file JSON non si usano più: serve un file CSV o Excel.")
                Csv.read(text)
            }
        }
        return Reader(formats, zone, now).read(rows)
    }

    /** Excel in italiano salva i CSV in Windows-1252, quasi tutti gli altri programmi in UTF-8. */
    private fun decodeText(bytes: ByteArray): String {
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

    private class Reader(known: List<SleeveFormat>, private val zone: ZoneId, private val now: Long) {
        private val formats = known.toMutableList()
        private val created = ArrayList<SleeveFormat>()
        private val sizePattern = Regex("""^(\d+(?:[.,]\d+)?)\s*[x×*]\s*(\d+(?:[.,]\d+)?)(.*)$""", RegexOption.IGNORE_CASE)

        fun read(rows: List<List<String>>): Imported {
            val filled = rows.mapIndexed { i, cells -> i + 1 to cells.map(String::trim) }.filter { (_, c) -> c.any(String::isNotEmpty) }
            if (filled.isEmpty()) throw TransferException("Il file è vuoto.")

            val headerAt = filled.indexOfFirst { (_, c) -> column(c, FORMAT) >= 0 && column(c, COUNT, "Sleeve", "Bustine", "Quantità", "Quantita") >= 0 }
            val header = if (headerAt >= 0) filled[headerAt].second else {
                // Va bene anche una tabella senza intestazione: formato e quantità nelle prime due colonne.
                if (format(filled[0].second[0]) == null) {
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

            val stock = LinkedHashMap<String, Int>()
            val limits = LinkedHashMap<String, Int?>()
            val games = ArrayList<Game>()
            val brands = LinkedHashMap<String, MutableList<Brand>>()
            val counted = HashSet<String>()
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
                    // In una tabella scritta a mano è più probabile un errore; un'esportazione ha anche i formati creati.
                    if (type < 0) fail("il formato \"${text.take(30)}\" non esiste in Imbusta. Crealo prima in Magazzino.")
                    if (new.width !in SIZES || new.height !in SIZES) fail("le misure devono essere tra ${mm(SIZES.start)} e ${mm(SIZES.endInclusive)} mm.")
                    return formats.withId(new).also { formats += it; created += it }.id
                }
                fun int(i: Int, range: IntRange, what: String): Int {
                    val text = cell(i)
                    val n = number(text) ?: fail(if (text.isEmpty()) "manca $what." else "\"${text.take(30)}\" non è un numero valido per $what.")
                    if (n !in range) fail("$what deve essere tra ${range.first} e ${range.last}.")
                    return n
                }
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
                        if (own == null) {
                            if (id in stock) fail("il formato ${cell(size)} compare due volte.")
                            stock[id] = int(count, -MAX_STOCK..MAX_STOCK, "il numero di sleeves")
                            if (type >= 0 && limit >= 0) limits[id] = if (cell(limit).isEmpty()) null else int(limit, 0..MAX_STOCK, "la soglia")
                        } else {
                            if (!counted.add(own.id)) fail("la marca ${own.name} compare due volte per il formato ${cell(size)}.")
                            val pack = if (cell(packSize).isEmpty()) own.pack else int(packSize, 1..MAX_PACK_SIZE, "il numero di sleeves per pack")
                            val list = brands.getValue(id)
                            list[list.indexOfFirst { it.id == own.id }] = own.copy(stock = int(count, -MAX_STOCK..MAX_STOCK, "il numero di sleeves"), pack = pack)
                        }
                    }
                    ROW_GAME.lowercase() -> {
                        val title = cell(name).take(80)
                        if (title.isEmpty()) fail("manca il nome del gioco.")
                        val id = known()
                        val need = int(count, 1..MAX_NEED, "il numero di sleeves")
                        val used = brandOf(id)?.let { mapOf(id to it.id) }.orEmpty()
                        val key = title to cell(added)
                        val last = games.lastOrNull()
                        // Righe di seguito con lo stesso nome e la stessa data sono un solo gioco.
                        if (last != null && key == gameKey && id !in last.needs) {
                            games[games.lastIndex] = last.copy(needs = last.needs + (id to need), brands = last.brands + used)
                        } else {
                            val time = if (cell(added).isEmpty()) now else date(cell(added)) ?: fail("la data \"${cell(added).take(30)}\" non è valida.")
                            games += Game(UUID.randomUUID().toString(), title, mapOf(id to need), time, used)
                        }
                        gameKey = key
                    }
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
            if (stock.isEmpty() && brands.isEmpty() && games.isEmpty()) throw TransferException("Il file non contiene righe da importare.")
            return Imported(stock, limits, base, if (type >= 0) games else null, brands, created, custom)
        }

        private fun column(header: List<String>, vararg names: String) = header.indexOfFirst { h -> names.any { it.equals(h, ignoreCase = true) } }

        private fun parse(text: String): SleeveFormat? {
            val (w, h, rest) = sizePattern.find(text.trim())?.destructured ?: return null
            return sized("", w.replace(',', '.').toDouble(), h.replace(',', '.').toDouble(), rest.trim().take(MAX_FORMAT_NAME))
        }

        private fun format(text: String): SleeveFormat? {
            val read = parse(text) ?: return null
            fun String.plain() = lowercase().replace('×', 'x')
            val sizes = formats.filter { it.width == read.width && it.height == read.height }
            return sizes.firstOrNull { it.title.plain() == read.title.plain() }
                ?: sizes.firstOrNull { "perfect" in read.title.plain() && it.title == PERFECT }
        }

        private fun number(text: String): Int? {
            val clean = text.replace('−', '-').filterNot { it.isWhitespace() || it == '\u00A0' }
            val plain = if (Regex("""-?\d{1,3}(\.\d{3})+""").matches(clean)) clean.replace(".", "") else clean.replace(',', '.')
            val value = plain.toDoubleOrNull() ?: return null
            return if (value % 1.0 == 0.0 && value in -1e9..1e9) value.toInt() else null
        }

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
