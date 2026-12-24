package it.imbusta.app

import it.imbusta.app.data.*
import org.junit.Assert.*
import org.junit.Test

/** Un file come quello di BoardGameGeek, con giochi e note inventati. */
val BGG = """
    objectname,objectid,rating,numplays,own,prevowned,wishlist,comment,yearpublished,itemtype
    "Torri di Carta","11","8.5","2","1","0","0","Bello; davvero.
    Su due righe, con ""virgolette"".","2012","standalone"
    "Torri di Carta: Ponti","12","0","0","1","0","0","","2014","expansion"
    "Mercanti d'Acqua","13","0","0","1","0","0","","0","standalone"
    "Mercanti d'Acqua","13","0","0","1","0","0","seconda copia","0","standalone"
    "Wingspan","14","0","0","1","0","0","","2019","standalone"
    "Il Drago Venduto","15","0","1","0","1","0","","2001","standalone"
    "Desiderio","16","0","0","0","0","1","","2025","standalone"
""".trimIndent()

class BggTest {
    private fun AppData.missingFrom(file: BggFile) = matches(file).let { known -> file.games.filter { it.id !in known } }
    private val file = Bgg.decode(BGG.encodeToByteArray(), "collection.csv")
    private fun AppData.of(id: String) = status().first { it.id == id }

    @Test fun soloIGiochiPosseduti() {
        assertEquals(listOf("Torri di Carta", "Torri di Carta: Ponti", "Mercanti d'Acqua", "Wingspan"), file.games.map { it.name })
        assertEquals(listOf(2012, 2014, null, 2019), file.games.map { it.year })
        assertEquals(listOf(false, true, false, false), file.games.map { it.expansion })
        assertEquals(2, file.others)
    }

    @Test fun fileSbagliati() {
        fun error(text: String) = assertThrows(TransferException::class.java) { Bgg.decode(text.encodeToByteArray(), "spese.csv") }.message!!
        assertTrue(error("Data;Importo\n1;2").contains("In «spese.csv» manca la colonna objectname"))
        assertTrue(error("").contains("objectname"))
        assertTrue(error("objectname,own\nUno,0").contains("nessun gioco segnato come tuo"))
        val swapped = assertThrows(TransferException::class.java) { Transfer.decode(BGG.encodeToByteArray(), defaultFormats()) }.message!!
        assertTrue(swapped, swapped.contains("file di BoardGameGeek"))
    }

    @Test fun chiNonSiSceglieRestaFuoriEChiCEGiaNonCambia() {
        val before = sample()
        val list = before.missingFrom(file)
        assertEquals("Wingspan c'è già", listOf("11", "12", "13"), list.map { it.id })
        val after = before.addFromBgg(list, mapOf("11" to BggPlace.COLLECTION, "13" to BggPlace.GAMES), 5_000_000_000_000)
        assertEquals(before.games.map { it.name } + "Mercanti d'Acqua", after.games.map { it.name })
        assertTrue(after.games.last().bare)
        assertEquals(listOf("Torri di Carta"), after.collection.map { it.name })
        assertEquals("nessuna sleeve scalata né riservata", before.formats, after.formats)
        assertEquals(before.status(), after.status())
        assertEquals(listOf("12"), after.missingFrom(file).map { it.id })
        assertEquals(after, Backup.decode(Backup.encode(after)))
    }

    @Test fun riconosceIGiochiGiaPresentiAncheScrittiDiversamente() {
        val text = "objectname,objectid,own,originalname\nL'Isola Perduta – Città,1,1,Lost Island: City\nCastelli,2,1,Castles\nFari,3,1,Lighthouses"
        val file = Bgg.decode(text.encodeToByteArray(), "")
        val data = AppData(
            games = listOf(Game("a", "l isola perduta citta", mapOf("70x70" to 5), 1)),
            collection = listOf(SleevedGame("b", "CASTLES", 1, emptyList())),
        )
        assertEquals(mapOf("1" to BggMatch("l isola perduta citta", BggPlace.GAMES), "2" to BggMatch("CASTLES", BggPlace.COLLECTION)), data.matches(file))
        assertEquals(listOf("Fari"), data.missingFrom(file).map { it.name })
    }

