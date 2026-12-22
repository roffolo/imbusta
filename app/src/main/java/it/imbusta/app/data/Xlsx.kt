package it.imbusta.app.data

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory

/** Il minimo di .xlsx che serve per delle tabelle: fogli, testo e numeri. */
internal object Xlsx {
    private const val MAX_UNZIPPED = 20_000_000
    private const val MAX_COLUMNS = 200
    private const val NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val HEAD = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""

    class Sheet(val name: String, val widths: List<Int>, val rows: List<List<Any?>>)

    fun write(sheets: List<Sheet>): ByteArray {
        fun xml(sheet: Sheet) = buildString {
            append(HEAD, """<worksheet xmlns="$NS"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
            append("<cols>")
            sheet.widths.forEachIndexed { i, w -> append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }
            append("</cols><sheetData>")
            sheet.rows.forEachIndexed { r, row ->
                append("""<row r="${r + 1}">""")
                row.forEachIndexed { c, value ->
                    val ref = "${'A' + c}${r + 1}"
                    val style = if (r == 0) """ s="1"""" else ""
                    when (value) {
                        null -> {}
                        is Number -> append("""<c r="$ref"$style><v>$value</v></c>""")
                        else -> append("""<c r="$ref"$style t="inlineStr"><is><t xml:space="preserve">${escape(value.toString())}</t></is></c>""")
                    }
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        fun each(text: (Int) -> String) = (1..sheets.size).joinToString("", transform = text)
        val files = linkedMapOf(
            "[Content_Types].xml" to """$HEAD<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>${each { """<Override PartName="/xl/worksheets/sheet$it.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" }}<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""",
            "_rels/.rels" to """$HEAD<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="$REL/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            "xl/workbook.xml" to """$HEAD<workbook xmlns="$NS" xmlns:r="$REL"><sheets>${each { """<sheet name="${escape(sheets[it - 1].name)}" sheetId="$it" r:id="rId$it"/>""" }}</sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """$HEAD<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${each { """<Relationship Id="rId$it" Type="$REL/worksheet" Target="worksheets/sheet$it.xml"/>""" }}<Relationship Id="rId${sheets.size + 1}" Type="$REL/styles" Target="styles.xml"/></Relationships>""",
            "xl/styles.xml" to """$HEAD<styleSheet xmlns="$NS"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""",
        ) + sheets.mapIndexed { i, sheet -> "xl/worksheets/sheet${i + 1}.xml" to xml(sheet) }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.encodeToByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun escape(text: String) = text.filter { it >= ' ' || it == '\t' || it == '\n' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Tutti i fogli, nell'ordine in cui li mostra Excel. */
    fun read(bytes: ByteArray): List<List<List<String>>> = try {
        val files = unzip(bytes)
        val shared = files["xl/sharedStrings.xml"]?.let(::sharedStrings) ?: emptyList()
        val sheets = sheetPaths(files).mapNotNull(files::get)
        if (sheets.isEmpty()) throw TransferException("Questo file Excel non contiene fogli leggibili.")
        sheets.map { cells(it, shared) }
    } catch (_: IOException) {
        throw TransferException("Il file Excel è danneggiato.")
    } catch (_: SAXException) {
        throw TransferException("Il file Excel è danneggiato.")
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val files = HashMap<String, ByteArray>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.name.startsWith("xl/") || !(entry.name.endsWith(".xml") || entry.name.endsWith(".rels"))) continue
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_UNZIPPED) throw TransferException("Il file Excel è troppo grande.")
                    out.write(buffer, 0, n)
                }
                files[entry.name] = out.toByteArray()
            }
        }
        return files
    }

    /** I nomi dei file possono non seguire l'ordine dei fogli. */
    private fun sheetPaths(files: Map<String, ByteArray>): List<String> {
        val ids = ArrayList<String>()
        files["xl/workbook.xml"]?.let { parse(it, start = { name, a -> if (name == "sheet") a.local("id")?.let(ids::add) }) }
        val targets = HashMap<String, String>()
        files["xl/_rels/workbook.xml.rels"]?.let {
            parse(it, start = { name, a -> if (name == "Relationship") targets[a.getValue("Id") ?: ""] = a.getValue("Target") ?: "" })
        }
        return ids.mapNotNull(targets::get).map { if (it.startsWith("/")) it.drop(1) else "xl/$it" }.ifEmpty { listOf("xl/worksheets/sheet1.xml") }
    }

    private fun sharedStrings(xml: ByteArray): List<String> {
        val all = ArrayList<String>()
        val text = StringBuilder()
        var inText = false
        var phonetic = false
        parse(
            xml,
            start = { name, _ ->
                when (name) {
                    "si" -> text.clear()
                    "rPh" -> phonetic = true
                    "t" -> inText = !phonetic
                }
            },
            chars = { if (inText) text.append(it) },
            end = { name ->
                when (name) {
                    "t" -> inText = false
                    "rPh" -> phonetic = false
                    "si" -> all += text.toString()
                }
            },
        )
        return all
    }

    private fun cells(xml: ByteArray, shared: List<String>): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        var column = 0
        var type = ""
        val text = StringBuilder()
        var reading = false
        parse(
            xml,
            start = { name, a ->
                when (name) {
                    "row" -> {
                        // Le righe vuote possono mancare: si rimettono, così i numeri di riga degli errori tornano.
                        val number = a.getValue("r")?.toIntOrNull() ?: (rows.size + 1)
                        while (rows.size < minOf(number - 1, 10_000)) rows += emptyList<String>()
                        row = ArrayList()
                        column = 0
                    }
                    "c" -> {
                        a.getValue("r")?.let { ref ->
                            column = ref.takeWhile(Char::isLetter).fold(0) { n, c -> if (n > MAX_COLUMNS) n else n * 26 + (c.uppercaseChar() - 'A' + 1) } - 1
                        }
                        type = a.getValue("t") ?: "n"
                        text.clear()
                    }
                    "v", "t" -> reading = true
                }
            },
            chars = { if (reading) text.append(it) },
            end = { name ->
                when (name) {
                    "v", "t" -> reading = false
                    "c" -> {
                        if (column in 0 until MAX_COLUMNS) {
                            while (row.size <= column) row += ""
                            val value = text.toString()
                            row[column] = when (type) {
                                "s" -> value.toIntOrNull()?.let(shared::getOrNull) ?: ""
                                "n" -> value.removeSuffix(".0")
                                else -> value
                            }
                        }
                        column++
                    }
                    "row" -> rows += row
                }
            },
        )
        return rows
    }

    private fun Attributes.local(name: String): String? =
        (0 until length).firstOrNull { getQName(it).substringAfter(':') == name && ':' in getQName(it) }?.let(::getValue)

    private fun parse(xml: ByteArray, start: (String, Attributes) -> Unit = { _, _ -> }, chars: (String) -> Unit = {}, end: (String) -> Unit = {}) {
        val handler = object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) = start(qName.substringAfter(':'), a)
            override fun endElement(uri: String?, localName: String?, qName: String) = end(qName.substringAfter(':'))
            override fun characters(ch: CharArray, s: Int, length: Int) = chars(String(ch, s, length))
            // Mai aprire risorse esterne nominate dal file.
            override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
        }
        SAXParserFactory.newInstance().newSAXParser().parse(ByteArrayInputStream(xml), handler)
    }
}
