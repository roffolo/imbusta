package it.imbusta.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import it.imbusta.app.data.*
import it.imbusta.app.it
import it.imbusta.app.platform.*
import it.imbusta.app.starting
import kotlinx.coroutines.delay

/** Le azioni che richiedono il sistema Android. */
class SystemActions(
    val export: (FileKind, Set<Part>) -> Unit,
    val import: () -> Unit,
    /** Sceglie il file delle opzioni che manca all'importazione in corso. */
    val addOptions: () -> Unit,
    /** Sceglie il file della collezione di BoardGameGeek. */
    val importBgg: () -> Unit,
    /** Apre boardgamegeek.com nel browser. */
    val openBggSite: () -> Unit,
    /** Apre la pagina delle donazioni nel browser. */
    val openKofi: () -> Unit,
    /** Apre il sondaggio nel browser; l'avviso in dashboard non torna più. */
    val openSurvey: () -> Unit,
    val notify: (Boolean) -> Unit,
    /** Chiede il permesso per gli avvisi accesi da un'importazione. */
    val notifyAfterImport: () -> Unit,
    /** Sceglie la cartella delle copie automatiche. */
    val chooseFolder: () -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImbustaApp(m: AppModel, actions: SystemActions) {
    var exporting by rememberSaveable { mutableStateOf(false) }
    var startingOver by rememberSaveable { mutableStateOf(false) }
    MaterialTheme(colorScheme = lightColorScheme(primary = C.felt, surface = Color.White, onSurface = C.ink)) {
        val screen = m.screen
        BackAction(screen != Screen.Dashboard && screen != Screen.Setup) { m.back() }
        Column(
            Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding(),
        ) {
            Box(Modifier.weight(1f)) {
                val holder = rememberSaveableStateHolder()
                holder.SaveableStateProvider(screen.key()) {
                    when (screen) {
                        Screen.Setup -> Setup(m, actions)
                        is Screen.Bgg -> BggStart(m, screen.first, actions)
                        is Screen.BggGuide -> BggGuide(m, actions)
                        is Screen.StartCosts -> StartCosts(m, actions)
                        is Screen.StartSwipe -> StartSwipe(m, actions)
                        is Screen.BggChoice -> BggChoose(m, screen.first, actions)
                        Screen.Counts -> Counts(m)
                        Screen.Dashboard -> Dashboard(m, actions.openSurvey, { exporting = true }, actions.chooseFolder)
                        Screen.Stock -> Stock(m)
                        is Screen.Format -> FormatDetail(m, screen.id)
                        Screen.Games -> Games(m)
                        // In fila un gioco dopo l'altro, ognuno riparte dall'alto.
                        is Screen.Edit -> key(m.draft.id) { EditGame(m, screen.simulate, screen.queue, screen.owned) }
                        is Screen.FormatForm -> FormatForm(m, screen.id)
                        Screen.Limits -> Limits(m)
                        Screen.Prices -> Prices(m)
                        Screen.Collection -> Collection(m, actions.openKofi)
                        is Screen.Sleeved -> EditSleeved(m)
                        Screen.Settings -> Settings(m, { exporting = true }, actions.import, actions.notify, actions.openKofi, actions.openSurvey, actions.chooseFolder) {
                            m.message?.let(m::dismiss)
                            startingOver = true
                        }
                    }
                }
                // Le pagine di dettaglio ripartono da capo ogni volta che si aprono.
                LaunchedEffect(screen) {
                    if (screen !is Screen.Format) m.data.formats.forEach { holder.removeState("format-${it.id}") }
                    if (screen !is Screen.FormatForm) holder.removeState("format-form")
                    // Creando un formato da un gioco poi si torna al gioco.
                    if (screen !is Screen.Edit && (screen as? Screen.FormatForm)?.from !is Screen.Edit) holder.removeState("edit")
                    if ((screen as? Screen.Edit)?.simulate != true) holder.removeState("simulate")
                    if (screen !is Screen.Sleeved) holder.removeState("sleeved")
                    if (screen != Screen.Prices) holder.removeState(Screen.Prices.key())
                    if (screen != Screen.Counts) holder.removeState(Screen.Counts.key())
                    if (screen !is Screen.BggGuide) holder.removeState("bgg-guide")
                    if (screen !is Screen.BggChoice) holder.removeState("bgg-choice")
                    if (screen != Screen.Limits) holder.removeState(Screen.Limits.key())
                }
                m.message?.let {
                    Toast(m, it, Modifier.align(Alignment.BottomCenter).padding(bottom = if ((screen is Screen.Edit || screen is Screen.Sleeved) && m.data.costs) 128.dp else if (screen == Screen.Games && m.data.costs && m.data.games.any { !it.bare }) 66.dp else if (screen is Screen.Edit || screen is Screen.Sleeved || screen is Screen.FormatForm || screen == Screen.Setup || screen == Screen.Counts || screen is Screen.Bgg || screen is Screen.BggGuide || screen is Screen.StartCosts || screen is Screen.StartSwipe) 73.dp else 0.dp))
                }
            }
            when {
                keyboardOpen() -> {}
                screen.starting -> Spacer(Modifier.navigationBarsPadding())
                else -> NavBar(screen) {
                    m.showBare = false
                    m.leave(it)
                }
            }
        }
        if (exporting) ExportSheet(m.data, { exporting = false }, actions.export)
        if (m.leaving != null) LeaveSheet(m)
        if (m.collectionFixes.isNotEmpty()) CollectionFixSheet(m, m.collectionFixes)
        // Dopo l'esportazione si torna alla domanda.
        if (startingOver && !exporting) StartOverSheet(m, { startingOver = false }) { exporting = true }
        // Al primo avvio il file si vede nella pagina.
        if (!screen.starting) m.pendingImport?.let { ImportSheet(m, it, actions) }
    }
}

internal fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "${n.it()} $many"

/** "17 formati (1 tuo), 2 marche e 3 giochi" */
private fun contents(formats: List<SleeveFormat>, brands: Collection<Brand>, games: Int, more: String? = null): String {
    val mine = formats.count { f -> defaultFormats().none { it.name == f.name } }
    val marks = brands.map { it.name.lowercase() }.toSet().size
    val all = listOfNotNull(
        count(formats.size, "formato", "formati") + if (mine == 0) "" else if (mine == 1) " (1 tuo)" else " ($mine tuoi)",
        if (marks == 0) null else count(marks, "marca", "marche"),
        if (games == 0) null else count(games, "gioco", "giochi"),
        more,
    )
    return if (all.size == 1) all[0] else all.dropLast(1).joinToString(", ") + " e " + all.last()
}

private fun sleeved(games: List<SleevedGame>?) = if (games.isNullOrEmpty()) null else count(games.size, "imbustato", "imbustati")

@Composable
private fun ExportSheet(data: AppData, close: () -> Unit, export: (FileKind, Set<Part>) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(FileKind.CSV) }
    var withData by rememberSaveable { mutableStateOf(true) }
    var withOptions by rememberSaveable { mutableStateOf(true) }
    val parts = setOfNotNull(Part.DATA.takeIf { withData }, Part.OPTIONS.takeIf { withOptions })
    val twoFiles = kind == FileKind.CSV && parts.size == 2
    TransferSheet("Esporta i dati", if (twoFiles) "Salva 2 file" else "Salva il file", close, {
        if (parts.isNotEmpty()) {
            close()
            export(kind, parts)
        }
    }) {
        Row(Modifier.background(C.ground, RoundedCornerShape(8.dp)).padding(3.dp)) {
            FileKind.entries.forEach { Segment(it.label, it == kind) { kind = it } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fun file(part: Part) = if (kind == FileKind.EXCEL) "Foglio \"${part.label}\"" else part.fileName(kind)
            PartCard(
                "Magazzino e giochi", contents(data.formats, data.formats.flatMap { it.brands }, data.games.size, sleeved(data.collection)), file(Part.DATA),
                Modifier.toggleable(withData, role = Role.Checkbox) { withData = it },
            ) { CheckMark(withData) }
            PartCard(
                "Opzioni", (if (data.customThresholds) "Soglie personalizzate" else "Soglia generale") + ", scorta, avvisi e calcolo dei costi", file(Part.OPTIONS),
                Modifier.toggleable(withOptions, role = Role.Checkbox) { withOptions = it },
            ) { CheckMark(withOptions) }
        }
        val later = "sul nuovo cellulare da Impostazioni, Importa magazzino e giochi."
        T(
            when {
                parts.isEmpty() -> "Scegli almeno una cosa da esportare."
                twoFiles -> (if (WEB) "Si salvano insieme." else "Scegli una cartella, per esempio Documenti, e li salvo insieme.") + " Sul nuovo cellulare selezionali tutti e due."
                kind == FileKind.EXCEL -> "Un solo file, ${parts.min().fileName(kind)}. Aprilo $later"
                else -> "Aprilo $later"
            },
            size = 15, weight = if (parts.isEmpty()) 600 else 400, color = if (parts.isEmpty()) C.missing else C.muted,
        )
    }
}

/** Dice cosa si perde e propone una copia, perché non si può annullare. */
@Composable
private fun StartOverSheet(m: AppModel, close: () -> Unit, export: () -> Unit) = TransferSheet(
    "Ricominciare da capo?", "Cancella tutto e ricomincia", close, {
        close()
        m.startOver()
    }, C.missing,
) {
    val data = m.data
    T("Imbusta torna come appena installata. Da questo telefono spariscono:")
    Column {
        listOf(
            "Sleeves possedute" to data.formats.sumOf { f -> f.stock + f.brands.sumOf { it.stock } },
            "Giochi da imbustare" to data.games.size, "Giochi in collezione" to data.collection.size,
        ).forEach { (name, n) ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                T(name, Modifier.weight(1f))
                T(n.it(), weight = 700)
            }
            Rule()
        }
        T("Formati, marche, prezzi, soglie e opzioni", Modifier.padding(top = 8.dp))
    }
    T("Non si può annullare.", weight = 700, color = C.missing)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn("Prima esporta una copia", export, Modifier.fillMaxWidth(), background = Color.White, color = C.felt, outline = C.felt)
        // Anche l'esito dell'esportazione appena fatta: il messaggio in basso resta coperto da questo foglio.
        T(
            m.message?.text ?: data.lastExport?.let { "Ultima esportazione: ${day(it)}" } ?: "Non hai ancora esportato una copia.",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = 15, color = C.muted,
        )
    }
}

