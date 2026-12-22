package it.imbusta.app

import it.imbusta.app.data.*
import org.junit.Assert.*
import org.junit.Test

/** Gli stessi dati di esempio dei mockup. */
fun sample(): AppData {
    val stock = mapOf(
        "41x63" to 85, "43x65" to 140, "45x68" to 230, "50x75" to 110, "56x87" to 180, "57_5x89" to 250,
        "59x86" to 120, "59x92" to 300, "61x112" to 100, "63_5x88" to 420, "63_5x88_perfect" to 200,
        "65x100" to 110, "70x70" to 100, "70x120" to 65, "80x120" to 130, "92x146" to 100,
    )
    val day = 86_400_000L
    val dec1 = 1_796_083_200_000L // 1 dicembre 2026
    return AppData(
        games = listOf(
            Game("g1", "Terraforming Mars", mapOf("63_5x88" to 233), dec1 + day),
            Game("g2", "Wingspan", mapOf("57_5x89" to 212), dec1 + 8 * day),
            Game("g3", "Ticket to Ride Europa", mapOf("45x68" to 156), dec1 + 13 * day),
            Game("g4", "Le case della follia", mapOf("45x68" to 110, "63_5x88" to 36), dec1 + 19 * day),
        ),
    ).setStock(stock).setThreshold("70x120", 50)
}

/** Come [sample], con il 63,5 × 88 diviso in due marche. */
fun branded(): AppData = sample().setStock(mapOf("63_5x88" to 0))
    .addBrand("63_5x88", Brand("may", "Mayday", 180))
    .addBrand("63_5x88", Brand("gam", "Gamegenic", 240, 50))
    .let { d -> d.copy(games = d.games.map { if (it.id == "g1") it.copy(brands = mapOf("63_5x88" to "gam")) else if (it.id == "g4") it.copy(brands = mapOf("63_5x88" to "may")) else it }) }

class LogicTest {
    private fun AppData.of(id: String) = status().first { it.id == id }

    @Test fun totaliComeNeiMockup() {
        val s = sample().status()
        assertEquals(1893, s.sumOf { it.free })
        assertEquals(747, s.sumOf { it.reserved })
        assertEquals(2640, s.sumOf { it.stock })
        assertEquals(listOf("41x63", "45x68", "57_5x89"), s.filter { it.needsAttention }.map { it.id })
        assertEquals(1, s.sumOf { it.packsToBuy })
    }

    @Test fun livelliEPack() {
        fun st(stock: Int, res: Int = 0) = FormatStatus(SleeveFormat("a", 1.0, 1.0, stock = stock), res, 100)
        assertEquals(Level.OK, st(100).level)
        assertEquals(Level.LOW, st(99).level)
        assertEquals(Level.EMPTY, st(50, 50).level)
        assertEquals(Level.MISSING, st(-1).level)
        assertEquals(listOf(0, 1, 1, 1, 2, 2), listOf(1, 0, -1, -100, -101, -130).map { st(it).packsToBuy })
        assertEquals(0f, st(-5, 10).reservedShare)
        assertEquals(1f, st(10, 50).reservedShare)
    }

    @Test fun coperturaInOrdineDiInserimento() {
        assertEquals(listOf(0, 0, 0, 36), sample().gameStatus().map { it.missing })
        assertEquals(listOf(0, 0, 0, 1), sample().gameStatus().map { it.packsToBuy })
    }

    @Test fun imbustatoScalaEdElimina_poiSiAnnulla() {
        val before = sample()
        val after = before.removeGame("g2", used = true, swipeId = "s1")
        assertEquals(38, after.of("57_5x89").stock)
        assertEquals(38, after.of("57_5x89").free) // le libere non cambiano
        assertEquals(3, after.games.size)
        assertEquals(before, after.undoSwipe("s1"))
    }

    @Test fun eliminaLiberaLeSleevesSenzaScalare() {
        val after = sample().removeGame("g1", used = false, swipeId = "s1")
        assertEquals(420, after.of("63_5x88").stock)
        assertEquals(384, after.of("63_5x88").free)
        assertEquals(sample(), after.undoSwipe("s1"))
    }

