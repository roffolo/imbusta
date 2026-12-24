package it.imbusta.app

import it.imbusta.app.data.*
import org.junit.Assert.*
import org.junit.Test

/** Come [branded], con il calcolatore acceso e qualche prezzo: manca quello del 57,5 × 89. */
fun priced(): AppData = branded().copy(costs = true)
    .setPrice("63_5x88", "may", 350).setPrice("63_5x88", "gam", 499).setPrice("45x68", null, 300).setPrice("41x63", null, 280)

class CostTest {
    private fun AppData.game(id: String) = games.first { it.id == id }
    private fun AppData.cost(id: String) = costLines(game(id)).cost()
    private fun AppData.price(id: String, brand: String? = null) = priceOf(formats.first { it.id == id }, brand)

    @Test fun giochiInOrdineDiPrezzo() {
        val d = priced() // g1 23,25 €, g3 4,68 €, g4 4,56 €, g2 senza prezzo
        fun ids(s: Sort) = d.gameStatus().sort(s, d).joinToString("") { it.game.id.drop(1) }
        val down = Sort().tap(SortKey.PRICE)
        assertEquals("prima i più cari", "1342", ids(down))
        assertEquals("senza prezzo resta in fondo", "4312", ids(down.tap(SortKey.PRICE)))
    }

    @Test fun prezziScrittiELetti() {
        assertEquals(listOf(350, 350, 350, 1200, 5, null, null, null, null), listOf("3,5", "3.50 €", "3,50", "12", "0,05", "", "3,505", "-2", "1.234,00").map(::cents))
        assertEquals("3,50\u00A0€", euro(350))
        assertEquals("1.234.567,08\u00A0€", euro(123_456_708))
        assertEquals("999,99\u00A0€", euro(MAX_PRICE))
        assertEquals("0,035\u00A0€", single(350, 100))
        assertEquals("0,03\u00A0€", single(300, 100))
        assertEquals("0,0998\u00A0€", single(499, 50))
        assertEquals("1,00\u00A0€", single(100, 1))
    }

    @Test fun costoDiUnaRigaArrotondatoAlCentesimo() {
        fun cost(n: Int, price: Int, pack: Int) = CostLine("a", null, n, price, pack).cost
        assertEquals(420, cost(120, 350, 100))
        assertEquals(1, cost(1, 50, 100)) // mezzo centesimo, in su
        assertEquals(0, cost(1, 49, 100))
        assertEquals(2325, cost(233, 499, 50))
        assertEquals(MAX_NEED.toLong() * MAX_PRICE, cost(MAX_NEED, MAX_PRICE, 1)!!.toLong())
        assertNull(CostLine("a", null, 10).cost)
    }

    @Test fun costoSommaFormatiEMarche() {
        val d = priced()
        assertEquals(Cost(2325, 1, 1), d.cost("g1")) // 233 Gamegenic da 50
        assertEquals(Cost(330 + 126, 2, 2), d.cost("g4")) // 110 × 0,03 + 36 Mayday × 0,035
        assertEquals("manca il prezzo", costText(d.cost("g2")))
        assertEquals("almeno 1,26\u00A0€", costText(d.setPrice("45x68", null, null).cost("g4")))
    }

    @Test fun prezzoCambiatoNelGioco() {
        val d = priced()
        val game = d.game("g4").copy(prices = mapOf("63_5x88" to 400))
        val only = d.savePriced(game)
        assertEquals("in Impostazioni non cambia", 350, only.price("63_5x88", "may"))
        assertEquals(Cost(330 + 144, 2, 2), only.cost("g4"))
        assertTrue("uguale al predefinito: non è suo", d.savePriced(d.game("g4").copy(prices = mapOf("63_5x88" to 350))).game("g4").prices.isEmpty())
    }

    @Test fun prezzoCheMancavaVaNelleImpostazioni() {
        val d = priced()
        val after = d.savePriced(d.game("g2").copy(prices = mapOf("57_5x89" to 320)))
        assertEquals(320, after.price("57_5x89"))
        assertTrue(after.game("g2").prices.isEmpty())
    }

    @Test fun imbustatoFinisceInCollezioneConIlPrezzoFermo() {
        val before = priced()
        val d = before.removeGame("g4", used = true, swipeId = "s1", now = 5)
        val sleeved = d.collection.single()
        assertEquals(listOf(CostLine("45 × 68", null, 110, 300), CostLine("63,5 × 88", "Mayday", 36, 350)), sleeved.lines)
        assertEquals(listOf<Any>("Le case della follia", 5L, 146, 456), listOf(sleeved.name, sleeved.at, sleeved.count, sleeved.cost.total))
        val later = d.setPrice("45x68", null, 900).removeBrand("63_5x88", "may", keep = false).removeFormat("45x68")
        assertEquals(sleeved, later.collection.single())
        assertEquals(before, d.undoSwipe("s1"))
        assertTrue(before.removeGame("g4", used = false, swipeId = "s1").collection.isEmpty())
    }