/** In una tabella scritta a mano un formato nuovo può essere un errore di battitura: si vede prima di importare. */
internal fun newFormats(read: Imported): String? {
    val new = read.created.map { it.name }
    return when {
        read.games != null || new.isEmpty() -> null
        new.size == 1 -> "Aggiungo un formato nuovo: ${new[0]}"
        else -> "Aggiungo ${new.size} formati nuovi: ${new.dropLast(1).joinToString(", ")} e ${new.last()}"
    }
}

/** I formati divisi per marca che una tabella senza marche non può aggiornare. */
internal fun skippedFormats(read: Imported): String? {
    val names = read.skipped
    return when (names.size) {
        0 -> null
        1 -> "Non cambio ${names[0]}: è diviso per marca. Per aggiornarlo aggiungi al file la colonna Marca."
        else -> "Non cambio ${names.dropLast(1).joinToString(", ")} e ${names.last()}: sono divisi per marca. Per aggiornarli aggiungi al file la colonna Marca."
    }
}

@Composable
internal fun AddOptions(onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).dashed(C.felt, 10.dp, 1.5.dp)
        .clickable(role = Role.Button, onClick = onClick).padding(16.dp, 14.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        T("Aggiungi il file delle opzioni", weight = 700, color = C.felt)
        T("Senza, restano le opzioni di questo cellulare", size = 15, color = C.muted)
    }
    Icon(Icons.PLUS, C.felt)
}

