package it.imbusta.app.data

import kotlinx.serialization.Serializable

/** Sleeves in un pack, se non si dice altro. */
const val PACK = 100
const val MAX_STOCK = 10_000
const val MAX_NEED = 10_000
const val MAX_PACKS = 50
const val MAX_HISTORY = 5
const val MAX_PACK_SIZE = 1_000
const val MAX_BRAND_NAME = 24
const val MAX_FORMAT_NAME = 20

/** Misure accettate per un formato, in millimetri. */
val SIZES = 20.0..300.0

/** Una marca di sleeves in un formato: le marche non si mescolano, quindi ognuna ha il suo stock. */
@Serializable
data class Brand(
    val id: String,
    val name: String,
    val stock: Int = 0,
    /** Sleeves in un pack. */
    val pack: Int = PACK,
    /** Prezzo di un pack in centesimi, null = non scritto. */
    val price: Int? = null,
)

/** Un formato di sleeves. [stock] sono le sleeves in casa senza marca e può andare sotto zero. */
@Serializable
data class SleeveFormat(
    val id: String,
    val width: Double,
    val height: Double,
    /** Solo nei dati di prima della 1.4.4: ora è un nome come gli altri, vedi [title]. */
    val perfect: Boolean = false,
    val stock: Int = 0,
    /** Soglia propria; null = vale quella generale. */
    val threshold: Int? = null,
    /** Vuoto = formato non diviso per marca. */
    val brands: List<Brand> = emptyList(),
    /** Nome facoltativo, che distingue due formati della stessa misura. */
    val title: String = "",
    /** Sleeves in un pack senza marca; ogni marca ha il suo. */
    val pack: Int = PACK,
    /** Prezzo di un pack senza marca, in centesimi. */
    val price: Int? = null,
    /** Ne ha avute in casa, almeno una volta: se ora è a zero sono finite, non mai comprate. */
    val owned: Boolean = false,
) {
    /** "63,5×88" */
    val short: String get() = "${mm(width)}×${mm(height)}"

    /** "63,5 × 88 Perfect Size" */
    val name: String get() = "${mm(width)} × ${mm(height)}" + if (title.isEmpty()) "" else " $title"
}

