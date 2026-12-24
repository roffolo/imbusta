package it.imbusta.app.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.imbusta.app.AppModel

// Come esportare la collezione da BoardGameGeek. Le figure sono disegni del sito aperto dal telefono (dicembre 2026).

private const val LOOP = 6_000
private val bar = Color(0xFF3F3A60)
private val link = Color(0xFF1F5FAE)
private val trace = Color(0xFFD3DFDA)

/** Il punto del giro, da 0 a 1; null = animazioni spente sul telefono: ogni figura mostra l'ultimo momento. */
internal typealias Clock = State<Float>?

/** Da 0 a 1 mentre il giro passa da [from] a [to]. */
private fun Clock.phase(from: Float, to: Float) = if (this == null) 1f else ((value - from) / (to - from)).coerceIn(0f, 1f)

@Composable
private fun rememberClock(): Clock {
    if (!ValueAnimator.areAnimatorsEnabled()) return null
    return rememberInfiniteTransition(label = "guida").animateFloat(
        0f, 1f, infiniteRepeatable(tween(LOOP, easing = LinearEasing)), label = "giro",
    )
}

/** I passi in breve, con la porta per la guida. */
@Composable
internal fun GuideCard(m: AppModel, first: Boolean) = Card(padding = PaddingValues(0.dp)) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)) {
        T("Come avere il file", Modifier.padding(bottom = 6.dp), weight = 700)
        listOf("Accedi a boardgamegeek.com", "Nella tua collezione tocca “owned”", "Scarica il file dall'email e torna qui").forEachIndexed { i, step ->
            Row(Modifier.padding(vertical = 3.dp), Arrangement.spacedBy(10.dp)) {
                T("${i + 1}.", weight = 700, color = C.felt)
                T(step)
            }
        }
    }
    Rule()
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { m.openGuide(first) }.heightIn(min = 54.dp).padding(16.dp, 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T("Guida passo passo", Modifier.weight(1f), weight = 700, color = C.felt)
        Icon(Icons.NEXT, C.felt, size = 22.dp)
    }
}

@Composable
internal fun BggGuide(m: AppModel, actions: SystemActions, clock: Clock = rememberClock()) = Column(Modifier.fillMaxSize()) {
    Box(Modifier.weight(1f)) {
        Page(gap = 12, top = 16) {
            BackTitle("Come avere il file", { m.back() })
            T("Le figure mostrano il sito aperto dal telefono, in inglese. Disattiva la traduzione del browser.", color = C.muted)
            Step(1, "Tocca il tuo avatar", "Prima fai l'accesso su boardgamegeek.com. L'avatar è il cerchio in alto a destra.") { AccountFigure(clock) }
            Step(2, "Tocca “Collection”", "È la prima voce del menu.") { MenuFigure(clock) }
            Step(3, "Tocca “owned”", "È a destra, sopra l'elenco, vicino a “Download board games”. Se non lo vedi, scorri la pagina di lato.") { ListFigure(clock) }
            Step(4, "Aspetta l'email", "Il sito conferma la richiesta e prepara il file. Quando è pronto ti scrive.") { WaitFigure(clock) }
            Step(5, "Tocca il link nell'email", "L'oggetto è “[BGG] You have a new GeekMail message”.") { MailFigure(clock) }
            Step(6, "Scarica il file", "Nel messaggio “Collection Export Complete” tocca il link lungo. Il file “collection.csv” va nella cartella Download.") { FileFigure(clock) }
            Help()
            T("Figure di dicembre 2026, dal sito per telefono. Da computer la pagina è disposta in modo diverso, e il sito può cambiare.", size = 15, color = C.muted)
        }
    }
    Buttons {
        Second("Apri il sito", actions.openBggSite)
        Btn("Scegli il file CSV", actions.importBgg, Modifier.weight(1.3f))
    }
}

@Composable
private fun Step(n: Int, title: String, text: String, figure: @Composable () -> Unit) = Card(padding = PaddingValues(16.dp, 14.dp)) {
    Heading("$n. $title", size = 17)
    T(text, Modifier.padding(top = 2.dp, bottom = 10.dp), size = 16)
    figure()
}

