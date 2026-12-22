package it.imbusta.app.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import it.imbusta.app.*
import it.imbusta.app.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private fun day(time: Long) = SimpleDateFormat("d MMM", Locale.ITALIAN).format(Date(time))
private fun word(n: Int) = when {
    n == -1 -> "mancante"
    n < 0 -> "mancanti"
    n == 1 -> "libera"
    else -> "libere"
}

/** Pagina che scorre, con lo spazio in fondo per il messaggio "Annulla". */
@Composable
private fun Page(gap: Int = 16, top: Int = 28, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
        .padding(start = 20.dp, end = 20.dp, top = top.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(gap.dp), content = content,
)

@Composable
private fun BackTitle(text: String, back: () -> Unit, actions: @Composable () -> Unit = {}) = Row(verticalAlignment = Alignment.CenterVertically) {
    IconButton(Icons.BACK, "Indietro", back, Modifier.offset(x = (-12).dp))
    T(text, Modifier.weight(1f).offset(x = (-8).dp).semantics { heading() }, size = 26, weight = 800, width = 85)
    actions()
}

@Composable
private fun BigNumber(s: FormatStatus, size: Int) = Column(horizontalAlignment = Alignment.End) {
    T(abs(s.free).it(), size = size, weight = 800, width = 75, color = s.level.textColor())
    T(word(s.free), size = 14, weight = 600, color = s.level.textColor())
}

@Composable
private fun CardGrid(list: List<FormatStatus>, open: (String) -> Unit) = BoxWithConstraints {
    val gap = 8.dp
    val width = minOf((maxWidth - gap * 4) / 5, 96.dp)
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        list.chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                row.forEach { s ->
                    SleeveCard(s, width, Modifier.clickable(role = Role.Button) { open(s.id) }.clearAndSetSemantics {
                        contentDescription = "${s.format.name}: ${abs(s.free).it()} ${word(s.free)}, ${s.reserved.it()} riservate" +
                            if (s.packsToBuy > 0) ", ${s.packsToBuy} pack da comprare" else ""
                        role = Role.Button
                        onClick { open(s.id); true }
                    })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Dashboard(m: AppModel) {
    val all = m.data.status()
    val low = all.filter { it.needsAttention }.sortedBy { it.free }
    val packs = all.sumOf { it.packsToBuy }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth().background(C.felt).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Title("Imbusta", color = Color.White)
            CardGrid(all, m::openFormat)
            Rule(Color.White.copy(alpha = .3f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(
                    Triple(all.sumOf { it.free }, "libere", Color.White),
                    Triple(all.sumOf { it.reserved }, "riservate", C.yellowText),
                    Triple(all.sumOf { it.stock }, "in casa", Color.White),
                ).forEach { (n, label, color) ->
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                        T(n.it(), size = 30, weight = 800, width = 75, color = color)
                        T(label, size = 15, color = Color.White)
                    }
                }
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                val title = when (low.size) {
                    0 -> "Niente da ricomprare"
                    1 -> "Un formato sotto soglia"
                    else -> "${low.size} formati sotto soglia"
                }
                T(title, Modifier.semantics { heading() }, size = 20, weight = 700, width = 90)
                if (packs > 0) T("$packs pack da comprare", Modifier.align(Alignment.CenterVertically), size = 15, weight = 700, color = C.missing)
            }
            Card {
                if (low.isEmpty()) T("Ogni formato è sopra la sua soglia.", Modifier.padding(vertical = 18.dp))
                low.forEachIndexed { i, s ->
                    if (i > 0) Rule()
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { m.openFormat(s.id) }.padding(vertical = 14.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            T(s.format.name, weight = 700)
                            T(if (s.reserved > 0) "${s.reserved.it()} riservate su ${s.stock.it()} in casa" else "Nessuna riservata", size = 15, color = C.muted)
                            T(if (s.packsToBuy > 0) "Compra ${s.packsToBuy} pack" else "Soglia ${s.threshold.it()}", size = 15, color = C.muted)
                        }
                        BigNumber(s, 32)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Stock(m: AppModel) = Page {
    Title("Magazzino")
    TextInput(m.stockQuery, { m.stockQuery = it }, "Cerca un formato", placeholder = "Cerca un formato", search = true)
    // La legenda fa anche da filtro: se ne possono accendere più di uno, un secondo tocco li spegne.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StockFilter.entries.forEach { filter ->
            FilterChip(filter.label, filter in m.stockFilters, { m.stockFilters = m.stockFilters.toggle(filter) }) {
                when (filter) {
                    StockFilter.FREE -> Box(Modifier.size(16.dp).background(C.free, RoundedCornerShape(3.dp)))
                    StockFilter.RESERVED -> Canvas(Modifier.size(16.dp).clip(RoundedCornerShape(3.dp))) { hatch(0f) }
                    StockFilter.BUY -> BuyBadge(1, small = true)
                }
            }
        }
    }
    val filters = m.stockFilters
    val found = m.data.status().search(m.stockQuery).keep(filters)
    Card {
        if (found.isEmpty()) T(
            when {
                m.stockQuery.isNotBlank() && filters.isNotEmpty() -> "Nessun formato trovato. Cancella la ricerca o togli il filtro."
                m.stockQuery.isNotBlank() -> "Nessun formato trovato. Prova con una sola misura, per esempio 63."
                filters.size > 1 -> "Nessun formato corrisponde ai filtri scelti."
                StockFilter.FREE in filters -> "Nessun formato ha sleeves libere."
                StockFilter.RESERVED in filters -> "Nessuna sleeve è riservata a un gioco."
                else -> "Nessun pack da comprare."
            }, Modifier.padding(vertical = 18.dp))
        found.forEachIndexed { i, s ->
            if (i > 0) Rule()
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { m.openFormat(s.id) }.padding(vertical = 11.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                MiniCard(s)
                Column(Modifier.weight(1f)) {
                    T(s.format.name, weight = 700)
                    T("${s.stock.it()} in casa" + if (s.reserved > 0) ", ${s.reserved.it()} riservate" else "", size = 14, color = C.muted)
                }
                BigNumber(s, 28)
            }
        }
    }
}

private fun <T> Set<T>.toggle(item: T) = if (item in this) this - item else this + item

@Composable
private fun FilterChip(text: String, on: Boolean, onClick: () -> Unit, mark: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.heightIn(min = 44.dp).clip(shape).background(if (on) C.felt else Color.White)
            .border(1.5.dp, if (on) C.felt else C.border, shape)
            .toggleable(on, role = Role.Checkbox, onValueChange = { onClick() }).padding(horizontal = 13.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        Box(if (on) Modifier.border(1.dp, Color.White, RoundedCornerShape(3.dp)) else Modifier) { mark() }
        T(text, size = 15, weight = 600, color = if (on) Color.White else C.ink)
    }
}

private enum class Mode(val label: String, val quantity: String) {
    LOAD("Carica", "Pack comprati"), TAKE("Scala", "Sleeves usate"), SET("Correggi", "Sleeves contate in casa")
}

@Composable
fun RowScope.Segment(text: String, on: Boolean, weight: Float = 1f, onClick: () -> Unit) = Box(
    Modifier.weight(weight).heightIn(min = 44.dp).clip(RoundedCornerShape(6.dp))
        .background(if (on) Color.White else Color.Transparent).selectable(on, role = Role.Tab, onClick = onClick),
    Alignment.Center,
) { Text(text, style = type(15.dp.fixedSp(), 700, color = if (on) C.felt else C.muted), maxLines = 1, softWrap = false) }

@Composable
fun FormatDetail(m: AppModel, id: String) = Page(gap = 20, top = 16) {
    val s = m.data.status().firstOrNull { it.id == id } ?: return@Page
    BackTitle(s.format.name, { m.back() })
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
        SleeveCard(s, 128.dp, Modifier.clearAndSetSemantics {}, big = true)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                T(abs(s.free).it(), size = 48, weight = 800, width = 75, color = s.level.textColor())
                T(word(s.free), Modifier.padding(bottom = 6.dp), weight = 700, color = s.level.textColor())
            }
            T("${s.reserved.it()} riservate")
            T("${s.stock.it()} in casa")
            T("Soglia ${s.threshold.it()}", color = C.muted)
        }
    }
    if (s.packsToBuy > 0) {
        val after = s.free + s.packsToBuy * PACK
        Column(Modifier.fillMaxWidth().background(C.missing, RoundedCornerShape(12.dp)).padding(16.dp, 14.dp)) {
            T("Compra ${s.packsToBuy} pack", size = 20, weight = 700, width = 88, color = Color.White)
            T(
                (if (s.free == 0) "Sleeves finite. " else "Ne mancano ${(-s.free).it()}. ") + "Con ${s.packsToBuy} pack " +
                    if (after > 0) "ne avrai ${after.it()} libere." else "torni in pari.",
                color = Color.White,
            )
        }
    }
    var mode by rememberSaveable { mutableStateOf(Mode.LOAD) }
    // Si riparte dal valore proposto ogni volta che cambia lo stock o l'azione.
    val start = when (mode) {
        Mode.LOAD -> s.packsToBuy.coerceIn(1, MAX_PACKS)
        Mode.TAKE -> null
        Mode.SET -> maxOf(0, s.stock)
    }
    var quantity by rememberSaveable(mode, s.stock) { mutableStateOf(start) }
    val max = if (mode == Mode.LOAD) MAX_PACKS else MAX_STOCK
    val n = quantity ?: 0
    Card(padding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.background(C.ground, RoundedCornerShape(8.dp)).padding(3.dp)) {
                Mode.entries.forEach { Segment(it.label, it == mode) { mode = it } }
            }
            T(mode.quantity, size = 16, weight = 600)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Step("−", "Uno in meno") { quantity = (n - 1).coerceIn(0, max) }
                NumberInput(quantity, { quantity = it }, mode.quantity, max, Modifier.weight(1f), height = 52.dp, size = 26)
                Step("+", "Uno in più") { quantity = (n + 1).coerceIn(0, max) }
            }
            val label = when (mode) {
                Mode.LOAD -> "Carica $n pack (${(n * PACK).it()} sleeves)"
                Mode.TAKE -> if (n == 1) "Scala 1 sleeve" else if (n == 0) "Scala sleeves" else "Scala ${n.it()} sleeves"
                Mode.SET -> "Imposta a ${n.it()} sleeves"
            }
            Btn(label, {
                when {
                    mode == Mode.LOAD && n > 0 -> m.load(id, n)
                    mode == Mode.TAKE && n > 0 -> m.take(id, n)
                    mode == Mode.SET && quantity != null -> m.correct(id, n)
                    else -> m.say("Scrivi una quantità")
                }
            }, Modifier.fillMaxWidth())
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Heading("Riservate per")
        val games = m.data.games.filter { id in it.needs }
        if (games.isEmpty()) T("Nessun gioco usa questo formato.", color = C.muted)
        games.forEach { g ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "Apri il gioco", role = Role.Button) { m.editGame(g) }
                    .padding(vertical = 10.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                T(g.name, Modifier.weight(1f))
                T(g.needs.getValue(id).it(), weight = 700)
                Icon(Icons.NEXT, C.felt, size = 20.dp)
            }
            Rule(C.rule)
        }
    }
}

