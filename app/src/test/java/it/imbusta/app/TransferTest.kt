package it.imbusta.app

import it.imbusta.app.data.*
import org.junit.Assert.*
import org.junit.Test

class TransferTest {
    private val formats = defaultFormats()
    private fun csv(text: String) = Transfer.decode(text.encodeToByteArray(), formats).data!!
    private fun options(text: String) = Transfer.decode("Opzione;Formato;Valore\n$text".encodeToByteArray(), formats).options!!

    /** Come passare da un cellulare all'altro: tutti i file esportati, scelti insieme. */
    private fun move(data: AppData, kind: FileKind, known: List<SleeveFormat> = formats) =
        Transfer.encode(data, kind).values.map { Transfer.decode(it, known) }.reduce(Incoming::plus)

    private fun dataCsv(data: AppData) = Transfer.encode(data, FileKind.CSV).getValue(Part.DATA).decodeToString()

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
            val back = move(data, kind).applyTo(AppData(notify = true, buyAtZero = false))
            assertEquals(kind.name, data.formats, back.formats)
            assertEquals(120, back.baseThreshold)
            assertEquals(data.games.map { Triple(it.name, it.needs, it.addedAt) }, back.games.map { Triple(it.name, it.needs, it.addedAt) })
            assertEquals(listOf(true, true, false), listOf(back.customThresholds, back.buyAtZero, back.notify))
        }
    }

    @Test fun tabellaSempliceCambiaSoloLeQuantita() {
        val read = csv(table)
        assertEquals(15, read.stock.size)
        assertNull(read.games)
        val after = read.applyTo(sample())
        assertEquals(1985, after.formats.sumOf { it.stock })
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
        assertEquals(mapOf("45x68" to 7), Transfer.decode(windows, formats).data!!.stock)
        val utf16 = "\uFEFFFormato\tSleeves\n45 x 68\t7".toByteArray(Charsets.UTF_16LE)
        assertEquals(mapOf("45x68" to 7), Transfer.decode(utf16, formats).data!!.stock)
    }

    @Test fun dateRiscritteDaExcel() {
        val rome = java.time.ZoneId.of("Europe/Rome")
        val times = listOf("2026-12-09 10:30:00", "09/12/2026 10:30", "46365,4375").map {
            Transfer.decode("Tipo;Nome;Formato;Sleeves;Soglia;Inserito\nGioco;A;45 x 68;5;;$it".encodeToByteArray(), formats, rome).data!!.games!![0].addedAt
        }
        assertEquals(1, times.toSet().size)
    }

    @Test fun dueGiochiUgualiRestanoDue() {
        val data = AppData().saveGame(Game("a", "Uno", mapOf("41x63" to 1), 0)).saveGame(Game("b", "Uno", mapOf("41x63" to 2), 0))
        assertEquals(listOf(1, 2), move(data, FileKind.CSV).data!!.games!!.map { it.total })
    }

    @Test fun erroriChiari() {
        fun error(text: String) = assertThrows(TransferException::class.java) { csv(text) }.message!!
        assertEquals("Il file è vuoto.", error(" \n\n"))
        assertEquals("Non trovo le colonne Formato e Sleeves nel file.", error("ciao;mondo\n1;2"))
        assertEquals("Riga 3: \"boh\" non è un formato valido.", error("Formato;Sleeves\n45 x 68;1\nboh;2"))
        assertEquals("Riga 3: le misure devono essere tra 20 e 300 mm.", error("Formato;Sleeves\n45 x 68;1\n5 x 60;2"))
        assertEquals("Riga 3: il formato 60x44 compare due volte.", error("Formato;Sleeves\n44 x 60;1\n60x44;2"))
        assertEquals("Riga 2: \"tante\" non è un numero valido per il numero di sleeves.", error("Formato;Sleeves\n45 x 68;tante"))
        assertEquals("Riga 3: il formato 45x68 compare due volte.", error("Formato;Sleeves\n45 x 68;1\n45x68;2"))
        assertTrue(error("Formato;Sleeves\n45 x 68;99999").contains("tra -10000 e 10000"))
        assertTrue(error("Tipo;Nome;Formato;Sleeves\nGioco;;45 x 68;3").contains("nome del gioco"))
        assertTrue(error("{\"version\":1}").contains("JSON"))
        val broken = Transfer.encode(sample(), FileKind.EXCEL).values.single().copyOf(300)
        assertThrows(TransferException::class.java) { Transfer.decode(broken, formats) }
    }

    /** File scritti da programmi veri, preparati fuori dall'app se presenti. */
    @Test fun excelDiAltriProgrammi() {
        java.io.File("build/scambio").apply { mkdirs() }.let { dir ->
            java.io.File(dir, "app.xlsx").writeBytes(Transfer.encode(sample(), FileKind.EXCEL).values.single())
            Transfer.encode(sample(), FileKind.CSV).forEach { (part, bytes) -> java.io.File(dir, "app-${part.label}.csv").writeBytes(bytes) }
            dir.listFiles { f -> f.name.startsWith("da-") }!!.forEach { f ->
                val read = Transfer.decode(f.readBytes(), formats).data!!
                val back = read.applyTo(AppData()).markOwned()
                // I file preparati prima di un formato nuovo non lo contengono.
                fun AppData.inFile() = formats.filter { it.id in read.formatIds }
                assertTrue(f.name, read.formatIds.size >= 15)
                assertEquals(f.name, sample().inFile(), back.inFile())
                assertEquals(f.name, sample().games.map { it.name to it.needs }, back.games.map { it.name to it.needs })
                println("letto ${f.name}")
            }
        }
    }

    @Test fun tabellaAManoCreaIFormatiCheMancano() {
        listOf(
            "Formato;Sleeves\n60 x 90;80\n45 x 68;12\n126 x 88 Tarocchi;30",
            "60 x 90;80\n45 x 68;12\n126 x 88 Tarocchi;30",
        ).forEach { text ->
            val read = csv(text)
            assertEquals(listOf("60 × 90", "88 × 126 Tarocchi"), read.created.map { it.name })
            val before = sample()
            val after = read.applyTo(before)
            assertEquals(before.formats.size + 2, after.formats.size)
            assertEquals(listOf(80, 12, 30), listOf("60 × 90", "45 × 68", "88 × 126 Tarocchi").map { n -> after.formats.first { it.name == n }.stock })
            assertEquals("giochi e altri formati restano", before.games to 100, after.games to after.formats.first { it.id == "70x70" }.stock)
            // Importando di nuovo lo stesso file i formati ci sono già.
            val again = Transfer.decode(text.encodeToByteArray(), after.formats).data!!
            assertEquals(emptyList<SleeveFormat>(), again.created)
            assertEquals(after.formats, again.applyTo(after).formats)
        }
        val brand = csv("Formato;Sleeves;Marca\n60 x 90;40;Mayday").applyTo(AppData()).formats.first { it.name == "60 × 90" }
        assertEquals(listOf("Mayday" to 40), brand.brands.map { it.name to it.stock })
        // Un formato di base eliminato torna con il suo id.
        val removed = AppData().removeFormat("70x70")
        assertEquals("70x70", Transfer.decode("70 x 70;5".encodeToByteArray(), removed.formats).data!!.created.single().id)
    }

    @Test fun formatiCreatiEdEliminatiPassanoAlNuovoCellulare() {
        val mine = sized("mio", 126.0, 88.0, "Tarocchi × 2").copy(stock = 50, brands = listOf(Brand("b", "Mayday", 30)))
        val used = sized("usato", 40.5, 60.0, "").copy(threshold = 20)
        val data = sample().removeFormat("70x70").let { it.copy(formats = it.formats + mine + used) }
            .saveGame(Game("g9", "Arkham", mapOf("mio" to 10, "usato" to 5), 9_000, mapOf("mio" to "b")))
        fun AppData.view() = listOf(customThresholds, formats.map { f -> listOf(f.name, f.stock, f.threshold, f.brands.map { it.name to it.stock }) },
            games.map { g -> g.name to formats.filter { it.id in g.needs }.map { listOf(it.name, g.needs[it.id], g.brandIn(it) != null) } })
        FileKind.entries.forEach { kind ->
            val read = move(data, kind)
            assertEquals(2, read.data!!.created.size)
            assertEquals(kind.name, data.view(), read.applyTo(AppData()).view())
            assertEquals("sullo stesso telefono non si duplica nulla", data.view(), move(data, kind, data.formats).applyTo(data).view())
            val back = read.applyTo(sample())
            assertTrue("un formato con sleeves non sparisce", back.formats.any { it.id == "70x70" })
            assertEquals(back.copy(formats = back.formats.bySize()), Backup.decode(Backup.encode(back)))
        }
        val general = data.copy(customThresholds = false)
        assertFalse(move(general, FileKind.CSV).applyTo(sample()).customThresholds)
    }

    @Test fun formatiModificatiConMarcheNelFile() {
        val data = branded().editFormat("63_5x88", 64.0, 89.0, "Standard", 60).editFormat("56x87", 56.0, 88.0, "", 100)
            .let { it.copy(formats = it.formats + sized("mio", 88.0, 126.0, "Tarocchi").copy(brands = listOf(Brand("u", "Ultimate Guard", 50, 60)))) }
        fun AppData.view() = formats.map { f -> listOf(f.name, f.stock, f.pack, f.threshold, f.brands.map { Triple(it.name, it.stock, it.pack) }) }.toSet() to
            games.map { g -> g.name to formats.filter { it.id in g.needs }.map { f -> Triple(f.name, g.needs[f.id], f.brands.firstOrNull { it.id == g.brandIn(f) }?.name) }.toSet() }
        FileKind.entries.forEach { kind ->
            assertEquals("$kind su un cellulare nuovo", data.view(), move(data, kind).applyTo(AppData()).view())
            assertEquals("$kind sullo stesso", data.view(), move(data, kind, data.formats).applyTo(data).view())
        }
    }

    @Test fun esportazioniDiPrima() {
        // Un file vero della 1.4.4: soglie e tipo di soglia stanno insieme al magazzino.
        val text = javaClass.getResource("/esportazione-1.4.4.csv")!!.readText()
        val read = Transfer.decode(text.encodeToByteArray(), formats)
        assertNull(read.options)
        assertFalse("le soglie ci sono già", read.lacksOptions)
        val after = read.applyTo(AppData(buyAtZero = false))
        assertEquals("quelli del file più i due arrivati dopo", 19, after.formats.size)
        assertTrue(after.customThresholds)
        assertFalse(after.buyAtZero)
        assertEquals(50, after.formats.first { it.name == "70 × 120" }.threshold)
        assertEquals(listOf("Mayday" to 180, "Gamegenic" to 240), after.formats.first { it.name == "64 × 89 Standard" }.brands.map { it.name to it.stock })
        // Prima della 1.4.4 il tipo di soglia non c'era e i formati non si eliminavano.
        val older = text.replace("Soglia generale;Personalizzata", "Soglia generale;").lines().filter { "92 x 146" !in it }.joinToString("\n")
        val restored = csv(older).applyTo(AppData())
        assertTrue("i formati aggiunti dopo restano", restored.formats.any { it.id == "92x146" })
        assertTrue("con soglie proprie valgono quelle", restored.customThresholds)
        fun error(size: String) = assertThrows(TransferException::class.java) { csv("Tipo;Nome;Formato;Sleeves\nMagazzino;;$size;1") }.message!!
        assertEquals("Riga 2: le misure devono essere tra 20 e 300 mm.", error("5 x 88"))
        assertEquals("Riga 2: \"boh\" non è un formato valido.", error("boh"))
    }

    @Test fun marcheNelFile() {
        fun AppData.view() = formats.map { f -> Triple(f.id, f.stock, f.brands.map { it.copy(id = "") }) } to
            games.map { g -> Triple(g.name, g.needs, formats.mapNotNull { f -> f.brands.firstOrNull { it.id == g.brandIn(f) }?.name }) }
        val data = branded().setThreshold("63_5x88", 70)
        FileKind.entries.forEach { kind ->
            val back = move(data, kind)
            assertEquals(kind.name, data.view(), back.applyTo(sample().addBrand("41x63", Brand("x", "Vecchia"))).view())
            assertEquals(70, back.applyTo(AppData()).formats.first { it.id == "63_5x88" }.threshold)
        }
        assertFalse("senza marche il file resta quello di sempre", "Marca" in dataCsv(sample()))
    }

    @Test fun tabellaConMarcheAggiornaSoloQuelle() {
        val data = branded()
        val read = Transfer.decode("Formato;Sleeves;Marca\n63,5 x 88;200;mayday\n63,5 x 88;30;Ultimate Guard\n45 x 68;5;".encodeToByteArray(), data.formats).data!!
        val after = read.applyTo(data)
        val f = after.formats.first { it.id == "63_5x88" }
        assertEquals(listOf("Mayday" to 200, "Gamegenic" to 240, "Ultimate Guard" to 30), f.brands.map { it.name to it.stock })
        assertEquals(data.games, after.games)
        assertEquals(5, after.formats[2].stock)
        assertEquals(2, read.formatIds.size)
        fun error(text: String) = assertThrows(TransferException::class.java) { csv("Formato;Sleeves;Marca\n$text") }.message!!
        assertTrue(error("45 x 68;1;Mayday\n45 x 68;2;mayday").contains("compare due volte"))
    }

    @Test fun misuraDelPackNelFile() {
        val data = sample().editFormat("45x68", 45.0, 68.0, "", 30)
        fun packs(d: AppData) = d.formats.filter { it.pack != PACK }.associate { it.id to it.pack }
        val other = sample().editFormat("41x63", 41.0, 63.0, "", 55)
        FileKind.entries.forEach { assertEquals("sostituisce anche i pack", mapOf("45x68" to 30), packs(move(data, it).applyTo(other))) }
        assertFalse("con tutti i pack da 100 il file resta quello di sempre", "pack" in dataCsv(sample()))
        assertEquals("una tabella scritta a mano non lo cambia", mapOf("41x63" to 55), packs(csv("Formato;Sleeves\n41 x 63;5").applyTo(other)))
        assertEquals(mapOf("41x63" to 60), packs(csv("Formato;Sleeves;Sleeves per pack\n41 x 63;5;60").applyTo(other)))
        assertTrue(assertThrows(TransferException::class.java) { csv("Formato;Sleeves;Sleeves per pack\n41 x 63;5;0") }.message!!.contains("tra 1 e 1000"))
    }

    @Test fun formatiDiBaseArrivatiDopo() {
        fun ids(d: AppData) = d.formats.map { it.id }.toSet()
        val before = sample().copy(formats = sample().formats.filter { it.id !in laterFormats })
        // Un file della 1.4.5 non li nomina: non vuol dire che erano stati eliminati.
        val old = dataCsv(before).lines().filter { "Eliminato" !in it }.joinToString("\n")
        assertEquals(ids(AppData()), ids(csv(old).applyTo(AppData())))
        // Uno eliminato con questa versione invece sparisce anche sul nuovo cellulare.
        val data = sample().removeFormat("54x80").removeFormat("70x70")
        FileKind.entries.forEach { kind ->
            assertEquals(ids(AppData()) - setOf("54x80", "70x70"), ids(move(data, kind).applyTo(AppData())))
        }
        assertFalse("Eliminato" in dataCsv(sample()))
    }

    @Test fun opzioniInUnFileAParte() {
        val data = sample().copy(baseThreshold = 120, buyAtZero = false, notify = true, swipe = false)
        val files = Transfer.encode(data, FileKind.CSV)
        assertEquals(listOf("imbusta-2026-12-22.csv", "imbusta-opzioni-2026-12-22.csv"), files.keys.map { it.fileName(FileKind.CSV, "2026-12-22") })
        assertFalse("oglia" in dataCsv(data))
        assertEquals(
            "\uFEFFOpzione;Formato;Valore\r\nSoglia;;Personalizzata\r\nSoglia generale;;120\r\nSoglia per formato;70 x 120;50\r\n" +
                "Tieni sempre una scorta;;No\r\nAvvisami sul telefono;;Sì\r\nSwipe sui giochi;;No\r\nRicordami di esportare;;Ogni mese\r\nCalcola il costo dei giochi;;No\r\nPrezzo dei pack;;Personalizzato\r\nFormati mai usati;;Rossi\r\n", files.getValue(Part.OPTIONS).decodeToString(),
        )
        val mine = AppData().setThreshold("41x63", 7).setStock(mapOf("41x63" to 9))
        // Solo le opzioni: il magazzino non si tocca.
        val onlyOptions = Transfer.decode(files.getValue(Part.OPTIONS), formats)
        assertNull(onlyOptions.data)
        val a = onlyOptions.applyTo(mine)
        assertEquals(mine.formats.map { it.stock } to mine.games, a.formats.map { it.stock } to a.games)
        assertEquals(mapOf("70x120" to 50), a.formats.filter { it.threshold != null }.associate { it.id to it.threshold })
        assertEquals(listOf(true, false, true, 120, false), listOf(a.customThresholds, a.buyAtZero, a.notify, a.baseThreshold, a.swipe))
        // Solo il magazzino: restano le opzioni di qui.
        val onlyData = Transfer.decode(files.getValue(Part.DATA), formats)
        assertTrue(onlyData.lacksOptions)
        val b = onlyData.applyTo(mine)
        assertEquals(85, b.formats[0].stock)
        assertEquals(listOf(7, 100, false, true, false), listOf(b.formats[0].threshold, b.baseThreshold, b.customThresholds, b.buyAtZero, b.notify))
        assertEquals("l'ordine dei file non conta", (onlyData + onlyOptions).applyTo(mine), (onlyOptions + onlyData).applyTo(mine))
        assertThrows(TransferException::class.java) { onlyData + onlyData }
        assertThrows(TransferException::class.java) { onlyOptions + onlyOptions }
        // Excel: un file solo, anche con i fogli esportati uno per volta.
        assertEquals(1, Transfer.encode(data, FileKind.EXCEL).size)
        val sheet = Transfer.decode(Transfer.encode(data, FileKind.EXCEL, setOf(Part.OPTIONS)).getValue(Part.OPTIONS), formats)
        assertEquals(onlyOptions, sheet)
        assertNull(Transfer.decode(Transfer.encode(data, FileKind.EXCEL, setOf(Part.DATA)).getValue(Part.DATA), formats).options)
        assertEquals(3, FileKind.entries.sumOf { Transfer.encode(data, it).size })
    }

    @Test fun soglieDiFormatiCheNonCiSono() {
        val o = options("Soglia per formato;88 x 126 Tarocchi;40\nSoglia per formato;63,5×88 perfect;30")
        assertEquals(listOf("88 × 126 Tarocchi"), o.missingIn(AppData()))
        val after = o.applyTo(sample())
        assertEquals("senza il tipo di soglia le altre restano", mapOf("63_5x88_perfect" to 30, "70x120" to 50), after.formats.filter { it.threshold != null }.associate { it.id to it.threshold })
        val here = AppData().let { it.copy(formats = it.formats + sized("t", 88.0, 126.0, "Tarocchi")) }
        assertEquals(40, o.applyTo(here).formats.last().threshold)
    }

    @Test fun erroriNelleOpzioni() {
        fun error(text: String) = assertThrows(TransferException::class.java) { options(text) }.message!!
        assertEquals("Opzioni, riga 2: \"forse\" non è un valore valido per \"Avvisami sul telefono\".", error("Avvisami sul telefono;;forse"))
        assertEquals("Opzioni, riga 3: l'opzione \"Boh\" non esiste.", error("Soglia;;Generale\nBoh;;1"))
        assertEquals("Opzioni, riga 2: manca il valore.", error("Soglia generale;;"))
        assertEquals("Opzioni, riga 2: la soglia deve essere tra 0 e 10000.", error("Soglia generale;;-1"))
        assertEquals("Opzioni, riga 3: la soglia di 45 × 68 compare due volte.", error("Soglia per formato;45 x 68;1\nSoglia per formato;68x45;2"))
        assertEquals("Il file delle opzioni non contiene righe da importare.", error(""))
        assertTrue(options("Tieni sempre una scorta;;si").buyAtZero!!)
    }

    @Test fun tabellaSenzaMarcheNonToccaIFormatiDivisi() {
        val d = branded()
        fun read(text: String) = Transfer.decode(text.encodeToByteArray(), d.formats)
        val read = read("Formato;Sleeves\n45 x 68;50\n63,5 x 88;420")
        assertEquals(listOf("63,5 × 88"), read.data!!.skipped)
        val after = read.applyTo(d)
        assertEquals(50, after.formats.first { it.id == "45x68" }.stock)
        val split = after.formats.first { it.id == "63_5x88" }
        assertEquals(listOf(0, 180, 240), listOf(split.stock) + split.brands.map { it.stock })
        // Con la colonna Marca si sa di quali si parla, anche di quelle senza marca.
        val named = read("Formato;Marca;Sleeves\n63,5 x 88;Mayday;10\n63,5 x 88;;5").applyTo(d).formats.first { it.id == "63_5x88" }
        assertEquals(listOf(5, 10, 240), listOf(named.stock) + named.brands.map { it.stock })
        assertTrue(assertThrows(TransferException::class.java) { read("Formato;Sleeves\n63,5 x 88;420") }.message!!.contains("colonna Marca"))
    }
}
