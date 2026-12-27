package it.imbusta.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.imbusta.app.data.FormatStatus
import it.imbusta.app.data.Level
import it.imbusta.app.it

private val meeple = PathParser().parsePathString(
    "M12 2a3.6 3.6 0 0 0-3.4 4.8C6.2 7.6 2 9.6 2 11.8c0 1.4 1.6 1.9 5.2 1.7C6.6 16 4.2 19 4.2 20.6c0 .9.5 1.4 1.4 1.4h4c.9 0 1.2-.6 2.4-3.6 1.2 3 1.5 3.6 2.4 3.6h4c.9 0 1.4-.5 1.4-1.4 0-1.6-2.4-4.6-3-7.1 3.6.2 5.2-.3 5.2-1.7 0-2.2-4.2-4.2-6.6-5A3.6 3.6 0 0 0 12 2z",
).toPath()

fun Level.textColor() = when (this) {
    Level.OK -> C.felt
    Level.LOW -> C.lowText
    else -> C.missing
}

fun DrawScope.hatch(top: Float) = clipRect(top = top) {
    drawRect(C.yellow)
    val step = 11.3.dp.toPx()
    var x = -size.height
    while (x < size.width + size.height) {
        drawLine(C.hatch, Offset(x, size.height), Offset(x + size.height, 0f), 3.dp.toPx())
        x += step
    }
}

@Composable
fun Meeple(size: Dp) = Canvas(Modifier.size(size)) {
    scale(this.size.width / 24f, Offset.Zero) {
        drawPath(meeple, Color.White, style = Fill)
        drawPath(meeple, C.ink, style = Stroke(1.4f, join = StrokeJoin.Round))
    }
}

/** La finestra illustrata: verde = libere, a strisce = riservate, solo contorno = niente in casa. */
@Composable
private fun Art(s: FormatStatus, meepleSize: Dp, line: Dp, radius: Dp, modifier: Modifier) {
    val bare = s.stock <= 0 && !s.unused
    val shape = RoundedCornerShape(radius)
    Canvas(modifier.clip(shape).border(line, C.ink, shape)) {
        when {
            s.unused -> drawRect(C.track)
            !bare -> {
                drawRect(C.free)
                if (s.reservedShare > 0) hatch(size.height * (1 - s.reservedShare))
            }
            else -> drawRect(C.missingArt)
        }
        val px = meepleSize.toPx()
        translate((size.width - px) / 2, (size.height - px) / 2) {
            scale(px / 24f, Offset.Zero) {
                val stroke = Stroke(1.6f, join = StrokeJoin.Round)
                if (!bare) drawPath(meeple, Color.White, style = Fill)
                drawPath(meeple, if (!bare) C.ink else Color(0xFFF2B8B2), style = stroke)
            }
        }
    }
}

private fun FormatStatus.background() = when (level) {
    Level.OK -> Color.White
    Level.LOW -> C.low
    Level.EMPTY, Level.MISSING -> C.missing
}

/** Bordo tratteggiato: bianco sulla carta rossa quando è finito tutto, rosso quando è finita solo una marca. */
private fun FormatStatus.dash() = when {
    level == Level.EMPTY -> Color.White
    partlyOut -> C.missing
    else -> null
}

fun Modifier.dashed(color: Color?, radius: Dp, width: Dp) = if (color == null) this else drawWithContent {
    drawContent()
    val w = width.toPx()
    drawRoundRect(
        color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(radius.toPx()),
        Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 3, w * 2))),
    )
}

@Composable
fun BuyBadge(packs: Int, modifier: Modifier = Modifier, small: Boolean = false) {
    val height = if (small) 18.dp else 24.dp
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier.then(if (small) Modifier else Modifier.shadow(2.dp, shape)).background(C.yellow, shape)
            .height(height).widthIn(min = height).padding(horizontal = 5.dp),
        Alignment.Center,
    ) {
        val sp = (if (small) 13.dp else 15.dp).fixedSp()
        Text("+$packs", style = type(sp, 800, 85).copy(lineHeight = sp), maxLines = 1)
    }
}

