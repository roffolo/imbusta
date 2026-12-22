package it.imbusta.app

import it.imbusta.app.data.*
import org.junit.Assert.*
import org.junit.Test

class TransferTest {
    private val formats = defaultFormats()
    private fun csv(text: String) = Transfer.decode(text.encodeToByteArray(), formats)

    private val table = """
        Formato	Bustine	Stato
        43 x 65	0	🔴 esaurito
        59 x 86	0	🔴 esaurito
        45 x 68	15	🟠 meno di un pack
        70 x 70	30	🟠 meno di un pack
        63,5 x 88 Perfect Size	60	🟠 meno di un pack
        41 x 63	70	🟠 meno di un pack
        70 x 120	80	🟠 meno di un pack
        80 x 120	85	🟠 meno di un pack
        65 x 100	90	🟠 meno di un pack
        61 x 112	95	🟠 meno di un pack
        56 x 87	110	🟢 ok
        59 x 92	150	🟢 ok
        50 x 75	200	🟢 ok
        57,5 x 89	300	🟢 ok
        63,5 x 88	400	🟢 ok
    """.trimIndent()

    @Test fun esportaEReimportaCsvEdExcel() {
        val data = sample().copy(baseThreshold = 120).saveGame(
            Game("g5", "Zombicide; \"Notte\", <a> & perché 🎲", mapOf("41x63" to 3, "80x120" to 1000), 1_796_600_000_000),
        ).setStock(mapOf("70x70" to -40))
        FileKind.entries.forEach { kind ->
            val back = Transfer.decode(Transfer.encode(data, kind), formats).applyTo(AppData(notify = true))
            assertEquals(kind.name, data.formats, back.formats)
            assertEquals(120, back.baseThreshold)
            assertEquals(data.games.map { Triple(it.name, it.needs, it.addedAt) }, back.games.map { Triple(it.name, it.needs, it.addedAt) })
            assertTrue("gli avvisi restano come sul telefono", back.notify)
        }
    }

    @Test fun tabellaSempliceCambiaSoloLeQuantita() {
        val read = csv(table)
        assertEquals(15, read.stock.size)
        assertNull(read.games)
        val after = read.applyTo(sample())
        assertEquals(1785, after.formats.sumOf { it.stock })
        assertEquals(60, after.formats.first { it.title == PERFECT }.stock)
        assertEquals(sample().games, after.games)
        assertEquals(50, after.formats.first { it.id == "70x120" }.threshold)
    }

    @Test fun altreScritture() {
        val expected = mapOf("57_5x89" to 1250, "45x68" to -3)
        listOf(
            "Formato;Sleeves\r\n57,5x89;1.250\r\n45×68;-3\r\n",
            "formato,sleeves\n\"57,5 X 89\",1250\n45x68,−3",
            "sep=;\nFormato;Quantità\n57.5 x 89;1250\n45 x 68;-3\n;\n",
            "57,5 x 89;1250\n45 x 68;-3",
            "Il mio magazzino\n\nFormato;Note;Sleeve\n57,5 x 89;ciao;1250,0\n45 x 68;;-3",
        ).forEach { assertEquals(it, expected, csv(it).stock) }
        val windows = "Formato;Quantità\n45 x 68;7".toByteArray(charset("windows-1252"))
        assertEquals(mapOf("45x68" to 7), Transfer.decode(windows, formats).stock)
        val utf16 = "\uFEFFFormato\tSleeves\n45 x 68\t7".toByteArray(Charsets.UTF_16LE)
        assertEquals(mapOf("45x68" to 7), Transfer.decode(utf16, formats).stock)
    }

    @Test fun dateRiscritteDaExcel() {
        val rome = java.time.ZoneId.of("Europe/Rome")
        val times = listOf("2026-12-09 10:30:00", "09/12/2026 10:30", "46365,4375").map {
            Transfer.decode("Tipo;Nome;Formato;Sleeves;Soglia;Inserito\nGioco;A;45 x 68;5;;$it".encodeToByteArray(), formats, rome).games!![0].addedAt
        }
        assertEquals(1, times.toSet().size)
    }

