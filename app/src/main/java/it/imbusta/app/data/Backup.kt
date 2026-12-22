package it.imbusta.app.data

import kotlinx.serialization.json.Json

class BackupException(message: String) : Exception(message)

/** Lo stesso formato serve per il salvataggio sul telefono e per il file da esportare. */
object Backup {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun encode(data: AppData): String = json.encodeToString(AppData.serializer(), data)

    fun decode(text: String): AppData {
        var old = false
        // "formats" ha un valore predefinito: senza questo controllo un JSON qualsiasi passerebbe.
        val data = try {
            val root = json.parseToJsonElement(text)
            if (root !is kotlinx.serialization.json.JsonObject || "formats" !in root || "version" !in root) {
                throw BackupException("Questo file non è un'esportazione di Imbusta.")
            }
            // Dati di prima della 1.4.4, quando formati e soglie non si potevano scegliere.
            old = "customThresholds" !in root
            json.decodeFromJsonElement(AppData.serializer(), root)
        } catch (e: IllegalArgumentException) { // comprende SerializationException
            throw BackupException("Questo file non è un'esportazione di Imbusta.")
        }
        if (data.version > AppData.VERSION) {
            throw BackupException("Il file viene da una versione più recente di Imbusta. Aggiorna l'app e riprova.")
        }
        val ids = data.formats.map { it.id }.toSet()
        val allGames = data.games + data.history.map { it.game }
        val valid = ids.isNotEmpty() && ids.size == data.formats.size &&
            data.formats.all { f ->
                f.width > 0 && f.height > 0 && f.pack in 1..MAX_PACK_SIZE && f.stock in -MAX_STOCK..MAX_STOCK && (f.threshold ?: 0) in 0..MAX_STOCK &&
                    f.brands.map { it.id }.toSet().size == f.brands.size &&
                    f.brands.all { it.name.isNotBlank() && it.pack in 1..MAX_PACK_SIZE && it.stock in -MAX_STOCK..MAX_STOCK }
            } &&
            data.baseThreshold in 0..MAX_STOCK &&
            data.games.map { it.id }.toSet().size == data.games.size &&
            allGames.all { g -> g.name.isNotBlank() && g.needs.all { (id, n) -> id in ids && n in 1..MAX_NEED } }
        if (!valid) throw BackupException("Il file è danneggiato: i dati non sono coerenti.")
        val formats = data.formats.map { if (it.perfect) it.copy(perfect = false, title = PERFECT) else it }
        // Chi aveva già l'app trova in fondo, a zero, i formati di base aggiunti dopo; non quelli che ha eliminato.
        val offered = if (old) ids else data.offered
        val added = defaultFormats().filter { it.id !in offered && it.id !in ids && formats.same(it) == null }
        return data.copy(
            formats = (formats + added).bySize(),
            offered = offered + defaultFormats().map { it.id },
            customThresholds = if (old) formats.any { it.threshold != null } else data.customThresholds,
        )
    }
}
