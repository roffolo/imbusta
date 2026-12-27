package it.imbusta.app.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import it.imbusta.app.AppModel
import it.imbusta.app.Screen
import it.imbusta.app.platform.*
import it.imbusta.app.ui.ImbustaApp
import it.imbusta.app.ui.SystemActions
import kotlinx.browser.document
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

private const val UNREADABLE = "Non riesco a leggere il file."

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    MainScope().launch {
        archivoBytes = load("archivo.ttf")
        val m = AppModel(App())
        val actions = SystemActions(
            export = { kind, parts -> m.export(kind, parts) { null } },
            import = { pickFiles(true, { m.say(UNREADABLE) }) { m.readImport(it) } },
            addOptions = { pickFiles(false, { m.say(UNREADABLE) }) { m.addOptions(it.first()) } },
            importBgg = { pickFiles(false, { m.say(UNREADABLE) }) { (file) -> m.readBgg(file.first, file.second) } },
            openBggSite = { openPage("https://boardgamegeek.com") },
            openKofi = { openPage("https://ko-fi.com/roffolo") },
            openSurvey = { m.closeSurvey(); openPage("https://tally.so/r/OQ0Vr8") },
            notify = {},
            notifyAfterImport = {},
        )
        // Safari può chiudere la pagina appena si passa ad altro.
        onVisible { if (it) m.forgetSession() else m.keepSession() }
        Keyboard.follow()
        Install.start(empty = m.screen == Screen.Setup)
        // Le scritture che Archivo non ha (giapponese, cirillico, emoji) si scaricano da qui solo quando servono.
        ComposeViewport(document.getElementById("imbusta")!!, { fontFallbackUrl = "caratteri/" }) {
            if (Install.page == null) ImbustaApp(m, actions) else InstallPages(m)
        }
        document.getElementById("attesa")?.remove()
    }
}