@Composable
private fun Step(sign: String, label: String, onClick: () -> Unit) = Box(
    Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).border(1.5.dp, C.border, RoundedCornerShape(8.dp))
        .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    Alignment.Center,
) { T(sign, Modifier.clearAndSetSemantics {}, size = 26) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Games(m: AppModel) = Page(gap = 14, top = 22) {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
        Title("Da imbustare", Modifier.align(Alignment.CenterVertically))
        Btn("Aggiungi gioco", m::newGame, height = 46.dp, background = C.yellow, color = C.ink, size = 16)
    }
    val all = m.data.gameStatus()
    if (all.isEmpty()) {
        T("Nessun gioco in attesa. Aggiungine uno per riservare le sue sleeves.")
    } else {
        var choosing by rememberSaveable { mutableStateOf(false) }
        val active = m.gameFormats.size
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextInput(m.gameQuery, { m.gameQuery = it }, "Cerca un gioco o un formato", Modifier.weight(1f), "Gioco o formato", search = true)
            Btn(
                if (active == 0) "Filtra" else "Filtra ($active)", { choosing = true }, height = 48.dp, size = 16,
                background = if (active == 0) Color.White else C.felt, color = if (active == 0) C.felt else Color.White, outline = C.felt,
            )
        }
        if (active > 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            m.data.formats.filter { it.id in m.gameFormats }.forEach { f ->
                Row(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(C.felt)
                        .clickable(role = Role.Button) { m.gameFormats -= f.id }
                        .semantics { contentDescription = "Togli il filtro ${f.name}" }.padding(start = 14.dp, end = 10.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
                ) {
                    T(f.name, Modifier.clearAndSetSemantics {}, size = 15, weight = 600, color = Color.White)
                    Icon(Icons.CLOSE, Color.White, size = 18.dp)
                }
            }
        }
        if (choosing) GameFilterSheet(m, all) { choosing = false }
        Row(Modifier.background(C.track, RoundedCornerShape(8.dp)).padding(3.dp)) {
            SortKey.entries.forEach { key ->
                val on = m.sort.key == key
                Segment(
                    key.label + if (on) (if (m.sort.ascending) " ↑" else " ↓") else "", on,
                    if (key == SortKey.ADDED) 1.35f else 1f,
                ) { m.sort = m.sort.tap(key) }
            }
        }
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
            SwipeHint("Imbustato", "scala le sleeves", Icons.SLEEVE, C.felt, left = true)
            SwipeHint("Elimina", "non le scala", Icons.TRASH, C.missing, left = false)
        }
        val shown = all.search(m.gameQuery, m.data.formats).using(m.gameFormats).sort(m.sort)
        if (shown.isEmpty()) T(if (active > 0) "Nessun gioco trovato. Togli un filtro o cancella la ricerca." else "Nessun gioco trovato. Controlla il nome o cancella la ricerca.")
        shown.forEach { key(it.game.id) { GameRow(m, it) } }
    }
    if (m.data.history.isNotEmpty()) Column(Modifier.padding(top = 6.dp)) {
        Heading("Ultimi swipe")
        m.data.history.forEach { h ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(h.game.name, weight = 700)
                    T(if (h.used) "Imbustato, −${h.game.total.it()} sleeves" else "Eliminato", size = 15, color = C.muted)
                }
                Btn(
                    "Annulla", { m.undoSwipe(h) }, Modifier.semantics { contentDescription = "Annulla lo swipe di ${h.game.name}" },
                    height = 44.dp, background = Color.Transparent, color = C.felt, outline = C.felt,
                )
            }
            Rule(C.rule)
        }
    }
}

