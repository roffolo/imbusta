package it.imbusta.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import it.imbusta.app.AppModel
import it.imbusta.app.BuildConfig
import it.imbusta.app.data.milestone

/** Banner in Impostazioni. Non c'è se l'app è compilata con `-Pdonazioni=false`. */
@Composable
internal fun SupportBanner(openKofi: () -> Unit) {
    if (!BuildConfig.DONATIONS) return
    Panel("Imbusta è gratis. Ti è utile? Offrimi un pack.", null) {
        Btn("Offri un pack su Ko-fi", openKofi, Modifier.fillMaxWidth(), 48.dp, C.yellow, C.ink, icon = Icons.OPEN)
    }
}

/** Il sondaggio, in Impostazioni: c'è sempre, anche dopo aver chiuso l'avviso in dashboard. */
@Composable
internal fun SurveyBanner(openSurvey: () -> Unit) =
    Panel("Dimmi cosa ne pensi", "Bastano circa 4 minuti.", Color.White, C.ink, C.muted, { SurveyCards() }) {
        Btn("Rispondi al sondaggio", openSurvey, Modifier.fillMaxWidth(), 48.dp, icon = Icons.OPEN)
    }

/** Il sondaggio, in dashboard: una volta sola, comunque si risponda. */
@Composable
internal fun SurveyNotice(m: AppModel, openSurvey: () -> Unit) = Card(padding = PaddingValues(16.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.SPEECH, C.felt)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            T("Come ti trovi con Imbusta?", weight = 700)
            T("Un sondaggio di circa 4 minuti mi aiuta a migliorarla.", size = 15, color = C.muted)
        }
    }
    Row(Modifier.padding(top = 14.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
        Btn("Chiudi", m::closeSurvey, Modifier.weight(1f).fillMaxHeight(), 48.dp, Color.White, C.felt, FAINT)
        Btn("Rispondi", openSurvey, Modifier.weight(1.7f).fillMaxHeight(), 48.dp, icon = Icons.OPEN)
    }
}

/** In Collezione, a ogni traguardo: una volta sola, comunque si risponda. */
@Composable
internal fun MilestoneBanner(m: AppModel, openKofi: () -> Unit) {
    if (!BuildConfig.DONATIONS) return
    val reached = m.data.milestone() ?: return
    val cheer = when (reached.step) {
        10 -> "Bel traguardo!"
        25 -> "Niente male!"
        50 -> "Mezzo centinaio!"
        else -> "Che collezione!"
    }
    Panel("${reached.count} giochi imbustati", "$cheer Se Imbusta ti ha aiutato, offrimi un pack.") {
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            Btn("Chiudi", m::closeMilestone, Modifier.weight(1f).fillMaxHeight(), 48.dp, C.felt, Color.White, FAINT)
            Btn("Offri su Ko-fi", { m.closeMilestone(); openKofi() }, Modifier.weight(1.7f).fillMaxHeight(), 48.dp, C.yellow, C.ink, icon = Icons.OPEN)
        }
    }
}

private val FAINT = Color(0xFF8FB8AE)

@Composable
private fun Panel(
    title: String, text: String?, background: Color = C.felt, color: Color = Color.White, textColor: Color = color,
    cards: @Composable () -> Unit = { KofiCards() }, buttons: @Composable () -> Unit,
) = Column(
    Modifier.fillMaxWidth().background(background, RoundedCornerShape(12.dp)).padding(16.dp),
    Arrangement.spacedBy(16.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            T(title, size = 24, weight = 800, width = 85, color = color)
            text?.let { T(it, color = textColor) }
        }
        // Con i caratteri grandi il posto serve al testo.
        if (LocalDensity.current.fontScale < 1.3f) cards()
    }
    buttons()
}

@Composable
private fun KofiCards() = Cards {
    PlayingCard(-9f, C.free) { Meeple(30.dp) }
    PlayingCard(7f, C.yellow) { Symbol(heart) }
}

@Composable
private fun SurveyCards() = Cards {
    PlayingCard(-9f, C.yellow) { Symbol(speech) }
    PlayingCard(7f, C.free) { Meeple(30.dp) }
}

@Composable
private fun Cards(content: @Composable RowScope.() -> Unit) = Row(Modifier.clearAndSetSemantics {}.padding(horizontal = 6.dp, vertical = 4.dp), Arrangement.spacedBy((-14).dp), content = content)

@Composable
private fun PlayingCard(angle: Float, color: Color, content: @Composable () -> Unit) = Box(
    Modifier.graphicsLayer { rotationZ = angle }.size(62.dp, 88.dp).background(Color.White, RoundedCornerShape(8.dp))
        .border(1.5.dp, C.ink, RoundedCornerShape(8.dp)).padding(6.dp)
        .background(color, RoundedCornerShape(4.dp)).border(1.5.dp, C.ink, RoundedCornerShape(4.dp)),
    Alignment.Center,
) { content() }

private val heart = PathParser().parsePathString("M12 20.5C5.5 15.6 3 12.4 3 8.9 3 6.2 5.1 4.2 7.6 4.2c1.8 0 3.4 1 4.4 2.7 1-1.7 2.6-2.7 4.4-2.7C18.9 4.2 21 6.2 21 8.900c0 3.5-2.5 6.7-9 11.6z").toPath()
private val speech = PathParser().parsePathString(Icons.SPEECH).toPath()

@Composable
private fun Symbol(path: Path) = Canvas(Modifier.size(30.dp)) {
    scale(size.width / 24f, Offset.Zero) {
        drawPath(path, Color.White)
        drawPath(path, C.ink, style = Stroke(1.5f, join = StrokeJoin.Round))
    }
}
