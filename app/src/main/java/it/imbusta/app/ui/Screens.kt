package it.imbusta.app.ui

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import kotlin.math.sign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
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
import it.imbusta.app.platform.PhoneSection
import it.imbusta.app.platform.WEB
import it.imbusta.app.platform.shortDate
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun day(time: Long) = shortDate(time)
private fun word(n: Int) = when {
    n == -1 -> "mancante"
    n < 0 -> "mancanti"
    n == 1 -> "libera"
    else -> "libere"
}

/** "420 possedute" */
internal fun ownedText(n: Int) = n.it() + if (n == 1) " posseduta" else " possedute"

private fun homeLine(stock: Int, reserved: Int) = ownedText(stock) + if (reserved > 0) ", ${reserved.it()} riservate" else ""
private fun Lot.finished() = if (brand == null) "finite" else "finita"

/** Pagina che scorre, con lo spazio in fondo per il messaggio "Annulla". */
@Composable
internal fun Page(gap: Int = 16, top: Int = 28, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
        .padding(start = 20.dp, end = 20.dp, top = top.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(gap.dp), content = content,
)

/** Come [Page], per gli elenchi che possono avere centinaia di righe: si disegnano solo quelle che si vedono. */
@Composable
internal fun LongPage(gap: Int = 16, top: Int = 28, content: LazyListScope.() -> Unit) = LazyColumn(
    Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(gap.dp), content = content,
)

@Composable
internal fun BackTitle(text: String, back: () -> Unit, note: String? = null, actions: @Composable () -> Unit = {}) = Row(verticalAlignment = Alignment.CenterVertically) {
    IconButton(Icons.BACK, "Indietro", back, Modifier.offset(x = (-12).dp))
    Column(Modifier.weight(1f).offset(x = (-8).dp)) {
        T(text, Modifier.semantics { heading() }, size = 26, weight = 800, width = 85)
        if (note != null) T(note, size = 15, weight = 600, color = C.muted)
    }
    actions()
}

@Composable
private fun BigNumber(s: FormatStatus, size: Int) = Column(horizontalAlignment = Alignment.End) {
    T(abs(s.free).it(), size = size, weight = 800, width = 75, color = s.level.textColor())
    T(word(s.free), size = 14, weight = 600, color = s.level.textColor())
}

@Composable
private fun CardGrid(list: List<FormatStatus>, count: CardCount, open: (String) -> Unit) = BoxWithConstraints {
    val gap = 8.dp
    val width = minOf((maxWidth - gap * 4) / 5, 96.dp)
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        list.chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                row.forEach { s ->
                    SleeveCard(s, width, Modifier.clickable(role = Role.Button) { open(s.id) }.clearAndSetSemantics {
                        contentDescription = "${s.format.name}: ${abs(s.free).it()} ${word(s.free)}, ${s.reserved.it()} riservate, ${ownedText(s.stock)}" +
                            (s.brandNote?.let { ", $it" } ?: "") +
                            if (s.packsToBuy > 0) ", ${s.packsToBuy} pack da comprare" else ""
                        role = Role.Button
                        onClick { open(s.id); true }
                    }, count = s.count(count))
                }
                // Nell'ultima riga le carte restano sotto quelle sopra.
                repeat(5 - row.size) { Spacer(Modifier.width(width)) }
            }
        }
    }
}

@Composable
private fun TitleWithInfo(text: String, m: AppModel, color: Color, action: @Composable () -> Unit = {}) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Title(text, Modifier.weight(1f), color = color)
        action()
        IconButton(Icons.INFO, "Cosa significano i colori", { open = true }, Modifier.offset(x = 10.dp), color = if (color == Color.White) color else C.felt)
    }
    if (open) LegendSheet(m.data.formats.any { it.brands.isNotEmpty() }, m.data.greyUnused) { open = false }
}

/** Le carte della legenda sono disegnate con le stesse regole di quelle vere. */
@Composable
private fun LegendSheet(brands: Boolean, grey: Boolean, close: () -> Unit) = Sheet("Cosa significano i colori", close) {
    fun card(stock: Int, reserved: Int = 0) = FormatStatus(SleeveFormat("", 1.0, 1.0, stock = stock), reserved, 100)
    val cards = buildList {
        add(Triple(card(300), "Bianca", "Le sleeves libere bastano."))
        add(Triple(card(190, 152), "Arancione", "Le libere sono sotto la soglia."))
        if (brands) {
            val two = listOf(Brand("a", "a", stock = 144), Brand("b", "b"))
            val partly = FormatStatus(SleeveFormat("", 1.0, 1.0, brands = two), 0, 100, two.map { Lot(it, it.stock, 0) })
            add(Triple(partly, "Bordo rosso tratteggiato", "Una marca è finita o non basta per i giochi, ma ne hai altre."))
        }
        if (grey) add(Triple(card(0).copy(unused = true), "Grigia", "Mai avuta e nessun gioco la usa: niente da comprare."))
        add(Triple(card(0), "Rossa, bordo bianco tratteggiato", "Non hai più sleeves libere" + if (brands) ", di nessuna marca." else "."))
        add(Triple(card(0, 36), "Rossa, numero negativo", "Ti mancano sleeves per i giochi" + if (brands) " e nessuna marca ne ha di libere." else "."))
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        cards.forEach { (s, title, text) ->
            Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Box(Modifier.clearAndSetSemantics {}) { LegendCard(s) }
                Column {
                    T(title, weight = 700)
                    T(text, size = 15, color = C.muted)
                }
            }
        }
    }
    Rule()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        @Composable
        fun entry(text: String, mark: @Composable () -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(46.dp).clearAndSetSemantics {}, Alignment.Center) { mark() }
            T(text, size = 16)
        }
        entry("Libere: le puoi usare") { Box(Modifier.size(46.dp, 22.dp).background(C.free, RoundedCornerShape(4.dp))) }
        entry("Riservate ai giochi da imbustare") { Canvas(Modifier.size(46.dp, 22.dp).clip(RoundedCornerShape(4.dp))) { hatch(0f) } }
        entry("Pack da comprare") { BuyBadge(1) }
    }
    Btn("Chiudi", close, Modifier.fillMaxWidth())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Color.White,
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        T(title, Modifier.semantics { heading() }, size = 26, weight = 800, width = 85)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Dashboard(m: AppModel, openSurvey: () -> Unit, export: () -> Unit, chooseFolder: () -> Unit) {
    val all = m.data.status()
    val low = m.data.lowStock(all)
    val used = if (m.data.lowOrder == LowSort.USED) m.data.usedSleeves() else null
    // Una marca può essere finita anche in un formato sopra la soglia.
    val under = low.all { it.level != Level.OK }
    val packs = all.sumOf { it.packsToBuy }
    val bare = m.data.games.filter { it.bare }
    val fresh = m.data.fresh
    if (m.showBare) return BareGames(m, bare)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth().background(C.felt).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TitleWithInfo("Imbusta", m, Color.White) { if (!fresh) ViewButton(m) }
            Sections(m, bare.size)
            val detailed = m.data.detailed && !fresh
            val totals = CardCount.entries.associateWith { c -> all.sumOf { it.count(c) } }
            if (detailed) CountChoice(m, totals)
            CardGrid(all, if (detailed) m.cardCount else CardCount.FREE, m::openFormat)
            if (!fresh && !detailed) {
                Rule(Color.White.copy(alpha = .3f))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    totals.forEach { (count, n) ->
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) { Total(count, n, false) }
                    }
                }
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Un avviso alla volta, prima quelli sui dati.
            if (!fresh && !CopyNotice(m, export, chooseFolder) && m.data.asksSurvey) SurveyNotice(m, openSurvey)
            if (fresh) Card(padding = PaddingValues(16.dp)) {
                T("Quante sleeves hai in casa?", size = 20, weight = 700, width = 90)
                T("Scrivile una volta sola: da lì in poi il conto lo tiene Imbusta.", Modifier.padding(top = 4.dp, bottom = 14.dp), color = C.muted)
                Btn("Scrivi le sleeves che hai", { m.go(Screen.Counts) }, Modifier.fillMaxWidth())
            }
            else FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                val title = when (low.size) {
                    0 -> "Niente da ricomprare"
                    1 -> if (under) "Un formato sotto soglia" else "Un formato da controllare"
                    else -> "${low.size} formati " + if (under) "sotto soglia" else "da controllare"
                }
                T(title, Modifier.semantics { heading() }, size = 20, weight = 700, width = 90)
                if (packs > 0) T("$packs pack da comprare", Modifier.align(Alignment.CenterVertically), size = 15, weight = 700, color = C.missing)
            }
            if (!fresh) Card {
                if (low.isEmpty()) T("Ogni formato è sopra la sua soglia.", Modifier.padding(vertical = 18.dp))
                if (low.size > 1) LowSortRow(m)
                low.forEachIndexed { i, s ->
                    if (i > 0) Rule()
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { m.openFormat(s.id) }.padding(vertical = 14.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            T(s.format.name, weight = 700)
                            s.brandNote?.let { T(it, size = 15, weight = 600, color = C.missing) }
                            T(lowNote(s, used), size = 15, color = C.muted)
                            T(if (s.packsToBuy > 0) "Compra ${s.packsToBuy} pack" else "Soglia ${s.threshold.it()}", size = 15, color = C.muted)
                        }
                        BigNumber(s, 32)
                    }
                }
            }
        }
    }
}