    @Test fun ilPrezzoCheMancavaSiAggiungeDopo() {
        val d = priced().setPrice("63_5x88", "may", null).removeGame("g4", used = true, swipeId = "s1").removeGame("g2", used = true, swipeId = "s2")
        assertEquals("senza prezzi nuovi non cambia nulla", d, d.completeCollection())
        // Un'altra marca dello stesso formato, e le sleeves senza marca, non c'entrano.
        assertEquals(d.collection, d.setPrice("63_5x88", "gam", 1).setPrice("63_5x88", null, 2).completeCollection().collection)
        val done = d.setPrice("63_5x88", "may", 400).setPrice("45x68", null, 900).completeCollection()
        assertEquals(listOf(CostLine("45 × 68", null, 110, 300), CostLine("63,5 × 88", "Mayday", 36, 400, late = true)), done.collection[0].lines)
        assertNull(done.collection[1].lines[0].price)
        val later = done.setPrice("63_5x88", "may", 999).completeCollection()
        assertEquals("aggiunto una volta, non cambia più", done.collection, later.collection)
        // Il prezzo è quello del pack di oggi.
        val half = d.editFormat("57_5x89", 57.5, 89.0, "", 50).setPrice("57_5x89", null, 200).completeCollection()
        assertEquals(848, half.collection[1].cost.total)
        FileKind.entries.forEach { assertEquals(done.collection.map { g -> g.lines }, move(done, it, AppData()).collection.map { g -> g.lines }) }
    }

    @Test fun correggeSoloIPrezziAggiuntiDopo() {
        // g4: 45 × 68 con il prezzo del giorno, Mayday aggiunto dopo per sbaglio a 35 €.
        val d = priced().setPrice("63_5x88", "may", null).removeGame("g4", used = true, swipeId = "s1").setPrice("63_5x88", "may", 3500).completeCollection()
        val next = d.setPrice("63_5x88", "may", 350).setPrice("45x68", null, 999)
        val fix = next.collectionFixes(d).single()
        assertEquals(listOf(330 + 1260, 330 + 126), listOf(fix.game.cost.total, fix.fixed.cost.total))
        assertEquals(330 + 126, next.correctCollection(listOf(fix)).collection[0].cost.total)
        assertTrue("un altro prezzo non c'entra", d.setPrice("45x68", null, 999).collectionFixes(d).isEmpty())
        assertTrue("cancellarlo non lo toglie", d.setPrice("63_5x88", "may", null).collectionFixes(d).isEmpty())
        val cleared = d.setPrice("63_5x88", "may", null)
        assertEquals("cancellato e poi riscritto", 1, cleared.setPrice("63_5x88", "may", 350).collectionFixes(cleared).size)
        // Detto di no una volta, non si richiede finché il prezzo non cambia ancora.
        assertTrue(next.setPrice("70x70", null, 5).collectionFixes(next).isEmpty())
    }

    @Test fun marcaEliminataOFormatoEliminatoTolgonoIlPrezzoDelGioco() {
        val d = priced().let { it.savePriced(it.game("g4").copy(prices = mapOf("63_5x88" to 400, "45x68" to 250))) }
        assertEquals(mapOf("45x68" to 250), d.removeBrand("63_5x88", "may", keep = false).game("g4").prices)
        assertEquals(mapOf("63_5x88" to 400), d.removeFormat("45x68").game("g4").prices)
    }

    @Test fun laPrimaMarcaPrendeIlPrezzoDelleSenzaMarca() {
        val d = priced()
        assertEquals(300, d.addBrand("45x68", Brand("x", "Sleeve Kings", 0), takeLoose = true).price("45x68", "x"))
        assertEquals(410, d.addBrand("45x68", Brand("x", "Sleeve Kings", 0, price = 410), takeLoose = true).price("45x68", "x"))
    }