@Composable
private fun Help() {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(padding = PaddingValues(0.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.semantics { stateDescription = if (open) "Aperto" else "Chiuso" }
                .heightIn(min = 54.dp).padding(16.dp, 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T("Qualcosa non torna?", Modifier.weight(1f), weight = 700)
            Icon(if (open) Icons.UP else Icons.DOWN, C.ink, size = 22.dp)
        }
        if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
            listOf(
                "Non arriva l'email" to "Tocca la busta in alto nel sito: lì trovi lo stesso messaggio.",
                "Hai toccato “all”" to "Va bene lo stesso: Imbusta prende solo i giochi che possiedi.",
                "Hai scaricato il file più volte" to "Scegli il più recente, per esempio “collection (1).csv”.",
            ).forEach { (title, text) ->
                Column {
                    T(title, size = 16, weight = 700)
                    T(text, size = 16)
                }
            }
        }
    }
}

// --- le figure: disegni, quindi il testo non segue la dimensione scelta sul telefono e si legge la descrizione ---

@Composable
private fun Figure(description: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Color.White).border(1.5.dp, Color(0xFF9DB0A9), shape)
            .clearAndSetSemantics { contentDescription = description; role = Role.Image },
        content = content,
    )
}

@Composable
private fun Ink(text: String, modifier: Modifier = Modifier, bold: Boolean = false, color: Color = C.ink, size: Dp = 14.dp, lines: Int = Int.MAX_VALUE) =
    Text(text, modifier, style = type(size.fixedSp(), if (bold) 700 else 400, 95, color).copy(lineHeight = (size * 1.3f).fixedSp()), maxLines = lines, softWrap = lines > 1)

@Composable
private fun Trace(width: Dp, color: Color = trace) = Box(Modifier.size(width, 8.dp).background(color, RoundedCornerShape(4.dp)))

/** Il cerchio giallo che si stringe sul punto da toccare. [late] = solo dopo che la figura si è spostata. */
private fun Modifier.tap(clock: Clock, late: Boolean = false) = drawWithContent {
    drawContent()
    val p = when {
        clock == null -> 1f
        late -> clock.phase(.45f, .66f)
        else -> (clock.value * 3 % 1f / .6f).coerceAtMost(1f)
    }
    val scale = if (p < .5f) 1.3f - .6f * p else if (p < .75f) 1f - .8f * (p - .5f) else .8f + .8f * (p - .75f)
    val alpha = (p * 2).coerceAtMost(1f)
    drawCircle(C.yellow, 19.dp.toPx() * scale, alpha = alpha * .16f)
    drawCircle(C.yellow, 17.5.dp.toPx() * scale, alpha = alpha, style = Stroke(3.dp.toPx()))
}

/** Ciò che va toccato, evidenziato. */
@Composable
private fun Target(text: String, clock: Clock, color: Color = link, late: Boolean = false, size: Dp = 14.dp) {
    val shape = RoundedCornerShape(5.dp)
    Ink(text, Modifier.tap(clock, late).background(C.notice, shape).border(2.dp, C.yellow, shape).padding(5.dp, 2.dp), bold = true, color = color, size = size, lines = 1)
}

@Composable
private fun SiteBar(clock: Clock = null, account: Boolean = false) = Row(
    Modifier.fillMaxWidth().height(44.dp).background(bar).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Ink("BGG", Modifier.weight(1f), bold = true, color = Color.White)
    Icon(Icons.MAIL, Color.White, size = 18.dp)
    Box(Modifier.size(28.dp).then(if (account) Modifier.tap(clock) else Modifier).background(Color(0xFF1E1B30), CircleShape), Alignment.Center) {
        Ink("A", bold = true, color = Color.White)
    }
}

/** Un avviso del telefono, che compare a metà del giro. */
@Composable
private fun Notice(icon: String, title: String, text: String, clock: Clock) = Row(
    Modifier.padding(12.dp).graphicsLayer {
        val p = clock.phase(.28f, .38f)
        alpha = p
        translationY = (1 - p) * 24.dp.toPx()
    }.fillMaxWidth().background(C.ink, RoundedCornerShape(12.dp)).padding(12.dp, 9.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icon(icon, Color.White, size = 22.dp)
    Column {
        Ink(title, bold = true, color = Color.White)
        Ink(text, color = Color.White)
    }
}

@Composable
private fun AccountFigure(clock: Clock) = Figure("In alto a destra nel sito, il tuo avatar") {
    SiteBar(clock, account = true)
    Column(Modifier.padding(14.dp), Arrangement.spacedBy(9.dp)) {
        Trace(200.dp)
        Trace(138.dp)
    }
}

@Composable
private fun MenuFigure(clock: Clock) = Figure("Il menu aperto, con Collection evidenziato") {
    SiteBar()
    val shape = RoundedCornerShape(6.dp)
    Column(
        Modifier.align(Alignment.End).padding(end = 8.dp, top = 4.dp, bottom = 10.dp).width(230.dp).border(1.dp, C.rule, shape).padding(12.dp, 10.dp),
        Arrangement.spacedBy(7.dp),
    ) {
        Ink("View Profile", bold = true)
        Rule()
        listOf("Collection" to "Wishlist", "Logged Plays" to "Guilds", "Tags" to "Gallery").forEachIndexed { i, (left, right) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { if (i == 0) Target(left, clock, C.ink) else Ink(left, Modifier.padding(start = 5.dp)) }
                Ink(right, Modifier.weight(1f))
            }
        }
    }
}

