package it.imbusta.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.imbusta.app.*
import it.imbusta.app.data.*
import it.imbusta.app.platform.StartNote
import it.imbusta.app.platform.WEB

// Primo avvio in quattro passi, giochi da BoardGameGeek e sleeves in casa.

/** La testata verde dei passi, con le carte a ventaglio. */
@Composable
internal fun StartHeader(label: String, backTo: String = "", back: (() -> Unit)? = null) = Column(
    Modifier.fillMaxWidth().background(C.felt).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 24.dp),
    Arrangement.spacedBy(22.dp),
) {
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) IconButton(Icons.BACK, backTo, back, Modifier.offset(x = (-12).dp), color = Color.White)
        Title("Imbusta", Modifier.weight(1f).offset(x = if (back != null) (-8).dp else 0.dp), color = Color.White)
        T(label, size = 15, weight = 600, color = Color.White)
    }
    Row(Modifier.fillMaxWidth().height(138.dp).clearAndSetSemantics {}, Arrangement.Center) {
        listOf(Triple(Color.White, C.free, -9f), Triple(Color.White, C.yellow, -3f), Triple(C.low, C.free, 3f), Triple(Color.White, C.free, 9f)).forEach { (card, art, angle) ->
            val shape = RoundedCornerShape(10.dp)
            Box(
                Modifier.padding(top = if (angle < -5 || angle > 5) 8.dp else 0.dp).graphicsLayer { rotationZ = angle }
                    .size(78.dp, 124.dp).wrapContentWidth(unbounded = true).width(88.dp).fillMaxHeight()
                    .background(card, shape).border(1.5.dp, C.ink, shape).padding(8.dp),
            ) {
                val inner = RoundedCornerShape(5.dp)
                Box(Modifier.fillMaxSize().background(art, inner).border(1.5.dp, C.ink, inner), Alignment.Center) { Meeple(42.dp) }
            }
        }
    }
}

/** Una pagina del primo avvio: scorre tutto, tranne i bottoni in fondo. */
@Composable
private fun StartPage(m: AppModel, step: Int, buttons: @Composable RowScope.() -> Unit, back: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        StartHeader("Passo $step di ${m.startSteps}", "Torna al passo ${step - 1}", back)
        Column(Modifier.padding(20.dp, 28.dp), Arrangement.spacedBy(16.dp), content = content)
    }
    Buttons(buttons)
}

