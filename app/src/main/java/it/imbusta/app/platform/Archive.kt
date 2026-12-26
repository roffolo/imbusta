package it.imbusta.app.platform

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

// Quello che serve per leggere e scrivere un file Excel.

/** Il file non è uno zip o un XML valido. */
class BrokenFileException : Exception()

fun zip(files: Map<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        files.forEach { (name, bytes) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

/** I file che servono; null se, scompattati, superano [limit]. */
fun unzip(bytes: ByteArray, limit: Int, wanted: (String) -> Boolean): Map<String, ByteArray>? = try {
    val files = HashMap<String, ByteArray>()
    var total = 0
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (!wanted(entry.name)) continue
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = zip.read(buffer)
                if (n < 0) break
                total += n
                if (total > limit) return null
                out.write(buffer, 0, n)
            }
            files[entry.name] = out.toByteArray()
        }
    }
    files
} catch (_: IOException) {
    throw BrokenFileException()
}

/** Gli attributi hanno il nome com'è scritto, anche con il prefisso. */
fun parseXml(xml: ByteArray, start: (String, Map<String, String>) -> Unit, chars: (String) -> Unit, end: (String) -> Unit) {
    val handler = object : DefaultHandler() {
        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) =
            start(qName, (0 until a.length).associate { a.getQName(it) to a.getValue(it) })
        override fun endElement(uri: String?, localName: String?, qName: String) = end(qName)
        override fun characters(ch: CharArray, s: Int, length: Int) = chars(String(ch, s, length))
        // Mai aprire risorse esterne nominate dal file.
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
    }
    try {
        SAXParserFactory.newInstance().newSAXParser().parse(ByteArrayInputStream(xml), handler)
    } catch (_: IOException) {
        throw BrokenFileException()
    } catch (_: SAXException) {
        throw BrokenFileException()
    }
}
