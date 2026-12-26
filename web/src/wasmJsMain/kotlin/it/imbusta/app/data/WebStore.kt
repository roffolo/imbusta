package it.imbusta.app.data

import it.imbusta.app.Session
import it.imbusta.app.platform.DiskException
import kotlinx.browser.localStorage
import kotlinx.serialization.json.Json

/** Il gemello di data/Store.kt: i dati stanno nella memoria del browser, che scrive subito e tutto insieme. */
class Store {
    var latest: AppData? = null
    var erased = false

    fun load(): AppData? {
        val text = localStorage.getItem(DATA) ?: return null
        return try {
            Backup.decode(text)
        } catch (_: BackupException) {
            // Non si butta via nulla: ciò che non si legge resta da parte.
            put("imbusta-illeggibile", text)
            null
        }
    }

    private fun put(key: String, text: String) = try {
        localStorage.setItem(key, text)
        true
    } catch (_: Throwable) { // memoria piena o vietata, come in navigazione privata
        false
    }

    private val json = Json { allowStructuredMapKeys = true; ignoreUnknownKeys = true }

    fun keepSession(value: Session?) {
        if (value == null || !put(SESSION, json.encodeToString(Session.serializer(), value))) localStorage.removeItem(SESSION)
    }

    fun takeSession(): Session? {
        val text = localStorage.getItem(SESSION) ?: return null
        localStorage.removeItem(SESSION)
        return try { json.decodeFromString(Session.serializer(), text) } catch (_: IllegalArgumentException) { null }
    }

    fun erase() {
        localStorage.removeItem(DATA)
        localStorage.removeItem("imbusta-illeggibile")
    }

    fun save(data: AppData) {
        if (!put(DATA, Backup.encode(data))) throw DiskException()
    }

    private companion object {
        const val DATA = "imbusta"
        const val SESSION = "imbusta-in-corso"
    }
}
