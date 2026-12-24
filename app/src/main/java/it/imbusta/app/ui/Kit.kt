package it.imbusta.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.imbusta.app.R
import it.imbusta.app.data.cents
import it.imbusta.app.data.decimals
import kotlinx.coroutines.delay

object C {
    val felt = Color(0xFF0F5C4C)
    val ground = Color(0xFFE9F0ED)
    val ink = Color(0xFF10241F)
    val muted = Color(0xFF41564F)
    val border = Color(0xFF6B8079)
    val line = Color(0xFFDCE6E2)
    val rule = Color(0xFFC5D3CE)
    val track = Color(0xFFD3DFDA)
    val free = Color(0xFF0B8064)
    val yellow = Color(0xFFF5BD2B)
    val notice = Color(0xFFFDF0C9)
    val hatch = Color(0xFFDDA00F)
    val yellowText = Color(0xFFF9CF5C)
    val low = Color(0xFFF79A3E)
    val lowText = Color(0xFFA84A00)
    val missing = Color(0xFFA81C1C)
    val missingArt = Color(0xFF7D1212)
}

private val families = HashMap<Pair<Int, Int>, FontFamily>()

/** Archivo è un font variabile: peso e larghezza si scelgono al volo. */
@OptIn(ExperimentalTextApi::class)
private fun archivo(weight: Int, width: Int) = families.getOrPut(weight to width) {
    FontFamily(
        Font(
            R.font.archivo,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width.toFloat())),
        ),
    )
}

fun type(size: TextUnit, weight: Int = 400, width: Int = 100, color: Color = C.ink, align: TextAlign = TextAlign.Unspecified) =
    TextStyle(
        fontFamily = archivo(weight, width), fontWeight = FontWeight(weight), fontSize = size,
        lineHeight = size * if (size.value >= 24) 1.1f else 1.35f, color = color, textAlign = align,
    )

@Composable
fun T(
    text: String, modifier: Modifier = Modifier, size: Int = 17, weight: Int = 400, width: Int = 100,
    color: Color = C.ink, align: TextAlign = TextAlign.Unspecified, maxLines: Int = Int.MAX_VALUE,
) = Text(text, modifier, style = type(size.sp, weight, width, color, align), maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun Title(text: String, modifier: Modifier = Modifier, color: Color = C.ink) =
    T(text, modifier.semantics { heading() }, size = 34, weight = 800, width = 80, color = color)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, size: Int = 20) =
    T(text, modifier.semantics { heading() }, size = size, weight = 700)

object Icons {
    const val BACK = "M20 12H4M11 5l-7 7 7 7"
    const val SEARCH = "M4 10.5a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0M15.5 15.5L21 21"
    const val CLOSE = "M6 6l12 12M18 6L6 18"
    const val FORWARD = "M4 12h16M13 5l7 7-7 7"
    const val SLEEVE = "M7 10V3h10v7M4 10h5a3 3 0 0 0 6 0h5v11H4z"
    const val TRASH = "M4 7h16M9 7V4h6v3M6 7l1 14h10l1-14M10 11v6M14 11v6"
    const val NEXT = "M9 5l7 7-7 7"
    const val EXPORT = "M12 15V4M7.5 8.5L12 4l4.5 4.5M4 15v5h16v-5"
    const val IMPORT = "M12 4v11M7.5 10.5L12 15l4.5-4.5M4 15v5h16v-5"
    const val DASHBOARD = "M4 4h7v9H4zM13 4h7v5h-7zM13 11h7v9h-7zM4 15h7v5H4z"
    const val STOCK = "M3 4h18v5H3zM5 9v11h14V9M10 13h4"
    const val GAMES = "M8 3h11v15H8zM8 6H5v15h11v-3"
    const val COLLECTION = "M4 4h4v16H4zM8 7h4v13H8zM14.2 7.8l3.6-1 3.4 12.4-3.6 1z"
    const val SETTINGS = "M3 8h11M18 8h3M16 5v6M3 16h3M10 16h11M8 13v6"
    const val INFO = "M2.5 12a9.5 9.5 0 1 0 19 0a9.5 9.5 0 1 0 -19 0M12 11v6M12 7.2v.1"
    const val EDIT = "M4 20h4L19 9l-4-4L4 16zM13 7l4 4"
    const val PLUS = "M12 5v14M5 12h14"
    const val DOWN = "M6 9l6 6 6-6"
    const val UP = "M6 15l6-6 6 6"
    const val RESTORE = "M4 4v6h6M4.6 10a8 8 0 1 1 -.6 4"
    const val MAIL = "M3 6h18v13H3zM3 7l9 7 9-7"
    const val SPEECH = "M4 4.5h16a1.5 1.5 0 0 1 1.5 1.5v9.5a1.5 1.5 0 0 1 -1.5 1.5h-8.5l-5 4v-4h-2.5a1.5 1.5 0 0 1 -1.5 -1.5v-9.5a1.5 1.5 0 0 1 1.5 -1.5z"
    const val OPEN = "M14 4h6v6M20 4l-9 9M18 14v6H4V6h6"
    const val DONE = "M5 11l5 5 9-10M5 20h14"
    const val CHECK = "M5 12.5l4.5 4.5L19 7"
}

