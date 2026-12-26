package it.imbusta.app.platform

// Il gemello di platform/Archive.kt: il browser non sa leggere gli zip in un colpo solo, quindi si fa qui.

class BrokenFileException : Exception()

private class Bytes(var data: ByteArray = ByteArray(1024)) {
    var size = 0
    fun add(b: Int) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = b.toByte()
    }
    fun add(all: ByteArray) {
        while (size + all.size > data.size) data = data.copyOf(data.size * 2)
        all.copyInto(data, size)
        size += all.size
    }
    fun int(n: Int, bytes: Int) = repeat(bytes) { add(n ushr (8 * it)) }
    fun done() = data.copyOf(size)
}

private val crcTable = IntArray(256) { n -> (0 until 8).fold(n) { c, _ -> if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 } }

internal fun crc32(bytes: ByteArray): Int = bytes.fold(-1) { c, b -> crcTable[(c xor b.toInt()) and 0xFF] xor (c ushr 8) }.inv()

/** Senza comprimere: sono pochi kB. */
fun zip(files: Map<String, ByteArray>): ByteArray {
    val out = Bytes()
    val index = Bytes()
    files.forEach { (name, bytes) ->
        val title = name.encodeToByteArray()
        val at = out.size
        fun common(to: Bytes) {
            to.int(20, 2); to.int(0x0800, 2); to.int(0, 2); to.int(0, 2); to.int(0x21, 2) // 1 gennaio 1980
            to.int(crc32(bytes), 4); to.int(bytes.size, 4); to.int(bytes.size, 4); to.int(title.size, 2); to.int(0, 2)
        }
        out.int(0x04034B50, 4); common(out); out.add(title); out.add(bytes)
        index.int(0x02014B50, 4); index.int(20, 2); common(index)
        index.int(0, 2); index.int(0, 2); index.int(0, 2); index.int(0, 4); index.int(at, 4); index.add(title)
    }
    val at = out.size
    out.add(index.done())
    out.int(0x06054B50, 4); out.int(0, 4); out.int(files.size, 2); out.int(files.size, 2); out.int(index.size, 4); out.int(at, 4); out.int(0, 2)
    return out.done()
}

/** I file che servono; null se, scompattati, superano [limit]. Si parte dall'indice in fondo, che dice sempre le misure giuste. */
fun unzip(bytes: ByteArray, limit: Int, wanted: (String) -> Boolean): Map<String, ByteArray>? {
    try {
        fun n(at: Int, size: Int) = (0 until size).fold(0) { sum, i -> sum or ((bytes[at + i].toInt() and 0xFF) shl (8 * i)) }
        val end = (bytes.size - 22 downTo maxOf(0, bytes.size - 65_557)).firstOrNull { n(it, 4) == 0x06054B50 } ?: throw BrokenFileException()
        val files = HashMap<String, ByteArray>()
        var at = n(end + 16, 4)
        var total = 0
        repeat(n(end + 10, 2)) {
            if (n(at, 4) != 0x02014B50) throw BrokenFileException()
            val nameSize = n(at + 28, 2)
            val name = bytes.decodeToString(at + 46, at + 46 + nameSize)
            if (wanted(name)) {
                val size = n(at + 24, 4)
                if (size < 0 || size > limit - total) return null
                total += size
                val local = n(at + 42, 4)
                val from = local + 30 + n(local + 26, 2) + n(local + 28, 2)
                val packed = n(at + 20, 4)
                if (packed < 0) throw BrokenFileException()
                val out = when (n(at + 10, 2)) {
                    0 -> bytes.copyOfRange(from, from + packed)
                    8 -> Inflate(bytes, from, from + packed, size).run()
                    else -> throw BrokenFileException()
                }
                if (out.size != size || crc32(out) != n(at + 16, 4)) throw BrokenFileException()
                files[name] = out
            }
            at += 46 + nameSize + n(at + 30, 2) + n(at + 32, 2)
        }
        return files
    } catch (_: IndexOutOfBoundsException) {
        throw BrokenFileException()
    } catch (_: IllegalArgumentException) {
        throw BrokenFileException()
    }
}

/** Scompatta "deflate" (RFC 1951). La misura finale è nota, quindi non può crescere oltre. */
private class Inflate(private val source: ByteArray, private var at: Int, private val end: Int, size: Int) {
    private val out = ByteArray(size)
    private var n = 0
    private var hold = 0
    private var held = 0

    private fun bits(count: Int): Int {
        while (held < count) {
            if (at >= end) throw BrokenFileException()
            hold = hold or ((source[at++].toInt() and 0xFF) shl held)
            held += 8
        }
        val value = hold and ((1 shl count) - 1)
        hold = hold ushr count
        held -= count
        return value
    }

    /** Quanti codici per lunghezza e i simboli in ordine. */
    private class Codes(lengths: IntArray) {
        val counts = IntArray(16)
        val symbols = IntArray(lengths.size)
        init {
            lengths.forEach { counts[it]++ }
            counts[0] = 0
            val next = IntArray(16)
            for (i in 1 until 15) next[i + 1] = next[i] + counts[i]
            lengths.forEachIndexed { symbol, length -> if (length != 0) symbols[next[length]++] = symbol }
        }
    }

    private fun read(codes: Codes): Int {
        var code = 0
        var first = 0
        var index = 0
        for (length in 1..15) {
            code = code or bits(1)
            val count = codes.counts[length]
            if (code - count < first) return codes.symbols[index + (code - first)]
            index += count
            first = (first + count) shl 1
            code = code shl 1
        }
        throw BrokenFileException()
    }