@Composable
private fun Total(count: CardCount, n: Int, on: Boolean) {
    T(n.it(), size = 30, weight = 800, width = 75, color = if (on) C.felt else if (count == CardCount.RESERVED) C.yellowText else Color.White)
    // Con i caratteri grandi la parola si stringe, per non andare a capo a metà.
    T(count.label, size = 15, width = if (LocalDensity.current.fontScale > 1.2f) 70 else 100, color = if (on) C.felt else Color.White, maxLines = 1)
}

/** Dashboard dettagliata: i totali scelgono quale numero mostrano le carte. I colori non cambiano, dipendono sempre dalle libere. */
@Composable
private fun CountChoice(m: AppModel, totals: Map<CardCount, Int>) = Row(
    Modifier.fillMaxWidth().background(Color.White.copy(alpha = .16f), RoundedCornerShape(10.dp)).padding(3.dp).selectableGroup(),
    Arrangement.spacedBy(4.dp),
) {
    totals.forEach { (count, n) ->
        val on = m.cardCount == count
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (on) Color.White else Color.Transparent)
                .selectable(on, role = Role.RadioButton) { m.cardCount = count }.padding(8.dp, 6.dp),
        ) { Total(count, n, on) }
    }
}

/** L'occhio in dashboard: vista semplice o dettagliata. */
@Composable
private fun ViewButton(m: AppModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(Icons.EYE, "Scegli la vista", { open = true }, Modifier.offset(x = 10.dp), color = Color.White)
    if (open) Sheet("Vista della dashboard", { open = false }) {
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(false, "Semplice", "Ogni carta mostra le sleeves libere, cioè quelle che puoi usare. I totali stanno in fondo."),
                Triple(true, "Dettagliata", "I totali stanno sopra le carte: tocchi possedute, riservate o libere e ogni carta mostra quel numero."),
            ).forEach { (value, title, text) -> Choice(m.data.detailed == value, title, text) { m.setDetailed(value); open = false } }
        }
        Btn("Chiudi", { open = false }, Modifier.fillMaxWidth())
    }
}

/** Una riga con il pallino, nei fogli dove si sceglie una cosa sola. */
@Composable
private fun Choice(on: Boolean, title: String, text: String, pick: () -> Unit) {
    Rule()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).selectable(on, role = Role.RadioButton, onClick = pick).padding(vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).border(if (on) 7.dp else 1.5.dp, if (on) C.felt else C.border, CircleShape))
        Column(Modifier.weight(1f)) {
            T(title, weight = 700)
            T(text, size = 15, color = C.muted)
        }
    }
}

/** [used] c'è solo quando si ordina per "Più usate": allora si dice quante. */
private fun lowNote(s: FormatStatus, used: Map<String, Int>?): String {
    if (used != null) return when (val n = used[s.format.name] ?: 0) {
        0 -> "Mai usate finora"
        1 -> "1 usata nei giochi imbustati"
        else -> "${n.it()} usate nei giochi imbustati"
    }
    return if (s.reserved == 0) "Nessun gioco le richiede"
    else s.reserved.it() + (if (s.reserved == 1) " richiesta, " else " richieste, ") + ownedText(s.stock)
}

/** Prima riga dell'elenco sotto soglia: dice l'ordine e apre la scelta. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LowSortRow(m: AppModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    val now = m.data.lowOrder
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "Cambia l'ordine", role = Role.Button) { open = true }.padding(vertical = 8.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        FlowRow(Modifier.weight(1f), Arrangement.SpaceBetween) {
            T("Ordina per", Modifier.padding(end = 12.dp), size = 16, color = C.muted)
            T(now.label + if (now != LowSort.SIZE) "" else if (m.data.largestFirst) " ↓" else " ↑", size = 16, weight = 700, color = C.felt)
        }
        Icon(Icons.DOWN, C.felt, size = 18.dp)
    }
    Rule()
    if (open) Sheet("Ordina per", { open = false }) {
        Column(Modifier.selectableGroup()) {
            m.data.lowSorts.forEach { sort -> Choice(sort == now, sort.label, sort.text) { m.sortLow(sort); open = false } }
        }
        Btn("Chiudi", { open = false }, Modifier.fillMaxWidth())
    }
}

/** Le due sezioni della dashboard: le sleeves, e i giochi di cui non si sa ancora quali usano. */
@Composable
private fun Sections(m: AppModel, bare: Int) = Row(Modifier.background(Color.White.copy(alpha = .16f), RoundedCornerShape(8.dp)).padding(3.dp)) {
    listOf(false to "Sleeves", true to "Da completare" + if (bare == 0) "" else " (${bare.it()})").forEach { (value, label) ->
        Segment(label, m.showBare == value, off = Color.White) { m.showBare = value }
    }
}

/** La sezione "Da completare": possono essere centinaia, quindi si disegnano solo quelli che si vedono. */
@Composable
private fun BareGames(m: AppModel, bare: List<Game>) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
    item {
        Column(
            Modifier.fillMaxWidth().background(C.felt).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TitleWithInfo("Imbusta", m, Color.White)
            Sections(m, bare.size)
        }
        T(
            if (bare.isEmpty()) "Tutti i giochi da imbustare hanno le loro sleeves." else "Da imbustare, ma non hai ancora scritto quali sleeves usano.",
            Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp),
        )
    }
    items(bare, key = { it.id }) { g ->
        Card(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), PaddingValues(16.dp, 14.dp)) {
            T(g.name, Modifier.padding(bottom = 10.dp), size = 18, weight = 700)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Aggiungi sleeves", { m.completeGame(g) }, Modifier.weight(1f).semantics { contentDescription = "Aggiungi sleeves a ${g.name}" }, 48.dp, size = 16)
                Btn("In collezione", { m.collect(g) }, Modifier.weight(1f).semantics { contentDescription = "Metti ${g.name} in collezione" }, 48.dp, Color.White, C.felt, C.felt, size = 16)
            }
        }
    }
}

