package it.imbusta.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import it.imbusta.app.*
import it.imbusta.app.data.*

// Un gioco della collezione: si guarda, si corregge o si toglie.

@Composable
internal fun SleevedSheet(m: AppModel, g: SleevedGame, close: () -> Unit) {
    var removing by rememberSaveable { mutableStateOf(false) }
    if (removing) return RemoveSheet(m, g, close)
    val costs = m.data.costs
    Sheet(g.name, close) {
        T("In collezione dal ${date(g.at)}", color = C.muted)
        if (g.bare) T("Le sleeves che usa non sono indicate: puoi aggiungerle da Modifica.")
        else Column {
            g.lines.forEach { line ->
                Row(Modifier.padding(vertical = 11.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        T(line.name, weight = 700)
                        if (costs) T(line.price?.let { "${line.count.it()} × ${single(it, line.pack)}" + if (line.late) ", prezzo aggiunto dopo" else "" } ?: "${sleeves(line.count)}, senza prezzo", size = 15, color = C.muted)
                    }
                    if (!costs) T(line.count.it(), weight = 700) else line.cost?.let { T(euro(it), size = 18, weight = 700) }
                }
                Rule()
            }
        }
        if (costs && !g.bare) {
            if (g.cost.known > 0) Total("Prezzo pagato", if (g.cost.complete) null else "Manca qualche prezzo", g.cost.total)
            T(
                when {
                    !g.cost.complete -> "Quando l'hai messo in collezione non tutti i prezzi erano scritti. Scrivi quanto hai pagato da Modifica."
                    g.lines.any { it.late } -> "Quando l'hai messo in collezione non tutti i prezzi erano scritti: quelli aggiunti dopo possono essere diversi da quanto hai pagato."
                    else -> "Se il prezzo dei pack cambia, qui resta quello che hai pagato."
                }, size = 15, color = C.muted,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Btn("Modifica", { close(); m.openSleeved(g) }, Modifier.fillMaxWidth(), height = 54.dp)
            Btn("Togli dalla collezione", { removing = true }, Modifier.fillMaxWidth(), 54.dp, Color.White, C.missing, C.missing)
            LinkBtn("Chiudi", C.felt, close)
        }
    }
}

/** Due domande, sul gioco e sulle sleeves, e che cosa succede con le risposte date. */
@Composable
private fun RemoveSheet(m: AppModel, g: SleevedGame, close: () -> Unit) = Sheet("Togli ${g.name}", close) {
    var again by rememberSaveable { mutableStateOf(false) }
    var recover by rememberSaveable { mutableStateOf(true) }
    // Un numero per riga; quelle di un formato o di una marca che non ci sono più non tornano da nessuna parte.
    var counts by rememberSaveable { mutableStateOf(ArrayList(g.lines.map { it.count })) }
    val places = g.lines.map { m.data.placeOf(it) }
    val back = places.mapIndexed { i, place -> if (recover && place != null) counts.getOrElse(i) { 0 } else 0 }
    val lost = g.lines.filterIndexed { i, _ -> places[i] == null }

    T("Esce dalla Collezione", color = C.muted)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T("Il gioco lo imbusterai di nuovo?", weight = 700)
        Row(Modifier.selectableGroup().background(C.track, RoundedCornerShape(8.dp)).padding(3.dp)) {
            Segment("No, toglilo", !again) { again = false }
            Segment("Sì, torna in Giochi", again) { again = true }
        }
    }
    if (places.any { it != null }) Column(Modifier.selectableGroup()) {
        T("Le sleeves che usava le recuperi?", weight = 700)
        Pick("Sì, tornano in Magazzino", recover) { recover = true }
        if (recover) Column(Modifier.padding(vertical = 4.dp).background(C.ground, RoundedCornerShape(10.dp)).padding(14.dp, 10.dp)) {
            T("Quante? Se qualcuna è rovinata, abbassa il numero.", Modifier.padding(bottom = 8.dp), size = 15)
            g.lines.forEachIndexed { i, line ->
                val (format, brand) = places[i] ?: return@forEachIndexed
                val home = format.brands.firstOrNull { it.id == brand }?.stock ?: format.stock
                Rule(C.rule)
                Row(Modifier.padding(vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        T(line.name, weight = 700)
                        T("In casa da ${home.it()} a ${(home + back[i]).it()}", size = 15, color = C.muted)
                    }
                    NumberInput(
                        counts[i].takeIf { it > 0 }, { n -> counts = ArrayList(counts).also { it[i] = n ?: 0 } }, "Sleeves ${line.name} recuperate", line.count,
                        Modifier.width(84.dp),
                    )
                }
            }
        }
        Pick("No, sono rovinate o non le ho più", !recover) { recover = false }
    }
    Column(
        Modifier.fillMaxWidth().background(C.notice, RoundedCornerShape(10.dp)).border(1.5.dp, C.yellow, RoundedCornerShape(10.dp))
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.padding(14.dp, 10.dp),
    ) {
        T("Cosa succede", weight = 700)
        val after = if (again) m.data.removeSleeved(g.id, back, true, NEW).gameStatus().firstOrNull { it.game.id == NEW } else null
        T(removalText(back.sum(), after), size = 16)
        if (after != null && after.missing > 0) T("Ne mancano ${after.missing.it()}: dovrai comprare ${after.packsToBuy} pack.", size = 16, weight = 700, color = C.missing)
        if (lost.isNotEmpty()) T("${lost.joinToString(", ") { it.name }}: non c'è più in Magazzino, quindi queste sleeves si perdono.", size = 16)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Btn(
            if (again) "Rimetti in Giochi" else "Togli dalla collezione", { close(); m.removeSleeved(g, back, again) },
            Modifier.fillMaxWidth(), height = 54.dp, background = if (again) C.felt else C.missing,
        )
        LinkBtn("Annulla", C.felt, close)
    }
}