    @Test fun dueGiochiUgualiRestanoDue() {
        val data = AppData().saveGame(Game("a", "Uno", mapOf("41x63" to 1), 0)).saveGame(Game("b", "Uno", mapOf("41x63" to 2), 0))
        assertEquals(listOf(1, 2), Transfer.decode(Transfer.encode(data, FileKind.CSV), formats).games!!.map { it.total })
    }

    @Test fun erroriChiari() {
        fun error(text: String) = assertThrows(TransferException::class.java) { csv(text) }.message!!
        assertEquals("Il file è vuoto.", error(" \n\n"))
        assertEquals("Non trovo le colonne Formato e Sleeves nel file.", error("ciao;mondo\n1;2"))
        assertEquals("Riga 3: il formato \"44 x 60\" non esiste in Imbusta. Crealo prima in Magazzino.", error("Formato;Sleeves\n45 x 68;1\n44 x 60;2"))
        assertEquals("Riga 2: \"tante\" non è un numero valido per il numero di sleeves.", error("Formato;Sleeves\n45 x 68;tante"))
        assertEquals("Riga 3: il formato 45x68 compare due volte.", error("Formato;Sleeves\n45 x 68;1\n45x68;2"))
        assertTrue(error("Formato;Sleeves\n45 x 68;99999").contains("tra -10000 e 10000"))
        assertTrue(error("Tipo;Nome;Formato;Sleeves\nGioco;;45 x 68;3").contains("nome del gioco"))
        assertTrue(error("{\"version\":1}").contains("JSON"))
        val broken = Transfer.encode(sample(), FileKind.EXCEL).copyOf(300)
        assertThrows(TransferException::class.java) { Transfer.decode(broken, formats) }
    }

    /** File scritti da programmi veri, preparati fuori dall'app se presenti. */
    @Test fun excelDiAltriProgrammi() {
        java.io.File("build/scambio").apply { mkdirs() }.let { dir ->
            java.io.File(dir, "app.xlsx").writeBytes(Transfer.encode(sample(), FileKind.EXCEL))
            java.io.File(dir, "app.csv").writeBytes(Transfer.encode(sample(), FileKind.CSV))
            dir.listFiles { f -> f.name.startsWith("da-") }!!.forEach { f ->
                val read = Transfer.decode(f.readBytes(), formats)
                val back = read.applyTo(AppData())
                // I file preparati prima di un formato nuovo non lo contengono.
                fun AppData.inFile() = formats.filter { it.id in read.formatIds }
                assertTrue(f.name, read.formatIds.size >= 15)
                assertEquals(f.name, sample().inFile(), back.inFile())
                assertEquals(f.name, sample().games.map { it.name to it.needs }, back.games.map { it.name to it.needs })
                println("letto ${f.name}")
            }
        }
    }

    @Test fun formatiCreatiEdEliminatiPassanoAlNuovoCellulare() {
        val mine = sized("mio", 126.0, 88.0, "Tarocchi × 2").copy(stock = 50, brands = listOf(Brand("b", "Mayday", 30)))
        val used = sized("usato", 40.5, 60.0, "").copy(threshold = 20)
        val data = sample().removeFormat("70x70").let { it.copy(formats = it.formats + mine + used) }
            .saveGame(Game("g9", "Arkham", mapOf("mio" to 10, "usato" to 5), 9_000, mapOf("mio" to "b")))
        fun AppData.view() = listOf(customThresholds, formats.map { f -> listOf(f.name, f.stock, f.threshold, f.brands.map { it.name to it.stock }) },
            games.map { g -> g.name to formats.filter { it.id in g.needs }.map { listOf(it.name, g.needs[it.id], g.brandIn(it) != null) } })
        FileKind.entries.forEach { kind ->
            val read = Transfer.decode(Transfer.encode(data, kind), formats)
            assertEquals(2, read.created.size)
            assertEquals(kind.name, data.view(), read.applyTo(AppData()).view())
            assertEquals("sullo stesso telefono non si duplica nulla", data.view(), Transfer.decode(Transfer.encode(data, kind), data.formats).applyTo(data).view())
            val back = read.applyTo(sample())
            assertTrue("un formato con sleeves non sparisce", back.formats.any { it.id == "70x70" })
            assertEquals(back, Backup.decode(Backup.encode(back)))
        }
        val general = data.copy(customThresholds = false)
        assertFalse(Transfer.decode(Transfer.encode(general, FileKind.CSV), formats).applyTo(sample()).customThresholds)
    }

