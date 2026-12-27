package it.imbusta.app

import it.imbusta.app.data.*
import org.junit.Assert.*
import org.junit.Test

/** Gli stessi dati di esempio dei mockup. */
fun sample(): AppData {
    val stock = mapOf(
        "41x63" to 85, "43x65" to 140, "45x68" to 230, "50x75" to 110, "56x87" to 180, "57_5x89" to 250,
        "59x86" to 120, "59x92" to 300, "61x112" to 100, "63_5x88" to 420, "63_5x88_perfect" to 200,
        "65x100" to 110, "70x70" to 100, "70x120" to 65, "80x120" to 130, "92x146" to 100, "54x80" to 100, "75x105" to 100,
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
    ).setStock(stock).setThreshold("70x120", 50).copy(customThresholds = true).markOwned()
}

/** Come [sample], con il 63,5 × 88 diviso in due marche. */
fun branded(): AppData = sample().setStock(mapOf("63_5x88" to 0))
    .addBrand("63_5x88", Brand("may", "Mayday", 180))
    .addBrand("63_5x88", Brand("gam", "Gamegenic", 240, 50))
    .let { d -> d.copy(games = d.games.map { if (it.id == "g1") it.copy(brands = mapOf("63_5x88" to "gam")) else if (it.id == "g4") it.copy(brands = mapOf("63_5x88" to "may")) else it }) }

class LogicTest {
    @Test fun avvisaSeIlNomeCEGia() {
        val data = sample().copy(collection = listOf(SleevedGame("c", "L'Isola Perduta", 5_000, listOf(CostLine("45 × 68", null, 40)))))
        assertEquals(Twin("L'Isola Perduta", 5_000, 40), data.twin(" l isola PERDUTA"))
        assertEquals(Twin("Wingspan", null, 212), data.twin("wingspan"))
        assertNull("non è un doppione di se stesso", data.twin("Wingspan", except = "g2"))
        assertNull("conta il nome intero", data.twin("Wing"))
        assertNull(data.twin("  "))
        assertNull(AppData(games = listOf(Game("a", "???", emptyMap(), 1))).twin("!!!"))
    }

    private fun sleeved(n: Int, bare: Int = 0) = List(n + bare) { SleevedGame("c$it", "Gioco $it", 1L + it, if (it < n) listOf(CostLine("45 × 68", null, 40)) else emptyList()) }

    /** 41×63: 85 libere. 45×68: −36. 57,5×89: 38. 59×92 e 70×120 a zero, non richieste. 80×120: a zero, tutte riservate. */
    private fun lowSample() = sample().setStock(mapOf("59x92" to 0, "70x120" to 0))
        .let { d -> d.copy(games = d.games + Game("g5", "Rotte del Nord", mapOf("80x120" to 130), 9_000_000_000_000L)) }

    private fun AppData.lowIds() = lowStock().map { it.id }

    @Test fun ordineDeiFormatiSottoSoglia() {
        val d = lowSample()
        val size = listOf("41x63", "45x68", "57_5x89", "59x92", "70x120", "80x120")
        assertEquals("all'inizio per misura", size, d.lowIds())
        assertEquals("scelta di nuovo si inverte", size.reversed(), d.sortLow(LowSort.SIZE).lowIds())
        assertEquals(size, d.sortLow(LowSort.SIZE).sortLow(LowSort.SIZE).lowIds())
        assertEquals("tornando alla misura si riparte dalla più piccola", size, d.sortLow(LowSort.SIZE).sortLow(LowSort.MISSING).sortLow(LowSort.SIZE).lowIds())

        val asked = d.sortLow(LowSort.REQUESTED)
        assertEquals("con il +1 gli zeri seguono le richieste", listOf("45x68", "57_5x89", "80x120", "59x92", "70x120", "41x63"), asked.lowIds())
        assertEquals("senza +1 vanno in fondo", listOf("45x68", "57_5x89", "80x120", "41x63", "59x92", "70x120"), asked.copy(buyAtZero = false).lowIds())

        assertEquals(listOf("45x68", "59x92", "70x120", "80x120", "57_5x89", "41x63"), d.sortLow(LowSort.MISSING).lowIds())
        assertEquals(asked, Backup.decode(Backup.encode(asked)))
    }

