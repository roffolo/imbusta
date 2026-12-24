package it.imbusta.app.data

import kotlinx.serialization.Serializable
import java.util.UUID

/** Un gioco della collezione di BoardGameGeek. */
@Serializable
data class BggGame(
    val id: String, val name: String, val year: Int? = null, val expansion: Boolean = false,
    /** Il titolo originale, quando l'edizione ne ha un altro. */
    val original: String = name,
) {
    /** Il codice di BoardGameGeek; null se nel file manca, e allora [id] è fatto con il titolo. */
    val code: String? get() = id.takeIf(::isCode)
}

/** Solo cifre: niente zeri davanti, che un foglio di calcolo toglierebbe. */
internal fun isCode(text: String) = Regex("[1-9]\\d{0,8}").matches(text)

/** I giochi posseduti letti dal file di BoardGameGeek. [others] = righe lasciate fuori: desideri, prestati, venduti. */
@Serializable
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
            BggGame(row.cell(id).takeIf(::isCode) ?: "titolo:${title.lowercase()}", title, row.cell(year).toIntOrNull()?.takeIf { it != 0 }, row.cell(kind).equals("expansion", ignoreCase = true),
                row.cell(original).ifEmpty { title })
        }
        // Chi ha due copie dello stesso gioco ha due righe.
        return BggFile(games.distinctBy { it.id }, others.size)
    }
}

/** "Dune: Imperium – Uprising" e "dune imperium uprising" sono lo stesso gioco: contano solo lettere e cifre, senza accenti. */
internal fun nameKey(name: String) = plain(name).filter(Char::isLetterOrDigit).ifEmpty { name.trim() }

/** Il gioco di Imbusta che sembra lo stesso di uno del file, e dove si trova. */
data class BggMatch(val name: String, val place: BggPlace)

/** Un gioco di Imbusta, in collezione o da imbustare. */
private class Known(val name: String, val bgg: String?, val place: BggPlace) { val key = nameKey(name) }

private fun AppData.known() = collection.map { Known(it.name, it.bgg, BggPlace.COLLECTION) } + games.map { Known(it.name, it.bgg, BggPlace.GAMES) }

/**
 * I giochi del file che in Imbusta sembrano esserci già (id BGG -> gioco). Conta il codice, che resta anche se il gioco
 * ha cambiato nome; il nome, anche originale, solo se uno dei due il codice non ce l'ha.
 */
fun AppData.matches(file: BggFile): Map<String, BggMatch> {
    val all = known()
    val byCode = all.filter { it.bgg != null }.associateBy { it.bgg }
    val byName = all.associateBy { it.key }
    val uncoded = all.filter { it.bgg == null }.associateBy { it.key }
    return file.games.mapNotNull { g ->
        val names = if (g.code == null) byName else uncoded
        val found = g.code?.let(byCode::get) ?: names[nameKey(g.name)] ?: names[nameKey(g.original)]
        found?.let { g.id to BggMatch(it.name, it.place) }
    }.toMap()
}

/** Dà il codice ai giochi che non ce l'hanno e si riconoscono dal nome. [different] = id del file che sono altri giochi. */
fun AppData.linkBgg(file: BggFile, different: Set<String> = emptySet()): AppData {
    val list = file.games.filter { it.code != null && it.id !in different }
    // Il titolo vale più di quello originale, e tra due uguali il primo del file.
    val codes = (list.map { nameKey(it.name) to it.code } + list.map { nameKey(it.original) to it.code }).reversed().toMap()
    fun Game.linked() = if (bgg == null) copy(bgg = codes[nameKey(name)]) else this
    return copy(
        games = games.map { it.linked() },
        history = history.map { it.copy(game = it.game.linked()) },
        collection = collection.map { if (it.bgg == null) it.copy(bgg = codes[nameKey(it.name)]) else it },
    )
}

/** Aggiunge i giochi scelti, senza sleeves e senza scalare nulla. */
fun AppData.addFromBgg(list: List<BggGame>, places: Map<String, BggPlace>, now: Long = System.currentTimeMillis()): AppData {
    fun chosen(place: BggPlace) = list.filter { places[it.id] == place }
    return copy(
        // Un millesimo di differenza tiene l'ordine del file anche quando si annulla uno swipe.
        games = games + chosen(BggPlace.GAMES).mapIndexed { i, g -> Game(UUID.randomUUID().toString(), g.name, emptyMap(), now + i, bgg = g.code) },
        collection = collection + chosen(BggPlace.COLLECTION).map { SleevedGame(UUID.randomUUID().toString(), it.name, now, emptyList(), it.code) },
    )
}

/** Da che parte sta un gioco del file, rispetto a ciò che Imbusta conosce. */
enum class BggGroup(val label: String) { NEW("Nuovi"), LEFT("Lasciati fuori"), KNOWN("Già in Imbusta") }

/** I giochi del file divisi in gruppi, nell'ordine del file. [matched] = quelli riconosciuti da [matches], anche se per sbaglio. */
fun AppData.groupBgg(file: BggFile, matched: Set<String>): Map<BggGroup, List<BggGame>> =
    file.games.groupBy { if (it.id in matched) BggGroup.KNOWN else if (it.id in leftOut) BggGroup.LEFT else BggGroup.NEW }

/** Ricorda i giochi di [list] che non si sono scelti. Se non se ne è scelto nessuno non cambia niente: si è solo guardato. */
fun AppData.leaveOut(list: List<BggGame>, places: Map<String, BggPlace>): AppData {
    val (chosen, left) = list.map { it.id }.partition { it in places }
    return if (chosen.isEmpty()) this else copy(leftOut = leftOut + left - chosen.toSet())
}