/** La pagina della collezione, più larga della figura: si sposta da sola fino al link. */
@Composable
private fun ListFigure(clock: Clock) = Figure("La pagina della collezione: a destra, sopra l'elenco, Download board games con owned evidenziato") {
    val page = 563.dp
    BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()) {
        val hidden = page - maxWidth
        Column(
            Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(page)
                .graphicsLayer { translationX = -hidden.toPx() * FastOutSlowInEasing.transform(clock.phase(.18f, .42f)) },
        ) {
            Row(Modifier.fillMaxWidth().height(36.dp).background(C.ground).padding(horizontal = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                listOf("Add a Game", "Filters", "Columns").forEach { Ink(it, color = link) }
            }
            Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Ink("Board Game Collection", Modifier.weight(1f))
                Ink("Download board games: (", size = 13.dp, lines = 1)
                Ink("all", color = link, size = 13.dp)
                Ink(" | ", size = 13.dp)
                Target("owned", clock, late = true, size = 13.dp)
                Ink(") | ", size = 13.dp)
                Ink("Permalink", color = link, size = 13.dp)
            }
            Box(Modifier.fillMaxWidth().height(24.dp).background(bar))
            listOf(120.dp, 150.dp).forEach { name ->
                Row(Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(180.dp)) { Trace(name, Color(0xFFA9C3E4)) }
                    Box(Modifier.width(150.dp)) { Trace(80.dp) }
                    Ink("Owned", Modifier.weight(1f))
                    Trace(70.dp)
                }
                Rule()
            }
        }
        // Con le animazioni spente si vede già il link: il cartellino non serve.
        if (clock != null) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).graphicsLayer {
                alpha = clock.phase(.04f, .10f) - clock.phase(.36f, .44f)
                translationX = (40 - 80 * clock.phase(.10f, .36f)).dp.toPx()
            }.background(C.ink, CircleShape).padding(14.dp, 7.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Icon(Icons.BACK, Color.White, size = 18.dp)
            Ink("Se serve, scorri", bold = true, color = Color.White)
        }
    }
}

@Composable
private fun WaitFigure(clock: Clock) = Figure("Il sito conferma la richiesta, poi arriva la notifica di una nuova email") {
    SiteBar()
    Ink(
        "Your request for this collection has been accepted and will be processed.",
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp).fillMaxWidth().background(Color(0xFFF0F3F2), RoundedCornerShape(6.dp)).padding(12.dp, 10.dp), bold = true,
    )
    Notice(Icons.MAIL, "BoardGameGeek", "You have a new GeekMail", clock)
}

@Composable
private fun MailFigure(clock: Clock) = Figure("L'email di BoardGameGeek, con il link dopo You can read it here") {
    Column(Modifier.padding(14.dp, 12.dp), Arrangement.spacedBy(7.dp)) {
        Ink("[BGG] You have a new GeekMail message", bold = true, size = 16.dp)
        Ink("Subject: Collection Export Complete")
        Ink("You can read it here:")
        Target("boardgamegeek.com/geekmail/…", clock)
    }
}

@Composable
private fun FileFigure(clock: Clock) = Figure("Il messaggio Collection Export Complete con il link da toccare, poi l'avviso File scaricato") {
    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp), Arrangement.spacedBy(7.dp)) {
        Ink("Collection Export Complete", bold = true)
        Ink("Your collection export request is complete")
        Target("boardgamegeek.com/geekcollection…", clock)
    }
    Notice(Icons.DONE, "File scaricato", "collection.csv", clock)
}
