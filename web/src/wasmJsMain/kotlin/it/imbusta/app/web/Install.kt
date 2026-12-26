package it.imbusta.app.web

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.imbusta.app.AppModel
import it.imbusta.app.Screen
import it.imbusta.app.data.FileKind
import it.imbusta.app.data.Part
import it.imbusta.app.platform.*
import it.imbusta.app.ui.*
import kotlinx.browser.localStorage

// Come mettere Imbusta sulla schermata Home dell'iPhone, prima del primo avvio e da Impostazioni.

internal enum class InstallPage { FIRST, OTHER_APP, GUIDE }

internal object Install {
    private const val IN_SAFARI = "imbusta-in-safari"

    /** null = si usa l'app. */
    var page by mutableStateOf<InstallPage?>(null)
    /** Si è aperta la guida da Impostazioni. */
    var fromSettings by mutableStateOf(false)
        private set

    /** Chi non ha ancora scritto niente vede prima come installarla. */
    fun start(empty: Boolean) {
        if (!onIphone || installed || !empty || localStorage.getItem(IN_SAFARI) != null) return
        page = if (inOtherApp) InstallPage.OTHER_APP else InstallPage.FIRST
    }

    fun stay() {
        try { localStorage.setItem(IN_SAFARI, "1") } catch (_: Throwable) {}
        page = null
    }

    fun open(settings: Boolean) {
        fromSettings = settings
        page = if (inOtherApp) InstallPage.OTHER_APP else InstallPage.GUIDE
    }

    fun back() { page = if (fromSettings) null else InstallPage.FIRST }
}

private const val SHARE = "M12 15V3M8 7l4-4 4 4M7 10H5v11h14V10h-2"
private const val HOME = "M5 4h14v16H5zM12 8v8M8 12h8"
private const val COPY = "M9 9h11v11H9zM5 15H4V4h11v1"
private const val STAR = "M12 4l2.4 5 5.6.7-4 3.9 1 5.4-5-2.7-5 2.7 1-5.4-4-3.9 5.6-.7z"
private val pale = Color(0xFFFDF6E3)
private val faint = Color(0xFF7B8A85)
private val grey = Color(0xFFF3F5F4)
private val hair = Color(0xFFD5DCD9)

@Composable
internal fun InstallPages(m: AppModel) = MaterialTheme(colorScheme = lightColorScheme(primary = C.felt, surface = Color.White, onSurface = C.ink)) {
    Box(Modifier.fillMaxSize().background(C.ground)) {
        when (Install.page) {
            InstallPage.FIRST -> First()
            InstallPage.OTHER_APP -> OtherApp()
            InstallPage.GUIDE -> Guide(m)
            null -> {}
        }
    }
}

@Composable
private fun Front(button: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        StartHeader("Prima di iniziare")
        Column(Modifier.padding(20.dp, 24.dp), Arrangement.spacedBy(14.dp), content = content)
    }
    Buttons(button)
}

@Composable
private fun Steps(vararg steps: String) = steps.forEachIndexed { i, step ->
    Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(10.dp)) {
        T("${i + 1}.", weight = 700, color = C.felt)
        T(step)
    }
}

@Composable
private fun First() {
    var asking by remember { mutableStateOf(false) }
    Front({ Second("Continua in Safari") { asking = true } }) {
        Subtitle("Metti Imbusta sul tuo iPhone")
        T("Avrai la sua icona, si apre come un'app e funziona anche senza rete. È gratis e non passa dall'App Store.")
        Card(padding = PaddingValues(0.dp)) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
                T("Come si fa, in Safari", weight = 700)
                Steps("Tocca i tre puntini, poi “Condividi”", "Scegli “Aggiungi alla schermata Home”", "Tocca “Aggiungi” e apri Imbusta dalla sua icona")
            }
            Rule()
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { Install.open(settings = false) }.heightIn(min = 54.dp).padding(16.dp, 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T("Guida passo passo", Modifier.weight(1f), weight = 700, color = C.felt)
                Icon(Icons.NEXT, C.felt, size = 22.dp)
            }
        }
        T("Fallo adesso, prima di scrivere i tuoi dati: quelli scritti qui non passano all'icona.", size = 15, color = C.muted)
    }
    if (asking) Sheet("Continuare in Safari?", { asking = false }) {
        T("Va bene per provarla. Se però non la apri per qualche giorno, Safari può cancellare i tuoi dati.")
        T("Puoi metterla sull'iPhone anche dopo, da Impostazioni.", size = 15, color = C.muted)
        Btn("Metti Imbusta sull'iPhone", { asking = false; Install.open(settings = false) }, Modifier.fillMaxWidth())
        Btn("Continua in Safari", { asking = false; Install.stay() }, Modifier.fillMaxWidth(), background = Color.White, color = C.felt, outline = C.felt)
    }
}