    @Test fun mancaUnaMarcaAncheSeLeAltreNeHanno() {
        // 45×68: −36. 63,5×88: a Gamegenic ne mancano 60, Mayday ne ha libere.
        val d = branded().let { b -> b.copy(games = b.games.map { if (it.id == "g1") it.copy(needs = mapOf("63_5x88" to 300)) else it }) }
        assertEquals(listOf("63_5x88", "45x68"), d.sortLow(LowSort.MISSING).lowIds().take(2))
    }

    @Test fun piuUsateSoloConGiochiImbustati() {
        val d = lowSample()
        assertFalse(LowSort.USED in d.lowSorts)
        assertFalse("i giochi da BGG non dicono quali sleeves usano", LowSort.USED in d.copy(collection = sleeved(0, bare = 3)).lowSorts)
        val full = d.copy(collection = sleeved(2) + SleevedGame("x", "Il Faro di Vetro", 1, listOf(CostLine("59 × 92", "Mayday", 60), CostLine("59 × 92", null, 30)))).sortLow(LowSort.USED)
        assertEquals(mapOf("45 × 68" to 80, "59 × 92" to 90), full.usedSleeves())
        assertEquals("a parità, le più richieste", listOf("59x92", "45x68", "57_5x89", "80x120", "41x63", "70x120"), full.lowIds())
        val empty = full.copy(collection = emptyList())
        assertEquals("svuotata la collezione si torna alla misura", LowSort.SIZE, empty.lowOrder)
        assertFalse("e la prima scelta non la inverte", empty.copy(lowSort = LowSort.USED).sortLow(LowSort.REQUESTED).largestFirst)
    }

    @Test fun traguardi() {
        assertEquals(listOf(0, 10, 10, 25, 50, 50, 100, 100, 200, 300), listOf(9, 10, 24, 25, 50, 99, 100, 199, 200, 350).map(::milestoneFor))
        assertNull("i giochi da BGG non contano", AppData(collection = sleeved(9, bare = 200)).milestone())
        val ten = AppData(collection = sleeved(12))
        assertEquals(Milestone(10, 12), ten.milestone())
        val closed = ten.closeMilestone()
        assertNull(closed.milestone())
        assertNull("tornare sotto e risalire non lo riporta", closed.copy(collection = sleeved(9)).closeMilestone().copy(collection = sleeved(10)).milestone())
        assertEquals(Milestone(25, 25), closed.copy(collection = sleeved(25)).milestone())
        assertEquals(closed, Backup.decode(Backup.encode(closed)))
    }

    @Test fun ilSondaggioSiChiedeUnaVoltaSola() {
        assertFalse("i giochi da BGG non contano", AppData(collection = sleeved(4, bare = 200)).asksSurvey)
        val five = AppData(collection = sleeved(5))
        assertTrue(five.asksSurvey)
        val closed = five.copy(surveyed = true)
        assertFalse(closed.asksSurvey || closed.copy(collection = sleeved(50)).asksSurvey)
        assertEquals(closed, Backup.decode(Backup.encode(closed)))
    }