@Composable
internal fun Buttons(content: @Composable RowScope.() -> Unit) {
    Rule(C.rule)
    Row(Modifier.padding(20.dp, 10.dp), Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun RowScope.Second(text: String, onClick: () -> Unit) =
    Btn(text, onClick, Modifier.weight(1f), background = Color.White, color = C.felt, outline = C.felt)

@Composable
internal fun Subtitle(text: String) = T(text, Modifier.semantics { heading() }, size = 26, weight = 800, width = 85)

/** Passo 1: il file del magazzino, esportato dall'app o scritto a mano. */
@Composable
fun Setup(m: AppModel, actions: SystemActions) {
    val incoming = m.pendingImport
    StartPage(m, 1, {
        if (incoming == null) {
            Second("Non ho un file") { m.openBgg(first = true) }
            Btn("Scegli il file", actions.import, Modifier.weight(1f))
        } else {
            Second("Togli", m::cancelImport)
            Btn("Importa e continua", { m.openBgg(first = true) }, Modifier.weight(1.4f))
        }
    }) {
        if (incoming != null) return@StartPage FileContent(m, incoming, actions)
        StartNote()
        Subtitle("Hai già un file con le tue sleeves?")
        T("Un CSV o un Excel: crea subito il magazzino.")
        Card(padding = PaddingValues(16.dp, 14.dp)) {
            T("Esportato da Imbusta", weight = 700)
            T((if (WEB) "Da Android, o da Safari se avevi già iniziato lì." else "Dall'altro telefono: Impostazioni, Esporta i dati.") + " Riporta anche giochi e collezione.", size = 15, color = C.muted)
        }
        Card(padding = PaddingValues(16.dp, 14.dp)) {
            T("Scritto da te", weight = 700)
            T("Bastano due colonne, per esempio:", Modifier.padding(bottom = 8.dp), size = 15, color = C.muted)
            listOf("Formato" to "Sleeves", "45 x 68" to "120", "57,5 x 89" to "300").forEachIndexed { i, (a, b) ->
                if (i > 0) Rule(C.rule)
                Row(Modifier.padding(vertical = 6.dp)) {
                    T(a, Modifier.weight(1f), size = 15, weight = if (i == 0) 700 else 400)
                    T(b, Modifier.weight(1f), size = 15, weight = if (i == 0) 700 else 400)
                }
            }
        }
    }
}

@Composable
private fun FileContent(m: AppModel, incoming: Incoming, actions: SystemActions) {
    val after = remember(incoming, m.data) { incoming.applyTo(m.data) }
    val read = incoming.data
    Subtitle("Ecco cosa contiene")
    Card(padding = PaddingValues(16.dp, 14.dp)) {
        T("File pronto", size = 15, weight = 700, color = C.felt)
        incoming.files.values.distinct().forEach { T(it, weight = 700) }
        Spacer(Modifier.height(8.dp))
        val rows = buildList {
            if (read != null) {
                add("Formati" to read.formatIds.size.it())
                add("Sleeves possedute" to after.formats.sumOf { f -> f.stock + f.brands.sumOf { it.stock } }.it())
            }
            if (read?.games != null) {
                add("Giochi da imbustare" to after.games.size.it())
                add("Giochi in collezione" to after.collection.size.it())
            }
            if (incoming.options != null) add("Opzioni" to "Sì")
        }
        rows.forEach { (label, value) ->
            Rule()
            Row(Modifier.semantics(mergeDescendants = true) {}.padding(vertical = 9.dp), Arrangement.spacedBy(12.dp)) {
                T(label, Modifier.weight(1f))
                T(value, weight = 700)
            }
        }
        read?.let(::newFormats)?.let { T(it, size = 15, weight = 600, color = C.lowText) }
    }
    if (read != null && read.games == null) T("Gli altri formati restano vuoti. Li completi quando vuoi dal Magazzino.", color = C.muted)
    if (incoming.lacksOptions) AddOptions(actions.addOptions)
    m.importProblem?.let { T(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = 15, weight = 600, color = C.missing) }
}

/** Il file di BoardGameGeek: passo 2 del primo avvio, oppure una pagina aperta da Impostazioni. */
@Composable
fun BggStart(m: AppModel, first: Boolean, actions: SystemActions) {
    val content: @Composable ColumnScope.() -> Unit = {
        if (first) Subtitle("Aggiungi i giochi da BoardGameGeek")
        m.bggProblem?.let {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.5.dp, C.missing, RoundedCornerShape(12.dp))
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive }.padding(16.dp, 14.dp),
            ) {
                T("Questo file non va bene", weight = 700, color = C.missing)
                T(it, size = 15)
            }
        }
        GuideCard(m, first)
        T("Poi scegli tu quali aggiungere e dove metterli." + if (first) "" else " Quelli che hai già in Imbusta non cambiano.", color = C.muted)
    }
    val choose = @Composable { modifier: Modifier -> Btn("Scegli il file CSV", actions.importBgg, modifier) }
    if (first) StartPage(m, 2, {
        Second("Salta") { if (m.finishBgg()) actions.notifyAfterImport() }
        choose(Modifier.weight(1.4f))
    }, { m.back() }, content)
    else Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            Page(top = 16) {
                BackTitle("Giochi da BoardGameGeek", { m.back() })
                content()
            }
        }
        Buttons { choose(Modifier.weight(1f)) }
    }
}