@Composable
private fun NewFormatButton(m: AppModel, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier.heightIn(min = 44.dp).clip(shape).background(Color.White).border(1.5.dp, C.felt, shape)
            .clickable(onClickLabel = "Crea un formato", role = Role.Button, onClick = m::newFormat).padding(start = 10.dp, end = 14.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.PLUS, C.felt, size = 22.dp)
        T("Formato", size = 15, weight = 700, color = C.felt)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Stock(m: AppModel) = Page {
    BoxWithConstraints {
        // Con lo schermo stretto o il testo grande il bottone va sotto il titolo.
        val fits = maxWidth / LocalDensity.current.fontScale >= 345.dp
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TitleWithInfo("Magazzino", m, C.ink) { if (fits) NewFormatButton(m, Modifier.padding(end = 4.dp)) }
            if (!fits) NewFormatButton(m)
        }
    }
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
            Column(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { m.openFormat(s.id) }.padding(vertical = 11.dp),
                Arrangement.spacedBy(6.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    MiniCard(s)
                    Column(Modifier.weight(1f)) {
                        T(s.format.name, weight = 700)
                        T(homeLine(s.stock, s.reserved), size = 14, color = C.muted)
                    }
                    BigNumber(s, 28)
                }
                if (s.split) s.lots.forEach { lot ->
                    Row(Modifier.padding(start = 52.dp), Arrangement.spacedBy(12.dp)) {
                        T(lot.label, Modifier.weight(1f), size = 15)
                        T(
                            if (lot.free > 0) lot.free.it() else if (lot.free < 0) "mancano ${(-lot.free).it()}" else lot.finished(),
                            size = 15, weight = 700, color = if (lot.out) C.missing else C.felt,
                        )
                    }
                }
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
    LOAD("Aggiungi", "Pack comprati"), TAKE("Togli", "Sleeves usate"), SET("Correggi", "Sleeves contate in casa")
}

@Composable
fun RowScope.Segment(text: String, on: Boolean, weight: Float = 1f, off: Color = C.muted, onClick: () -> Unit) = Box(
    Modifier.weight(weight).heightIn(min = 44.dp).clip(RoundedCornerShape(6.dp))
        .background(if (on) Color.White else Color.Transparent).selectable(on, role = Role.Tab, onClick = onClick),
    Alignment.Center,
) { Text(text, style = type(15.dp.fixedSp(), 700, color = if (on) C.felt else off), maxLines = 1, softWrap = false) }

@Composable
fun FormatDetail(m: AppModel, id: String) = Page(gap = 20, top = 16) {
    val s = m.data.status().firstOrNull { it.id == id } ?: return@Page
    var dropping by rememberSaveable { mutableStateOf(false) }
    BackTitle(s.format.name, { m.back() }) {
        Row(Modifier.offset(x = 12.dp)) {
            IconButton(Icons.EDIT, "Modifica formato", { m.go(Screen.FormatForm(m.screen, id)) }, color = C.muted)
            // L'ultimo formato non si elimina: l'app resterebbe vuota.
            if (m.data.formats.size > 1) IconButton(Icons.TRASH, "Elimina formato", {
                if (m.data.formatInUse(id)) dropping = true else m.removeFormat(id)
            }, color = C.muted)
        }
    }
    if (dropping) FormatRemover(m, s) { dropping = false }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
        SleeveCard(s, 128.dp, Modifier.clearAndSetSemantics {}, big = true)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                T(abs(s.free).it(), size = 48, weight = 800, width = 75, color = s.level.textColor())
                T(word(s.free), Modifier.padding(bottom = 6.dp), weight = 700, color = s.level.textColor())
            }
            T("${s.reserved.it()} riservate")
            T(ownedText(s.stock))
            T("Soglia ${s.threshold.it()}", color = C.muted)
        }
    }
    if (s.packsToBuy > 0) {
        val after = s.free + s.packsToBuy * s.format.pack
        val short = s.lots.filter { it.free < 0 }
        Column(Modifier.fillMaxWidth().background(C.missing, RoundedCornerShape(12.dp)).padding(16.dp, 14.dp)) {
            T("Compra ${s.packsToBuy} pack", size = 20, weight = 700, width = 88, color = Color.White)
            if (!s.split) T(
                (if (s.free == 0) "Sleeves finite. " else "Ne mancano ${(-s.free).it()}. ") + "Con ${s.packsToBuy} pack " +
                    if (after > 0) "ne avrai ${after.it()} libere." else "torni in pari.",
                color = Color.White,
            )
            else if (short.isEmpty()) T("Nessuna marca ha sleeves libere.", color = Color.White)
            else short.forEach { T("${it.label}: ne mancano ${(-it.free).it()}, ${it.packsToBuy} pack da ${it.pack}", color = Color.White) }
        }
    } else (s.brandNote ?: "Sleeves finite".takeIf { s.free == 0 && !s.unused })?.let { T(it, weight = 700, color = C.missing) }
    var brandId by rememberSaveable { mutableStateOf<String?>(null) }
    val lot = s.lots.firstOrNull { it.id == brandId } ?: s.lots.first()
    var sheet by rememberSaveable { mutableStateOf(BrandSheet.NONE) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    if (s.split) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("Divise per marca")
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            s.lots.forEach { l ->
                ChoiceRow(l.id == lot.id, { brandId = l.id }) {
                    Column(Modifier.weight(1f)) {
                        T(l.label, weight = 700)
                        T(homeLine(l.stock, l.reserved), size = 14, color = C.muted)
                    }
                    l.brand?.let { b ->
                        IconButton(Icons.TRASH, "Elimina ${b.name}", {
                            if (m.data.brandInUse(id, b.id)) removing = b.id else m.removeBrand(id, b)
                        }, color = C.muted)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val color = if (l.out) C.missing else C.felt
                        T(abs(l.free).it(), size = 26, weight = 800, width = 75, color = color)
                        T(if (l.free == 0) l.finished() else word(l.free), size = 14, weight = 600, color = color)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Aggiungi una marca", { sheet = BrandSheet.ADD }, Modifier.weight(1f), 48.dp, Color.White, C.felt, C.felt, size = 16)
            if (lot.brand != null) Btn("Modifica marca", { sheet = BrandSheet.EDIT }, Modifier.weight(1f), 48.dp, Color.White, C.felt, C.felt, size = 16)
            else if (lot.stock > 0) Btn("Assegna una marca", { sheet = BrandSheet.ASSIGN }, Modifier.weight(1f), 48.dp, Color.White, C.felt, C.felt, size = 16)
        }
    }
    var mode by rememberSaveable { mutableStateOf(Mode.LOAD) }
    // Si riparte dal valore proposto ogni volta che cambia lo stock o l'azione.
    val start = when (mode) {
        Mode.LOAD -> lot.packsToBuy.coerceIn(1, MAX_PACKS)
        Mode.TAKE -> null
        Mode.SET -> maxOf(0, lot.stock)
    }
    var loose by rememberSaveable { mutableStateOf(false) }
    val single = mode == Mode.LOAD && loose
    var quantity by rememberSaveable(mode, loose, lot.id, lot.stock) { mutableStateOf(if (single) null else start) }
    val max = if (mode == Mode.LOAD && !loose) MAX_PACKS else MAX_STOCK
    val n = quantity ?: 0
    Card(padding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.background(C.ground, RoundedCornerShape(8.dp)).padding(3.dp)) {
                Mode.entries.forEach { Segment(it.label, it == mode) { mode = it } }
            }
            if (mode == Mode.LOAD) Row(Modifier.height(IntrinsicSize.Min).selectableGroup(), Arrangement.spacedBy(8.dp)) {
                UnitChoice("Pack da ${lot.pack}", !loose) { loose = false }
                UnitChoice("Singole", loose) { loose = true }
            }
            val asked = if (single) "Sleeves da aggiungere" else mode.quantity
            T(asked, size = 16, weight = 600)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Step("−", "Uno in meno") { quantity = (n - 1).coerceIn(0, max) }
                NumberInput(quantity, { quantity = it }, asked, max, Modifier.weight(1f), height = 52.dp, size = 26)
                Step("+", "Uno in più") { quantity = (n + 1).coerceIn(0, max) }
            }
            val of = lot.brand?.let { " ${it.name}" } ?: ""
            val label = when (mode) {
                Mode.LOAD -> when {
                    n == 0 -> if (single) "Scrivi quante sleeves" else "Scrivi quanti pack"
                    single -> (if (n == 1) "Aggiungi 1 sleeve" else "Aggiungi ${n.it()} sleeves") + of
                    else -> "Aggiungi $n pack, ${(n * lot.pack).it()} ${if (n * lot.pack == 1) "sleeve" else "sleeves"}$of"
                }
                Mode.TAKE -> (if (n == 1) "Togli 1 sleeve" else if (n == 0) "Togli sleeves" else "Togli ${n.it()} sleeves") + of
                Mode.SET -> if (lot.brand == null) "Imposta a ${n.it()} sleeves" else "Imposta$of a ${n.it()} sleeves"
            }
            if (mode != Mode.SET && n > 0) {
                val after = lot.stock + if (mode == Mode.TAKE) -n else if (single) n else n * lot.pack
                T("Da ${lot.stock.it()} a ${after.coerceIn(-MAX_STOCK, MAX_STOCK).it()}$of ${if (after == 1) "posseduta" else "possedute"}", size = 15, color = C.muted)
            }
            Btn(label, {
                when {
                    single && n > 0 -> m.add(id, n, lot.id)
                    mode == Mode.LOAD && n > 0 -> m.load(id, n, lot.id)
                    mode == Mode.TAKE && n > 0 -> m.take(id, n, lot.id)
                    mode == Mode.SET && quantity != null -> m.correct(id, n, lot.id)
                    else -> m.say("Scrivi una quantità")
                }
            }, Modifier.fillMaxWidth())
        }
    }
    if (!s.split) Btn("Aggiungi una marca", { sheet = BrandSheet.ADD }, Modifier.fillMaxWidth(), 48.dp, Color.White, C.felt, C.felt, size = 16)
    s.lots.firstOrNull { it.brand != null && it.id == removing }?.let { BrandRemover(m, s, it) { removing = null } }
    if (sheet == BrandSheet.ASSIGN) s.lots.firstOrNull { it.brand == null }?.let { BrandAssigner(m, s, it, { sheet = BrandSheet.NONE }) { to -> brandId = to } }
    else if (sheet != BrandSheet.NONE) BrandEditor(m, s, lot.brand.takeIf { sheet == BrandSheet.EDIT }, { sheet = BrandSheet.NONE }) { brandId = it }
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
                Column(Modifier.weight(1f)) {
                    T(g.name)
                    if (s.split) T(s.lots.firstOrNull { it.id == g.brandIn(s.format) }?.label ?: "Senza marca", size = 14, color = C.muted)
                }
                T(g.needs.getValue(id).it(), weight = 700)
                Icon(Icons.NEXT, C.felt, size = 20.dp)
            }
            Rule(C.rule)
        }
    }
}

/** Dice che cosa si perde eliminando un formato, gioco per gioco. */
@Composable
private fun FormatRemover(m: AppModel, s: FormatStatus, close: () -> Unit) = Sheet("Elimina ${s.format.name}?", close) {
    val home = s.lots.sumOf { maxOf(0, it.stock) }
    if (home > 0) T(
        if (home == 1) "La sleeve in casa sparisce dal magazzino." else "Le ${home.it()} sleeves in casa spariscono dal magazzino.",
        color = C.muted,
    )
    val games = m.data.gamesUsing(s.id)
    if (games.isNotEmpty()) Column {
        T(if (games.size == 1) "Lo usa un gioco" else "Lo usano ${games.size} giochi", weight = 600)
        games.forEach { g ->
            val alone = g.needs.size == 1
            Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(g.name, weight = 700)
                    T(
                        if (alone) "Usa solo questo: sparisce dai giochi" else "Resta con gli altri formati",
                        size = 15, weight = if (alone) 600 else 400, color = if (alone) C.missing else C.muted,
                    )
                }
                val n = g.needs.getValue(s.id)
                T(if (n == 1) "1 sleeve" else "${n.it()} sleeves", size = 15, color = C.muted)
            }
            Rule()
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Btn("Elimina formato", { close(); m.removeFormat(s.id) }, Modifier.fillMaxWidth(), height = 54.dp, background = C.missing)
        LinkBtn("Annulla", C.felt, close)
    }
}