/** Il gioco non ancora rimesso, per sapere prima se le sleeves bastano. */
private const val NEW = "nuovo"

private fun removalText(back: Int, after: GameStatus?): String {
    val returned = if (back == 1) "1 sleeve torna in Magazzino" else "${back.it()} sleeves tornano in Magazzino"
    if (after == null) return "Il gioco esce da Imbusta. " + if (back == 0) "Il Magazzino resta com'è." else "$returned, ${if (back == 1) "libera" else "libere"} per altri giochi."
    val need = after.game.total
    return "Il gioco torna tra quelli da imbustare. " + when {
        need == 0 -> "Le sleeves le indicherai lì."
        back == 0 -> "Ne riserva ${need.it()} prendendole da quelle che hai in casa."
        else -> "$returned, e il gioco riserva ${if (need == 1) "quella che gli serve" else "le ${need.it()} che gli servono"}."
    }
}

@Composable
private fun Pick(text: String, on: Boolean, pick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(on, role = Role.RadioButton, onClick = pick),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Radio(on)
    T(text)
}

/** Corregge un gioco della collezione: le modifiche restano in [AppModel.sleeved] finché non si salvano. */
@Composable
internal fun EditSleeved(m: AppModel) = Column(Modifier.fillMaxSize()) {
    val g = m.sleeved ?: return@Column
    val costs = m.data.costs
    /** La riga di cui si sta cambiando il prezzo. */
    var pricing by remember { mutableStateOf<Int?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    fun line(i: Int, change: (CostLine) -> CostLine) = m.changeSleeved(g.copy(lines = g.lines.mapIndexed { at, l -> if (at == i) change(l) else l }))

    Box(Modifier.weight(1f)) {
        Page(gap = 18, top = 16) {
            BackTitle("Modifica gioco", { m.back() })
            T("È già imbustato: quello che cambi qui non tocca il Magazzino" + if (costs) " né i prezzi in Impostazioni." else ".", size = 15, color = C.muted)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                T("Nome del gioco", weight = 700)
                TextInput(g.name, { m.changeSleeved(g.copy(name = it.take(80))) }, "Nome del gioco")
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Heading("Quante ne usa?", size = 17)
                g.lines.forEachIndexed { i, l ->
                    key(l.format, l.brand) {
                        Card(padding = PaddingValues(start = 16.dp, top = 12.dp, end = 2.dp, bottom = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                T(l.name, Modifier.weight(1f), weight = 700)
                                NumberInput(l.count.takeIf { it > 0 }, { n -> line(i) { it.copy(count = n ?: 0) } }, "Sleeves ${l.name} usate", MAX_NEED, Modifier.width(84.dp))
                                IconButton(Icons.CLOSE, "Togli ${l.name}", { m.changeSleeved(g.copy(lines = g.lines - l)) }, color = C.muted)
                            }
                            if (costs) Column(Modifier.padding(top = 12.dp, end = 14.dp), Arrangement.spacedBy(10.dp)) {
                                Rule()
                                PriceRow(l) { pricing = i }
                            }
                        }
                    }
                }
                Btn("Aggiungi un formato", { adding = true }, Modifier.fillMaxWidth(), 48.dp, Color.White, C.felt, C.felt, size = 16)
            }
        }
    }
    pricing?.let { i ->
        g.lines.getOrNull(i)?.let { l ->
            PaidSheet(l, { pricing = null }) { price -> line(i) { it.copy(price = price, late = false) } }
        }
    }
    if (adding) AddLine(m, g) { adding = false }
    Rule(C.rule)
    if (costs && g.lines.isNotEmpty()) DraftCost(g.lines, simulate = false, owned = true)
    Btn("Salva modifiche", m::saveEdited, Modifier.fillMaxWidth().padding(20.dp, 10.dp))
}

