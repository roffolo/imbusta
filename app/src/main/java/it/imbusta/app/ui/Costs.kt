package it.imbusta.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import it.imbusta.app.*
import it.imbusta.app.data.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Prezzi dei pack, costo dei giochi e collezione.

internal val PRICE_WIDTH = 112.dp

internal fun games(n: Int) = if (n == 1) "1 gioco" else "${n.it()} giochi"
internal fun sleeves(n: Int) = if (n == 1) "1 sleeve" else "${n.it()} sleeves"
internal fun date(time: Long) = SimpleDateFormat("d MMM yyyy", Locale.ITALIAN).format(Date(time))

/** Il titolo a sinistra e un totale grande a destra. */
@Composable
private fun Total(title: String, note: String?, cents: Int?, wrong: Boolean = false) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, weight = 700)
            if (note != null) T(note, size = 15, weight = if (wrong) 600 else 400, color = if (wrong) C.missing else C.muted)
        }
        T(cents?.let(::euro) ?: "–", size = 28, weight = 800, width = 80, color = C.felt)
    }

@Composable
internal fun CostCard(title: String, note: String, cents: Int?) = Card(padding = PaddingValues(16.dp, 14.dp)) { Total(title, note, cents) }

/** Fisso in fondo ai giochi: resta visibile scorrendo e segue ricerca e filtri. */
@Composable
internal fun CostBar(m: AppModel, shown: List<GameStatus>) {
    // Di quelli da completare il costo non si sa ancora.
    val costs = shown.filter { !it.game.bare }.map { m.data.costLines(it.game).cost() }
    if (costs.isEmpty()) return
    val without = costs.count { !it.complete }
    Column(Modifier.background(Color.White)) {
        Rule(C.rule)
        Box(Modifier.padding(20.dp, 8.dp)) {
            Total(
                "Costo per imbustarli", games(costs.size) + if (without == 0) "" else if (without == 1) ", a 1 manca un prezzo" else ", a $without manca un prezzo",
                if (costs.all { it.known == 0 }) null else costs.sumOf { it.total },
            )
        }
    }
}

/** L'opzione nelle impostazioni, con la strada per i prezzi. */
@Composable
internal fun CostOption(m: AppModel) = Card {
    val on = m.data.costs
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = m::setCosts).padding(vertical = 14.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            T("Calcola il costo dei giochi", weight = 700)
            T("Scrivi quanto paghi un pack e vedi quanto costa imbustare ogni gioco.", size = 15, color = C.muted)
        }
        CheckMark(on)
    }
    if (on) {
        val custom = m.data.customPrices
        val base = m.data.basePrice
        Rule()
        KindMenu(
            "Prezzo dei pack", "Scegli il prezzo", custom, m::setCustomPrices,
            "Generale" to "Un prezzo uguale per tutti i pack", "Personalizzato" to "Scegli il prezzo per formato e marca",
        )
        Rule()
        if (!custom) Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            T("Uguale per tutti i pack", Modifier.weight(1f))
            BasePrice(m)
        } else Row(
            Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(role = Role.Button) { m.go(Screen.Prices) }.padding(vertical = 10.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            val prices = m.data.status().flatMap { s -> s.lots.map { s.format.ownPrice(it.id) } }
            val written = prices.count { it != null }
            Column(Modifier.weight(1f)) {
                T("Prezzi per formato e marca", weight = 700)
                T(
                    when {
                        written == prices.size -> "Ci sono tutti"
                        base != null -> if (written == 0) "Usano tutti il generale, ${euro(base)}" else (if (written == 1) "1 ha il suo" else "$written hanno il loro") + ", gli altri ${euro(base)}"
                        written == 0 -> "Ancora nessuno"
                        else -> "$written su ${prices.size}"
                    }, size = 15, color = C.muted,
                )
            }
            Icon(Icons.NEXT, C.felt, size = 22.dp)
        }
        Column(Modifier.padding(bottom = 16.dp).fillMaxWidth().background(C.ground, RoundedCornerShape(10.dp)).padding(14.dp, 12.dp)) {
            val example = base ?: 350
            T("Per esempio, con un pack da 100 a ${euro(example)}", size = 15, color = C.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T("120 sleeves × ${single(example, 100)}", Modifier.weight(1f), size = 16)
                T(euro(CostLine("", null, 120, example, 100).cost ?: 0), size = 16, weight = 700)
            }
        }
    }
}

