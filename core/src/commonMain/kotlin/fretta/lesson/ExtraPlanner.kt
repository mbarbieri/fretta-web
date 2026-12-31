package fretta.lesson

/**
 * Sceglie gli esercizi più lunghi: accordi, sequenze, bending, frasi, improvvisazione. Uno non riuscito si ripete subito, una volta sola;
 * poi i ripassi del giorno, poi le novità nell'ordine del percorso, poi quelli che si sanno meno.
 * Nella lezione del giorno le novità sono quelle dei livelli: gli accordi, che si cominciano quando si vuole, tornano solo come ripasso.
 */
class ExtraPlanner(private val progress: Progress, private val today: Int, private val only: Skill? = null) {
    private val skills = if (only == null) Skill.extras else listOf(only)
    private val all = skills.flatMap { it.items }
    private val played = ArrayList<Pair<Item, Boolean>>()

    /** Quanti esercizi mettere nella lezione del giorno: i ripassi, o una novità, ma non più di due. */
    fun daily() = (due().size + if (new() == null) 0 else 1).coerceAtMost(MAX_DAILY)

    fun next(): Question {
        val last = played.lastOrNull()
        if (last != null && !last.second && played.count { it.first == last.first } == 1) return Question(last.first, Kind.PRACTICE)
        val seen = played.map { it.first }
        due().filter { it !in seen }.minByOrNull { progress.of(it)!!.box }?.let { return Question(it, Kind.REVIEW) }
        new()?.let { return Question(it, Kind.NEW) }
        val known = all.filter { progress.of(it) != null }
        val item = known.filter { it != last?.first }.ifEmpty { known }.minByOrNull { p -> seen.count { it == p } * 10 + progress.of(p)!!.box }!!
        return Question(item, if (item in seen) Kind.PRACTICE else Kind.REVIEW)
    }

    fun answered(item: Item, clean: Boolean) { played += item to clean }

    private fun due() = all.filter { p -> progress.of(p).let { it != null && it.due <= today } }
    private fun new() = skills.filter { only != null || it.level > 0 && progress.open(it) }.flatMap { it.items }.firstOrNull { progress.of(it) == null }

    private companion object {
        const val MAX_DAILY = 2
    }
}