    @Test fun formatiModificatiConMarcheNelFile() {
        val data = branded().editFormat("63_5x88", 64.0, 89.0, "Standard").editFormat("56x87", 56.0, 88.0, "")
            .let { it.copy(formats = it.formats + sized("mio", 88.0, 126.0, "Tarocchi").copy(brands = listOf(Brand("u", "Ultimate Guard", 50, 60)))) }
        fun AppData.view() = formats.map { f -> listOf(f.name, f.stock, f.threshold, f.brands.map { Triple(it.name, it.stock, it.pack) }) }.toSet() to
            games.map { g -> g.name to formats.filter { it.id in g.needs }.map { f -> Triple(f.name, g.needs[f.id], f.brands.firstOrNull { it.id == g.brandIn(f) }?.name) }.toSet() }
        FileKind.entries.forEach { kind ->
            val bytes = Transfer.encode(data, kind)
            assertEquals("$kind su un cellulare nuovo", data.view(), Transfer.decode(bytes, formats).applyTo(AppData()).view())
            assertEquals("$kind sullo stesso", data.view(), Transfer.decode(bytes, data.formats).applyTo(data).view())
        }
        java.io.File("build/scambio").apply { mkdirs() }.resolve("modificati.csv").writeBytes(Transfer.encode(data, FileKind.CSV))
    }

    @Test fun esportazioniDiPrima() {
        val old = Transfer.encode(sample(), FileKind.CSV).decodeToString()
            .replace("Soglia generale;Personalizzata", "Soglia generale;").lines().filter { "92 x 146" !in it }.joinToString("\n")
        val after = csv(old).applyTo(AppData())
        assertEquals("i formati aggiunti dopo restano", 16, after.formats.size)
        assertTrue("con soglie proprie valgono quelle", after.customThresholds)
        fun error(size: String) = assertThrows(TransferException::class.java) { csv("Tipo;Nome;Formato;Sleeves\nMagazzino;;$size;1") }.message!!
        assertEquals("Riga 2: le misure devono essere tra 20 e 300 mm.", error("5 x 88"))
        assertEquals("Riga 2: \"boh\" non è un formato valido.", error("boh"))
    }

    @Test fun marcheNelFile() {
        fun AppData.view() = formats.map { f -> Triple(f.id, f.stock, f.brands.map { it.copy(id = "") }) } to
            games.map { g -> Triple(g.name, g.needs, formats.mapNotNull { f -> f.brands.firstOrNull { it.id == g.brandIn(f) }?.name }) }
        val data = branded().setThreshold("63_5x88", 70)
        FileKind.entries.forEach { kind ->
            val back = Transfer.decode(Transfer.encode(data, kind), formats)
            assertEquals(kind.name, data.view(), back.applyTo(sample().addBrand("41x63", Brand("x", "Vecchia"))).view())
            assertEquals(70, back.applyTo(AppData()).formats.first { it.id == "63_5x88" }.threshold)
        }
        assertFalse("senza marche il file resta quello di sempre", "Marca" in Transfer.encode(sample(), FileKind.CSV).decodeToString())
    }

    @Test fun tabellaConMarcheAggiornaSoloQuelle() {
        val data = branded()
        val read = Transfer.decode("Formato;Sleeves;Marca\n63,5 x 88;200;mayday\n63,5 x 88;30;Ultimate Guard\n45 x 68;5;".encodeToByteArray(), data.formats)
        val after = read.applyTo(data)
        val f = after.formats.first { it.id == "63_5x88" }
        assertEquals(listOf("Mayday" to 200, "Gamegenic" to 240, "Ultimate Guard" to 30), f.brands.map { it.name to it.stock })
        assertEquals(data.games, after.games)
        assertEquals(5, after.formats[2].stock)
        assertEquals(2, read.formatIds.size)
        fun error(text: String) = assertThrows(TransferException::class.java) { csv("Formato;Sleeves;Marca\n$text") }.message!!
        assertTrue(error("45 x 68;1;Mayday\n45 x 68;2;mayday").contains("compare due volte"))
    }
}