/** Crea un formato, oppure modifica quello con questo [id]. */
@Composable
fun FormatForm(m: AppModel, id: String?) = Column(Modifier.fillMaxSize()) {
    val old = m.data.formats.firstOrNull { it.id == id }
    var width by rememberSaveable { mutableStateOf(old?.let { mm(it.width) } ?: "") }
    var height by rememberSaveable { mutableStateOf(old?.let { mm(it.height) } ?: "") }
    var name by rememberSaveable { mutableStateOf(old?.title ?: "") }
    var home by rememberSaveable { mutableStateOf<Int?>(null) }
    var pack by rememberSaveable { mutableStateOf<Int?>(old?.pack ?: PACK) }
    var price by rememberSaveable { mutableStateOf(old?.price.takeIf { m.data.customPrices }) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val w = width.replace(',', '.').toDoubleOrNull()
    val h = height.replace(',', '.').toDoubleOrNull()
    val problem = m.data.formatProblem(w, h, name, except = id)
    val both = w != null && h != null
    // Finché si sta scrivendo la prima misura non è ancora un errore.
    val shown = problem?.takeIf { tried || both }
    val noPack = (pack ?: 0) == 0
    val card = if (w != null && h != null && w in SIZES && h in SIZES) sized("", w, h, name) else null
    Box(Modifier.weight(1f)) {
        Page(gap = 20, top = 16) {
            BackTitle(if (id == null) "Nuovo formato" else "Modifica formato", { m.back() })
            Card(padding = PaddingValues(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    SizePreview(card?.let { it.width to it.height })
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val reference = "63,5\u00A0×\u00A088"
                        T(card?.name ?: "La tua carta", size = 24, weight = 800, width = 80)
                        T(
                            when {
                                card == null -> "Scrivi le misure e la vedi in proporzione. Il tratteggio è una $reference."
                                card.short == "63,5×88" -> "Grande come una $reference."
                                else -> "Il tratteggio è una $reference, per confronto."
                            }, size = 15, color = C.muted,
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        T("Larghezza (mm)", weight = 700)
                        SizeInput(width, { width = it }, "Larghezza in millimetri", shown != null, Modifier.fillMaxWidth())
                    }
                    Box(Modifier.height(56.dp), Alignment.Center) { T("×", size = 22, weight = 700) }
                    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        T("Altezza (mm)", weight = 700)
                        SizeInput(height, { height = it }, "Altezza in millimetri", shown != null, Modifier.fillMaxWidth())
                    }
                }
                shown?.let { T(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = 15, weight = 600, color = C.missing) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                T("Nome (facoltativo)", weight = 700)
                TextInput(name, { name = it.take(MAX_FORMAT_NAME) }, "Nome del formato", placeholder = "Per esempio Tarocchi")
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Card {
                    FormNumber(
                        "Sleeves in un pack", if (old?.brands.isNullOrEmpty()) "Serve per i pack da comprare" else "Le marche hanno la loro",
                        pack, MAX_PACK_SIZE,
                    ) { pack = it }
                    if (m.data.costs) {
                        Rule()
                        PackPrice(m, price, pack) { price = it }
                    }
                    if (id == null) {
                        Rule()
                        FormNumber("Sleeves in casa", "Quelle che hai già", home, MAX_STOCK) { home = it }
                    }
                }
                if (tried && noPack) T(
                    "Scrivi quante sleeves ha un pack.", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    size = 15, weight = 600, color = C.missing,
                )
            }
            if (id != null) T("Sleeves in casa, marche e giochi restano come sono.", size = 15, color = C.muted)
        }
    }
    Rule(C.rule)
    Row(Modifier.padding(20.dp, 10.dp)) {
        Btn(if (id == null) "Crea formato" else "Salva modifiche", {
            tried = true
            if (problem == null && w != null && h != null && !noPack) {
                if (id == null) m.createFormat(w, h, name, home ?: 0, pack ?: PACK, price) else m.editFormat(id, w, h, name, pack ?: PACK, price)
            }
        }, Modifier.weight(1f))
    }
}

@Composable
private fun FormNumber(title: String, note: String, value: Int?, max: Int, change: (Int?) -> Unit) =
    FormRow(title, note) { NumberInput(value, change, title, max, Modifier.width(96.dp)) }

@Composable
internal fun FormRow(title: String, note: String, field: @Composable () -> Unit) =
    Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, weight = 700)
            T(note, size = 15, color = C.muted)
        }
        field()
    }

@Composable
private fun Step(sign: String, label: String, onClick: () -> Unit) = Box(
    Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).border(1.5.dp, C.border, RoundedCornerShape(8.dp))
        .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    Alignment.Center,
) { T(sign, Modifier.clearAndSetSemantics {}, size = 26) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Games(m: AppModel) {
    val all = m.data.gameStatus()
    val shown = all.search(m.gameQuery, m.data.formats).using(m.gameFormats).sort(m.gameSort, m.data)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            LongPage(gap = 14, top = 22) {
                item { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { GamesTop(m, all, shown) } }
                items(shown, key = { it.game.id }) { GameRow(m, it) }
                if (m.data.history.isNotEmpty()) item { SwipeHistory(m) }
            }
        }
        if (m.data.costs) CostBar(m, shown)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GamesTop(m: AppModel, all: List<GameStatus>, shown: List<GameStatus>) {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
        // Con il calcolatore c'è un bottone in più: il titolo corto lascia posto a tutti.
        Title(if (m.data.costs) "Giochi" else "Da imbustare", Modifier.align(Alignment.CenterVertically))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (m.data.costs) Btn("Simula", m::simulate, height = 46.dp, background = Color.White, color = C.felt, outline = C.felt, size = 16)
            Btn("Aggiungi gioco", m::newGame, height = 46.dp, background = C.yellow, color = C.ink, size = 16)
        }
    }
    if (m.data.asksPrice) CostsNotice(m)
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
            SortKey.entries.filter { m.data.costs || it != SortKey.PRICE }.forEach { key ->
                val on = m.gameSort.key == key
                Segment(
                    key.label + if (on) (if (m.gameSort.ascending) " ↑" else " ↓") else "", on,
                    if (key == SortKey.ADDED) 1.35f else 1f,
                ) { m.sort = m.gameSort.tap(key) }
            }
        }
        if (!m.data.swipe) T("Tocca un gioco per modificarlo, segnarlo imbustato o eliminarlo.", size = 15, color = C.muted)
        else FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
            SwipeHint("Elimina", "le sleeves restano", Icons.TRASH, C.missing, left = true)
            SwipeHint("Imbustato", "toglie le sleeves", Icons.SLEEVE, C.felt, left = false)
        }
        if (shown.isEmpty()) T(if (active > 0) "Nessun gioco trovato. Togli un filtro o cancella la ricerca." else "Nessun gioco trovato. Controlla il nome o cancella la ricerca.")
    }
}

@Composable
private fun SwipeHistory(m: AppModel) =
    Column(Modifier.padding(top = 6.dp)) {
        Heading("Ultimi giochi tolti")
        m.data.history.forEach { h ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(h.game.name, weight = 700)
                    T(if (h.used && h.game.bare) "Imbustato, sleeves non indicate" else if (h.used) "Imbustato, −${h.game.total.it()} sleeves" else "Eliminato", size = 15, color = C.muted)
                }
                Btn(
                    "Annulla", { m.undoSwipe(h) }, Modifier.semantics { contentDescription = "Rimetti ${h.game.name}" },
                    height = 44.dp, background = Color.Transparent, color = C.felt, outline = C.felt,
                )
            }
            Rule(C.rule)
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

@Composable
private fun GameFilterSheet(m: AppModel, all: List<GameStatus>, close: () -> Unit) = Sheet("Filtra per formato", close) {
    T("Vedrai i giochi che usano almeno uno dei formati scelti. Il numero dice quanti giochi lo usano.", size = 16, color = C.muted)
    TileGrid(m.data.formats) { f ->
        val games = all.count { f.id in it.game.needs }
        val on = f.id in m.gameFormats
        Tile(
            m.data.formats.labelOf(f), games.toString(), if (games == 0) C.border else C.muted, on,
            "${f.name}, " + if (games == 1) "1 gioco" else "$games giochi",
        ) { m.gameFormats = m.gameFormats.toggle(f.id) }
    }
    val shown = all.search(m.gameQuery, m.data.formats).using(m.gameFormats).size
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Btn(if (shown == 1) "Mostra 1 gioco" else "Mostra $shown giochi", close, Modifier.fillMaxWidth(), height = 54.dp)
        if (m.gameFormats.isNotEmpty()) LinkBtn("Togli i filtri", C.felt) { m.gameFormats = emptySet() }
    }
}

/**
 * Lo swipe vale spostando la scheda di un terzo, oppure di circa un centimetro ma con un gesto deciso. Deve sembrare uno swipe
 * fin dall'inizio: un movimento in diagonale è di chi sta scorrendo l'elenco.
 */
private const val SWIPE_PART = 1f / 3
private val SWIPE_FLING_DISTANCE = 64.dp
private val SWIPE_FLING_SPEED = 800.dp
private const val SWIPE_SLOPE = 1.5f

/**
 * Trascina in orizzontale, e solo se il gesto parte in orizzontale. Chi ferma con il dito l'elenco che corre non trascina niente.
 * [end] riceve la velocità, o null se il gesto è stato interrotto.
 */