/** Una scheda in miniatura a metà dello swipe: si sposta da quel lato e scopre colore e icona, come quelle vere. */
@Composable
private fun SwipeHint(name: String, effect: String, icon: String, color: Color, left: Boolean) = Row(
    Modifier.semantics(mergeDescendants = true) { contentDescription = if (left) "Scorri a sinistra" else "Scorri a destra" },
    Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(64.dp, 40.dp).clip(RoundedCornerShape(8.dp)).background(color)) {
        Box(
            Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd).size(34.dp, 40.dp)
                .padding(1.5.dp).clip(RoundedCornerShape(7.dp)).background(Color.White),
            Alignment.Center,
        ) { Icon(if (left) Icons.BACK else Icons.FORWARD, color, size = 20.dp) }
        Box(Modifier.align(if (left) Alignment.CenterEnd else Alignment.CenterStart).size(30.dp, 40.dp), Alignment.Center) {
            Icon(icon, Color.White, size = 20.dp)
        }
    }
    Column {
        T(name, size = 16, weight = 700)
        T(effect, size = 14, color = C.muted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GameFilterSheet(m: AppModel, all: List<GameStatus>, close: () -> Unit) = ModalBottomSheet(
    close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Color.White,
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        T("Filtra per formato", Modifier.semantics { heading() }, size = 26, weight = 800, width = 85)
        T("Vedrai i giochi che usano almeno uno dei formati scelti. Il numero dice quanti giochi lo usano.", size = 16, color = C.muted)
        TileGrid(m.data.formats) { f ->
            val games = all.count { f.id in it.game.needs }
            val on = f.id in m.gameFormats
            Tile(
                f.label, games.toString(), if (games == 0) C.border else C.muted, on,
                "${f.name}, " + if (games == 1) "1 gioco" else "$games giochi",
            ) { m.gameFormats = m.gameFormats.toggle(f.id) }
        }
        val shown = all.search(m.gameQuery, m.data.formats).using(m.gameFormats).size
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Btn(if (shown == 1) "Mostra 1 gioco" else "Mostra $shown giochi", close, Modifier.fillMaxWidth(), height = 54.dp)
            if (m.gameFormats.isNotEmpty()) LinkBtn("Togli i filtri", C.felt) { m.gameFormats = emptySet() }
        }
    }
}