    @Test fun annullareUnoSwipeVecchioNonPerdeLeModificheSuccessive() {
        var d = sample().removeGame("g4", true, "s1").removeGame("g1", false, "s2").addPacks("45x68", 2)
        d = d.undoSwipe("s1")
        assertEquals(230 + 200, d.of("45x68").stock)
        assertEquals(listOf("s2"), d.history.map { it.id })
        d = d.undoSwipe("s2")
        assertEquals(listOf("g1", "g2", "g3", "g4"), d.games.map { it.id })
    }

    @Test fun annullareInQualsiasiOrdineRimetteIGiochiInOrdine() {
        val d = sample().removeGame("g2", true, "a").removeGame("g1", false, "b")
        assertEquals(sample(), d.undoSwipe("a").undoSwipe("b"))
        assertEquals(sample(), d.undoSwipe("b").undoSwipe("a"))
    }

    @Test fun imbustareConPocheSleevesVaInNegativo() {
        val d = sample().removeGame("g3", true, "a").removeGame("g4", true, "b")
        assertEquals(-36, d.of("45x68").stock)
        assertEquals(1, d.of("45x68").packsToBuy)
    }

    @Test fun loStoricoTieneGliUltimiCinque() {
        var d = AppData()
        repeat(7) { d = d.saveGame(Game("g$it", "G$it", mapOf("41x63" to 1), 0)).removeGame("g$it", true, "s$it") }
        assertEquals(listOf("s6", "s5", "s4", "s3", "s2"), d.history.map { it.id })
        assertSame(d, d.undoSwipe("s0"))
    }

    @Test fun modificaMantienePostoEData() {
        val d = sample()
        val g = d.games[1].copy(name = "Wingspan Oceania")
        assertEquals(1, d.saveGame(g).games.indexOf(g))
        assertEquals(4, d.saveGame(g).games.size)
    }

    @Test fun ricerca() {
        val d = sample()
        val perfect = listOf("63_5x88", "63_5x88_perfect")
        listOf("63,5x", "63.5", "63,5 × 88", "63.5 X 88").forEach { q ->
            assertEquals(q, perfect, d.status().search(q).map { it.id })
        }
        assertEquals(listOf("63_5x88_perfect"), d.status().search("perfect").map { it.id })
        assertEquals(16, d.status().search(" ").size)
        fun games(q: String) = d.gameStatus().search(q, d.formats).map { it.game.id }
        assertEquals(listOf("g2"), games("WING"))
        assertEquals(listOf("g3", "g4"), games("45 x 68"))
        assertEquals(listOf("g1", "g2", "g3", "g4"), games(""))
        assertEquals(emptyList<String>(), games("zzz"))
    }

    @Test fun ordinamento() {
        val g = sample().gameStatus()
        fun ids(s: Sort) = g.sort(s).joinToString("") { it.game.id.drop(1) }
        assertEquals("1234", ids(Sort()))
        val byName = Sort().tap(SortKey.NAME)
        assertEquals("4132", ids(byName))
        assertEquals("2314", ids(byName.tap(SortKey.NAME)))
        assertEquals("1234", ids(Sort().tap(SortKey.CARDS)))
        assertEquals("4321", ids(Sort().tap(SortKey.ADDED)))
    }

    @Test fun avvisoSoloQuandoPeggiora() {
        val d = sample()
        assertEquals(listOf("43x65"), newlyLow(d, d.takeSleeves("43x65", 50)).map { it.id })
        assertTrue(newlyLow(d, d.takeSleeves("41x63", 5)).isEmpty())
        assertTrue(newlyLow(d, d.addPacks("41x63", 1)).isEmpty())
        assertEquals(listOf("41x63"), newlyLow(d, d.takeSleeves("41x63", 85)).map { it.id })
    }

    @Test fun esportaEReimporta() {
        val d = sample().removeGame("g2", true, "s1")
        assertEquals(d, Backup.decode(Backup.encode(d)))
    }