    @Test fun ordineDellaCollezione() {
        fun game(name: String, at: Long, price: Int?) = SleevedGame(name, name, at, listOf(CostLine("a", null, 100, price)))
        val all = listOf(game("Èla", 1, 300), game("Zeta", 2, null), game("Alfa", 3, 200), game("fuga", 4, 900))
        fun names(sort: CollectionSort) = all.sort(sort).joinToString(" ") { it.name }
        var sort = CollectionSort()
        assertEquals("fuga Alfa Zeta Èla", names(sort))
        sort = sort.tap(CollectionKey.NAME)
        assertEquals("Alfa Èla fuga Zeta", names(sort))
        sort = sort.tap(CollectionKey.PRICE)
        assertEquals("fuga Èla Alfa Zeta", names(sort))
        assertEquals("Alfa Èla fuga Zeta", names(sort.tap(CollectionKey.PRICE)))
        assertEquals(listOf("fuga"), all.named(" FU ").map { it.name })
    }

    @Test fun ilSalvataggioRifiutaPrezziImpossibili() {
        val d = priced().removeGame("g4", used = true, swipeId = "s1")
        assertEquals(d, Backup.decode(Backup.encode(d)))
        assertTrue(runCatching { Backup.decode(Backup.encode(d.setPrice("45x68", null, 0))) }.isFailure)
        assertTrue(runCatching { Backup.decode(Backup.encode(d.copy(collection = listOf(d.collection[0].copy(name = ""))))) }.isFailure)
    }

    @Test fun unaCollezioneImportataNonChiedeIlSondaggio() {
        val d = priced().copy(collection = List(6) { SleevedGame("c$it", "Gioco $it", 1_797_600_000_000, listOf(CostLine("45 × 68", null, 100, 300))) })
        assertTrue(d.asksSurvey)
        val back = move(d, FileKind.CSV, AppData())
        assertEquals(6 to false, back.collection.size to back.asksSurvey)
        assertTrue("con pochi giochi si potrà chiedere più avanti", !move(d.copy(collection = d.collection.take(3)), FileKind.CSV, AppData()).surveyed)
    }

    private fun move(data: AppData, kind: FileKind, to: AppData) =
        Transfer.encode(data, kind).values.map { Transfer.decode(it, to.formats) }.reduce(Incoming::plus).applyTo(to)

    @Test fun esportaPrezziECollezione() {
        // Il formato della collezione non esiste più, e un gioco ha un prezzo solo suo.
        val d = priced().let { it.savePriced(it.game("g1").copy(prices = mapOf("63_5x88" to 550))) }
            .removeGame("g4", used = true, swipeId = "s1", now = 1_796_600_000_000)
            .removeGame("g2", used = true, swipeId = "s2", now = 1_796_700_000_000).removeFormat("57_5x89")
        fun AppData.prices() = formats.map { f -> Triple(f.name, f.price, f.brands.map { Triple(it.name, it.pack, it.price) }) }
        fun AppData.sleeved() = collection.map { Triple(it.name, it.at, it.lines) }
        val other = AppData().setPrice("70x70", null, 111).copy(collection = listOf(SleevedGame("z", "Vecchio", 1, listOf(CostLine("a", null, 1)))))
        FileKind.entries.forEach { kind ->
            val back = move(d, kind, other)
            assertEquals(kind.name, d.prices(), back.prices())
            assertEquals(d.sleeved(), back.sleeved())
            assertEquals(d.games.map { it.name to it.prices }, back.games.map { it.name to it.prices })
            assertTrue(back.costs)
        }
    }

    @Test fun unFileSenzaPrezziNonLiCancella() {
        val here = priced().removeGame("g4", used = true, swipeId = "s1")
        fun read(text: String) = Transfer.decode(text.encodeToByteArray(), here.formats).applyTo(here)
        val old = read("Tipo;Nome;Formato;Sleeves;Inserito\nMagazzino;;45 x 68;7;\nGioco;Azul;45 x 68;5;")
        assertEquals(300, old.price("45x68"))
        assertEquals(here.collection, old.collection)
        val table = read("Formato;Sleeves;Marca\n45 x 68;7;\n63,5 x 88;9;Mayday")
        assertEquals(listOf(300, 350), listOf(table.price("45x68"), table.formats.first { it.id == "63_5x88" }.brands.first { it.name == "Mayday" }.price))
        assertEquals(415, read("Formato;Sleeves;Prezzo pack\n45 x 68;7;4,15 €").price("45x68"))
        val error = assertThrows(TransferException::class.java) { read("Formato;Sleeves;Prezzo pack\n45 x 68;7;tanto") }
        assertTrue(error.message!!, "\"tanto\" non è un prezzo valido" in error.message!!)
    }

    @Test fun senzaPrezziIlFileRestaQuelloDiPrima() {
        val text = Transfer.encode(sample(), FileKind.CSV).getValue(Part.DATA).decodeToString()
        assertFalse("Prezzo" in text)
    }

