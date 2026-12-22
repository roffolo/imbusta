package it.imbusta.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import it.imbusta.app.AppModel
import it.imbusta.app.Message
import it.imbusta.app.Screen
import it.imbusta.app.data.FileKind
import kotlinx.coroutines.delay

/** Le azioni che richiedono il sistema Android. */
class SystemActions(val export: (FileKind) -> Unit, val import: () -> Unit, val notify: (Boolean) -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImbustaApp(m: AppModel, actions: SystemActions) {
    var confirmExport by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(FileKind.CSV) }
    MaterialTheme(colorScheme = lightColorScheme(primary = C.felt, surface = Color.White, onSurface = C.ink)) {
        val screen = m.screen
        BackHandler(screen != Screen.Dashboard && screen != Screen.Setup) { m.back() }
        Column(
            Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding(),
        ) {
            Box(Modifier.weight(1f)) {
                val holder = rememberSaveableStateHolder()
                holder.SaveableStateProvider(screen.key()) {
                    when (screen) {
                        Screen.Setup -> Setup(m, actions.import)
                        Screen.Dashboard -> Dashboard(m)
                        Screen.Stock -> Stock(m)
                        is Screen.Format -> FormatDetail(m, screen.id)
                        Screen.Games -> Games(m)
                        is Screen.Edit -> EditGame(m)
                        is Screen.FormatForm -> FormatForm(m, screen.id)
                        Screen.Limits -> Limits(m)
                        Screen.Settings -> Settings(m, { confirmExport = true }, actions.import, actions.notify)
                    }
                }
                // Le pagine di dettaglio ripartono da capo ogni volta che si aprono.
                LaunchedEffect(screen) {
                    if (screen !is Screen.Format) m.data.formats.forEach { holder.removeState("format-${it.id}") }
                    if (screen !is Screen.FormatForm) holder.removeState("format-form")
                    // Creando un formato da un gioco poi si torna al gioco.
                    if (screen !is Screen.Edit && (screen as? Screen.FormatForm)?.from !is Screen.Edit) holder.removeState("edit")
                    if (screen != Screen.Limits) holder.removeState(Screen.Limits.key())
                }
                m.message?.let {
                    Toast(m, it, Modifier.align(Alignment.BottomCenter).padding(bottom = if (screen is Screen.Edit || screen is Screen.FormatForm || screen == Screen.Setup) 73.dp else 0.dp))
                }
            }
            when {
                WindowInsets.isImeVisible -> {}
                screen == Screen.Setup -> Spacer(Modifier.navigationBarsPadding())
                else -> NavBar(screen, m::go)
            }
        }
        if (confirmExport) TransferSheet(
            "Esporta i dati", "Salva il file o invialo al nuovo cellulare, poi aprilo da Impostazioni, Importa i dati.",
            exportName(kind), "${m.data.formats.size} formati con le quantità, ${games(m.data.games.size)} e le soglie", null, false, "Salva il file",
            { confirmExport = false },
            {
                confirmExport = false
                actions.export(kind)
            },
        ) {
            Row(Modifier.background(C.ground, RoundedCornerShape(8.dp)).padding(3.dp)) {
                FileKind.entries.forEach { Segment(it.label, it == kind) { kind = it } }
            }
        }
        m.pendingImport?.let { (name, incoming) ->
            val new = incoming.created.size
            val sizes = (if (incoming.formatIds.size == 1) "1 formato" else "${incoming.formatIds.size} formati") +
                if (new == 0) "" else if (new == 1) " (1 nuovo)" else " ($new nuovi)"
            val full = incoming.games
            val first = screen == Screen.Setup
            TransferSheet(
                "Importa i dati", "Ecco cosa contiene il file che hai scelto.", name,
                if (full == null) "$sizes con le quantità" else "$sizes con le quantità, ${games(full.size)} e le soglie",
                when {
                    first -> null
                    full == null -> "Aggiornerà solo le quantità di questi formati. Giochi e soglie restano come sono."
                    else -> "Sostituirà formati, quantità, giochi e soglie presenti su questo cellulare."
                },
                full != null,
                if (first || full == null) "Importa" else "Sostituisci e importa", m::cancelImport, m::confirmImport,
            )
        }
    }
}

fun exportName(kind: FileKind): String = "imbusta-${java.time.LocalDate.now()}.${kind.extension}"

private fun games(n: Int) = if (n == 1) "1 gioco" else "$n giochi"

private fun Screen.key() = when (this) {
    is Screen.Format -> "format-$id"
    is Screen.Edit -> "edit"
    is Screen.FormatForm -> "format-form"
    else -> this::class.java.name
}

@Composable
private fun Toast(m: AppModel, message: Message, modifier: Modifier) {
    LaunchedEffect(message.key) {
        delay(if (message.undo != null) 8_000 else 4_000)
        m.dismiss(message)
    }
    Row(
        modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.ink)
            .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 16.dp, end = 6.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(message.text, Modifier.weight(1f).padding(vertical = 8.dp), size = 16, color = Color.White)
        if (message.undo != null) TextButton({ m.undo(message) }) { T("Annulla", weight = 700, color = C.yellow) }
    }
}

@Composable
private fun NavBar(screen: Screen, go: (Screen) -> Unit) = Column(Modifier.background(Color.White)) {
    Rule(C.rule)
    val root = when (screen) {
        is Screen.Format -> Screen.Stock
        is Screen.Edit -> Screen.Games
        is Screen.FormatForm -> if (screen.from is Screen.Edit) Screen.Games else Screen.Stock
        Screen.Limits -> Screen.Settings
        else -> screen
    }
    Row(Modifier.navigationBarsPadding()) {
        listOf(
            Triple(Screen.Dashboard, "Dashboard", Icons.DASHBOARD), Triple(Screen.Stock, "Magazzino", Icons.STOCK),
            Triple(Screen.Games, "Giochi", Icons.GAMES), Triple(Screen.Settings, "Impostazioni", Icons.SETTINGS),
        ).forEach { (target, label, icon) ->
            val on = target == root
            val color = if (on) C.felt else C.muted
            Column(
                Modifier.weight(1f).selectable(on, role = Role.Tab) { go(target) }.padding(vertical = 12.dp),
                Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
            ) {
                Icon(icon, color, stroke = if (on) 2.8f else 1.8f)
                Text(label, style = type(13.dp.fixedSp(), if (on) 700 else 500, color = color), maxLines = 1, softWrap = false)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransferSheet(
    title: String, text: String, file: String, contents: String, warning: String?, replaces: Boolean, confirm: String,
    close: () -> Unit, act: () -> Unit, options: @Composable () -> Unit = {},
) = ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Color.White) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        T(title, Modifier.semantics { heading() }, size = 26, weight = 800, width = 85)
        T(text)
        options()
        Column(Modifier.fillMaxWidth().background(C.ground, RoundedCornerShape(10.dp)).padding(16.dp, 14.dp)) {
            T(file, weight = 700)
            T(contents, size = 15, color = C.muted)
        }
        if (warning != null) T(warning, weight = 600, color = if (replaces) C.missing else C.muted)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Btn(confirm, act, Modifier.fillMaxWidth(), height = 54.dp)
            TextButton(close, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { T("Annulla", weight = 700, color = C.felt) }
        }
    }
}