/** Basta spostare la scheda di tanto, oppure di poco ma con un gesto veloce. */
private val SWIPE_DISTANCE = 72.dp
private val SWIPE_FLING_DISTANCE = 20.dp
private val SWIPE_FLING_SPEED = 400.dp

@Composable
private fun GameRow(m: AppModel, g: GameStatus) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    // Il dito muove [x] direttamente. L'animazione è una sola, parte quando il dito si alza e la ferma
    // solo un nuovo trascinamento: così la scheda non può restare a metà.
    var x by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    var leaving by remember { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(1) }
    val density = LocalDensity.current
    val enough = with(density) { SWIPE_DISTANCE.toPx() }
    val minimum = with(density) { SWIPE_FLING_DISTANCE.toPx() }
    val fast = with(density) { SWIPE_FLING_SPEED.toPx() }
    val game = g.game
    val right = x > 0

    fun release(speed: Float) {
        val sameWay = speed * x > 0
        val done = when {
            abs(speed) > fast -> sameWay && abs(x) > minimum // gesto veloce: conta la direzione
            else -> abs(x) > enough
        }
        leaving = done
        settling = scope.launch {
            animate(x, if (!done) 0f else if (x > 0) width.toFloat() else -width.toFloat(), animationSpec = tween(180)) { v, _ -> x = v }
            if (done) m.swipe(game, used = x < 0)
        }
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (right) C.missing else C.felt).onSizeChanged { width = it.width }) {
        if (x != 0f) Row(
            Modifier.align(if (right) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 18.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            if (right) Icon(Icons.TRASH, Color.White)
            T(if (right) "Elimina" else "Imbustato", weight = 700, color = Color.White)
            if (!right) Icon(Icons.SLEEVE, Color.White)
        }
        Column(
            Modifier.fillMaxWidth().offset { IntOffset(x.roundToInt(), 0) }
                .draggable(
                    rememberDraggableState { d ->
                        val before = abs(x) > enough
                        x += d
                        // Una piccola vibrazione dice che si può lasciare.
                        if (!before && abs(x) > enough) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    Orientation.Horizontal, enabled = !leaving,
                    onDragStarted = { settling?.cancel() },
                    onDragStopped = { speed -> release(speed) },
                )
                .background(Color.White).clickable(onClickLabel = "Modifica", role = Role.Button) { m.editGame(game) }
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Imbustato") { m.swipe(game, true); true },
                        CustomAccessibilityAction("Elimina") { m.swipe(game, false); true },
                    )
                }
                .padding(16.dp, 14.dp),
        ) {
            T(game.name, Modifier.padding(bottom = 6.dp), size = 18, weight = 700)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                m.data.formats.forEach { f ->
                    game.needs[f.id]?.let { n ->
                        Row {
                            T(f.name, Modifier.weight(1f), size = 16)
                            T(n.it(), size = 16, weight = 700)
                        }
                    }
                }
                Row(Modifier.padding(top = 3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    T(
                        if (g.missing > 0) "Ne mancano ${g.missing.it()}, compra ${g.packsToBuy} pack" else "Sleeves pronte",
                        Modifier.weight(1f), size = 15, weight = 600, color = if (g.missing > 0) C.missing else C.felt,
                    )
                    T("Inserito ${day(game.addedAt)}", size = 14, color = C.muted)
                }
            }
        }
    }
}