@Composable
private fun OtherApp() {
    var copied by remember { mutableStateOf<Boolean?>(null) }
    Front({ Btn("Copia il link", { copyLink { copied = it } }, Modifier.weight(1f)) }) {
        Subtitle("Apri Imbusta in Safari")
        T("Sei nel browser di un'altra app, come Facebook o Telegram. Da qui di solito non si può mettere sull'iPhone.")
        Card(padding = PaddingValues(16.dp, 12.dp)) {
            T("Come si fa", weight = 700)
            Steps("Tocca “Copia il link” qui sotto", "Apri Safari", "Tieni premuta la barra dell'indirizzo e scegli “Incolla e vai”")
        }
        copied?.let {
            Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (it) Icon(Icons.CHECK, C.felt, size = 22.dp)
                T(if (it) "Link copiato. Ora apri Safari." else "Non riesco a copiarlo: tienilo premuto nella barra dell'indirizzo.", weight = 700, color = if (it) C.felt else C.missing)
            }
        }
    }
}

@Composable
private fun Guide(m: AppModel) {
    val data = m.screen != Screen.Setup
    val before = remember { m.data.lastExport }
    BackAction(true, Install::back)
    Page(gap = 14, top = 16) {
        BackTitle("Metti Imbusta sull'iPhone", Install::back)
        T("Le scritte possono cambiare un po' con la versione di iOS.", size = 15, color = C.muted)
        if (data) Notice("Prima salva una copia", "Hai già dei dati in Safari e all'icona non arrivano da soli. Esportali ora: al primo avvio dall'icona li importi.") {
            // Un file solo, con dentro anche le opzioni: al primo passo basta sceglierlo.
            Btn("Esporta i dati", { m.export(FileKind.EXCEL, Part.entries.toSet()) { null } }, Modifier.fillMaxWidth(), 50.dp)
            if (m.data.lastExport != before) Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(Icons.CHECK, C.felt, size = 22.dp)
                T("Copia salvata", weight = 700, color = C.felt)
            }
        }
        Step(1, "Tocca i tre puntini", "Sono in basso a destra, accanto all'indirizzo. Se al loro posto vedi già il quadrato con la freccia, passa al 2.") {
            Column(Modifier.padding(14.dp, 12.dp), Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth(.6f).height(8.dp).background(C.track, RoundedCornerShape(4.dp)))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Circle { Icon("M15 5l-7 7 7 7", faint, size = 18.dp) }
                    Box(Modifier.weight(1f).height(40.dp).background(Color.White, CircleShape).border(1.dp, hair, CircleShape), Alignment.Center) { T("Imbusta", size = 15) }
                    Circle(marked = true) { Dots() }
                }
            }
        }
        Step(2, "Tocca “Condividi”", "È il quadrato con la freccia in su.") {
            Menu(Triple(SHARE, "Condividi", true), Triple(STAR, "Aggiungi a preferiti", false))
        }
        Step(3, "Tocca “Aggiungi alla schermata Home”", "Se non la vedi, scorri in basso o tocca “Visualizza altro”.") {
            Menu(Triple(COPY, "Copia", false), Triple(HOME, "Aggiungi alla schermata Home", true), Triple(Icons.DOWN, "Visualizza altro", false))
        }
        Step(4, "Tocca “Aggiungi”", "Lascia acceso “Apri come app web”, se c'è.") {
            Row(Modifier.fillMaxWidth().padding(14.dp, 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Icon(Icons.CLOSE, faint, size = 20.dp)
                T("Schermata Home", size = 15, weight = 700)
                Box(Modifier.marked()) { T("Aggiungi", Modifier.padding(9.dp, 3.dp), size = 16, weight = 700) }
            }
            Rule(hair)
            Row(Modifier.fillMaxWidth().background(Color.White).padding(14.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Logo(44.dp)
                T("Imbusta", weight = 700)
            }
            Rule()
            Row(Modifier.fillMaxWidth().background(Color.White).padding(14.dp, 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                T("Apri come app web", size = 16)
                Box(Modifier.size(46.dp, 28.dp).background(Color(0xFF34A853), CircleShape).padding(2.dp), Alignment.CenterEnd) { Box(Modifier.size(24.dp).background(Color.White, CircleShape)) }
            }
        }
        Step(5, "Apri Imbusta dalla sua icona", if (data) "Al primo passo scegli il file che hai salvato e ritrovi tutto." else "Da ora usa sempre quella e chiudi questa pagina.") {
            Row(Modifier.fillMaxWidth().background(Color(0xFFCFE0DA)).padding(12.dp, 16.dp), Arrangement.SpaceAround, Alignment.CenterVertically) {
                Blank()
                Blank()
                Column(Modifier.marked().padding(6.dp, 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    Logo(52.dp)
                    T("Imbusta", size = 13, weight = 700)
                }
                Blank()
            }
        }
        Card(padding = PaddingValues(16.dp, 14.dp)) {
            T("Non trovi la voce?", weight = 700)
            T("In fondo all'elenco di Condividi tocca “Modifica azioni” e aggiungila. Se sei arrivato da un'altra app, apri prima la pagina in Safari.")
        }
    }
}

@Composable
private fun Step(n: Int, title: String, text: String, figure: @Composable ColumnScope.() -> Unit) = Card(padding = PaddingValues(16.dp, 14.dp)) {
    Heading("$n. $title", size = 17)
    T(text)
    val shape = RoundedCornerShape(10.dp)
    // La figura ripete quello che dice il testo.
    Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(shape).background(grey).border(1.5.dp, Color(0xFF9DB0A9), shape).clearAndSetSemantics {}, content = figure)
}

private fun Modifier.marked() = background(pale, RoundedCornerShape(10.dp)).border(3.dp, C.yellow, RoundedCornerShape(10.dp))

@Composable
private fun Menu(vararg rows: Triple<String, String, Boolean>) = Column(Modifier.padding(12.dp, 10.dp)) {
    rows.forEach { (icon, text, on) ->
        Row(Modifier.fillMaxWidth().then(if (on) Modifier.marked() else Modifier).padding(12.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(icon, if (on) C.ink else faint, size = 22.dp)
            T(text, size = 16, weight = if (on) 700 else 400, color = if (on) C.ink else C.muted)
        }
    }
}

@Composable
private fun Circle(marked: Boolean = false, content: @Composable () -> Unit) =
    Box(Modifier.size(40.dp).background(Color.White, CircleShape).border(if (marked) 3.dp else 1.dp, if (marked) C.yellow else hair, CircleShape), Alignment.Center) { content() }

@Composable
private fun Dots() = Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(3) { Box(Modifier.size(5.dp).background(C.ink, CircleShape)) } }

@Composable
private fun Blank() = Box(Modifier.size(52.dp).background(Color.White.copy(alpha = .7f), RoundedCornerShape(12.dp)))

@Composable
private fun Logo(size: Dp) = Box(Modifier.size(size).background(C.felt, RoundedCornerShape(size * .22f)), Alignment.Center) {
    Box(Modifier.size(size * .46f, size * .62f).background(C.yellow, RoundedCornerShape(4.dp)).border(3.dp, Color.White, RoundedCornerShape(4.dp)))
}

@Composable
private fun Notice(title: String, text: String, action: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().background(pale, shape).border(1.5.dp, C.yellow, shape).padding(16.dp, 14.dp), Arrangement.spacedBy(12.dp)) {
        Column {
            T(title, weight = 700)
            T(text)
        }
        action()
    }
}