@Composable
private fun Modifier.swipeable(enabled: Boolean, start: () -> Unit, move: (Float) -> Unit, end: (Float?) -> Unit): Modifier {
    // Il gesto dura più di un disegno: senza questi userebbe la larghezza e il gioco di quando è nato.
    val onStart by rememberUpdatedState(start)
    val onMove by rememberUpdatedState(move)
    val onEnd by rememberUpdatedState(end)
    return if (!enabled) this else pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            // L'elenco che sta correndo si prende il tocco per primo: qui arriva già usato.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            val tracker = VelocityTracker().apply { addPointerInputChange(down) }
            var swiping = false
            var speed: Float? = null
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (change.changedToDownIgnoreConsumed()) continue // lo stesso tocco, già usato da clickable
                    if (change.isConsumed) break
                    tracker.addPointerInputChange(change)
                    if (change.changedToUpIgnoreConsumed()) {
                        speed = tracker.calculateVelocity().x
                        break
                    }
                    if (swiping) onMove(change.positionChange().x)
                    else {
                        val (x, y) = change.position - down.position
                        if (maxOf(abs(x), abs(y)) <= slop) continue
                        if (abs(x) < SWIPE_SLOPE * abs(y)) break
                        swiping = true
                        onStart()
                        onMove(x - slop * sign(x))
                    }
                    change.consume()
                }
            } finally {
                // Anche se il gesto viene interrotto la scheda non resta a metà.
                if (swiping) onEnd(speed)
            }
        }
    }
}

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
    // Letta al momento: al primo disegno la larghezza non si sa ancora.
    fun farEnough() = abs(x) > width * SWIPE_PART
    val minimum = with(density) { SWIPE_FLING_DISTANCE.toPx() }
    val fast = with(density) { SWIPE_FLING_SPEED.toPx() }
    val game = g.game
    val right = x > 0

    fun release(speed: Float?) {
        val done = when {
            speed == null -> false
            abs(speed) > fast -> speed * x > 0 && abs(x) > minimum // gesto veloce: conta la direzione
            else -> farEnough()
        }
        leaving = done
        settling = scope.launch {
            animate(x, if (!done) 0f else if (x > 0) width.toFloat() else -width.toFloat(), animationSpec = tween(180)) { v, _ -> x = v }
            if (done) m.swipe(game, used = x > 0)
        }
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (x == 0f) Color.White else if (right) C.felt else C.missing).onSizeChanged { width = it.width }
        // Sulla cornice, che sta ferma: sulla scheda che si sposta le distanze sarebbero sbagliate.
        .swipeable(m.data.swipe && !leaving, { settling?.cancel() }, { d ->
            val before = farEnough()
            x += d
            // Una piccola vibrazione dice che si può lasciare.
            if (!before && farEnough()) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }, { release(it) })) {
        if (x != 0f) Row(
            Modifier.align(if (right) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 18.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            if (right) Icon(Icons.SLEEVE, Color.White)
            T(if (right) "Imbustato" else "Elimina", weight = 700, color = Color.White)
            if (!right) Icon(Icons.TRASH, Color.White)
        }
        Column(
            Modifier.fillMaxWidth().offset { IntOffset(x.roundToInt(), 0) }
                .background(Color.White).clickable(onClickLabel = "Modifica", role = Role.Button) { m.editGame(game) }
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Imbustato") { m.swipe(game, true); true },
                        CustomAccessibilityAction("Elimina") { m.swipe(game, false); true },
                    )
                }
                .padding(16.dp, 14.dp),
        ) {
            Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(10.dp)) {
                T(game.name, Modifier.weight(1f), size = 18, weight = 700)
                if (m.data.costs && !game.bare) m.data.costLines(game).cost().let { T(costText(it), size = 18, weight = 700, color = if (it.known > 0) C.felt else C.missing) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                m.data.formats.forEach { f ->
                    game.needs[f.id]?.let { n ->
                        Row {
                            val brand = f.brands.firstOrNull { it.id == game.brandIn(f) }
                            T(f.name + if (brand == null) "" else ", ${brand.name}", Modifier.weight(1f), size = 16)
                            T(n.it(), size = 16, weight = 700)
                        }
                    }
                }
                Row(Modifier.padding(top = 3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    T(
                        if (game.bare) "Sleeves da indicare" else if (g.missing > 0) "Ne mancano ${g.missing.it()}, compra ${g.packsToBuy} pack" else "Sleeves pronte",
                        Modifier.weight(1f), size = 15, weight = 600, color = if (game.bare) C.lowText else if (g.missing > 0) C.missing else C.felt,
                    )
                    T("Inserito ${day(game.addedAt)}", size = 14, color = C.muted)
                }
            }
        }
    }
}

@Composable
fun EditGame(m: AppModel, simulate: Boolean = false, queue: List<String> = emptyList(), owned: Boolean = false) = Column(Modifier.fillMaxSize()) {
    val d = m.draft
    val all = m.data.status()
    val saved = m.data.games.firstOrNull { it.id == d.id }
    // Le sleeves già riservate da questo stesso gioco contano come disponibili.
    val lots = all.associate { it.id to it.availableFor(saved) }
    val available = lots.mapValues { combine(it.value.values.toList()) }
    var focus by remember { mutableStateOf<String?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val costs = m.data.costs
    /** Il prezzo che si sta cambiando: formato e marca. */
    var pricing by remember { mutableStateOf<Pair<String, String?>?>(null) }
    fun need(id: String, n: Int?) = m.changeDraft(m.draft.copy(needs = m.draft.needs + (id to n)))

    Box(Modifier.weight(1f)) {
        Page(gap = 18, top = 16) {
            BackTitle(if (simulate) "Simulazione" else if (owned) "Aggiungi alla collezione" else if (saved == null) "Nuovo gioco" else "Modifica gioco", { m.back() }, note = if (queue.isEmpty()) null else "${queue.indexOf(d.id) + 1} di ${queue.size}")
            // Le stesse due cose dello swipe, con le stesse icone: solo per chi lo tiene spento.
            if (saved != null && !m.data.swipe) BoxWithConstraints {
                val used = @Composable { modifier: Modifier ->
                    val bare = d.needs.isEmpty()
                    val count = if (d.total == 1) "1 sleeve" else "${d.total.it()} sleeves"
                    ActionButton(
                        Icons.SLEEVE, "Imbustato", if (bare) "va in collezione" else "toglie $count",
                        if (bare) "Imbustato: metti in collezione" else "Imbustato: togli $count", C.felt, modifier,
                    ) { m.useDraft() }
                }
                val remove = @Composable { modifier: Modifier -> ActionButton(Icons.TRASH, "Elimina", "le sleeves restano", "Elimina il gioco", C.missing, modifier) { m.swipe(saved, used = false) } }
                // Con lo schermo stretto o il testo grande uno sotto l'altro.
                if (maxWidth / LocalDensity.current.fontScale >= 300.dp) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                    used(Modifier.weight(1f).fillMaxHeight())
                    remove(Modifier.weight(1f).fillMaxHeight())
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    used(Modifier.fillMaxWidth())
                    remove(Modifier.fillMaxWidth())
                }
            }
            if (simulate) T("Scopri quanto costerebbe imbustare un gioco. Non riserva sleeves e non salva nulla.", color = C.muted)
            else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (owned) T("È già imbustato: le sleeves in casa non cambiano.", Modifier.padding(bottom = 6.dp), size = 15, color = C.muted)
                T("Nome del gioco", weight = 700)
                TextInput(d.name, { m.changeDraft(m.draft.copy(name = it.take(80))) }, "Nome del gioco")
                TwinNote(m, saved, owned)
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Heading(if (owned) "Quali formati usa? (facoltativo)" else "Quali formati usa?", size = 17)
                TileGrid(m.data.formats, last = if (simulate) null else ({ NewTile(m::newFormat) })) { f ->
                    val free = available.getValue(f.id)
                    val on = f.id in d.needs
                    val n = d.needs[f.id] ?: 0
                    Tile(
                        m.data.formats.labelOf(f), if (n >= 10_000) n.it() else if (n > 0) "usa ${n.it()}" else if (owned) "" else free.it(), if (free < 1) C.missing else C.muted, on,
                        "${f.name}, " + if (on) "scelto, vai alla quantità" else if (owned) "aggiungi" else "${free.it()} libere, aggiungi",
                    ) {
                        if (!on) need(f.id, null)
                        focus = f.id
                    }
                }
            }
            if (d.needs.isEmpty() && saved != null) Card(padding = PaddingValues(16.dp, 14.dp)) {
                T("È già imbustato?", weight = 700)
                T("Va in collezione e le sleeves in casa non cambiano.", Modifier.padding(bottom = 10.dp), size = 15, color = C.muted)
                Btn("Metti in collezione", m::collectDraft, Modifier.fillMaxWidth(), 48.dp, Color.White, C.felt, C.felt, size = 16)
            }
            if (d.needs.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Heading(if (owned) "Quante ne usa?" else "Quante ne servono?", size = 17)
                all.filter { it.id in d.needs }.forEach { s ->
                    key(s.id) {
                        val requester = remember { FocusRequester() }
                        val view = remember { BringIntoViewRequester() }
                        LaunchedEffect(focus) {
                            if (focus == s.id) {
                                requester.requestFocus()
                                // Se il campo era già attivo la tastiera può essere chiusa; quando si apre lo spazio cambia.
                                keyboard?.show()
                                view.bringIntoView()
                                delay(350)
                                view.bringIntoView()
                                focus = null
                            }
                        }
                        val mine = lots.getValue(s.id)
                        val brand = d.brandFor(s, mine)
                        val needed = d.needs[s.id] ?: 0
                        val left = mine.getValue(brand) - needed
                        Card(Modifier.bringIntoViewRequester(view), padding = PaddingValues(start = 16.dp, top = 12.dp, end = 2.dp, bottom = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Column(Modifier.weight(1f)) {
                                    T(s.format.name, weight = 700)
                                    if (!owned) T(
                                        if (left < 0) "Ne mancano ${(-left).it()}" else "Ne restano ${left.it()} libere",
                                        size = 15, weight = 600, color = if (left < 0) C.missing else C.felt,
                                    )
                                }
                                NumberInput(
                                    d.needs[s.id], { need(s.id, it) }, "Sleeves ${s.format.name} " + if (owned) "usate" else "necessarie", MAX_NEED,
                                    Modifier.width(84.dp).focusRequester(requester),
                                )
                                IconButton(Icons.CLOSE, "Togli ${s.format.name}", { m.changeDraft(m.draft.copy(needs = m.draft.needs - s.id, brands = m.draft.brands - s.id)) }, color = C.muted)
                            }
                            if (s.lots.size > 1) Column(Modifier.padding(top = 10.dp, end = 14.dp), Arrangement.spacedBy(8.dp)) {
                                Rule()
                                T("Con quale marca?", size = 15, weight = 600)
                                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    s.lots.forEach { lot ->
                                        val short = needed - mine.getValue(lot.id)
                                        ChoiceRow(lot.id == brand, { m.changeDraft(m.draft.copy(brands = m.draft.brands + (s.id to lot.id))) }) {
                                            val enough: @Composable () -> Unit =
                                                { T(if (short > 0) "mancano ${short.it()}" else "bastano", size = 15, weight = 600, color = if (short > 0) C.missing else C.felt) }
                                            Column(Modifier.weight(1f)) {
                                                T(lot.label, size = 15, weight = 700)
                                                if (costs && !owned) enough()
                                            }
                                            if (!costs) { if (!owned) enough() }
                                            else m.data.costLine(s.format, lot.id, needed, d.prices[s.id to lot.id]).cost?.let { T(euro(it), size = 16, weight = 700) }
                                        }
                                    }
                                }
                            } else if (s.split) T(s.lots[0].label, size = 15, color = C.muted)
                            if (costs) GameCost(m, s.format, brand, needed, d.prices[s.id to brand], simulate) { pricing = s.id to brand }
                        }
                    }
                }
            }
        }
    }
    pricing?.let { (id, brand) -> PriceSheet(m, id, brand, simulate, owned) { pricing = null } }
    Rule(C.rule)
    if (costs && !(owned && d.needs.isEmpty())) DraftCost(
        all.filter { it.id in d.needs }.map { s -> d.brandFor(s, lots.getValue(s.id)).let { m.data.costLine(s.format, it, d.needs[s.id] ?: 0, d.prices[s.id to it]) } },
        simulate, owned,
    )
    if (owned) Btn("Aggiungi alla collezione", { m.saveDraft() }, Modifier.fillMaxWidth().padding(20.dp, 10.dp))
    else if (simulate) Btn("Crea un gioco con queste sleeves", m::simulationToGame, Modifier.fillMaxWidth().padding(20.dp, 10.dp))
    else Row(Modifier.padding(20.dp, 10.dp), Arrangement.spacedBy(8.dp)) {
        if (saved == null) Btn("Imbusta subito", { m.useDraft() }, Modifier.weight(1f), background = Color.White, color = C.felt, outline = C.felt)
        val total = d.total
        val skipping = queue.isNotEmpty() && total == 0
        val label = when {
            skipping -> if (m.lastInQueue) "Finisci" else "Salta al prossimo"
            queue.isNotEmpty() -> if (m.lastInQueue) "Salva e finisci" else "Salva e vai al prossimo"
            saved != null -> "Salva modifiche"
            total == 0 -> "Riserva sleeves"
            total == 1 -> "Riserva 1 sleeve"
            else -> "Riserva ${total.it()} sleeves"
        }
        Btn(label, { if (skipping) m.skipDraft() else m.saveDraft() }, Modifier.weight(1.5f))
    }
}