    @Test fun rinominareNonStaccaLaCollezione() {
        val all = priced().setPrice("63_5x88", "may", null).setPrice("45x68", null, null)
        val d = all.removeGame("g4", used = true, swipeId = "s", now = 1)
            .editFormat("63_5x88", 63.5, 88.0, "Standard", 100)
            .let { d -> d.editBrand("63_5x88", d.formats.first { it.id == "63_5x88" }.brands.first { it.id == "may" }.copy(name = "Mayday Premium")) }
        assertEquals(listOf("45 × 68", "63,5 × 88 Standard, Mayday Premium"), d.collection[0].lines.map { it.name })
        val done = d.setPrice("63_5x88", "may", 350).completeCollection()
        assertEquals(350, done.collection[0].lines[1].price)
        // "Lasciali come sono" vale anche dopo un cambio di nome: rinominare non è cambiare un prezzo.
        val kept = done.setPrice("63_5x88", "may", 400)
        assertEquals(1, kept.collectionFixes(done).size)
        assertTrue(kept.editFormat("63_5x88", 63.5, 88.0, "Altro", 100).collectionFixes(kept).isEmpty())
    }

    @Test fun laRicercaNonGuardaGliAccenti() {
        val d = AppData(
            games = listOf(Game("a", "Pokémon", mapOf("45x68" to 1), 0), Game("b", "Perù", emptyMap(), 0)),
            collection = listOf(SleevedGame("c", "Città", 0, emptyList())),
        )
        assertEquals(listOf("Pokémon"), d.gameStatus().search("pokemon", d.formats).map { it.game.name })
        assertEquals(listOf("Perù"), d.gameStatus().search("PERÙ", d.formats).map { it.game.name })
        assertEquals(1, d.collection.named(" citta").size)
        assertEquals(1, d.status().search("63.5 x 88 perf").size)
    }

    // --- prezzo generale ---

    @Test fun prezzoGeneralePerChiNonHaIlSuo() {
        val d = priced().copy(basePrice = 500)
        assertEquals("il suo vince", 350, d.price("63_5x88", "may"))
        assertEquals("gli altri usano il generale", 500, d.price("57_5x89"))
        val all = d.copy(customPrices = false)
        assertEquals("generale: uguale per tutti", listOf(500, 500), listOf(all.price("63_5x88", "may"), all.price("57_5x89")))
        assertEquals("i prezzi scritti restano", 350, all.copy(customPrices = true).price("63_5x88", "may"))
        assertNull(d.copy(customPrices = false, basePrice = null).price("63_5x88", "may"))
        assertTrue(d.games.all { d.costLines(it).cost().complete })
        // Marca nuova senza prezzo.
        val new = d.addBrand("57_5x89", Brand("n", "Nuova", 0, 50, null))
        assertEquals(500, new.price("57_5x89", "n"))
        assertEquals(600, new.setPrice("57_5x89", "n", 600).price("57_5x89", "n"))
    }

    @Test fun unPrezzoDiversoDalGeneralePassaAiPersonalizzati() {
        val d = AppData(customPrices = false, basePrice = 350)
        assertSame(d, d.learnPrice("45x68", null, null))
        assertSame(d, d.learnPrice("45x68", null, 350))
        val own = d.learnPrice("45x68", null, 400)
        assertTrue(own.customPrices)
        assertEquals(listOf(400, 350), listOf(own.price("45x68"), own.price("41x63")))
    }

    @Test fun conIlGeneraleIlPrezzoDiUnGiocoRestaSuo() {
        val d = priced().copy(basePrice = 350, customPrices = false)
        val game = d.game("g4").copy(prices = mapOf("45x68" to 400))
        val saved = d.savePriced(game)
        assertEquals(mapOf("45x68" to 400), saved.game("g4").prices)
        assertFalse(saved.customPrices)
    }

    @Test fun ilGeneraleCompletaLaCollezioneESiCorregge() {
        val d = priced().setPrice("45x68", null, null).removeGame("g3", used = true, swipeId = "s1")
        val done = d.copy(basePrice = 3500).completeCollection()
        assertTrue(done.collection[0].cost.complete)
        assertEquals(1, done.copy(basePrice = 350).collectionFixes(done).size)
    }