@Composable
fun Icon(path: String, color: Color, modifier: Modifier = Modifier, size: Dp = 24.dp, stroke: Float = 2.2f) {
    val parsed = remember(path) { PathParser().parsePathString(path).toPath() }
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(parsed, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun IconButton(path: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = C.ink) =
    Box(
        modifier.size(48.dp).clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) { Icon(path, color) }

@Composable
fun Btn(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp = 52.dp,
    background: Color = C.felt, color: Color = Color.White, outline: Color? = null, size: Int = 17,
    icon: String? = null,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier.heightIn(min = height).clip(shape).background(background)
            .then(if (outline != null) Modifier.border(BorderStroke(1.5.dp, outline), shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            T(text, Modifier.weight(1f, fill = false), size = size, weight = 700, color = color, align = TextAlign.Center)
            icon?.let { Icon(it, color, size = 20.dp) }
        }
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(horizontal = 16.dp), content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).padding(padding), content = content)

@Composable
fun Rule(color: Color = C.line) = Box(Modifier.fillMaxWidth().height(1.dp).background(color))

private val fieldShape = RoundedCornerShape(8.dp)

@Composable
fun TextInput(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    placeholder: String = "", search: Boolean = false,
) {
    BasicTextField(
        value, onChange, modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = type(18.sp), singleLine = true, cursorBrush = SolidColor(C.felt),
        keyboardOptions = KeyboardOptions(imeAction = if (search) ImeAction.Search else ImeAction.Done,
            capitalization = if (search) androidx.compose.ui.text.input.KeyboardCapitalization.None else androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
    ) { inner ->
        Row(
            Modifier.heightIn(min = if (search) 48.dp else 52.dp).clip(fieldShape).background(Color.White)
                .border(1.5.dp, C.border, fieldShape).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (search) Icon(Icons.SEARCH, C.muted, Modifier.padding(end = 10.dp), 22.dp)
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) T(placeholder, color = C.muted, maxLines = 1)
                inner()
            }
            if (search && value.isNotEmpty()) IconButton(Icons.CLOSE, "Cancella la ricerca", { onChange("") }, color = C.muted)
            else Spacer(Modifier.width(12.dp))
        }
    }
}

/** Campo per numeri interi. [emptyAs] è il valore comunicato dal chiamante quando il campo è vuoto. */
@Composable
fun NumberInput(
    value: Int?, onChange: (Int?) -> Unit, label: String, max: Int, modifier: Modifier = Modifier,
    placeholder: String = "0", emptyAs: Int? = null, height: Dp = 50.dp, size: Int = 22,
) {
    var field by remember { mutableStateOf(TextFieldValue(value?.toString() ?: "")) }
    if ((field.text.toIntOrNull() ?: emptyAs) != value) field = TextFieldValue(value?.toString() ?: "")
    var focused by remember { mutableStateOf(false) }
    // Toccando il campo si seleziona tutto: si scrive subito il numero nuovo.
    LaunchedEffect(focused) {
        if (focused) {
            delay(60)
            field = field.copy(selection = TextRange(0, field.text.length))
        }
    }
    BasicTextField(
        field,
        { next ->
            val digits = next.text.filter(Char::isDigit).trimStart('0').ifEmpty { if (next.text.any { it == '0' }) "0" else "" }
            val number = digits.take(7).toIntOrNull()
            if (number == null || number <= max) {
                field = if (digits == next.text) next else TextFieldValue(digits, TextRange(digits.length))
                if ((number ?: emptyAs) != value) onChange(number)
            }
        },
        modifier.onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
        textStyle = type(size.sp, 700, align = TextAlign.Center), singleLine = true, cursorBrush = SolidColor(C.felt),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
    ) { inner ->
        Box(
            Modifier.heightIn(min = height).clip(fieldShape).background(Color.White).border(1.5.dp, C.border, fieldShape).padding(horizontal = 6.dp),
            Alignment.Center,
        ) {
            if (field.text.isEmpty()) T(placeholder, size = size, weight = 500, color = C.border)
            inner()
        }
    }
}

/** Campo per un prezzo in euro. [value] è in centesimi, null = vuoto. */
@Composable
fun PriceInput(value: Int?, onChange: (Int?) -> Unit, label: String, modifier: Modifier = Modifier, placeholder: Int? = null) {
    fun read(text: String) = cents(text)?.takeIf { it > 0 }
    var field by remember { mutableStateOf(TextFieldValue(value?.let(::decimals) ?: "")) }
    if (read(field.text) != value) field = TextFieldValue(value?.let(::decimals) ?: "")
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) {
            delay(60)
            field = field.copy(selection = TextRange(0, field.text.length))
        }
    }
    BasicTextField(
        field,
        { next ->
            val text = next.text.replace('.', ',')
            if (Regex("""(\d{1,3}(,\d{0,2})?)?""").matches(text)) {
                field = next.copy(text = text)
                if (read(text) != value) onChange(read(text))
            }
        },
        modifier.onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
        textStyle = type(19.sp, 700, align = TextAlign.End), singleLine = true, cursorBrush = SolidColor(C.felt),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
    ) { inner ->
        Row(
            Modifier.heightIn(min = 48.dp).clip(fieldShape).background(Color.White).border(1.5.dp, C.border, fieldShape).padding(horizontal = 10.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), Alignment.CenterEnd) {
                if (field.text.isEmpty()) T(placeholder?.let(::decimals) ?: "–", size = 19, weight = 500, color = if (placeholder == null) C.border else C.muted)
                inner()
            }
            T("€", weight = 600, color = C.muted)
        }
    }
}

