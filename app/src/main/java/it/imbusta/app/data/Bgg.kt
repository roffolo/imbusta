package it.imbusta.app.data

import java.util.UUID

/** Un gioco della collezione di BoardGameGeek. */
data class BggGame(
    val id: String, val name: String, val year: Int? = null, val expansion: Boolean = false,
    /** Il titolo originale, quando l'edizione ne ha un altro. */
    val original: String = name,
)

/** I giochi posseduti letti dal file di BoardGameGeek. [others] = righe lasciate fuori: desideri, prestati, venduti. */
data class BggFile(val games: List<BggGame>, val others: Int)

/** Dove mettere un gioco di BoardGameGeek. Chi non viene scelto resta fuori. */
enum class BggPlace(val label: String) { COLLECTION("In collezione"), GAMES("Da imbustare") }

internal fun isBgg(rows: List<List<String>>) = rows.any { Transfer.column(it, "objectname") >= 0 }

object Bgg {
    /** [file] è il nome del file, per dire quale non va bene. */
    fun decode(bytes: ByteArray, file: String): BggFile {
        val rows = Csv.read(Transfer.decodeText(bytes))
        val headerAt = rows.indexOfFirst { Transfer.column(it, "objectname") >= 0 }
        if (headerAt < 0) throw TransferException("In «$file» manca la colonna objectname. Scarica di nuovo il file da BGG e riprova.")
        val header = rows[headerAt]
        val name = Transfer.column(header, "objectname")
        val id = Transfer.column(header, "objectid")
        val own = Transfer.column(header, "own")
        val year = Transfer.column(header, "yearpublished")
        val kind = Transfer.column(header, "itemtype")
        val original = Transfer.column(header, "originalname")
        fun List<String>.cell(at: Int) = getOrElse(at) { "" }.trim()
        val all = rows.drop(headerAt + 1).filter { it.cell(name).isNotEmpty() }
        val (mine, others) = all.partition { own < 0 || it.cell(own) == "1" }
        if (mine.isEmpty()) throw TransferException("In «$file» non c'è nessun gioco segnato come tuo. In BGG devono essere segnati come \"Own\".")
        val games = mine.map { row ->
            val title = row.cell(name).replace(Regex("\\s+"), " ").take(80)
            BggGame(row.cell(id).ifEmpty { title.lowercase() }, title, row.cell(year).toIntOrNull()?.takeIf { it != 0 }, row.cell(kind).equals("expansion", ignoreCase = true),
                row.cell(original).ifEmpty { title })
        }
        // Chi ha due copie dello stesso gioco ha due righe.
        return BggFile(games.distinctBy { it.id }, others.size)
    }
}

/** "Dune: Imperium – Uprising" e "dune imperium uprising" sono lo stesso gioco: contano solo lettere e cifre, senza accenti. */
private fun nameKey(name: String) = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).lowercase()
    .filter(Char::isLetterOrDigit).ifEmpty { name.trim() }

/** Il gioco di Imbusta che sembra lo stesso di uno del file, e dove si trova. */
data class BggMatch(val name: String, val place: BggPlace)

/** I giochi del file che in Imbusta sembrano esserci già (id BGG -> gioco), anche con il titolo originale. */
fun AppData.matches(file: BggFile): Map<String, BggMatch> {
    val known = (collection.map { BggMatch(it.name, BggPlace.COLLECTION) } + games.map { BggMatch(it.name, BggPlace.GAMES) }).associateBy { nameKey(it.name) }
    return file.games.mapNotNull { g -> (known[nameKey(g.name)] ?: known[nameKey(g.original)])?.let { g.id to it } }.toMap()
}

/** Aggiunge i giochi scelti, senza sleeves e senza scalare nulla. */
fun AppData.addFromBgg(list: List<BggGame>, places: Map<String, BggPlace>, now: Long = System.currentTimeMillis()): AppData {
    fun chosen(place: BggPlace) = list.filter { places[it.id] == place }
    return copy(
        // Un millesimo di differenza tiene l'ordine del file anche quando si annulla uno swipe.
        games = games + chosen(BggPlace.GAMES).mapIndexed { i, g -> Game(UUID.randomUUID().toString(), g.name, emptyMap(), now + i) },
        collection = collection + chosen(BggPlace.COLLECTION).map { SleevedGame(UUID.randomUUID().toString(), it.name, now, emptyList()) },
    )
}