@Composable
fun EditGame(m: AppModel) = Column(Modifier.fillMaxSize()) {
    val d = m.draft
    val all = m.data.status()
    val saved = m.data.games.firstOrNull { it.id == d.id }
    // Le sleeves già riservate da questo stesso gioco contano come disponibili.
    val available = all.associate { it.id to it.free + (saved?.needs?.get(it.id) ?: 0) }
    var focus by remember { mutableStateOf<String?>(null) }
    fun need(id: String, n: Int?) = m.changeDraft(m.draft.copy(needs = m.draft.needs + (id to n)))

    Box(Modifier.weight(1f)) {
        Page(gap = 18, top = 16) {
            BackTitle(if (saved == null) "Nuovo gioco" else "Modifica gioco", { m.back() }) {
                // Stesse icone e stesso ordine dello swipe: imbustato a sinistra, elimina a destra.
                if (saved != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionIcon(Icons.SLEEVE, "Imbustato: scala ${d.total.it()} sleeves", C.felt, m::useDraft)
                    ActionIcon(Icons.TRASH, "Elimina il gioco", C.missing) { m.swipe(saved, used = false) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                T("Nome del gioco", weight = 700)
                TextInput(d.name, { m.changeDraft(m.draft.copy(name = it.take(80))) }, "Nome del gioco")
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Heading("Quali formati usa?", size = 17)
                TileGrid(m.data.formats) { f ->
                    val free = available.getValue(f.id)
                    val on = f.id in d.needs
                    val n = d.needs[f.id] ?: 0
                    Tile(
                        f.label, if (n > 0) "usa ${n.it()}" else free.it(), if (free < 1) C.missing else C.muted, on,
                        "${f.name}, " + if (on) "scelto, vai alla quantità" else "${free.it()} libere, aggiungi",
                    ) {
                        if (!on) need(f.id, null)
                        focus = f.id
                    }
                }
            }
            if (d.needs.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Heading("Quante ne servono?", size = 17)
                all.filter { it.id in d.needs }.forEach { s ->
                    key(s.id) {
                        val requester = remember { FocusRequester() }
                        LaunchedEffect(focus) {
                            if (focus == s.id) {
                                requester.requestFocus()
                                focus = null
                            }
                        }
                        val left = available.getValue(s.id) - (d.needs[s.id] ?: 0)
                        Card(padding = PaddingValues(start = 16.dp, top = 12.dp, end = 2.dp, bottom = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Column(Modifier.weight(1f)) {
                                    T(s.format.name, weight = 700)
                                    T(
                                        if (left < 0) "Ne mancano ${(-left).it()}" else "Ne restano ${left.it()} libere",
                                        size = 15, weight = 600, color = if (left < 0) C.missing else C.felt,
                                    )
                                }
                                NumberInput(
                                    d.needs[s.id], { need(s.id, it) }, "Sleeves ${s.format.name} necessarie", MAX_NEED,
                                    Modifier.width(84.dp).focusRequester(requester),
                                )
                                IconButton(Icons.CLOSE, "Togli ${s.format.name}", { m.changeDraft(m.draft.copy(needs = m.draft.needs - s.id)) }, color = C.muted)
                            }
                        }
                    }
                }
            }
        }
    }
    Rule(C.rule)
    Row(Modifier.padding(20.dp, 10.dp), Arrangement.spacedBy(8.dp)) {
        if (saved == null) Btn("Scala subito", m::useDraft, Modifier.weight(1f), background = Color.White, color = C.felt, outline = C.felt)
        val total = d.total
        val label = when {
            saved != null -> "Salva modifiche"
            total == 0 -> "Riserva sleeves"
            total == 1 -> "Riserva 1 sleeve"
            else -> "Riserva ${total.it()} sleeves"
        }
        Btn(label, m::saveDraft, Modifier.weight(1.5f))
    }
}

@Composable
private fun ActionIcon(icon: String, label: String, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(48.dp).clip(shape).background(Color.White).border(1.5.dp, color, shape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) { Icon(icon, color) }
}

@Composable
private fun LinkBtn(text: String, color: Color, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), Alignment.Center,
) { T(text, weight = 700, color = color) }

/** I formati come piccole carte, cinque per riga. */
@Composable
private fun TileGrid(formats: List<SleeveFormat>, tile: @Composable RowScope.(SleeveFormat) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        formats.chunked(5).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { tile(it) }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

@Composable
private fun RowScope.Tile(label: String, note: String, noteColor: Color, on: Boolean, description: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(7.dp)
    Column(
        Modifier.weight(1f).height(62.dp).clip(shape).background(if (on) C.felt else Color.White)
            .border(1.5.dp, if (on) C.felt else Color(0xFF9DB0A9), shape).clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                selected = on
                role = Role.Button
                onClick { onClick(); true }
            },
        Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Text(label, style = type(16.dp.fixedSp(), 700, 75, if (on) Color.White else C.ink), maxLines = 1, softWrap = false)
        Text(note, style = type(15.dp.fixedSp(), 600, 80, if (on) C.yellowText else noteColor), maxLines = 1, softWrap = false)
    }
}

@Composable
fun Settings(m: AppModel, askExport: () -> Unit, askImport: () -> Unit, setNotify: (Boolean) -> Unit) = Page(gap = 18) {
    Title("Impostazioni")
    T("Un formato va in dashboard quando le sleeves libere scendono sotto la sua soglia.", size = 15, color = C.muted)
    Card(padding = PaddingValues(16.dp, 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Soglia generale", Modifier.weight(1f), weight = 700)
            NumberInput(m.data.baseThreshold, { m.setBase(it ?: 0) }, "Soglia generale", MAX_STOCK, Modifier.width(84.dp), emptyAs = 0, height = 48.dp, size = 19)
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)
            .toggleable(m.data.notify, role = Role.Checkbox, onValueChange = setNotify).padding(16.dp, 14.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            T("Avvisami sul telefono", weight = 700)
            T("Quando un formato va sotto soglia", size = 15, color = C.muted)
        }
        val shape = RoundedCornerShape(4.dp)
        Box(Modifier.size(26.dp).background(if (m.data.notify) C.felt else Color.White, shape).border(2.dp, if (m.data.notify) C.felt else C.border, shape), Alignment.Center) {
            if (m.data.notify) Icon(Icons.CHECK, Color.White, size = 22.dp, stroke = 3f)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("Cambio cellulare")
        Card {
            val last = m.data.lastExport
            Transfer(Icons.EXPORT, "Esporta i dati", if (last == null) "Quantità, giochi e soglie in un file" else "Ultima esportazione: ${day(last)}", askExport)
            Rule()
            Transfer(Icons.IMPORT, "Importa i dati", "Da un file CSV o Excel", askImport)
        }
    }
    Heading("Soglie per formato")
    Card {
        m.data.formats.forEachIndexed { i, f ->
            if (i > 0) Rule()
            Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(f.name, weight = 700)
                    T(if (f.threshold == null) "Usa la generale" else "Soglia propria", size = 14, color = C.muted)
                }
                NumberInput(
                    f.threshold, { m.setLimit(f.id, it) }, "Soglia ${f.name}", MAX_STOCK, Modifier.width(84.dp),
                    placeholder = m.data.baseThreshold.toString(), height = 48.dp, size = 19,
                )
            }
        }
    }
    T("Svuota il campo per tornare alla soglia generale.", size = 15, color = C.muted)
}