    @Test fun ricordaDiEsportare() {
        val day = 86_400_000L
        val games = sample()
        // Mai esportato: non nella prima giornata e non con pochi giochi.
        val fresh = games.trackChanges(AppData(), 10 * day)
        assertEquals(10 * day, fresh.touched)
        assertFalse(fresh.asksCopy(10 * day + 1))
        assertTrue(fresh.asksCopy(11 * day))
        assertFalse(fresh.copy(games = games.games.take(2), collection = emptyList()).asksCopy(90 * day))
        assertFalse("chi aveva già l'app aspetta una modifica", games.asksCopy(90 * day))

        val saved = fresh.exported(fresh, 20 * day)
        assertFalse("niente di nuovo", saved.asksCopy(400 * day))
        val changed = saved.setStock(mapOf("41x63" to 3)).trackChanges(saved, 21 * day)
        assertFalse(changed.asksCopy(49 * day))
        assertTrue(changed.asksCopy(50 * day))
        assertEquals("conta la prima modifica", 21 * day, changed.setStock(mapOf("41x63" to 4)).trackChanges(changed, 30 * day).touched)
        assertFalse(changed.copy(remind = Reminder.QUARTER).asksCopy(109 * day))
        assertTrue(changed.copy(remind = Reminder.QUARTER).asksCopy(110 * day))
        assertFalse(changed.copy(remind = Reminder.NEVER).asksCopy(400 * day))
        assertFalse("con la copia automatica non serve", changed.copy(copyFolder = "x").asksCopy(400 * day))

        val later = changed.postponeCopy(50 * day)
        assertFalse(later.asksCopy(56 * day))
        assertTrue(later.asksCopy(57 * day))
        assertTrue("orologio tornato indietro", changed.postponeCopy(900 * day).asksCopy(60 * day))
        // Una modifica fatta mentre si salvava non è nel file.
        assertEquals(60 * day, changed.exported(saved, 60 * day).touched)

        val shown = saved.copy(surveyed = true, lowSort = LowSort.USED, thanked = 10)
        assertNull("chiudere un avviso non è una modifica", shown.trackChanges(saved, 30 * day).touched)
        assertEquals(later, Backup.decode(Backup.encode(later)))
    }

    @Test fun iTreNumeriDelleCarteTornano() {
        sample().status().forEach { assertEquals(it.format.name, it.count(CardCount.FREE), it.count(CardCount.OWNED) - it.count(CardCount.RESERVED)) }
        val detailed = sample().copy(detailed = true)
        assertNull("cambiare vista non è una modifica da esportare", detailed.trackChanges(sample(), 5).touched)
        assertEquals(detailed, Backup.decode(Backup.encode(detailed)))
    }

    @Test fun copieDiTroppo() {
        val mine = listOf("imbusta-copia-2026-12-01.xlsx", "imbusta-2026-01-01.csv", "foto.jpg", "imbusta-copia-a-mano.xlsx", "x imbusta-copia-2020-01-01.xlsx")
        assertEquals(emptyList<String>(), oldCopies(mine))
        val many = (2..9).map { copyFile("2026-12-0$it") }
        assertEquals("restano dal 5 al 9", listOf("04", "03", "02", "01").map { copyFile("2026-12-$it") }, oldCopies(mine + many))
    }

    @Test fun leSleevesSenzaMarcaPassanoAUnaMarcaCheCEGia() {
        // 63,5 × 88: 420 senza marca e 269 riservate, più 50 Mayday.
        val before = sample().addBrand("63_5x88", Brand("b", "Mayday", 50, price = 400)).setPrice("63_5x88", null, 350)
            .let { d -> d.copy(games = d.games.map { if (it.id == "g1") it.copy(prices = mapOf("63_5x88" to 300)) else it }) }
        fun AppData.f() = formats.first { it.id == "63_5x88" }
        fun AppData.s() = status().first { it.id == "63_5x88" }

        val part = before.assignBrand("63_5x88", "b", 120)
        assertEquals(listOf(300, 170), listOf(part.f().stock, part.f().brands.single().stock))
        assertEquals("i giochi restano senza marca", before.games, part.games)
        assertEquals(before.s().stock, part.s().stock)

        val all = before.assignBrand("63_5x88", "b", 420)
        assertEquals(listOf(0, 470), listOf(all.f().stock, all.f().brands.single().stock))
        assertEquals(listOf("g1", "g4"), all.games.filter { it.brandIn(all.f()) == "b" }.map { it.id })
        assertEquals("vale il prezzo della marca", emptyMap<String, Int>(), all.games.first { it.id == "g1" }.prices)
        assertEquals("il prezzo della marca non cambia", 400, all.f().brands.single().price)
        assertEquals("Senza marca sparisce", listOf("Mayday"), all.s().lots.map { it.label })
        assertEquals(before.s().run { listOf(stock, reserved, free) }, all.s().run { listOf(stock, reserved, free) })

        assertEquals(before, before.assignBrand("63_5x88", "b", 421))
        assertEquals(before, before.assignBrand("63_5x88", "b", 0))
        assertEquals(before, before.assignBrand("63_5x88", "no", 10))
    }