/** Il nome scritto è già di un altro gioco: si avvisa soltanto, perché due copie sono possibili. */
@Composable
private fun TwinNote(m: AppModel, saved: Game?, owned: Boolean) {
    val name = m.draft.name
    val twin = remember(name, saved, m.data.games, m.data.collection) {
        // Chi ha già accettato il doppione non va avvisato ogni volta che riapre il gioco.
        if (saved != null && nameKey(saved.name) == nameKey(name)) null else m.data.twin(name, saved?.id)
    } ?: return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(C.notice).border(1.5.dp, C.yellow, RoundedCornerShape(8.dp))
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.padding(12.dp, 9.dp),
    ) {
        T(if (twin.at != null) "Hai già ${twin.name} in Collezione" else "${twin.name} è già da imbustare", weight = 700)
        val info = if (twin.at != null) "Dal ${date(twin.at)}. " else if (twin.count > 0) "Usa ${sleeves(twin.count)}. " else ""
        T(
            info + if (owned && twin.at == null) "Se è la stessa copia, segnala in Giochi come imbustata." else "Se ne hai due copie, continua pure.",
            size = 15, color = C.muted,
        )
    }
}

/** Un bottone con icona, nome ed effetto. */
@Composable
private fun ActionButton(icon: String, name: String, effect: String, label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier.heightIn(min = 60.dp).clip(shape).background(Color.White).border(1.5.dp, color, shape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }.padding(10.dp, 8.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Icon(icon, color)
        Column(Modifier.clearAndSetSemantics {}) {
            T(name, size = 16, weight = 700, color = color)
            T(effect, size = 14, color = C.muted)
        }
    }
}

@Composable
internal fun LinkBtn(text: String, color: Color, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), Alignment.Center,
) { T(text, weight = 700, color = color) }

private enum class BrandSheet { NONE, ADD, EDIT, ASSIGN }

/** Una scelta tra più marche. */
@Composable
internal fun ChoiceRow(on: Boolean, pick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(Color.White).border(2.dp, if (on) C.felt else C.rule, shape)
            .selectable(on, role = Role.RadioButton, onClick = pick).padding(12.dp, 9.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Radio(on)
        content()
    }
}

/** Una delle due scelte affiancate in "Aggiungi". */
@Composable
private fun RowScope.UnitChoice(text: String, on: Boolean, pick: () -> Unit) = Row(
    Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
        .border(2.dp, if (on) C.felt else C.rule, RoundedCornerShape(8.dp))
        .selectable(on, role = Role.RadioButton, onClick = pick).padding(10.dp, 6.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Radio(on)
    T(text, size = 15, weight = 700)
}

@Composable
internal fun Radio(on: Boolean) =
    Box(Modifier.size(22.dp).border(if (on) 7.dp else 1.5.dp, if (on) C.felt else C.border, RoundedCornerShape(11.dp)))

/** Aggiunge una marca, oppure modifica [brand]. */
@Composable
private fun BrandEditor(m: AppModel, s: FormatStatus, brand: Brand?, close: () -> Unit, added: (String) -> Unit) =
    Sheet(if (brand == null) "Aggiungi una marca" else "Modifica marca", close) {
        var name by rememberSaveable { mutableStateOf(brand?.name ?: "") }
        var pack by rememberSaveable { mutableStateOf<Int?>(brand?.pack ?: s.format.pack) }
        var price by rememberSaveable { mutableStateOf(brand?.price.takeIf { m.data.customPrices }) }
        var home by rememberSaveable { mutableStateOf<Int?>(null) }
        var takeLoose by rememberSaveable { mutableStateOf(false) }
        var problem by rememberSaveable { mutableStateOf<String?>(null) }
        val loose = s.lots.firstOrNull { it.brand == null && (it.stock != 0 || it.reserved != 0) }
        // Con zero sleeves senza marca non c'è una parte da scegliere: passano solo i giochi.
        val choose = takeLoose && loose != null && loose.stock > 0
        var part by rememberSaveable { mutableStateOf(loose?.stock) }

        T("Per il formato ${s.format.name}", color = C.muted)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            T("Marca", weight = 600)
            TextInput(name, { name = it.take(MAX_BRAND_NAME); problem = null }, "Marca", placeholder = "Per esempio Mayday")
        }
        if (brand == null && loose != null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("Quali sleeves sono?", weight = 600)
            Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                val n = loose.stock
                val (mine, effect) = when {
                    n == 1 -> "Quella che ho già" to "Ora è senza marca: le dai il nome. Il totale in casa non cambia."
                    n > 1 -> "Quelle che ho già" to "Delle ${n.it()} senza marca dici quante sono di questa. Il totale in casa non cambia."
                    loose.reserved > 0 -> "Quelle che servono ai giochi" to "${loose.reserved.it()} riservate senza marca: passano a questa."
                    else -> "Quelle che mancano" to "Passano a questa marca."
                }
                listOf(
                    Triple(false, "Altre sleeves", if (n > 0) "Si aggiungono ${if (s.stock == 1) "a quella" else "alle ${s.stock.it()}"} che hai già in casa." else "Si aggiungono a quelle in casa."),
                    Triple(true, mine, effect),
                ).forEach { (take, title, note) ->
                    ChoiceRow(takeLoose == take, { takeLoose = take; problem = null }) {
                        Column(Modifier.weight(1f)) {
                            T(title, weight = 700)
                            T(note, size = 15, color = C.muted)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                T("Sleeves per pack", weight = 600)
                NumberInput(pack, { pack = it; problem = null }, "Sleeves per pack", MAX_PACK_SIZE, Modifier.fillMaxWidth())
            }
            if (choose) Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                T("Di questa marca", weight = 600)
                NumberInput(part, { part = it; problem = null }, "Di questa marca", MAX_STOCK, Modifier.fillMaxWidth())
            }
            if (brand == null && !takeLoose) Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                val label = if (loose == null) "Sleeves in casa" else "Quante ne aggiungi"
                T(label, weight = 600)
                NumberInput(home, { home = it }, label, MAX_STOCK, Modifier.fillMaxWidth())
            }
        }
        if (choose && loose != null) LooseLeft(loose, part ?: 0)
        val more = home ?: 0
        if (brand == null && loose != null && loose.stock > 0 && !takeLoose && more > 0) T("In casa passi da ${s.stock.it()} a ${(s.stock + more).it()} sleeves.", color = C.muted)
        if (m.data.costs) {
            // Passando tutte alla marca nuova, il prezzo che avevano le segue.
            val follows = takeLoose && loose != null && (!choose || (part ?: 0) >= loose.stock)
            PackPrice(m, price, pack, s.format.price.takeIf { follows && m.data.customPrices }) { price = it }
        }
        problem?.let { T(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, weight = 600, color = C.missing) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Btn(if (brand == null) "Aggiungi marca" else "Salva modifiche", {
                problem = m.brandProblem(s.id, name, pack, except = brand?.id) ?: if (choose && loose != null) m.partProblem(part, loose.stock) else null
                if (problem == null) {
                    if (brand == null) added(m.addBrand(s.id, name, pack ?: PACK, home ?: 0, takeLoose && loose != null, price, part.takeIf { choose }))
                    else m.editBrand(s.id, brand.copy(name = name, pack = pack ?: PACK, price = price))
                    close()
                }
            }, Modifier.fillMaxWidth(), height = 54.dp)
            LinkBtn("Annulla", C.felt, close)
        }
    }