    fun run(): ByteArray {
        do {
            val last = bits(1) == 1
            when (bits(2)) {
                0 -> stored()
                1 -> block(fixedLetters, fixedDistances)
                2 -> dynamic()
                else -> throw BrokenFileException()
            }
        } while (!last)
        if (n != out.size) throw BrokenFileException()
        return out
    }

    private fun stored() {
        hold = 0
        held = 0
        val size = (source[at].toInt() and 0xFF) or ((source[at + 1].toInt() and 0xFF) shl 8)
        at += 4
        if (at + size > end) throw BrokenFileException()
        source.copyInto(out, n, at, at + size)
        at += size
        n += size
    }

    private fun dynamic() {
        val letters = bits(5) + 257
        val distances = bits(5) + 1
        val count = bits(4) + 4
        val lengths = IntArray(19)
        for (i in 0 until count) lengths[ORDER[i]] = bits(3)
        val codes = Codes(lengths)
        val all = IntArray(letters + distances)
        var i = 0
        while (i < all.size) {
            val symbol = read(codes)
            if (symbol < 16) all[i++] = symbol
            else {
                val value = if (symbol == 16) all[i - 1] else 0
                val times = when (symbol) { 16 -> 3 + bits(2); 17 -> 3 + bits(3); else -> 11 + bits(7) }
                repeat(times) { all[i++] = value }
            }
        }
        block(Codes(all.copyOfRange(0, letters)), Codes(all.copyOfRange(letters, all.size)))
    }

    private fun block(letters: Codes, distances: Codes) {
        while (true) {
            val symbol = read(letters)
            if (symbol < 256) out[n++] = symbol.toByte()
            else if (symbol == 256) return
            else {
                val size = SIZES[symbol - 257] + bits(SIZE_BITS[symbol - 257])
                val d = read(distances)
                val back = DISTANCES[d] + bits(DISTANCE_BITS[d])
                if (back > n) throw BrokenFileException()
                repeat(size) { out[n] = out[n - back]; n++ }
            }
        }
    }

    private companion object {
        val ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)
        val SIZES = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        val SIZE_BITS = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
        val DISTANCES = intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
        val DISTANCE_BITS = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
        val fixedLetters = Codes(IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 })
        val fixedDistances = Codes(IntArray(30) { 5 })
    }
}

/** Legge i tag uno dopo l'altro. Le entità definite nel file si ignorano: Excel non ne usa. */
fun parseXml(xml: ByteArray, start: (String, Map<String, String>) -> Unit, chars: (String) -> Unit, end: (String) -> Unit) {
    val text = xml.decodeToString().removePrefix("\uFEFF")
    val open = ArrayList<String>()
    var i = 0
    fun until(mark: String, from: Int) = text.indexOf(mark, from).also { if (it < 0) throw BrokenFileException() }
    while (i < text.length) {
        if (text[i] != '<') {
            val next = text.indexOf('<', i).let { if (it < 0) text.length else it }
            if (open.isNotEmpty()) chars(plain(text.substring(i, next)))
            i = next
        } else if (text.startsWith("<!--", i)) i = until("-->", i) + 3
        else if (text.startsWith("<![CDATA[", i)) {
            val close = until("]]>", i)
            chars(text.substring(i + 9, close))
            i = close + 3
        } else if (text.startsWith("<?", i)) i = until("?>", i) + 2
        else if (text.startsWith("<!", i)) i = until(">", i) + 1
        else if (text.startsWith("</", i)) {
            val close = until(">", i)
            val name = text.substring(i + 2, close).trim()
            if (open.removeLastOrNull() != name) throw BrokenFileException()
            end(name)
            i = close + 1
        } else {
            // Un ">" può stare anche dentro un attributo.
            var close = i + 1
            var quote: Char? = null
            while (true) {
                val c = text.getOrNull(close) ?: throw BrokenFileException()
                if (quote != null) { if (c == quote) quote = null } else if (c == '"' || c == '\'') quote = c else if (c == '>') break
                close++
            }
            val alone = text[close - 1] == '/'
            val inside = text.substring(i + 1, if (alone) close - 1 else close)
            val name = inside.takeWhile { !it.isWhitespace() }
            start(name, attribute.findAll(inside, name.length).associate { it.groupValues[1] to plain(it.groupValues[2] + it.groupValues[3]) })
            if (alone) end(name) else open += name
            i = close + 1
        }
    }
    if (open.isNotEmpty()) throw BrokenFileException()
}

private val attribute = Regex("""([^\s=]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
private val entity = Regex("""&(#x[0-9a-fA-F]+|#\d+|\w+);""")

private fun plain(text: String) = if ('&' !in text) text else entity.replace(text) {
    val name = it.groupValues[1]
    when (name) {
        "amp" -> "&"
        "lt" -> "<"
        "gt" -> ">"
        "quot" -> "\""
        "apos" -> "'"
        else -> {
            val code = if (name.startsWith("#x")) name.drop(2).toIntOrNull(16) else if (name.startsWith("#")) name.drop(1).toIntOrNull() else null
            when {
                code == null || code !in 1..0x10FFFF -> ""
                code < 0x10000 -> code.toChar().toString()
                else -> charArrayOf((0xD800 + (code - 0x10000 shr 10)).toChar(), (0xDC00 + (code - 0x10000 and 0x3FF)).toChar()).concatToString()
            }
        }
    }
}