/** Passo 3: calcolare i costi? Con il prezzo generale di un pack, se lo si sa già. */
@Composable
fun StartCosts(m: AppModel, actions: SystemActions) = StartPage(m, 3, {
    Btn(if (m.startSteps > 3) "Continua" else "Apri Imbusta", { if (m.finishBgg()) actions.notifyAfterImport() }, Modifier.weight(1f))
}, { m.back() }) {
    val on = m.startCosts
    Subtitle("Vuoi sapere quanto spendi in sleeves?")
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(10.dp)) {
        val shape = RoundedCornerShape(12.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(Color.White).border(if (on) 2.dp else 1.5.dp, if (on) C.felt else C.rule, shape)) {
            Choice("Sì, calcola i costi", "Vedi quanto costa imbustare ogni gioco", on) { m.startCosts = true }
            if (on) Column(Modifier.padding(horizontal = 14.dp)) {
                Rule()
                FormRow("Quanto paghi un pack?", "Lo stesso prezzo per tutti") {
                    PriceInput(m.startPrice, { m.startPrice = it }, "Quanto paghi un pack?", Modifier.width(120.dp))
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(shape).background(Color.White).border(if (on) 1.5.dp else 2.dp, if (on) C.rule else C.felt, shape)) {
            Choice("No, conta solo le sleeves", "Niente prezzi nell'app", !on) { m.startCosts = false }
        }
    }
    if (on) {
        val pack = m.startPrice ?: 350
        Card(padding = PaddingValues(16.dp, 12.dp)) {
            T("Per esempio, con un pack da 100 a ${euro(pack)}", size = 15, weight = 700)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T("Un gioco da 120 sleeves", Modifier.weight(1f), size = 15)
                T(euro(CostLine("", null, 120, pack, 100).cost ?: 0), size = 15, weight = 700)
            }
        }
    }
    T(
        if (on) "Puoi cambiarlo quando vuoi: in Impostazioni, anche per formato e marca, o nella scheda di un gioco. Se non lo sai, lascia vuoto."
        else "Se cambi idea, li accendi da Impostazioni.", size = 15, color = C.muted,
    )
}

/** Ultimo passo: prima che cosa si può fare con un gioco, poi come lo si preferisce fare. */
@Composable
fun StartSwipe(m: AppModel, actions: SystemActions) = StartPage(m, m.startSteps, {
    Btn("Apri Imbusta", { if (m.finishBgg()) actions.notifyAfterImport() }, Modifier.weight(1f))
}, { m.back() }) {
    val on = m.startSwipe
    Subtitle("Come segni i giochi imbustati?")
    Card(padding = PaddingValues(14.dp, 5.dp)) {
        Outcome(Icons.SLEEVE, C.felt, "Imbustato", "Hai messo le sleeves: passa in Collezione e le sleeves escono dal magazzino.")
        Rule()
        Outcome(Icons.TRASH, C.missing, "Elimina", "Non ti serve più: le sleeves tornano libere.")
    }
    T("Come preferisci farlo?", weight = 700)
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
        val shape = RoundedCornerShape(12.dp)
        listOf(
            Triple(true, "Con lo swipe", "A destra è imbustato, a sinistra lo elimini"), Triple(false, "Aprendo il gioco", "Lo tocchi e trovi i due bottoni"),
        ).forEach { (swipe, title, note) ->
            val picked = on == swipe
            Box(Modifier.clip(shape).background(Color.White).border(if (picked) 2.dp else 1.5.dp, if (picked) C.felt else C.rule, shape)) {
                Choice(title, note, picked) { m.startSwipe = swipe }
            }
        }
    }
    T("Puoi cambiarlo quando vuoi da Impostazioni.", size = 15, color = C.muted)
}

@Composable
private fun Outcome(icon: String, color: Color, title: String, note: String) = Row(Modifier.padding(vertical = 9.dp), Arrangement.spacedBy(12.dp)) {
    Box(Modifier.size(38.dp).background(color, RoundedCornerShape(8.dp)), Alignment.Center) { Icon(icon, Color.White, size = 22.dp) }
    Column(Modifier.weight(1f)) {
        T(title, size = 16, weight = 700)
        T(note, size = 15, color = C.muted)
    }
}

@Composable
private fun Choice(title: String, note: String, on: Boolean, pick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 60.dp).selectable(on, role = Role.RadioButton, onClick = pick).padding(14.dp, 10.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Radio(on)
    Column(Modifier.weight(1f)) {
        T(title, weight = 700)
        T(note, size = 15, color = C.muted)
    }
}