/** In cima a Impostazioni. Sugli altri telefoni e sul computer non c'è niente da dire. */
@Composable
internal fun PhoneSection() {
    if (!onIphone) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("Sul tuo iPhone")
        if (!installed) Notice("Stai usando Imbusta in Safari", "Se non la apri per qualche giorno, Safari può cancellare i dati. Con l'icona sulla schermata Home sono più al sicuro.") {
            Btn("Metti Imbusta sull'iPhone", { Install.open(settings = true) }, Modifier.fillMaxWidth(), 50.dp)
        } else Card(padding = PaddingValues(16.dp, 14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(Icons.CHECK, C.felt)
                Column(Modifier.weight(1f)) {
                    T("Imbusta è installata", weight = 700)
                    T("I dati stanno solo qui. Se togli l'icona dalla schermata Home si cancellano: prima esportali.", size = 15, color = C.muted)
                }
            }
        }
    }
}

/** Al primo passo, aprendola dall'icona. */
@Composable
internal fun StartNote() {
    if (!onIphone || !installed) return
    Row(Modifier.fillMaxWidth().background(Color(0xFFD9E8E2), RoundedCornerShape(12.dp)).padding(14.dp, 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(Icons.CHECK, C.felt)
        Column {
            T("Imbusta è sul tuo iPhone", weight = 700)
            T("Aprila sempre da questa icona: i dati stanno qui.", size = 15)
        }
    }
}