/** 63.5 -> "63,5", 88.0 -> "88" */
fun mm(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString().replace('.', ',')

/** Un gioco da imbustare con le sleeves riservate per formato (id formato -> quantità). */
@Serializable
data class Game(
    val id: String,
    val name: String,
    /** Vuoto = arriva da BoardGameGeek e le sue sleeves sono ancora da indicare. */
    val needs: Map<String, Int>,
    val addedAt: Long,
    /** Marca scelta per formato (id formato -> id marca); chi non c'è usa le sleeves senza marca. */
    val brands: Map<String, String> = emptyMap(),
    /** Prezzi di un pack validi solo per questo gioco (id formato -> centesimi), per la marca scelta. */
    val prices: Map<String, Int> = emptyMap(),
    /** Codice di BoardGameGeek, null = sconosciuto: lo riconosce anche se cambia nome. */
    val bgg: String? = null,
) {
    /** La marca usata per questo formato, null = senza marca. */
    fun brandIn(format: SleeveFormat): String? = brands[format.id]?.takeIf { id -> format.brands.any { it.id == id } }

    val total: Int get() = needs.values.sum()

    /** Le sleeves sono da indicare. */
    val bare: Boolean get() = needs.isEmpty()
}

/** Uno swipe fatto, con quanto serve per annullarlo. */
@Serializable
data class SwipeEntry(val id: String, val game: Game, val used: Boolean)

/** Il numero mostrato dalle carte della dashboard dettagliata. In quest'ordine si legge come un conto. */
enum class CardCount(val label: String) { OWNED("possedute"), RESERVED("riservate"), FREE("libere") }

/** Come ordinare i formati sotto soglia in dashboard. I nomi stanno nei dati salvati. */
@Serializable
enum class LowSort(val label: String, val text: String) {
    REQUESTED("Più richieste", "Quante ne servono ai giochi da imbustare"),
    MISSING("Più mancanti", "Prima quelle in negativo, poi quelle a zero"),
    USED("Più usate", "In base ai giochi già imbustati"),
    SIZE("Per misura", "Dalla più piccola. Toccala ancora per invertire"),
}

/** Dopo quanto tempo dall'ultima esportazione se ne propone un'altra. */
@Serializable
enum class Reminder(val label: String, val days: Int?) { MONTH("Ogni mese", 30), QUARTER("Ogni 3 mesi", 90), NEVER("Mai", null) }

@Serializable
data class AppData(
    val version: Int = VERSION,
    val formats: List<SleeveFormat> = defaultFormats(),
    /** In ordine di inserimento: è anche la priorità con cui si assegnano le sleeves. */
    val games: List<Game> = emptyList(),
    val baseThreshold: Int = 100,
    /** false = vale per tutti [baseThreshold]; le soglie dei formati restano salvate ma non contano. */
    val customThresholds: Boolean = false,
    val notify: Boolean = false,
    val history: List<SwipeEntry> = emptyList(),
    val lastExport: Long? = null,
    /** Propone un pack anche per i formati a zero, non solo quando mancano sleeves ai giochi. */
    val buyAtZero: Boolean = true,
    /** Formati di base già proposti a questo telefono: se ne manca uno, è stato eliminato e non deve tornare da solo. */
    val offered: Set<String> = defaultFormats().map { it.id }.toSet(),
    /** I giochi si segnano imbustati o si eliminano anche trascinandoli di lato; altrimenti solo aprendoli. */
    val swipe: Boolean = true,
    /** Mostra quanto costa imbustare i giochi. */
    val costs: Boolean = false,
    /** Si è già scelto se calcolare i costi. false = acceso da un aggiornamento: in Giochi si chiede il prezzo di un pack. */
    val costsAsked: Boolean = true,
    /** I giochi di BoardGameGeek (id del file) che importando non si sono scelti: la volta dopo non sono più nuovi. */
    val leftOut: Set<String> = emptySet(),
    /** I giochi già imbustati, tutti. */
    val collection: List<SleevedGame> = emptyList(),
    /** I formati mai usati sono grigi e non c'è niente da comprare. Spento per chi aveva già l'app, acceso al primo avvio. */
    val greyUnused: Boolean = false,
    /** Quanto costa un pack, se non ha un prezzo suo. null = non scritto. */
    val basePrice: Int? = null,
    /** false = vale per tutti [basePrice]; i prezzi di formati e marche restano salvati ma non contano. */
    val customPrices: Boolean = true,
    /** L'ultimo traguardo di giochi imbustati per cui si è già proposta la donazione, 0 = nessuno. */
    val thanked: Int = 0,
    /** L'avviso del sondaggio in dashboard è già stato chiuso, o si è aperto il sondaggio. */
    val surveyed: Boolean = false,
    /** L'ordine dell'elenco sotto soglia in dashboard: usa [lowOrder], che tiene conto della collezione vuota. */
    val lowSort: LowSort = LowSort.SIZE,
    /** Solo per [LowSort.SIZE]: dalla più grande. */
    val largestFirst: Boolean = false,
    /** In dashboard i totali stanno sopra le carte e scelgono quale numero mostrano. */
    val detailed: Boolean = false,
    val remind: Reminder = Reminder.MONTH,
    /** La prima modifica dopo l'ultima esportazione; null = non c'è niente di nuovo da salvare. */
    val touched: Long? = null,
    /** "Più tardi": fino ad allora l'avviso di esportare non torna. */
    val postponed: Long? = null,
    /** La cartella delle copie automatiche, solo su Android; null = spente. [copyPlace] è il nome da mostrare. */
    val copyFolder: String? = null,
    val copyPlace: String = "",
    val lastCopy: Long? = null,
    /** Ci sono modifiche che la copia automatica non ha ancora. */
    val toCopy: Boolean = false,
    /** L'ultima copia automatica non è riuscita. */
    val copyFailed: Boolean = false,
) {
    companion object {
        const val VERSION = 1
    }
}

const val PERFECT = "Perfect Size"

/** I formati di base, per dimensione. Si possono modificare ed eliminare come gli altri. */
fun defaultFormats(): List<SleeveFormat> = listOf(
    SleeveFormat("41x63", 41.0, 63.0),
    SleeveFormat("43x65", 43.0, 65.0),
    SleeveFormat("45x68", 45.0, 68.0),
    SleeveFormat("50x75", 50.0, 75.0),
    SleeveFormat("54x80", 54.0, 80.0),
    SleeveFormat("56x87", 56.0, 87.0),
    SleeveFormat("57_5x89", 57.5, 89.0),
    SleeveFormat("59x86", 59.0, 86.0),
    SleeveFormat("59x92", 59.0, 92.0),
    SleeveFormat("61x112", 61.0, 112.0),
    SleeveFormat("63_5x88", 63.5, 88.0),
    SleeveFormat("63_5x88_perfect", 63.5, 88.0, title = PERFECT),
    SleeveFormat("65x100", 65.0, 100.0),
    SleeveFormat("70x70", 70.0, 70.0),
    SleeveFormat("70x120", 70.0, 120.0),
    SleeveFormat("75x105", 75.0, 105.0),
    SleeveFormat("80x120", 80.0, 120.0),
    SleeveFormat("92x146", 92.0, 146.0),
)

/** I formati di base arrivati dopo la 1.4.5: le esportazioni di allora non li contengono, ma non perché eliminati. */
val laterFormats: Set<String> = setOf("54x80", "75x105")

/** L'ordine in cui si vedono ovunque: lato corto, lato lungo, poi quello senza nome e gli altri in ordine alfabetico. */
fun List<SleeveFormat>.bySize() = sortedWith(compareBy({ it.width }, { it.height }, { it.title.lowercase() }))