    @Test fun unGiocoRinominatoSiRiconosceDalCodice() {
        val before = AppData().addFromBgg(file.games, mapOf("11" to BggPlace.GAMES, "12" to BggPlace.COLLECTION), 1_000)
        assertEquals(listOf("11", "12"), before.games.map { it.bgg } + before.collection.map { it.bgg })
        val renamed = before.saveGame(before.games.single().copy(name = "Le mie torri", needs = mapOf("70x70" to 5)))
        assertEquals(mapOf("11" to BggMatch("Le mie torri", BggPlace.GAMES), "12" to BggMatch("Torri di Carta: Ponti", BggPlace.COLLECTION)), renamed.matches(file))
        // Il codice segue il gioco in collezione e indietro.
        val used = renamed.removeGame(renamed.games.single().id, used = true, swipeId = "s")
        assertEquals(BggMatch("Le mie torri", BggPlace.COLLECTION), used.matches(file)["11"])
        assertEquals("11", used.undoSwipe("s").games.single().bgg)
        val collected = before.collectGame(before.games.single().id, "Torri mie", "c")
        assertEquals("11", collected.collection.last().bgg)
        assertEquals("11", collected.uncollect("c").games.single().bgg)
        // Un gioco con lo stesso nome ma un altro codice è un altro gioco.
        assertTrue(AppData(games = listOf(Game("a", "Wingspan", emptyMap(), 1, bgg = "99"))).matches(file).isEmpty())
        // Un file senza codici si confronta ancora per nome.
        val plain = Bgg.decode("objectname,own\nTorri di carta ponti,1\n1830,1".encodeToByteArray(), "")
        assertEquals(listOf(null, null), plain.games.map { it.code })
        assertEquals(1, before.matches(plain).size)
        assertNull(AppData().addFromBgg(plain.games, plain.games.associate { it.id to BggPlace.GAMES }).games.last().bgg)
    }

    @Test fun chiCEGiaPrendeIlCodice() {
        val text = "objectname,objectid,own,originalname\nCastelli,2,1,Castles\nFari,3,1,Fari"
        val file = Bgg.decode(text.encodeToByteArray(), "")
        val before = AppData(
            games = listOf(Game("a", "castles", mapOf("70x70" to 5), 1), Game("b", "Altro", emptyMap(), 2)),
            collection = listOf(SleevedGame("c", "FARI", 1, emptyList())),
        )
        val after = before.linkBgg(file)
        assertEquals(listOf("2", null, "3"), after.games.map { it.bgg } + after.collection.map { it.bgg })
        assertEquals("cambia solo il codice", before, after.copy(games = after.games.map { it.copy(bgg = null) }, collection = after.collection.map { it.copy(bgg = null) }))
        assertEquals("annullando lo swipe il codice resta", "2", before.removeGame("a", used = true, swipeId = "s").linkBgg(file).undoSwipe("s").games.first().bgg)
        assertNull("quello che è un altro gioco non lo prende", before.linkBgg(file, setOf("3")).collection.single().bgg)
    }

    @Test fun esportazioneTieneIlCodice() {
        val data = sample().addFromBgg(file.games, mapOf("11" to BggPlace.COLLECTION, "13" to BggPlace.GAMES), 1_796_600_000_000)
            .let { d -> d.copy(games = d.games.map { if (it.id == "g4") it.copy(bgg = "205059") else it }) }.removeGame("g4", used = true, swipeId = "s", now = 1_796_600_000_000)
        assertFalse("senza codici la colonna non c'è", Transfer.encode(sample(), FileKind.CSV).getValue(Part.DATA).decodeToString().contains("Codice BGG"))
        FileKind.entries.forEach { kind ->
            val back = Transfer.encode(data, kind).values.map { Transfer.decode(it, defaultFormats()) }.reduce(Incoming::plus).applyTo(AppData())
            assertEquals(data.games.map { it.name to it.bgg }, back.games.map { it.name to it.bgg })
            assertEquals(data.collection.map { Triple(it.name, it.bgg, it.lines) }, back.collection.map { Triple(it.name, it.bgg, it.lines) })
        }
        val odd = Transfer.decode("Tipo;Nome;Formato;Sleeves;Codice BGG\nGioco;Uno;70 x 70;5;boh".encodeToByteArray(), defaultFormats())
        assertNull("un codice sbagliato non ferma l'importazione", odd.data!!.games!!.single().bgg)
    }

