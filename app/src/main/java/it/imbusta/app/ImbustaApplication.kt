package it.imbusta.app

import android.app.Application
import it.imbusta.app.data.Store

class ImbustaApplication : Application() {
    val store by lazy { Store(filesDir, noBackupFilesDir) }
}