@Composable
private fun BasePrice(m: AppModel) = PriceInput(m.data.basePrice, m::setBasePrice, "Prezzo generale di un pack", Modifier.width(PRICE_WIDTH))

/** Il prezzo di un pack mentre si crea o si modifica una marca o un formato. [inherited] = quello che prende se resta vuoto, prima del generale. */
@Composable
internal fun PackPrice(m: AppModel, price: Int?, pack: Int?, inherited: Int? = null, change: (Int?) -> Unit) {
    val base = m.data.basePrice
    val note = when {
        price != null && !m.data.customPrices && base != null && price != base -> "Passi ai prezzi personalizzati"
        price != null -> pack?.takeIf { it > 0 }?.let { "${single(price, it)} l'una" }
        inherited != null -> "Se non lo cambi resta quello di prima"
        base != null -> "Se non lo cambi vale il generale"
        else -> null
    }
    FormRow("Prezzo di un pack", note ?: "Serve per il costo dei giochi") {
        PriceInput(price, change, "Prezzo di un pack", Modifier.width(PRICE_WIDTH), placeholder = inherited ?: base)
    }
}

@Composable
internal fun Prices(m: AppModel) = Page(gap = 16, top = 16) {
    BackTitle("Prezzi dei pack", { m.back() })
    val base = m.data.basePrice
    Card(padding = PaddingValues(16.dp, 10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Prezzo generale", weight = 700)
                T("Vale per i pack che non cambi e per le marche nuove", size = 15, color = C.muted)
            }
            BasePrice(m)
        }
    }
    Card {
        m.data.status().flatMap { s -> s.lots.map { s to it } }.forEachIndexed { i, (s, lot) ->
            if (i > 0) Rule()
            key(s.id, lot.id) {
                val name = s.format.name + if (s.split) ", ${lot.label}" else ""
                val price = s.format.ownPrice(lot.id)
                Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        T(name, weight = 700)
                        T(
                            "Pack da ${lot.pack}" + if (price != null) ", ${single(price, lot.pack)} l'una" else if (base != null) ", usa il generale" else "",
                            size = 14, color = if (price != null) C.felt else C.muted,
                        )
                    }
                    PriceInput(price, { m.setPrice(s.id, lot.id, it) }, "Prezzo di un pack $name", Modifier.width(PRICE_WIDTH), placeholder = base)
                }
            }
        }
    }
    T(if (base == null) "Quanto paghi un pack. Lascia vuoti quelli che non usi." else "Svuota il campo per tornare al prezzo generale.", size = 15, color = C.muted)
}