/** Passa le sleeves senza marca, tutte o una parte, a una marca che c'è già. */
@Composable
private fun BrandAssigner(m: AppModel, s: FormatStatus, loose: Lot, close: () -> Unit, assigned: (String) -> Unit) = Sheet("Assegna una marca", close) {
    val brands = s.format.brands
    var toId by rememberSaveable { mutableStateOf(brands.first().id) }
    var count by rememberSaveable { mutableStateOf<Int?>(loose.stock) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val to = brands.firstOrNull { it.id == toId } ?: brands.first()
    val n = count ?: 0
    val fits = m.assignProblem(count, loose.stock, to) == null
    fun set(value: Int?) { count = value; problem = null }
    T("Senza marca: ${homeLine(loose.stock, loose.reserved)}", color = C.muted)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T("Di che marca sono?", weight = 600)
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            brands.forEach { b ->
                val on = b.id == to.id
                ChoiceRow(on, { toId = b.id; problem = null }) {
                    Column(Modifier.weight(1f)) {
                        T(b.name, weight = 700)
                        T(if (on && fits) "Da ${b.stock.it()} a ${ownedText(b.stock + n)}" else ownedText(b.stock), size = 14, color = C.muted)
                    }
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T("Quante sleeves", weight = 600)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Step("−", "Una in meno") { set((n - 1).coerceIn(0, loose.stock)) }
            NumberInput(count, { set(it) }, "Quante sleeves", MAX_STOCK, Modifier.weight(1f), height = 52.dp, size = 26)
            Step("+", "Una in più") { set((n + 1).coerceIn(0, loose.stock)) }
        }
    }
    if (fits) LooseLeft(loose, n, to.name)
    problem?.let { T(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, weight = 600, color = C.missing) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Btn(if (fits) "Assegna ${n.it()} a ${to.name}" else "Assegna", {
            problem = m.assignProblem(count, loose.stock, to)
            if (problem == null) {
                m.assignBrand(s.id, to, n)
                assigned(to.id)
                close()
            }
        }, Modifier.fillMaxWidth(), height = 54.dp)
        LinkBtn("Annulla", C.felt, close)
    }
}

/** Che cosa resta senza marca se [part] sleeves passano a una marca. */
@Composable
private fun LooseLeft(loose: Lot, part: Int, to: String = "questa marca") {
    val left = loose.stock - part
    if (left < 0) return
    val short = loose.reserved - left
    T(
        when {
            left == 0 && loose.reserved > 0 -> "Passano tutte a $to, con i giochi che le usano."
            left == 0 -> "Passano tutte a $to."
            left == 1 -> "Ne resta 1 senza marca."
            else -> "Ne restano ${left.it()} senza marca."
        },
        color = C.muted,
    )
    if (left > 0 && short > 0) T(
        "I giochi senza marca ne usano ${loose.reserved.it()}: ne ${if (short == 1) "mancherà 1" else "mancheranno ${short.it()}"}. Dalla scheda del gioco puoi scegliere la marca.",
        weight = 600, color = C.missing,
    )
}

/** Chiede che cosa fare delle sleeves di una marca prima di eliminarla. */
@Composable
private fun BrandRemover(m: AppModel, s: FormatStatus, lot: Lot, close: () -> Unit) {
    val brand = lot.brand ?: return
    Sheet("Elimina ${brand.name}?", close) {
        var keep by rememberSaveable { mutableStateOf(true) }
        T(homeLine(lot.stock, lot.reserved), color = C.muted)
        T("Cosa faccio con queste sleeves?", weight = 600)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(true, "Tienile come \"Senza marca\"", "Restano in magazzino, ${ownedText(lot.stock)}"),
                Triple(false, "Toglile dal magazzino", "Non le hai più"),
            ).forEach { (value, title, text) ->
                ChoiceRow(keep == value, { keep = value }) {
                    Column(Modifier.weight(1f)) {
                        T(title, weight = 700)
                        T(text, size = 15, color = C.muted)
                    }
                }
            }
        }
        val games = m.data.gamesUsing(s.format, brand.id)
        if (games.isNotEmpty()) {
            val one = games.size == 1
            val who = if (one) games[0].name else "${games.size} giochi"
            val left = m.data.removeBrand(s.id, brand.id, keep).status().first { it.id == s.id }.lots.firstOrNull { it.brand == null }?.free ?: 0
            if (left >= 0) T("$who ${if (one) "userà" else "useranno"} le sleeves senza marca.", weight = 600)
            else T("$who ${if (one) "resta" else "restano"} in elenco, ma ${if (left == -1) "mancherà 1 sleeve" else "mancheranno ${(-left).it()} sleeves"}.", weight = 600, color = C.missing)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Btn("Elimina marca", { m.removeBrand(s.id, brand, keep); close() }, Modifier.fillMaxWidth(), height = 54.dp, background = C.missing)
            LinkBtn("Annulla", C.felt, close)
        }
    }
}