    @Test fun finoADiecimilaSleevesPerFormato() {
        val data = AppData().addPacks("70x70", 50).saveGame(Game("a", "Carte a non finire", mapOf("70x70" to 1_500, "45x68" to MAX_NEED), 1_796_600_000_000))
        assertEquals(data, Backup.decode(Backup.encode(data)))
        val csv = Transfer.encode(data, FileKind.CSV).getValue(Part.DATA)
        assertEquals(data.games.map { it.needs }, Transfer.decode(csv, defaultFormats()).applyTo(AppData()).games.map { it.needs })
        assertEquals(3_500, data.of("70x70").free)
        assertThrows(TransferException::class.java) { Transfer.decode("Tipo;Nome;Formato;Sleeves\nGioco;Uno;70 x 70;10001".encodeToByteArray(), defaultFormats()) }
        // Con i prezzi più alti il totale non deve diventare negativo.
        assertTrue(List(5) { CostLine("a", null, MAX_NEED, MAX_PRICE, 1) }.cost().total > 0)
    }

    @Test fun inCollezioneSenzaScalareEIndietro() {
        val before = AppData().addFromBgg(file.games, file.games.associate { it.id to BggPlace.GAMES }, 1_000)
        val game = before.games[1]
        val moved = before.collectGame(game.id, "Ponti", "c1", 9_000)
        assertEquals(3, moved.games.size)
        assertEquals("Ponti" to true, moved.collection.single().let { it.name to it.bare })
        assertEquals(before, moved.undoCollect("c1", game))
        val back = moved.uncollect("c1", 10_000)
        assertEquals("Ponti", back.games.last().name)
        assertTrue(back.collection.isEmpty())
        // Con uno swipe ancora annullabile il gioco non deve finire due volte in elenco.
        val swiped = before.removeGame(game.id, used = true, swipeId = "s", now = 9_000)
        assertEquals(before, swiped.uncollect("s"))
        assertEquals("eliminando un formato i giochi da completare restano", 4, before.removeFormat("70x70").games.size)
    }

    @Test fun esportazioneTieneIGiochiSenzaSleeves() {
        val data = sample().setStock(mapOf("70x70" to 0)).markOwned().setOwned("70x70", true).copy(greyUnused = true)
            .addFromBgg(file.games, mapOf("11" to BggPlace.COLLECTION, "12" to BggPlace.GAMES, "13" to BggPlace.GAMES), 1_796_600_000_000)
        FileKind.entries.forEach { kind ->
            val back = Transfer.encode(data, kind).values.map { Transfer.decode(it, defaultFormats()) }.reduce(Incoming::plus).applyTo(AppData()).markOwned()
            assertEquals(data.games.map { it.name to it.needs }, back.games.map { it.name to it.needs })
            assertEquals(data.collection.map { it.name to it.lines }, back.collection.map { it.name to it.lines })
            assertEquals("$kind: un formato finito resta finito", data.formats, back.formats)
            assertTrue(back.greyUnused)
        }
    }