/** Il costo di un formato nella scheda di un gioco, con il prezzo che si può cambiare. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameCost(m: AppModel, format: SleeveFormat, brand: String?, count: Int, own: Int?, simulate: Boolean, change: () -> Unit) =
    Column(Modifier.padding(top = 12.dp, end = 14.dp), Arrangement.spacedBy(10.dp)) {
        val line = m.data.costLine(format, brand, count, own)
        val general = m.data.priceOf(format, brand)
        Rule()
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
            val shape = RoundedCornerShape(8.dp)
            Row(
                Modifier.align(Alignment.CenterVertically).heightIn(min = 44.dp).clip(shape).border(1.5.dp, C.felt, shape)
                    .clickable(role = Role.Button, onClick = change).semantics { contentDescription = "Cambia il prezzo di un pack ${line.name}" }
                    .padding(12.dp, 6.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                T(line.price?.let { "Pack a ${euro(it)}" } ?: "Scrivi il prezzo", size = 15, weight = 700, color = C.felt)
                Icon(Icons.EDIT, C.felt, size = 18.dp)
            }
            val cost = line.cost
            val price = line.price
            if (cost == null || price == null) T("Manca il prezzo", Modifier.align(Alignment.CenterVertically), size = 15, weight = 600, color = C.missing)
            else Column(Modifier.align(Alignment.CenterVertically), horizontalAlignment = Alignment.End) {
                T(euro(cost), size = 18, weight = 700)
                T("${count.it()} × ${single(price, line.pack)}", size = 15, color = C.muted)
            }
        }
        if (own != null) {
            val text = when {
                simulate -> "Prezzo solo per questa simulazione."
                general == null -> null // salvando va anche nelle impostazioni
                else -> "Prezzo solo per questo gioco. In Impostazioni è ${euro(general)}."
            }
            if (text != null) T(text, size = 15, weight = 600, color = C.felt)
        }
    }

/** Il totale, sempre visibile sopra i bottoni. */
@Composable
internal fun DraftCost(lines: List<CostLine>, simulate: Boolean, owned: Boolean = false) = Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp)) {
    val missing = lines.filter { it.price == null }
    Total(
        if (simulate) "Costo simulato" else if (owned) "Prezzo pagato" else "Costo delle sleeves",
        when (missing.size) {
            0 -> if (lines.isEmpty()) "Scegli un formato" else sleeves(lines.sumOf { it.count })
            1 -> "Manca il prezzo di ${missing[0].name}"
            else -> "Mancano ${missing.size} prezzi"
        },
        lines.cost().let { if (it.known > 0) it.total else null }, wrong = missing.isNotEmpty(),
    )
}

@Composable
internal fun PriceSheet(m: AppModel, id: String, brand: String?, simulate: Boolean, owned: Boolean = false, close: () -> Unit) {
    val format = m.data.formats.firstOrNull { it.id == id } ?: return
    val general = m.data.priceOf(format, brand)
    val line = m.data.costLine(format, brand, 0)
    Sheet("Prezzo di un pack", close) {
        var price by rememberSaveable { mutableStateOf(m.draft.prices[id to brand] ?: general) }
        T("${line.name}, ${sleeves(line.pack)}", color = C.muted)
        FormRow("Quanto lo paghi?", price?.let { "${single(it, line.pack)} l'una" } ?: "Per un pack intero") {
            PriceInput(price, { price = it }, "Quanto lo paghi?", Modifier.width(130.dp))
        }
        T(
            when {
                simulate -> "Vale solo per questa simulazione."
                general == null -> "Vale per tutti i giochi: lo ritrovi in Impostazioni."
                owned || !m.data.customPrices -> "Vale solo per questo gioco. In Impostazioni resta ${euro(general)}."
                else -> "In Impostazioni è ${euro(general)}. Quando salvi il gioco scegli se aggiornarlo."
            }, size = 15, color = C.muted,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val everywhere = general == null && !simulate
            Btn(if (everywhere) "Salva prezzo" else "Usa questo prezzo", {
                price?.let {
                    if (everywhere) m.setPrice(id, brand, it) else m.setDraftPrice(id, brand, it)
                    close()
                }
            }, Modifier.fillMaxWidth(), height = 54.dp)
            LinkBtn("Annulla", C.felt, close)
        }
    }
}