    @Test fun rifiutaFileSbagliati() {
        val good = Backup.encode(sample())
        listOf(
            "", "ciao", "[]", "{}", "{\"version\":1}", good.take(200),
            good.replace("\"version\": 1", "\"version\": 99"),
            good.replace("\"45x68\": 156", "\"boh\": 156"),
            good.replace("\"45x68\": 156", "\"45x68\": -3"),
        ).forEach { text ->
            assertNotEquals(good, text)
            assertThrows(text.take(30), BackupException::class.java) { Backup.decode(text) }
        }
    }

    @Test fun nomi() {
        val f = defaultFormats().associateBy { it.id }
        assertEquals(16, f.size)
        assertEquals("57,5 × 89", f["57_5x89"]!!.name)
        assertEquals("63,5 × 88 Perfect Size", f["63_5x88_perfect"]!!.name)
        assertEquals("Perfect", f["63_5x88_perfect"]!!.label)
    }

    @Test fun leMarcheNonSiMescolano() {
        val s = branded().of("63_5x88")
        assertEquals(listOf(144, 7), s.lots.map { it.free })
        assertEquals(listOf(420, 269, 151, 0), listOf(s.stock, s.reserved, s.free, s.packsToBuy))
        assertFalse(s.partlyOut)
        val after = branded().saveGame(Game("g9", "Arkham Horror", mapOf("63_5x88" to 120), 9e12.toLong(), mapOf("63_5x88" to "gam")))
        val t = after.of("63_5x88")
        assertEquals("le Mayday non coprono le Gamegenic", 144, t.free)
        assertTrue(t.partlyOut && t.needsAttention)
        assertEquals("pack da 50", 3, t.packsToBuy)
        assertEquals("Gamegenic: ne mancano 113", t.brandNote)
        assertEquals(113 to 3, after.gameStatus().last().let { it.missing to it.packsToBuy })
    }

    @Test fun statiDelleMarche() {
        fun st(vararg stock: Int) = AppData(formats = listOf(SleeveFormat("a", 1.0, 1.0, brands = stock.mapIndexed { i, n -> Brand("$i", "M$i", stock = n) }))).status()[0]
        st(300, 0).let { assertEquals(Level.OK, it.level); assertTrue(it.partlyOut); assertEquals("M1 finita", it.brandNote); assertEquals(0, it.packsToBuy) }
        st(0, 0).let { assertEquals(Level.EMPTY, it.level); assertFalse(it.partlyOut); assertEquals("Tutte le marche finite", it.brandNote); assertEquals(1, it.packsToBuy) }
        st(0, -20).let { assertEquals(Level.MISSING, it.level); assertEquals(-20, it.free) }
        st(50, 0).let { assertEquals(Level.LOW, it.level); assertTrue(it.partlyOut) }
        st(50, 60).let { assertEquals(Level.OK, it.level); assertNull(it.brandNote) }
        assertEquals("M0 e M1 finite", st(0, 0, 5).brandNote)
    }

    @Test fun senzaMarcaSiVedeSoloFincheServe() {
        val d = sample().addBrand("59x86", Brand("b", "Mayday"))
        assertEquals(listOf("b", null), d.of("59x86").lots.map { it.id })
        assertEquals(listOf("b"), d.setStock(mapOf("59x86" to 0)).of("59x86").lots.map { it.id })
        assertEquals(1, sample().of("59x86").lots.size)
    }

    @Test fun leSleevesGiaInCasaPassanoAllaMarca() {
        val d = sample().removeGame("g1", true, "s").addBrand("63_5x88", Brand("b", "Mayday"), takeLoose = true)
        val s = d.of("63_5x88")
        assertEquals(listOf(Triple("b", 187, 36)), s.lots.map { Triple(it.id, it.stock, it.reserved) })
        assertEquals("anche lo swipe annullato torna nella marca", 420, d.undoSwipe("s").of("63_5x88").lots.single().stock)
    }

