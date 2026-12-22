package it.imbusta.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import it.imbusta.app.ui.ImbustaApp
import it.imbusta.app.ui.SystemActions
import it.imbusta.app.ui.exportName

class MainActivity : ComponentActivity() {
    internal val model: AppModel by viewModels { viewModelFactory { initializer { AppModel(application) } } }

    private val exporters = FileKind.entries.associateWith { kind ->
        registerForActivityResult(ActivityResultContracts.CreateDocument(kind.mime)) { uri ->
            if (uri != null) model.export(uri, kind)
        }
    }
    private val importer = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.readImport(uri, nameOf(uri))
    }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) setNotify(true) else openNotificationSettings()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val actions = SystemActions(
            export = { kind -> launchPicker { exporters.getValue(kind).launch(exportName(kind)) } },
            // Android riconosce i CSV in modi diversi da telefono a telefono: si accetta tutto e si controlla il contenuto.
            import = { launchPicker { importer.launch(arrayOf("*/*")) } },
            notify = ::setNotify,
        )
        setContent {
            val dark = model.screen == Screen.Dashboard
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

    private fun nameOf(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: "File scelto"
}