@Composable
private fun Transfer(icon: String, title: String, note: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Icon(icon, C.felt)
    Column {
        T(title, weight = 700)
        T(note, size = 15, color = C.muted)
    }
}

/** Primo avvio: si scrivono le sleeves in casa, oppure si importa il file del vecchio cellulare. */
@Composable
fun Setup(m: AppModel, askImport: () -> Unit) = Column(Modifier.fillMaxSize()) {
    val counts = rememberSaveable(saver = androidx.compose.runtime.saveable.mapSaver(
        save = { it.toMap() },
        restore = { saved -> mutableStateMapOf<String, Int>().apply { saved.forEach { (k, v) -> put(k, v as Int) } } },
    )) { mutableStateMapOf<String, Int>() }
    Box(Modifier.weight(1f)) {
        Page {
            Title("Imbusta")
            T("Scrivi quante sleeves hai in casa per ogni formato. Quelli che non hai lasciali vuoti: potrai correggerli dal magazzino.")
            Card {
                m.data.formats.forEachIndexed { i, f ->
                    if (i > 0) Rule()
                    Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(f.name, Modifier.weight(1f), weight = 700)
                        NumberInput(
                            counts[f.id], { n -> if (n == null) counts.remove(f.id) else counts[f.id] = n },
                            "Sleeves ${f.name} in casa", MAX_STOCK, Modifier.width(96.dp), height = 48.dp,
                        )
                    }
                }
            }
        }
    }
    Rule(C.rule)
    Row(Modifier.padding(20.dp, 10.dp), Arrangement.spacedBy(8.dp)) {
        Btn("Importa i dati", askImport, Modifier.weight(1f), background = Color.White, color = C.felt, outline = C.felt)
        Btn("Inizia", { m.finishSetup(counts.toMap()) }, Modifier.weight(1f))
    }
}