/** I giochi del file: chi non viene scelto resta fuori. Possono essere centinaia, quindi si disegnano solo quelli che si vedono. */
@Composable
fun BggChoose(m: AppModel, first: Boolean, actions: SystemActions) = BoxWithConstraints {
    // Con lo schermo stretto o il testo grande i due bottoni vanno sotto il nome.
    val wide = maxWidth / LocalDensity.current.fontScale >= 340.dp
    val file = m.bgg
    val listed = file?.games.orEmpty()
    val matched = remember(file, m.data, m.pendingImport) { m.bggMatches() }
    val groups = remember(matched) { m.bggGroups(matched.keys) }
    val known = matched - m.bggDifferent
    // La prima volta è tutto nuovo: non c'è niente da dividere.
    val divided = groups.keys.any { it != BggGroup.NEW }
    var group by rememberSaveable { mutableStateOf(BggGroup.NEW) }
    val fresh = groups[BggGroup.NEW].orEmpty()
    val searching = m.bggQuery.isNotBlank()
    val all = listed.filter { it.id !in known }
    val left = fresh.count { it.id !in m.bggPlaces }
    val shown = if (!searching) groups[group].orEmpty() else plain(m.bggQuery.trim()).let { q -> listed.filter { plain(it.name).contains(q) } }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).statusBarsPadding(), contentPadding = PaddingValues(20.dp, if (first) 28.dp else 16.dp)) {
            item {
                Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
                    BackTitle("Quali aggiungo?", { m.back() })
                    TextInput(m.bggQuery, { m.bggQuery = it }, "Cerca un gioco", placeholder = if (divided) "Cerca in tutto il file" else "Cerca un gioco", search = true)
                    if (divided && !searching) Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(C.track, RoundedCornerShape(8.dp)).padding(3.dp).selectableGroup(),
                    ) {
                        BggGroup.entries.filter { it == BggGroup.NEW || it in groups }.forEach { g -> GroupTab(g, groups[g].orEmpty().size, g == group) { group = g } }
                    }
                    T(if (searching) "Risultati in tutto il file." else noteOf(group, file, fresh.size, divided), size = if (divided) 15 else 17, color = C.muted)
                    if (group == BggGroup.NEW && !searching && fresh.isNotEmpty()) {
                        if (left == 0) LinkBtn("Togli tutte le scelte", C.felt) { m.bggPlaces = emptyMap() }
                        else Card(padding = PaddingValues(14.dp, 12.dp)) {
                            T(
                                if (left == 1) "Metti quello che resta:" else if (left == fresh.size) "Metti tutti insieme:" else "Metti i ${left.it()} che restano:",
                                Modifier.padding(bottom = 8.dp), size = 15, weight = 600,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BggPlace.entries.forEach { place ->
                                    Btn(
                                        place.label, { m.bggPlaces = fresh.associate { it.id to place } + m.bggPlaces },
                                        Modifier.weight(1f).semantics { contentDescription = "Metti tutti quelli che restano: ${place.label}" },
                                        44.dp, Color.White, C.felt, C.felt, size = 15,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (shown.isEmpty()) item {
                if (searching) T("Nessun gioco trovato.")
                else Card(padding = PaddingValues(16.dp, 16.dp)) {
                    T("Nessun gioco nuovo", weight = 700)
                    T(if (BggGroup.LEFT in groups) "Quelli del file li hai già in Imbusta o li hai lasciati fuori. Li ritrovi qui sopra." else "Quelli del file li hai già in Imbusta. Li ritrovi qui sopra.", size = 15, color = C.muted)
                }
            }
            items(shown, key = { it.id }) { g ->
                Rule(C.rule)
                val match = known[g.id]
                val name = @Composable { modifier: Modifier ->
                    Column(modifier) {
                        T(g.name, size = 16, weight = 700)
                        val note = listOfNotNull(g.year?.toString(), "espansione".takeIf { g.expansion }).joinToString(", ")
                        if (note.isNotEmpty()) T(note, size = 14, color = C.muted)
                        if (match != null) {
                            val where = if (match.place == BggPlace.COLLECTION) "in collezione" else "da imbustare"
                            T("Già $where" + if (match.name == g.name) "" else " come «${match.name}»", size = 14, weight = 600, color = C.felt)
                        }
                    }
                }
                val buttons = @Composable { modifier: Modifier ->
                    // Riconosciuto per sbaglio: dicendolo si può scegliere come gli altri.
                    if (match != null) Btn(
                        "È un altro", { m.bggDifferent += g.id }, modifier.semantics { contentDescription = "${g.name}: è un altro gioco" },
                        44.dp, Color.White, C.felt, C.felt, size = 14,
                    ) else Row(modifier, Arrangement.spacedBy(6.dp)) {
                        BggPlace.entries.forEach { place ->
                            PlaceButton(g, place, m.bggPlaces[g.id] == place, if (wide) Modifier.width(92.dp) else Modifier.weight(1f)) {
                                m.bggPlaces = if (it) m.bggPlaces + (g.id to place) else m.bggPlaces - g.id
                            }
                        }
                    }
                }
                if (wide) Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    name(Modifier.weight(1f))
                    buttons(Modifier)
                } else Column(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
                    name(Modifier)
                    buttons(Modifier.fillMaxWidth())
                }
            }
        }
        Rule(C.rule)
        Column(Modifier.padding(20.dp, 10.dp), Arrangement.spacedBy(8.dp)) {
            val chosen = all.count { it.id in m.bggPlaces }
            if (chosen > 0 || !divided) Column {
                val collected = all.count { m.bggPlaces[it.id] == BggPlace.COLLECTION }
                T("${collected.it()} in collezione, ${(chosen - collected).it()} da imbustare", size = 15, weight = 700)
                T("I giochi non scelti restano fuori", size = 15, color = C.muted)
            }
            Btn(
                if (first) { if (m.startSteps > 2) "Continua" else "Apri Imbusta" } else if (chosen == 0) "Chiudi" else "Aggiungi ${games(chosen)}",
                { if (m.finishBgg()) actions.notifyAfterImport() }, Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Un gruppo di giochi del file, con quanti sono. */
@Composable
private fun RowScope.GroupTab(group: BggGroup, count: Int, on: Boolean, pick: () -> Unit) = Column(
    Modifier.weight(1f).fillMaxHeight().heightIn(min = 54.dp).clip(RoundedCornerShape(6.dp)).background(if (on) Color.White else Color.Transparent)
        .selectable(on, role = Role.Tab, onClick = pick).padding(2.dp, 4.dp),
    Arrangement.Center, Alignment.CenterHorizontally,
) {
    val color = if (on) C.felt else C.muted
    T(count.it(), size = 19, weight = 800, color = color)
    T(group.label, size = 14, weight = 600, width = 90, align = TextAlign.Center, color = color)
}

private fun noteOf(group: BggGroup, file: BggFile?, fresh: Int, divided: Boolean): String = when (group) {
    BggGroup.LEFT -> "Non li hai scelti le altre volte. Se cambi idea, li aggiungi da qui."
    BggGroup.KNOWN -> "Non cambiano. Se uno è un altro gioco, dimmelo."
    BggGroup.NEW -> games(file?.games?.size ?: 0) + " nel file" + when {
        !divided || fresh == 0 -> "."
        fresh == 1 -> ", 1 non l'hai ancora visto."
        else -> ", ${fresh.it()} non li hai ancora visti."
    } + if ((file?.others ?: 0) > 0) " Quelli che su BGG non sono segnati come tuoi restano fuori." else ""
}

/** Un secondo tocco toglie la scelta. */
@Composable
private fun PlaceButton(g: BggGame, place: BggPlace, on: Boolean, modifier: Modifier, change: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val color = if (place == BggPlace.COLLECTION) C.felt else C.yellow
    Box(
        modifier.heightIn(min = 44.dp).clip(shape).background(if (on) color else Color.White).border(1.5.dp, if (on) color else C.border, shape)
            .toggleable(on, role = Role.Checkbox, onValueChange = change).semantics { contentDescription = "${g.name}: ${place.label}" }.padding(4.dp),
        Alignment.Center,
    ) {
        T(
            place.label, size = 14, weight = if (on) 700 else 500, width = 85, align = TextAlign.Center,
            color = if (!on) C.muted else if (place == BggPlace.COLLECTION) Color.White else C.ink,
        )
    }
}

/** Le sleeves in casa, tutte in una volta. */
@Composable
fun Counts(m: AppModel) = Column(Modifier.fillMaxSize()) {
    val counts = rememberSaveable(saver = mapSaver(
        save = { it.toMap() },
        restore = { saved -> mutableStateMapOf<String, Int>().apply { saved.forEach { (k, v) -> put(k, v as Int) } } },
    )) { mutableStateMapOf<String, Int>() }
    Box(Modifier.weight(1f)) {
        Page(top = 16) {
            BackTitle("Sleeves in casa", { m.back() })
            T("Scrivi quante ne hai per ogni formato. Quelli che non hai lasciali vuoti.")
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
    Buttons { Btn("Salva", { m.saveCounts(counts.toMap()) }, Modifier.weight(1f)) }
}