    @Test fun annullareUnoSwipeDopoAverAssegnatoTuttoSegueLaMarca() {
        val start = sample().addBrand("63_5x88", Brand("b", "Mayday", 50))
        val back = start.removeGame("g1", true, "s1").assignBrand("63_5x88", "b", 187).undoSwipe("s1")
        val s = back.status().first { it.id == "63_5x88" }
        assertEquals(listOf(470, 269, 201), listOf(s.stock, s.reserved, s.free))
        assertEquals(listOf("Mayday"), s.lots.map { it.label })
    }

    @Test fun unaParteDelleSleevesPassaAllaMarca() {
        val before = sample().setPrice("63_5x88", null, 350)
        val after = before.addBrand("63_5x88", Brand("b", "Mayday"), takeLoose = true, part = 120)
        val f = after.formats.first { it.id == "63_5x88" }
        assertEquals(listOf(300, 120), listOf(f.stock, f.brands.single().stock))
        assertNull("il prezzo resta alle altre", f.brands.single().price)
        assertEquals("i giochi restano senza marca", before.games, after.games)
        assertEquals("il totale non cambia", before.status().first { it.id == f.id }.stock, after.status().first { it.id == f.id }.stock)
        assertEquals(before.addBrand("63_5x88", Brand("b", "Mayday"), takeLoose = true), before.addBrand("63_5x88", Brand("b", "Mayday"), takeLoose = true, part = 420))
    }

    @Test fun unGiocoGiaImbustatoNonToccaIlMagazzino() {
        val before = priced()
        val game = Game("n", "Isole", mapOf("45x68" to 50, "63_5x88" to 100), 1, mapOf("63_5x88" to "gam"), mapOf("63_5x88" to 450))
        val after = before.addSleeved(game, 9_000)
        assertEquals(before, after.copy(collection = before.collection))
        assertEquals(listOf(CostLine("45 × 68", null, 50, 300), CostLine("63,5 × 88", "Gamegenic", 100, 450, 50)), after.collection.single().lines)
        assertEquals(after, Backup.decode(Backup.encode(after)))
        assertTrue(before.addSleeved(Game("m", "Solo nome", emptyMap(), 1), 9_000).collection.single().bare)
    }

    private fun AppData.of(id: String) = status().first { it.id == id }

    @Test fun totaliComeNeiMockup() {
        val s = sample().status()
        assertEquals(2093, s.sumOf { it.free })
        assertEquals(747, s.sumOf { it.reserved })
        assertEquals(2840, s.sumOf { it.stock })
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
        assertEquals(18, d.status().search(" ").size)
        fun games(q: String) = d.gameStatus().search(q, d.formats).map { it.game.id }
        assertEquals(listOf("g2"), games("WING"))
        assertEquals(listOf("g3", "g4"), games("45 x 68"))
        assertEquals(listOf("g1", "g2", "g3", "g4"), games(""))
        assertEquals(emptyList<String>(), games("zzz"))
    }

    @Test fun ordinamento() {
        val g = sample().gameStatus()
        fun ids(s: Sort) = g.sort(s, sample()).joinToString("") { it.game.id.drop(1) }
        assertEquals("1234", ids(Sort()))
        val byName = Sort().tap(SortKey.NAME)
        assertEquals("4132", ids(byName))
        assertEquals("2314", ids(byName.tap(SortKey.NAME)))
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
        assertEquals(18, f.size)
        assertEquals("57,5 × 89", f["57_5x89"]!!.name)
        assertEquals("63,5 × 88 Perfect Size", f["63_5x88_perfect"]!!.name)
        assertEquals("Perfect", defaultFormats().labelOf(f["63_5x88_perfect"]!!))
        assertEquals("63,5×88", f["63_5x88"]!!.let(defaultFormats()::labelOf))
        assertEquals("senza un gemello si legge la misura", "63,5×88", listOf(f["63_5x88_perfect"]!!).let { it.labelOf(it[0]) })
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
        val before = sample().let { d -> d.copy(formats = d.formats.filter { it.id !in listOf("92x146", "54x80", "75x105") }) }
        val after = Backup.decode(old(before))
        val added = after.formats - before.formats.toSet()
        assertEquals(listOf("54x80", "75x105", "92x146"), added.map { it.id })
        assertEquals(0, added.sumOf { it.stock })
        assertEquals(before.formats, after.formats - added.toSet())
        assertEquals(before.games, after.games)
    }