@Composable
private fun ImportSheet(m: AppModel, incoming: Incoming, actions: SystemActions) {
    val read = incoming.data
    val full = read?.games != null
    val options = incoming.options
    val replaces = full
    TransferSheet("Importa i dati", if (replaces) "Sostituisci e importa" else "Importa", m::cancelImport, {
        if (m.confirmImport()) actions.notifyAfterImport()
    }) {
        T(if (incoming.files.values.toSet().size == 1) "Ecco cosa ho trovato nel file che hai scelto." else "Ecco cosa ho trovato nei file che hai scelto.", color = C.muted)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val done: @Composable () -> Unit = { Icon(Icons.CHECK, C.felt, stroke = 2.8f) }
            if (read != null) PartCard(
                if (full) "Magazzino e giochi" else "Magazzino",
                contents(
                    (m.data.formats + read.created).filter { it.id in read.formatIds }, read.brands.values.flatten(), read.games?.size ?: 0,
                    if (read.baseThreshold != null) "le soglie" else sleeved(read.collection),
                ),
                incoming.files[Part.DATA].orEmpty(), more = {
                    newFormats(read)?.let { T(it, size = 15, weight = 600, color = C.lowText) }
                    skippedFormats(read)?.let { T(it, size = 15, weight = 600, color = C.lowText) }
                }, trailing = done,
            )
            if (options != null) {
                val missing = remember(incoming) { options.missingIn(incoming.applyTo(m.data)) }
                PartCard("Opzioni", optionsText(options), incoming.files[Part.OPTIONS].orEmpty(), more = {
                    if (missing.isNotEmpty()) T(
                        if (missing.size == 1) "Salto la soglia di ${missing[0]}: qui quel formato non c'è."
                        else "Salto le soglie di ${missing.dropLast(1).joinToString(", ")} e ${missing.last()}: qui quei formati non ci sono.",
                        size = 15, weight = 600, color = C.lowText,
                    )
                }, trailing = done)
            }
            if (incoming.lacksOptions) AddOptions(actions.addOptions)
            m.importProblem?.let { T(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = 15, weight = 600, color = C.missing) }
        }
        val warning = when {
            read == null -> "Cambierà solo le opzioni. Magazzino e giochi restano come sono."
            !full -> "Aggiornerà solo le quantità di questi formati. Giochi e soglie restano come sono."
            options != null -> "Sostituirà formati, quantità, giochi e opzioni presenti su questo cellulare."
            read.baseThreshold != null -> "Sostituirà formati, quantità, giochi e soglie presenti su questo cellulare."
            else -> "Sostituirà formati, quantità e giochi presenti su questo cellulare."
        }
        if (replaces && read?.collection != null) T("Anche la collezione diventa quella del file.", color = C.muted)
        T(warning, weight = 600, color = if (replaces) C.missing else C.muted)
    }
}