/** I formati come piccole carte, cinque per riga. */
@Composable
internal fun TileGrid(formats: List<SleeveFormat>, last: (@Composable RowScope.() -> Unit)? = null, tile: @Composable RowScope.(SleeveFormat) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        // null = la casella in più, dopo i formati.
        (formats + if (last == null) emptyList() else listOf(null)).chunked(5).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { if (it == null) last?.invoke(this) else tile(it) }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

/** La casella "Nuovo", in fondo ai formati di un gioco. */
@Composable
private fun RowScope.NewTile(onClick: () -> Unit) = Column(
    Modifier.weight(1f).height(62.dp).clip(RoundedCornerShape(7.dp)).dashed(C.felt, 7.dp, 1.5.dp)
        .clickable(role = Role.Button, onClick = onClick)
        .clearAndSetSemantics {
            contentDescription = "Crea un nuovo formato"
            role = Role.Button
            onClick { onClick(); true }
        },
    Arrangement.spacedBy(1.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Icon(Icons.PLUS, C.felt, size = 22.dp)
    Text("Nuovo", style = type(16.dp.fixedSp(), 700, 75, C.felt), maxLines = 1, softWrap = false)
}

@Composable
internal fun RowScope.Tile(label: String, note: String, noteColor: Color, on: Boolean, description: String, onClick: () -> Unit) {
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
        if (note.isNotEmpty()) Text(note, style = type(15.dp.fixedSp(), 600, 80, if (on) C.yellowText else noteColor), maxLines = 1, softWrap = false)
    }
}

@Composable
fun Settings(m: AppModel, askExport: () -> Unit, askImport: () -> Unit, setNotify: (Boolean) -> Unit, openKofi: () -> Unit, openSurvey: () -> Unit, chooseFolder: () -> Unit, askStartOver: () -> Unit) = Page(gap = 18) {
    Title("Impostazioni")
    T("Un formato va in dashboard quando le sleeves libere scendono sotto la sua soglia.", size = 15, color = C.muted)
    PhoneSection()
    LimitCard(m)
    // Con l'app chiusa il browser non può avvisare.
    if (!WEB) Option("Avvisami sul telefono", "Quando un formato va sotto soglia", m.data.notify, setNotify)
    Option(
        "Tieni sempre una scorta", "Quando un formato arriva a zero, segna 1 pack da comprare anche se nessun gioco ne ha bisogno.",
        m.data.buyAtZero, m::setBuyAtZero,
    ) {
        val example = FormatStatus(SleeveFormat("", 1.0, 1.0), 0, 100, buyAtZero = m.data.buyAtZero)
        Row(
            Modifier.fillMaxWidth().background(C.ground, RoundedCornerShape(10.dp)).padding(14.dp),
            Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
        ) {
            Box(Modifier.clearAndSetSemantics {}) {
                LegendCard(example)
                if (example.packsToBuy > 0) BuyBadge(example.packsToBuy, Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp))
            }
            Column {
                T(if (m.data.buyAtZero) "1 pack da comprare" else "Niente da comprare", size = 16, weight = 700)
                T(if (m.data.buyAtZero) "Così ne hai sempre qualcuna in casa." else "Lo compri solo quando serve a un gioco.", size = 15, color = C.muted)
            }
        }
    }
    UnusedCard(m)
    Option("Swipe sui giochi", "Trascina un gioco di lato per segnarlo imbustato o eliminarlo.", m.data.swipe, m::setSwipe) {
        Column(Modifier.fillMaxWidth().background(C.ground, RoundedCornerShape(10.dp)).padding(12.dp), Arrangement.spacedBy(10.dp)) {
            if (m.data.swipe) {
                SwipeHint("Imbustato", "toglie le sleeves", Icons.SLEEVE, C.felt, left = false)
                SwipeHint("Elimina", "le sleeves restano", Icons.TRASH, C.missing, left = true)
            } else Column {
                T("Tocca un gioco per aprirlo", size = 16, weight = 700)
                T("Trovi lì Imbustato ed Elimina. Le schede non si spostano.", size = 15, color = C.muted)
            }
        }
    }
    CostOption(m)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("Formati")
        val missing = m.data.missingDefaults().map { it.name.replace(" × ", "\u00A0×\u00A0") }
        Card {
            Transfer(
                if (missing.isEmpty()) Icons.CHECK else Icons.RESTORE, "Ripristina i formati di base",
                when (missing.size) {
                    0 -> "Ci sono tutti e ${defaultFormats().size}"
                    1 -> "Manca ${missing[0]}. Torna vuoto."
                    2, 3 -> "Mancano ${missing.dropLast(1).joinToString(", ")} e ${missing.last()}. Tornano vuoti."
                    else -> "Mancano ${missing.take(2).joinToString(", ")} e altri ${missing.size - 2}. Tornano vuoti."
                }, enabled = missing.isNotEmpty(), onClick = m::restoreDefaults,
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("I tuoi dati")
        Card {
            val last = m.data.lastExport
            Transfer(Icons.IMPORT, "Importa la collezione da BGG", "Dal file CSV di BoardGameGeek", onClick = { m.openBgg(first = false) })
            Rule()
            Transfer(Icons.IMPORT, "Importa magazzino e giochi", "Anche le opzioni, da file CSV o Excel", onClick = askImport)
            Rule()
            Transfer(Icons.EXPORT, "Esporta i dati", if (last == null) "Per una copia o per cambiare cellulare" else "Ultima esportazione: ${day(last)}", onClick = askExport)
        }
    }
    if (!WEB) CopyOption(m, chooseFolder)
    if (m.data.copyFolder == null) RemindCard(m)
    SurveyBanner(openSurvey)
    SupportBanner(openKofi)
    Card { Transfer(Icons.RESTORE, "Ricomincia da capo", "Cancella tutti i dati e rifà il primo avvio", danger = true, onClick = askStartOver) }
}

/** Come mostrare i formati mai avuti e che nessun gioco usa. */
@Composable
private fun UnusedCard(m: AppModel) = Card(padding = PaddingValues(16.dp, 14.dp)) {
    T("Formati mai usati", weight = 700)
    T("Quelli che non hai mai avuto e che nessun gioco usa. Come li mostro?", Modifier.padding(bottom = 12.dp), size = 15, color = C.muted)
    Row(Modifier.height(IntrinsicSize.Min).selectableGroup(), Arrangement.spacedBy(8.dp)) {
        listOf(true to "Grigi", false to "Rossi").forEach { (grey, title) ->
            val on = m.data.greyUnused == grey
            val shape = RoundedCornerShape(10.dp)
            val s = FormatStatus(SleeveFormat("", 1.0, 1.0), 0, 100, buyAtZero = m.data.buyAtZero, unused = grey)
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(shape).background(if (on) C.ground else Color.White).border(2.dp, if (on) C.felt else C.rule, shape)
                    .selectable(on, role = Role.RadioButton) { m.setGreyUnused(grey) }.padding(6.dp, 14.dp),
                Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally,
            ) {
                Box(Modifier.clearAndSetSemantics {}) {
                    LegendCard(s)
                    if (s.packsToBuy > 0) BuyBadge(s.packsToBuy, Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp))
                }
                T(title, weight = 700)
                T(if (s.packsToBuy > 0) "1 pack da comprare" else "Niente da comprare", size = 14, color = C.muted, align = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun BaseLimit(m: AppModel) =
    NumberInput(m.data.baseThreshold, { m.setBase(it ?: 0) }, "Soglia generale", MAX_STOCK, Modifier.width(84.dp), emptyAs = 0, height = 48.dp, size = 19)

/** La soglia: una per tutti, oppure una per formato in una pagina a parte. */
@Composable
private fun LimitCard(m: AppModel) = Card {
    val custom = m.data.customThresholds
    KindMenu(
        "Soglia", "Scegli la soglia", custom, m::setCustomLimits,
        "Generale" to "Una soglia uguale per tutti i formati", "Personalizzata" to "Scegli la soglia formato per formato",
    )
    Rule()
    if (!custom) Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        T("Uguale per tutti i formati", Modifier.weight(1f))
        BaseLimit(m)
    } else Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(role = Role.Button) { m.go(Screen.Limits) }.padding(vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        val own = m.data.formats.count { it.threshold != null }
        val base = m.data.baseThreshold.it()
        Column(Modifier.weight(1f)) {
            T("Soglie per formato", weight = 700)
            T(
                when (own) {
                    0 -> "Usano tutti la generale, $base"
                    m.data.formats.size -> "Ognuno ha la sua"
                    1 -> "1 ha la sua, gli altri $base"
                    else -> "$own hanno la loro, gli altri $base"
                }, size = 15, color = C.muted,
            )
        }
        Icon(Icons.NEXT, C.felt, size = 22.dp)
    }
}

/** Un titolo e un menu per scegliere tra un valore generale e quelli personalizzati. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KindMenu(title: String, action: String, custom: Boolean, change: (Boolean) -> Unit, general: Pair<String, String>, own: Pair<String, String>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    FlowRowBetween {
        T(title, Modifier.align(Alignment.CenterVertically).padding(end = 12.dp), weight = 700)
        Box {
            Row(
                Modifier.widthIn(min = 176.dp).heightIn(min = 48.dp).clip(shape).border(1.5.dp, C.border, shape)
                    .clickable(onClickLabel = action, role = Role.DropdownList) { open = true }.padding(start = 14.dp, end = 12.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                T((if (custom) own else general).first, Modifier.padding(end = 10.dp), weight = 600)
                Icon(if (open) Icons.UP else Icons.DOWN, C.felt, size = 20.dp)
            }
            DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp), containerColor = Color.White) {
                listOf(false to general, true to own).forEach { (value, choice) ->
                    val on = value == custom
                    Row(
                        Modifier.width(320.dp).padding(horizontal = 6.dp).clip(RoundedCornerShape(7.dp)).background(if (on) C.ground else Color.White)
                            .selectable(on, role = Role.RadioButton) { change(value); open = false }.padding(12.dp, 10.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            T(choice.first, weight = 700)
                            T(choice.second, size = 15, color = C.muted)
                        }
                        Icon(Icons.CHECK, if (on) C.felt else Color.Transparent, size = 22.dp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowRowBetween(content: @Composable FlowRowScope.() -> Unit) =
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceBetween, content = content)

@Composable
fun Limits(m: AppModel) = Page(gap = 18, top = 16) {
    BackTitle("Soglie per formato", { m.back() })
    Card(padding = PaddingValues(16.dp, 10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Soglia generale", weight = 700)
                T("Vale per i formati che non cambi", size = 15, color = C.muted)
            }
            BaseLimit(m)
        }
    }
    Card {
        m.data.formats.forEachIndexed { i, f ->
            if (i > 0) Rule()
            Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                val own = f.threshold != null
                Column(Modifier.weight(1f)) {
                    T(f.name, weight = 700)
                    T(if (own) "Personalizzata" else "Usa la generale", size = 14, weight = if (own) 600 else 400, color = if (own) C.felt else C.muted)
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

/** Una spunta con la sua spiegazione e, se serve, un [example] che mostra l'effetto. */
@Composable
internal fun Option(title: String, note: String, on: Boolean, change: (Boolean) -> Unit, example: (@Composable () -> Unit)? = null) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)
        .toggleable(on, role = Role.Checkbox, onValueChange = change).padding(16.dp, 14.dp),
    Arrangement.spacedBy(14.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, weight = 700)
            T(note, size = 15, color = C.muted)
        }
        CheckMark(on)
    }
    example?.invoke()
}

@Composable
private fun Transfer(icon: String, title: String, note: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(enabled, role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Icon(icon, if (danger) C.missing else if (enabled) C.felt else C.border)
    Column {
        T(title, weight = 700, color = if (danger) C.missing else if (enabled) C.ink else C.muted)
        T(note, size = 15, color = C.muted)
    }
}