    @Test fun formatiMaiUsati() {
        val new = AppData(greyUnused = true)
        assertTrue(new.fresh)
        assertEquals(0, new.status().count { it.needsAttention || it.packsToBuy > 0 })
        assertTrue("chi aveva già l'app li vede rossi", AppData().status().all { it.level == Level.EMPTY && it.packsToBuy == 1 && !it.unused })
        // Avuto e finito: rosso.
        val finished = new.addPacks("70x70", 1).markOwned().takeSleeves("70x70", 100)
        assertEquals(Level.EMPTY, finished.of("70x70").level)
        assertEquals(1, finished.of("70x70").packsToBuy)
        assertFalse(finished.fresh)
        // Serve a un gioco: mancano sleeves, poi di nuovo grigio se il gioco si elimina.
        val wanted = new.saveGame(Game("g", "Uno", mapOf("70x70" to 30), 1))
        assertEquals(Level.MISSING, wanted.of("70x70").level)
        assertTrue(wanted.removeGame("g", used = false, swipeId = "s").of("70x70").unused)
        val used = wanted.removeGame("g", used = true, swipeId = "s")
        assertFalse(used.of("70x70").unused)
        assertTrue("annullando torna com'era", used.undoSwipe("s").removeGame("g", false, "t").of("70x70").unused)
        // Comprarne poche non fa partire un avviso.
        assertTrue(newlyLow(new, new.addSleeves("70x70", 40)).isEmpty())
        assertEquals(listOf("70x70"), newlyLow(new, wanted).map { it.id })
        // In una tabella scritta a mano uno zero vuol dire finito.
        val table = Transfer.decode("70 x 70;0\n45 x 68;5".encodeToByteArray(), new.formats).applyTo(new)
        assertEquals(setOf("70x70", "45x68"), table.status().filter { !it.unused }.map { it.id }.toSet())
    }

    @Test fun prezzoAggiuntoDopoEFormatoFinitoNelloStessoFile() {
        val line = CostLine("45 × 68", null, 110, 300, late = true)
        val data = sample().setStock(mapOf("70x70" to 0)).markOwned().setOwned("70x70", true).copy(
            collection = listOf(SleevedGame("a", "Torri di Carta", 1_796_600_000_000, listOf(line)), SleevedGame("b", "Mercanti d'Acqua", 1_796_600_000_000, emptyList())),
        )
        FileKind.entries.forEach { kind ->
            val back = Transfer.encode(data, kind).values.map { Transfer.decode(it, defaultFormats()) }.reduce(Incoming::plus).applyTo(AppData())
            assertEquals(data.collection.map { it.name to it.lines }, back.collection.map { it.name to it.lines })
            assertEquals("$kind: un formato finito resta finito", data.formats, back.formats)
        }
    }

    @Test fun iGiochiSenzaSleevesNonHannoPrezziDaAggiungere() {
        val before = priced().addFromBgg(file.games, mapOf("11" to BggPlace.COLLECTION), 1_000)
        val after = before.setPrice("45x68", null, 999)
        assertEquals(before.collection, after.completeCollection().collection)
        assertTrue(after.collectionFixes(before).isEmpty())
    }

    @Test fun giochiDivisiInGruppi() {
        val file = Bgg.decode(BGG.encodeToByteArray(), "")
        fun AppData.groups() = groupBgg(file, matches(file).keys).mapValues { (_, l) -> l.map { it.id } }
        assertEquals(mapOf(BggGroup.NEW to listOf("11", "12", "13", "14")), AppData().groups())
        val places = mapOf("11" to BggPlace.COLLECTION)
        val d = AppData().addFromBgg(file.games, places, 1_000).leaveOut(file.games, places)
        assertEquals(mapOf(BggGroup.KNOWN to listOf("11"), BggGroup.LEFT to listOf("12", "13", "14")), d.groups())
        assertEquals("senza scelte si è solo guardato", d, d.leaveOut(file.games, emptyMap()))
        assertEquals(setOf("13", "14"), d.leaveOut(file.games, mapOf("12" to BggPlace.GAMES)).leftOut - "11")
        assertEquals("uno aggiunto a mano conta come presente", BggGroup.KNOWN,
            d.saveGame(Game("a", "Wingspan", mapOf("45x68" to 10), 0)).groupBgg(file, d.saveGame(Game("a", "Wingspan", mapOf("45x68" to 10), 0)).matches(file).keys).entries.first { e -> e.value.any { it.id == "14" } }.key)
        assertEquals(d, Backup.decode(Backup.encode(d)))
    }
}