    @Test fun imbustareScalaLaMarcaGiustaESiAnnulla() {
        val before = branded()
        val after = before.removeGame("g1", used = true, swipeId = "s")
        assertEquals(listOf(180, 7), after.of("63_5x88").lots.map { it.stock })
        assertEquals(before, after.undoSwipe("s"))
        assertEquals(listOf(180, 340), before.addPacks("63_5x88", 2, "gam").of("63_5x88").lots.map { it.stock })
        assertEquals(listOf(170, 240), before.takeSleeves("63_5x88", 10, "may").of("63_5x88").lots.map { it.stock })
    }

    @Test fun packAZeroSoloConLOpzione() {
        val d = sample().setStock(mapOf("59x86" to 0, "45x68" to 0))
        assertEquals(listOf(1, 3), listOf("59x86", "45x68").map { d.of(it).packsToBuy })
        val off = d.copy(buyAtZero = false)
        assertEquals("se mancano ai giochi si propone comunque", listOf(0, 3), listOf("59x86", "45x68").map { off.of(it).packsToBuy })
        assertEquals("resta rossa", Level.EMPTY, off.of("59x86").level)
        assertEquals(off, Backup.decode(Backup.encode(off)))
    }

    @Test fun iDatiDiPrimaRicevonoIlFormatoNuovo() {
        val before = sample().let { d -> d.copy(formats = d.formats.filter { it.id != "92x146" }) }
        val after = Backup.decode(Backup.encode(before))
        assertEquals("92x146", after.formats.last().id)
        assertEquals(0, after.formats.last().stock)
        assertEquals(before.formats, after.formats.dropLast(1))
        assertEquals(before.games, after.games)
    }

    @Test fun eliminareUnaMarcaTenendoLeSleeves() {
        val d = branded()
        val s = d.removeBrand("63_5x88", "gam", keep = true).of("63_5x88")
        assertEquals(listOf(Triple("may", 180, 36), Triple(null, 240, 233)), s.lots.map { Triple(it.id, it.stock, it.reserved) })
        assertEquals(d.of("63_5x88").free, s.free)
        val none = d.removeBrand("63_5x88", "gam", true).removeBrand("63_5x88", "may", true)
        assertEquals("senza più marche il formato torna com'era", sample(), none)
    }

    @Test fun eliminareUnaMarcaConLeSleeves() {
        val s = branded().removeBrand("63_5x88", "gam", keep = false).of("63_5x88")
        assertEquals(listOf(144, -233), s.lots.map { it.free })
        val swiped = branded().removeGame("g1", true, "s").removeBrand("63_5x88", "gam", false).undoSwipe("s")
        assertEquals("annullando lo swipe il gioco resta, senza marca", listOf("may", null), swiped.of("63_5x88").lots.map { it.id })
    }

    @Test fun quandoServeChiedere() {
        val d = branded()
        assertTrue(d.brandInUse("63_5x88", "may"))
        assertTrue("un gioco la usa", d.setStock("63_5x88", 0, "gam").brandInUse("63_5x88", "gam"))
        assertFalse(d.removeGame("g1", false, "s").setStock("63_5x88", 0, "gam").brandInUse("63_5x88", "gam"))
    }

    @Test fun avvisoQuandoFinisceUnaMarca() {
        val d = branded().removeGame("g1", false, "s")
        assertEquals(listOf("63_5x88"), newlyLow(d, d.takeSleeves("63_5x88", 144, "may")).map { it.id })
        val out = d.takeSleeves("63_5x88", 144, "may")
        assertTrue(newlyLow(out, out.takeSleeves("63_5x88", 10, "gam")).isEmpty())
    }

    @Test fun salvataggioConLeMarcheEDatiDiPrima() {
        val d = branded().removeGame("g1", true, "s1")
        assertEquals(d, Backup.decode(Backup.encode(d)))
        val old = Backup.encode(sample()).replace(Regex(""",\s*"brands": (\[]|\{})"""), "")
        assertFalse("brands" in old)
        assertEquals(sample(), Backup.decode(old))
    }
}
