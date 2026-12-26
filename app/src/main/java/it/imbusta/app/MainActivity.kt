package it.imbusta.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import it.imbusta.app.data.FileKind
import it.imbusta.app.data.Part
import it.imbusta.app.ui.ImbustaApp
import it.imbusta.app.ui.SystemActions

class MainActivity : ComponentActivity() {
    internal val model: AppModel by viewModels { viewModelFactory { initializer { AppModel(application) } } }

    // Un lanciatore per ogni scelta: se Android chiude l'app mentre si sceglie dove salvare, la risposta trova comunque il suo.
    private val exporters = FileKind.entries.flatMap { kind -> choices.map { kind to it } }.associateWith { (kind, parts) ->
        registerForActivityResult(ActivityResultContracts.CreateDocument(kind.mime)) { uri ->
            if (uri != null) model.export(kind, parts) { uri }
        }
    }
    private val folder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) model.export(FileKind.CSV, both) { name -> createIn(tree, name, FileKind.CSV.mime) }
    }
    private val copyFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) try {
            contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            model.startCopies(tree.toString(), placeOf(tree))
        } catch (_: SecurityException) { // un gestore di file che non dà permessi duraturi
            model.say("Questa cartella non va bene: scegline un'altra")
        }
    }
    private val importer = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        model.readImport(uris.map { it to nameOf(it) })
    }
    private val optionsImporter = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.addOptions(uri to nameOf(uri))
    }
    private val bggImporter = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.readBgg(uri, nameOf(uri))
    }
    private val importPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (LowStockNotifier.allowed(this)) model.setNotify(true) else model.importedWithoutNotify()
    }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) setNotify(true) else openNotificationSettings()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val actions = SystemActions(
            export = { kind, parts ->
                launchPicker {
                    // Due CSV si salvano insieme in una cartella. Si parte da Documenti: Android non lascia scegliere Download.
                    if (kind == FileKind.CSV && parts == both) {
                        folder.launch(DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents"))
                    } else exporters.getValue(kind to parts).launch(parts.min().fileName(kind))
                }
            },
            // Android riconosce i CSV in modi diversi da telefono a telefono: si accetta tutto e si controlla il contenuto.
            import = { launchPicker { importer.launch(arrayOf("*/*")) } },
            addOptions = { launchPicker { optionsImporter.launch(arrayOf("*/*")) } },
            importBgg = { launchPicker { bggImporter.launch(arrayOf("*/*")) } },
            openBggSite = { browse("https://boardgamegeek.com") },
            openKofi = { browse("https://ko-fi.com/roffolo") },
            openSurvey = { model.closeSurvey(); browse("https://tally.so/r/OQ0Vr8") },
            notify = ::setNotify,
            chooseFolder = { launchPicker { copyFolder.launch(DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")) } },
            notifyAfterImport = {
                if (Build.VERSION.SDK_INT >= 33) importPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else model.importedWithoutNotify()
            },
        )
        setContent {
            val dark = model.screen == Screen.Dashboard || model.screen == Screen.Setup || model.screen == Screen.Bgg(first = true)
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, 0x66000000),
                    navigationBarStyle = SystemBarStyle.light(clear, 0x66000000),
                )
            }
            ImbustaApp(model, actions)
        }
    }

    override fun onStart() {
        super.onStart()
        model.forgetSession()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            model.keepSession()
            model.copyOnLeave()
        }
        super.onStop()
    }

    private fun browse(url: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        model.say("Su questo telefono manca un browser")
    }

    private fun setNotify(on: Boolean): Unit = when {
        !on || LowStockNotifier.allowed(this) -> model.setNotify(on)
        Build.VERSION.SDK_INT >= 33 -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else -> openNotificationSettings()
    }

    private fun openNotificationSettings() {
        if (LowStockNotifier.allowed(this)) return model.setNotify(true)
        model.say("Consenti le notifiche di Imbusta, poi riattiva l'avviso")
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    private fun launchPicker(launch: () -> Unit): Unit = try {
        launch()
    } catch (_: ActivityNotFoundException) {
        model.say("Su questo telefono manca un'app per gestire i file")
    }

    private fun createIn(tree: Uri, name: String, mime: String): Uri? =
        DocumentsContract.createDocument(contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), mime, name)

    /** "Documents/Imbusta": per le cartelle del telefono il percorso è nel codice, per le altre si chiede il nome. */
    private fun placeOf(tree: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val path = if (tree.authority == "com.android.externalstorage.documents") id.substringAfter(':') else ""
        return path.ifEmpty { displayName(DocumentsContract.buildDocumentUriUsingTree(tree, id)) ?: "Cartella scelta" }
    }

    private fun nameOf(uri: Uri): String = displayName(uri) ?: "File scelto"

    private fun displayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    private companion object {
        val both = Part.entries.toSet()
        val choices = listOf(both, setOf(Part.DATA), setOf(Part.OPTIONS))
    }
}