/** Solo quello che il file contiene davvero. */
private fun optionsText(o: Options): String {
    val all = listOfNotNull(
        when {
            o.custom == true -> "soglie personalizzate"
            o.custom == false || o.baseThreshold != null -> "soglia generale"
            o.limits.isNotEmpty() -> "soglie per formato"
            else -> null
        },
        "scorta".takeIf { o.buyAtZero != null }, "avvisi".takeIf { o.notify != null }, "swipe".takeIf { o.swipe != null }, "calcolo dei costi".takeIf { o.costs != null },
        if (o.customPrices == true) "prezzi personalizzati" else "prezzo generale".takeIf { o.basePrice != null },
    )
    val text = if (all.size == 1) all[0] else all.dropLast(1).joinToString(", ") + " e " + all.last()
    return text.replaceFirstChar(Char::uppercase)
}

@Composable
private fun PartCard(
    title: String, text: String, file: String, modifier: Modifier = Modifier, more: @Composable () -> Unit = {}, trailing: @Composable () -> Unit,
) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.ground).then(modifier).padding(16.dp, 14.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        T(title, weight = 700)
        T(text, size = 15, color = C.muted)
        T(file, Modifier.padding(top = 4.dp), size = 14, weight = 600, color = C.felt)
        more()
    }
    trailing()
}

private fun Screen.key() = when (this) {
    is Screen.Format -> "format-$id"
    is Screen.Edit -> if (simulate) "simulate" else "edit"
    is Screen.FormatForm -> "format-form"
    is Screen.Bgg -> "bgg"
    is Screen.BggGuide -> "bgg-guide"
    is Screen.BggChoice -> "bgg-choice"
    is Screen.Sleeved -> "sleeved"
    else -> toString()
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

private val Screen.Edit.root get() = if (owned) Screen.Collection else Screen.Games

@Composable
private fun NavBar(screen: Screen, go: (Screen) -> Unit) = Column(Modifier.background(Color.White)) {
    Rule(C.rule)
    val root = when (screen) {
        is Screen.Format -> Screen.Stock
        is Screen.Edit -> screen.root
        is Screen.FormatForm -> (screen.from as? Screen.Edit)?.root ?: Screen.Stock
        Screen.Limits, Screen.Prices, is Screen.Bgg, is Screen.BggGuide, is Screen.BggChoice -> Screen.Settings
        Screen.Counts -> Screen.Dashboard
        is Screen.Sleeved -> Screen.Collection
        else -> screen
    }
    Row(Modifier.navigationBarsPadding()) {
        listOf(
            Triple(Screen.Dashboard, "Dashboard", Icons.DASHBOARD), Triple(Screen.Stock, "Magazzino", Icons.STOCK),
            Triple(Screen.Games, "Giochi", Icons.GAMES), Triple(Screen.Collection, "Collezione", Icons.COLLECTION),
            Triple(Screen.Settings, "Impostazioni", Icons.SETTINGS),
        ).forEach { (target, label, icon) ->
            val on = target == root
            val color = if (on) C.felt else C.muted
            Column(
                Modifier.weight(1f).selectable(on, role = Role.Tab) { go(target) }.padding(vertical = 12.dp),
                Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
            ) {
                Icon(icon, color, stroke = if (on) 2.8f else 1.8f)
                Text(label, style = type(13.dp.fixedSp(), if (on) 700 else 500, 76, color), maxLines = 1, softWrap = false)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransferSheet(title: String, confirm: String, close: () -> Unit, act: () -> Unit, color: Color = C.felt, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Color.White) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            T(title, Modifier.semantics { heading() }, size = 26, weight = 800, width = 85)
            content()
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Btn(confirm, act, Modifier.fillMaxWidth(), height = 54.dp, background = color)
                TextButton(close, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { T("Annulla", weight = 700, color = C.felt) }
            }
        }
    }