    @Test fun ilGeneralePassaDaUnTelefonoAllAltro() {
        val new = AppData(customPrices = false)
        listOf(priced().copy(basePrice = 420), priced().copy(basePrice = 420, customPrices = false), new).forEach { d ->
            FileKind.entries.forEach { kind ->
                val back = move(d, kind, AppData(basePrice = 999))
                assertEquals(listOf<Any?>(d.basePrice, d.customPrices), listOf<Any?>(back.basePrice, back.customPrices))
            }
            val back = Backup.decode(Backup.encode(d))
            assertEquals(listOf<Any?>(d.basePrice, d.customPrices), listOf<Any?>(back.basePrice, back.customPrices))
        }
        // Solo il magazzino, su un telefono nuovo: i prezzi che contiene devono contare.
        val data = Transfer.encode(priced(), FileKind.CSV).getValue(Part.DATA)
        assertTrue(Transfer.decode(data, new.formats).applyTo(new).customPrices)
        assertFalse("il generale di qui resta", Transfer.decode(data, new.formats).applyTo(new.copy(basePrice = 300)).customPrices)
        assertFalse(Transfer.decode(Transfer.encode(new, FileKind.CSV).getValue(Part.DATA), new.formats).applyTo(new).customPrices)
    }

    @Test fun chiAvevaGiaLAppRitrovaISuoiPrezzi() {
        fun old(d: AppData) = Backup.decode(Backup.encode(d).lines().filter { "customPrices" !in it && "basePrice" !in it }.joinToString("\n"))
        assertTrue(old(priced()).customPrices)
        assertFalse("nessun prezzo scritto", old(sample()).customPrices)
        assertNull(old(priced()).basePrice)
    }

    // --- correggere e togliere dalla collezione ---

    /** g4 imbustato: 110 × 45 × 68 senza marca e 36 × 63,5 × 88 Mayday. */
    private fun sleeved() = priced().removeGame("g4", used = true, swipeId = "s1")
    private fun AppData.stock(id: String, brand: String? = null) = formats.first { it.id == id }.let { f -> f.brands.firstOrNull { it.id == brand }?.stock ?: f.stock }

    @Test fun correggereNonToccaIlRestoESiEsporta() {
        val d = sleeved()
        val game = d.collection.single()
        val fixed = game.copy(name = "Altro", lines = game.lines.map { it.copy(price = 222, late = false) })
        val next = d.editSleeved(fixed)
        assertEquals(listOf(fixed), next.collection)
        assertEquals(d.copy(collection = emptyList()), next.copy(collection = emptyList()))
        assertEquals("un prezzo corretto non segue le impostazioni", next.collection, next.setPrice("45x68", null, 999).completeCollection().collection)
        FileKind.entries.forEach { assertEquals(fixed.lines, move(next, it, AppData()).collection.single().lines) }
    }

    @Test fun toglieERimetteLeSleevesInCasa() {
        val d = sleeved()
        val all = d.removeSleeved("s1", listOf(110, 30), again = false, newId = "n")
        assertEquals(listOf(d.stock("45x68") + 110, d.stock("63_5x88", "may") + 30, d.stock("63_5x88", "gam")), listOf(all.stock("45x68"), all.stock("63_5x88", "may"), all.stock("63_5x88", "gam")))
        assertTrue(all.collection.isEmpty() && all.games == d.games)
        assertEquals("annullare lo swipe le rimetterebbe due volte", all, all.undoSwipe("s1"))
        assertEquals("mai più di quelle usate", d.stock("45x68") + 110, d.removeSleeved("s1", listOf(900, 0), false, "n").stock("45x68"))
        assertEquals("non tornano", d.formats, d.removeSleeved("s1", listOf(0, 0), again = false, newId = "n").formats)
    }

    @Test fun rimetteIlGiocoTraQuelliDaImbustare() {
        val before = priced()
        val d = sleeved().removeSleeved("s1", listOf(110, 36), again = true, newId = "n", now = 5)
        val game = d.games.last()
        assertEquals(listOf<Any?>("n", before.game("g4").needs, "may"), listOf<Any?>(game.id, game.needs, game.brands["63_5x88"]))
        assertEquals(before.formats.map { it.stock to it.brands }, d.formats.map { it.stock to it.brands })
        assertTrue(d.collection.isEmpty())
    }

    @Test fun formatoOMarcaEliminatiNonTornano() {
        val d = sleeved().removeBrand("63_5x88", "may", keep = false)
        assertNull(d.placeOf(d.collection.single().lines[1]))
        val next = d.removeSleeved("s1", listOf(110, 36), again = true, newId = "n")
        assertEquals(d.formats.first { it.id == "63_5x88" }, next.formats.first { it.id == "63_5x88" })
        assertEquals(mapOf("45x68" to 110), next.games.last().needs)
    }
}