    @Test fun aggiornandoDalla145ArrivanoSoloIFormatiNuovi() {
        val before = sample().removeFormat("70x70").let { d ->
            // Il 54 × 80 se l'era già creato a mano: non deve raddoppiare.
            d.copy(formats = d.formats.filter { it.id !in laterFormats } + sized("mio", 54.0, 80.0, "").copy(stock = 40), offered = d.offered - laterFormats)
        }
        val after = Backup.decode(Backup.encode(before))
        assertEquals((before.formats + defaultFormats().first { it.id == "75x105" }).bySize(), after.formats)
        assertEquals(40, after.formats.first { it.id == "mio" }.stock)
    }

    /** I dati come li scriveva la 1.4.3. */
    private fun old(d: AppData) = Backup.encode(d)
        .replace(Regex(""",\s*"customThresholds": \w+"""), "").replace(Regex(""",\s*"offered": \[[^]]*]"""), "")
        .replace(Regex(""""perfect": false(?=[^}]*"title": "Perfect Size")"""), "\"perfect\": true")
        .replace(Regex(""",\s*"title": "[^"]*""""), "")

    @Test fun aggiornandoDalla143NonCambiaNulla() {
        val text = old(sample())
        assertTrue("\"perfect\": true" in text && "title" !in text && "offered" !in text && "customThresholds" !in text)
        assertEquals("con soglie proprie si parte da Personalizzata", sample(), Backup.decode(text))
        val plain = sample().setThreshold("70x120", null)
        assertFalse(Backup.decode(old(plain)).customThresholds)
    }

    @Test fun unFormatoEliminatoNonTornaDaSolo() {
        val d = sample().removeFormat("70x70")
        assertEquals(d, Backup.decode(Backup.encode(d)))
        val unseen = d.copy(offered = d.offered - "70x70")
        assertEquals("uno mai proposto invece arriva", "70x70", (Backup.decode(Backup.encode(unseen)).formats.map { it.id } - unseen.formats.map { it.id }.toSet()).single())
    }

    @Test fun soglieGeneraliOPersonalizzate() {
        val d = sample()
        assertEquals(listOf(Level.OK, 50), d.of("70x120").let { listOf(it.level, it.threshold) })
        val general = d.copy(customThresholds = false)
        assertEquals(listOf(Level.LOW, 100), general.of("70x120").let { listOf(it.level, it.threshold) })
        assertEquals("le soglie scritte non si perdono", d, general.copy(customThresholds = true))
    }

    @Test fun ogniFormatoHaIlSuoPack() {
        val d = sample().editFormat("45x68", 45.0, 68.0, "", 30)
        assertEquals("ne mancano 36", 2, d.of("45x68").packsToBuy)
        assertEquals(290, d.addPacks("45x68", 2).of("45x68").stock)
        assertEquals(2, d.gameStatus().sumOf { it.packsToBuy })
        assertEquals("singole", 267, d.addSleeves("45x68", 37).of("45x68").stock)
        assertEquals("una marca tiene il suo", 50, branded().editFormat("63_5x88", 63.5, 88.0, "", 30).of("63_5x88").lots.first { it.id == "gam" }.pack)
        assertEquals(d, Backup.decode(Backup.encode(d)))
        assertEquals("nei dati di prima un pack è 100", 100, Backup.decode(Backup.encode(sample()).replace(Regex(""",\s*"pack": \d+"""), "")).formats[0].pack)
        assertThrows(BackupException::class.java) { Backup.decode(Backup.encode(d).replace("\"pack\": 30", "\"pack\": 0")) }
    }

    @Test fun formatiSemprePerDimensione() {
        assertEquals("i formati di base nascono in ordine", defaultFormats(), defaultFormats().bySize())
        val mixed = listOf(sized("a", 126.0, 88.0, ""), sized("b", 63.5, 88.0, "Zeta"), sized("c", 63.5, 88.0, ""), sized("d", 63.5, 88.0, "alfa"), sized("e", 9.5, 200.0, ""), sized("f", 63.5, 70.0, ""))
        assertEquals("efcdba", mixed.bySize().joinToString("") { it.id })
        val d = AppData(formats = defaultFormats().shuffled(java.util.Random(1)))
        assertEquals("anche i dati già salvati", defaultFormats(), Backup.decode(Backup.encode(d)).formats)
    }

    @Test fun problemiDiUnFormato() {
        val d = sample()
        assertEquals("Scrivi larghezza e altezza.", d.formatProblem(null, 88.0, ""))
        assertEquals("Scrivi misure tra 20 e 300 mm.", d.formatProblem(19.9, 88.0, ""))
        assertEquals("Scrivi misure tra 20 e 300 mm.", d.formatProblem(88.0, 301.0, ""))
        assertEquals("Hai già 63,5 × 88. Per crearne un altro della stessa misura dagli un nome.", d.formatProblem(88.0, 63.5, " "))
        assertEquals("Hai già 63,5 × 88 Perfect Size. Per crearne un altro della stessa misura cambia nome.", d.formatProblem(63.5, 88.0, "perfect  size"))
        assertNull(d.formatProblem(63.5, 88.0, "Premium"))
        assertNull("è lui stesso", d.formatProblem(63.5, 88.0, "", except = "63_5x88"))
    }

    @Test fun modificareUnFormatoConservaTuttoIlResto() {
        val d = branded()
        val after = d.editFormat("63_5x88", 90.0, 64.0, "Mie", 60)
        val f = after.formats[10]
        assertEquals("64 × 90 Mie", f.name)
        assertEquals(d.formats[10].copy(width = 64.0, height = 90.0, title = "Mie", pack = 60), f)
        assertEquals(d.gameStatus(), after.gameStatus())
        assertEquals("il Perfect non ha più un gemello", "63,5×88", after.of("63_5x88_perfect").label)
    }

    @Test fun eliminareUnFormatoETogliereloDaiGiochi() {
        val d = branded().removeGame("g3", true, "s")
        val after = d.removeFormat("45x68")
        assertEquals(17, after.formats.size)
        assertEquals("resta chi usa altri formati", mapOf("63_5x88" to 36), after.games.first { it.id == "g4" }.needs)
        assertTrue("lo swipe di un gioco sparito non si annulla più", after.history.isEmpty())
        assertEquals(after, Backup.decode(Backup.encode(after)))
        val gone = d.removeFormat("63_5x88")
        assertEquals("chi usava solo quello sparisce", listOf("g2", "g4"), gone.games.map { it.id })
        assertTrue(gone.games.all { it.brands.isEmpty() })
        val one = AppData(formats = listOf(SleeveFormat("a", 50.0, 50.0)))
        assertEquals("l'ultimo resta", one, one.removeFormat("a"))
    }

    @Test fun quandoChiederePrimaDiEliminareUnFormato() {
        val d = sample().setStock(mapOf("45x68" to 0, "59x86" to 0, "70x70" to -5))
        assertEquals(listOf(true, false, false, true), listOf("45x68", "59x86", "70x70", "41x63").map(d::formatInUse))
        assertTrue(branded().formatInUse("63_5x88"))
    }

    @Test fun ripristinareIFormatiDiBase() {
        val d = sample().removeFormat("41x63").removeFormat("70x70").editFormat("56x87", 56.0, 88.0, "", 100)
        assertEquals(listOf("41 × 63", "56 × 87", "70 × 70"), d.missingDefaults().map { it.name })
        val after = d.restoreDefaults()
        assertEquals(defaultFormats().map { it.name }.toMutableList().apply { add(6, "56 × 88") }, after.formats.map { it.name })
        assertEquals("id tutti diversi", 19, after.formats.map { it.id }.toSet().size)
        assertEquals(listOf(0, 0), listOf(after.formats[0].stock, after.formats[5].stock))
        assertEquals("quello modificato tiene le sue sleeves", 180, after.of("56x87").stock)
        assertEquals("41x63", after.formats[0].id)
        assertTrue(after.missingDefaults().isEmpty())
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