/** La carta da gioco: misura, illustrazione, [count] sleeves. Tutto scala con la larghezza. */
@Composable
fun SleeveCard(s: FormatStatus, width: Dp, modifier: Modifier = Modifier, big: Boolean = false, count: Int = s.free) {
    val k = width / 63.dp
    val radius = if (big) 12.dp else 7.dp
    val shape = RoundedCornerShape(radius)
    val fg = if (s.free < 1 && !s.unused) Color.White else C.ink
    Box(modifier) {
        Column(
            Modifier.size(width, width * 88 / 63).shadow(3.dp, shape).background(s.background(), shape)
                .dashed(s.dash(), radius, if (s.partlyOut) 3.dp else 2.dp).padding(4.dp * k),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val title = (if (big) 24.dp else 13.dp * k).fixedSp()
            Text(s.label, style = type(title, 700, 75, fg).copy(lineHeight = title * 1.25f), maxLines = 1, softWrap = false)
            Art(s, if (big) 58.dp else 24.dp * k, if (big) 2.dp else 1.5.dp, if (big) 6.dp else 3.dp, Modifier.fillMaxWidth().weight(1f))
            val number = count.it()
            // Con cifre lunghe ("−1.250") il numero si stringe per restare nella carta.
            val base = if (big) 44.dp else 23.dp * k
            val sp = (if (number.length > 5) base * 5 / number.length else base).fixedSp()
            Text(number, style = type(sp, 800, 75, fg, TextAlign.Center).copy(lineHeight = base.fixedSp() * 1.05f), maxLines = 1, softWrap = false)
        }
        if (s.packsToBuy > 0) {
            BuyBadge(s.packsToBuy, Modifier.align(Alignment.TopEnd).offset(if (big) 7.dp else 8.dp, if (big) (-7).dp else 29.dp * k))
        }
    }
}

/** Il formato in proporzione, con una 63,5 × 88 tratteggiata per confronto. Senza misure resta solo quella. */
@Composable
fun SizePreview(size: Pair<Double, Double>?) = Canvas(Modifier.size(132.dp, 164.dp)) {
    val (w, h) = size ?: (0.0 to 0.0)
    val k = minOf(1.3, 164 / maxOf(h, 88.0), 132 / maxOf(w, 63.5)).toFloat().dp.toPx()
    fun box(w: Double, h: Double) = Size(w.toFloat() * k, h.toFloat() * k)
    if (size != null) {
        val box = box(w, h)
        val at = Offset(0f, this.size.height - box.height)
        val corner = CornerRadius(6.dp.toPx())
        drawRoundRect(C.free, at, box, corner)
        drawRoundRect(C.ink, at, box, corner, Stroke(1.5.dp.toPx()))
        val px = minOf(box.width, box.height) * .55f
        translate(at.x + (box.width - px) / 2, at.y + (box.height - px) / 2) {
            scale(px / 24f, Offset.Zero) {
                drawPath(meeple, Color.White, style = Fill)
                drawPath(meeple, C.ink, style = Stroke(1.6f, join = StrokeJoin.Round))
            }
        }
    }
    val ref = box(63.5, 88.0)
    val line = 2.dp.toPx()
    val inside = size != null && w >= 63.5 && h >= 88
    drawRoundRect(
        if (inside) Color.White else C.border, Offset(line / 2, this.size.height - ref.height + line / 2),
        Size(ref.width - line, ref.height - line), CornerRadius(5.dp.toPx()),
        Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(line * 3, line * 2))),
    )
}

@Composable
fun MiniCard(s: FormatStatus) = Box {
    val shape = RoundedCornerShape(5.dp)
    val dark = s.free < 1 && !s.unused
    Box(
        Modifier.size(38.dp, 53.dp).background(if (dark) s.background() else Color.White, shape)
            .then(if (s.dash() != null) Modifier.dashed(s.dash(), 5.dp, if (s.partlyOut) 2.dp else 1.dp) else Modifier.border(1.dp, if (dark) C.missing else C.border, shape))
            .padding(4.dp),
    ) { Art(s, 18.dp, 1.dp, 3.dp, Modifier.fillMaxSize()) }
    if (s.packsToBuy > 0) BuyBadge(s.packsToBuy, Modifier.align(Alignment.TopEnd).offset(7.dp, (-7).dp))
}

/** Carta della legenda: come le altre, senza misura. */
@Composable
fun LegendCard(s: FormatStatus) {
    val shape = RoundedCornerShape(6.dp)
    Column(
        Modifier.size(46.dp, 62.dp).background(s.background(), shape)
            .then(if (s.level == Level.OK && s.dash() == null) Modifier.border(1.dp, C.border, shape) else Modifier)
            .dashed(s.dash(), 6.dp, 2.dp).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Art(s, 18.dp, 1.dp, 3.dp, Modifier.fillMaxWidth().weight(1f))
        val sp = 16.dp.fixedSp()
        Text(s.free.it(), style = type(sp, 800, 75, if (s.free < 1 && !s.unused) Color.White else C.ink, TextAlign.Center).copy(lineHeight = sp * 1.1f), maxLines = 1, softWrap = false)
    }
}