/** Campo per una misura in millimetri, con al massimo un decimale. */
@Composable
fun SizeInput(value: String, onChange: (String) -> Unit, label: String, wrong: Boolean, modifier: Modifier = Modifier) = BasicTextField(
    value, { next -> next.replace('.', ',').let { if (Regex("""\d{0,3}(,\d?)?""").matches(it)) onChange(it) } },
    modifier.semantics { contentDescription = label },
    textStyle = type(24.sp, 700, align = TextAlign.Center), singleLine = true, cursorBrush = SolidColor(C.felt),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
) { inner ->
    Box(
        Modifier.heightIn(min = 56.dp).clip(fieldShape).background(Color.White)
            .border(1.5.dp, if (wrong) C.missing else C.border, fieldShape).padding(horizontal = 6.dp),
        Alignment.Center,
    ) { inner() }
}

/** Il quadratino di una spunta; il tocco lo gestisce la riga che lo contiene. */
@Composable
fun CheckMark(on: Boolean) {
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.size(26.dp).background(if (on) C.felt else Color.White, shape).border(2.dp, if (on) C.felt else C.border, shape), Alignment.Center) {
        if (on) Icon(Icons.CHECK, Color.White, size = 22.dp, stroke = 3f)
    }
}

/** Dimensione del testo legata alla carta e non alle impostazioni di sistema: la carta è un disegno. */
@Composable
fun Dp.fixedSp(): TextUnit = with(LocalDensity.current) { this@fixedSp.toSp() }
