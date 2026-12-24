package it.imbusta.app.data

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException

/** Salva tutto in un solo file, scritto in modo atomico. Ce n'è uno solo per tutta l'app. */
class Store(private val dir: File) {
    private val file = AtomicFile(File(dir, "imbusta.json"))

    /** Se l'app si riapre prima che la scrittura sia finita, valgono questi e non quelli su disco. */
    @Volatile var latest: AppData? = null

    /** Si è ricominciato da capo: ciò che è ancora su disco sta per sparire e non conta più. */
    @Volatile var erased = false

    /** null = primo avvio. */
    fun load(): AppData? = latest ?: if (erased) null else read()

    @Synchronized
    fun read(): AppData? {
        val text = try {
            file.readFully().decodeToString()
        } catch (_: FileNotFoundException) {
            return null
        }
        return try {
            Backup.decode(text)
        } catch (_: BackupException) {
            // Non si butta via nulla: il file illeggibile resta da parte.
            File(dir, "imbusta-illeggibile.json").writeText(text)
            null
        }
    }

    /** Toglie tutto dal telefono, anche un vecchio file illeggibile messo da parte. */
    @Synchronized
    fun erase() {
        file.delete()
        File(dir, "imbusta-illeggibile.json").delete()
    }

    @Synchronized
    fun save(data: AppData) {
        val out = file.startWrite()
        try {
            out.write(Backup.encode(data).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