/** Quanto si è pagato un pack: è una spesa già fatta, quindi non si chiede se cambiare le impostazioni. */
@Composable
private fun PaidSheet(line: CostLine, close: () -> Unit, save: (Int) -> Unit) = Sheet("Prezzo di un pack", close) {
    var price by rememberSaveable { mutableStateOf(line.price) }
    T("${line.name}, ${sleeves(line.pack)}", color = C.muted)
    FormRow("Quanto l'hai pagato?", price?.let { "${single(it, line.pack)} l'una" } ?: "Per un pack intero") {
        PriceInput(price, { price = it }, "Quanto l'hai pagato?", Modifier.width(130.dp))
    }
    T("Vale solo per questo gioco. In Impostazioni non cambia niente.", size = 15, color = C.muted)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Btn("Usa questo prezzo", { price?.let { save(it); close() } }, Modifier.fillMaxWidth(), height = 54.dp)
        LinkBtn("Annulla", C.felt, close)
    }
}

/** Un formato in più, con il pack e il prezzo di oggi. Se ha più marche si sceglie anche quella. */
@Composable
private fun AddLine(m: AppModel, g: SleevedGame, close: () -> Unit) = Sheet("Aggiungi un formato", close) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val free = m.data.status().filter { s -> g.lines.none { it.format == s.format.name } }
    fun add(s: FormatStatus, brand: String?) {
        m.changeSleeved(g.copy(lines = g.lines + m.data.costLine(s.format, brand, 0)))
        close()
    }
    val s = free.firstOrNull { it.id == chosen }
    if (s == null) {
        T(if (free.isEmpty()) "Questo gioco usa già tutti i formati." else "Quale altro formato usa?", color = C.muted)
        TileGrid(free.map { it.format }) { f ->
            Tile(m.data.formats.labelOf(f), "", C.muted, false, "Aggiungi ${f.name}") {
                val status = free.first { it.id == f.id }
                if (status.lots.size > 1) chosen = f.id else add(status, status.lots.firstOrNull()?.id)
            }
        }
    } else {
        T("${s.format.name}: con quale marca?", color = C.muted)
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            s.lots.forEach { lot -> ChoiceRow(false, { add(s, lot.id) }) { T(lot.label, weight = 700) } }
        }
    }
    Box(Modifier.fillMaxWidth(), Alignment.Center) { LinkBtn("Annulla", C.felt, close) }
}