/** Al salvataggio: i prezzi cambiati valgono per tutti o solo per questo gioco? */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PriceQuestionSheet(m: AppModel, question: PriceQuestion) {
    val changes = question.changes
    val one = changes.size == 1
    Sheet(if (one) "Aggiorno il prezzo?" else "Aggiorno i prezzi?", m::closePriceQuestion) {
        T(if (one) "In questo gioco hai cambiato il prezzo di un pack." else "In questo gioco hai cambiato il prezzo di ${changes.size} pack.", color = C.muted)
        Column {
            changes.forEach {
                FlowRow(Modifier.fillMaxWidth().padding(vertical = 11.dp), Arrangement.SpaceBetween) {
                    T(it.name, Modifier.padding(end = 10.dp), weight = 700)
                    T("da ${euro(it.from)} a ${euro(it.to)}")
                }
                Rule()
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Answer(if (one) "Aggiorna il prezzo" else "Aggiorna i prezzi", "Cambia in Impostazioni e negli altri giochi da imbustare", true) { m.answerPrices(true) }
            Answer("Solo per questo gioco", if (one) "In Impostazioni resta ${euro(changes[0].from)}" else "In Impostazioni restano quelli di prima", false) { m.answerPrices(false) }
            LinkBtn("Annulla", C.felt, m::closePriceQuestion)
        }
    }
}

/** Uscendo da un gioco con modifiche non salvate. */
@Composable
internal fun LeaveSheet(m: AppModel) = Sheet("Esci senza salvare?", m::stay) {
    val name = m.draft.name.trim()
    // Se manca qualcosa non si può ancora salvare: si dice cosa.
    val problem = m.draftProblem()
    T(
        (if (name.isEmpty()) "Quello che hai scritto non è ancora salvato." else "Quello che hai scritto per $name non è ancora salvato.") +
            if (problem == null) "" else " Per salvarlo: ${problem.replaceFirstChar(Char::lowercase)}.",
        color = C.muted,
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (problem == null) Btn("Salva ed esci", { m.answerLeave(true) }, Modifier.fillMaxWidth(), height = 54.dp)
        else Btn("Continua a modificare", m::stay, Modifier.fillMaxWidth(), height = 54.dp)
        Btn("Esci senza salvare", { m.answerLeave(false) }, Modifier.fillMaxWidth(), 54.dp, Color.White, C.missing, C.missing)
        if (problem == null) LinkBtn("Continua a modificare", C.felt, m::stay)
    }
}

@Composable
private fun Answer(title: String, note: String, main: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(if (main) C.felt else Color.White).border(1.5.dp, C.felt, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(16.dp, 12.dp),
    ) {
        T(title, weight = 700, color = if (main) Color.White else C.felt)
        T(note, size = 15, color = if (main) Color.White else C.muted)
    }
}

/** Dopo un cambio di prezzo: vale anche per i giochi in collezione con un prezzo aggiunto dopo? */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CollectionFixSheet(m: AppModel, fixes: List<CollectionFix>) {
    val one = fixes.size == 1
    Sheet("Correggo anche la Collezione?", { m.answerCollection(false) }) {
        T(
            if (one) "Questo gioco usa un prezzo aggiunto dopo averlo imbustato, e ora l'hai cambiato."
            else "Questi giochi usano un prezzo aggiunto dopo averli imbustati, e ora l'hai cambiato.",
            color = C.muted,
        )
        Column {
            val shown = if (fixes.size > 5) 4 else fixes.size
            fixes.take(shown).forEach {
                FlowRow(Modifier.fillMaxWidth().padding(vertical = 11.dp), Arrangement.SpaceBetween) {
                    T(it.game.name, Modifier.padding(end = 10.dp), weight = 700)
                    T("da ${euro(it.game.cost.total)} a ${euro(it.fixed.cost.total)}")
                }
                Rule()
            }
            if (shown < fixes.size) T("e altri ${fixes.size - shown}", Modifier.padding(vertical = 11.dp), color = C.muted)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Answer(if (one) "Correggi anche questo" else "Correggi anche questi", "Il prezzo di prima era sbagliato", true) { m.answerCollection(true) }
            Answer(if (one) "Lascialo com'è" else "Lasciali come sono", "Il prezzo del pack è cambiato nel tempo", false) { m.answerCollection(false) }
        }
    }
}

/** I giochi già imbustati: si guardano e basta. */
@Composable
internal fun Collection(m: AppModel, openKofi: () -> Unit) {
    val costs = m.data.costs
    val all = m.data.collection
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    // Senza calcolatore l'ordine per prezzo non c'è: se era scelto, si torna alla data.
    val sort = if (!costs && m.collectionSort.key == CollectionKey.PRICE) CollectionSort() else m.collectionSort
    val shown = remember(all, m.collectionQuery, sort) { all.named(m.collectionQuery).sort(sort) }
    LongPage(gap = 14) {
        item { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { CollectionTop(m, costs, all, sort, openKofi) } }
        if (shown.isEmpty() && all.isNotEmpty()) item { T("Nessun gioco trovato. Controlla il nome o cancella la ricerca.") }
        items(shown, key = { it.id }) { SleevedRow(m, it, costs) { open = it.id } }
    }
    all.firstOrNull { it.id == open }?.let { SleevedSheet(it, costs) { open = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionTop(m: AppModel, costs: Boolean, all: List<SleevedGame>, sort: CollectionSort, openKofi: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
            Title("Collezione", Modifier.align(Alignment.CenterVertically))
            Btn("Aggiungi", m::newSleeved, Modifier.semantics { contentDescription = "Aggiungi un gioco già imbustato" }, 46.dp, C.yellow, C.ink, size = 16)
        }
        T("I giochi che hai già imbustato", color = C.muted)
    }
    if (all.isEmpty()) return T("Ancora nessuno. Quando in Giochi segni un gioco come imbustato, lo ritrovi qui. Quelli che avevi già imbustato li aggiungi tu.")
    MilestoneBanner(m, openKofi)
    if (costs) {
        // Di quelli messi in collezione senza sleeves non c'è niente da sommare.
        val sleeved = all.filter { !it.bare }
        val without = sleeved.count { !it.cost.complete }
        if (sleeved.isNotEmpty()) CostCard("Prezzo pagato", games(sleeved.size) + if (without == 0) "" else ", $without senza prezzo", if (sleeved.all { it.cost.known == 0 }) null else sleeved.sumOf { it.cost.total })
    }
    TextInput(m.collectionQuery, { m.collectionQuery = it }, "Cerca nella collezione", placeholder = "Cerca un gioco", search = true)
    Row(Modifier.background(C.track, RoundedCornerShape(8.dp)).padding(3.dp)) {
        CollectionKey.entries.filter { costs || it != CollectionKey.PRICE }.forEach { key ->
            val on = sort.key == key
            Segment(key.label + if (on) (if (sort.ascending) " ↑" else " ↓") else "", on) { m.collectionSort = sort.tap(key) }
        }
    }
}

@Composable
private fun SleevedRow(m: AppModel, g: SleevedGame, costs: Boolean, open: () -> Unit) =
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)
            .then(if (g.bare) Modifier else Modifier.clickable(onClickLabel = "Vedi i dettagli", role = Role.Button) { open() }).padding(16.dp, 13.dp),
        Arrangement.spacedBy(2.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            T(g.name, Modifier.weight(1f), size = 18, weight = 700)
            if (costs && !g.bare) {
                if (g.cost.known == 0) T("senza prezzo", size = 15, color = C.muted)
                else T(costText(g.cost), size = 18, weight = 700, color = C.felt)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            T(if (g.bare) "Sleeves non indicate" else sleeves(g.count), Modifier.weight(1f), size = 15, color = C.muted)
            T(if (g.bare) "Aggiunto il ${date(g.at)}" else date(g.at), size = 15, color = C.muted)
        }
        if (g.bare) Btn(
            "Rimetti da imbustare", { m.uncollect(g) }, Modifier.padding(top = 8.dp).semantics { contentDescription = "Rimetti ${g.name} tra i giochi da imbustare" },
            44.dp, Color.White, C.felt, C.felt, size = 15,
        )
    }

@Composable
private fun SleevedSheet(g: SleevedGame, costs: Boolean, close: () -> Unit) = Sheet(g.name, close) {
    T("In collezione dal ${date(g.at)}", color = C.muted)
    Column {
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
    if (costs) {
        if (g.cost.known > 0) Total("Prezzo pagato", if (g.cost.complete) null else "Manca qualche prezzo", g.cost.total)
        T(
            when {
                !g.cost.complete -> "Quando l'hai messo in collezione non tutti i prezzi erano scritti. Scrivili in Prezzi dei pack e li aggiungo qui."
                g.lines.any { it.late } -> "Quando l'hai messo in collezione non tutti i prezzi erano scritti: quelli aggiunti dopo possono essere diversi da quanto hai pagato."
                else -> "È il prezzo dei pack del giorno in cui l'hai messo in collezione: non cambia più."
            }, size = 15, color = C.muted,
        )
    }
    Btn("Chiudi", close, Modifier.fillMaxWidth(), height = 54.dp)
}
