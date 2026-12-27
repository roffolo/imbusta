package it.imbusta.app.data

// Quando ricordare di esportare e come tenere le copie automatiche.

private const val DAY = 86_400_000L

/** Quanto dura "Più tardi". */
const val POSTPONE = 7 * DAY

/** Da quanti giochi vale la pena di chiedere la prima esportazione. */
const val COPY_AFTER = 3

/** Quante copie automatiche restano nella cartella, una per giorno. */
const val COPIES_KEPT = 5

/** Solo ciò che finisce in un'esportazione: chiudere un avviso o cambiare ordine non è una modifica da salvare. */
private fun AppData.content() = copy(
    history = emptyList(), lastExport = null, thanked = 0, surveyed = false, lowSort = LowSort.SIZE, largestFirst = false, detailed = false, offered = emptySet(),
    costsAsked = true, leftOut = emptySet(), touched = null, postponed = null, copyFolder = null, copyPlace = "", lastCopy = null, toCopy = false, copyFailed = false,
)

fun AppData.sameContent(other: AppData) = content() == other.content()

/** Segna che rispetto a [before] c'è qualcosa di nuovo da salvare. */
fun AppData.trackChanges(before: AppData, now: Long): AppData =
    if (sameContent(before)) this else copy(touched = touched ?: now, toCopy = true)

/** L'esportazione di [saved] è riuscita. */
fun AppData.exported(saved: AppData, now: Long): AppData =
    copy(lastExport = now, touched = if (sameContent(saved)) null else now, postponed = null)

fun AppData.postponeCopy(now: Long): AppData = copy(postponed = now + POSTPONE)

/** In dashboard c'è l'avviso di esportare? Con le copie automatiche non serve. */
fun AppData.asksCopy(now: Long): Boolean {
    val days = remind.days ?: return false
    val changed = touched ?: return false
    if (copyFolder != null) return false
    // Con l'orologio spostato in avanti e poi rimesso a posto non deve restare zitto per anni.
    if (postponed != null && now < postponed && postponed - now <= POSTPONE) return false
    return if (lastExport == null) games.size + collection.size >= COPY_AFTER && now - changed >= DAY
    else now - lastExport >= days * DAY
}

private val copyName = Regex("""imbusta-copia-\d{4}-\d{2}-\d{2}\.xlsx""")

/** Una copia al giorno: quella di oggi si riscrive. [day] è come 2026-12-22. */
fun copyFile(day: String) = "imbusta-copia-$day.xlsx"

/** Tra i file della cartella, le copie automatiche di troppo. Gli altri file non si toccano mai. */
fun oldCopies(names: List<String>): List<String> = names.filter(copyName::matches).sortedDescending().drop(COPIES_KEPT)
