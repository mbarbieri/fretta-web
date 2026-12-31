package fretta.lesson

/**
 * Sceglie le progressioni di accordi. Una non riuscita si ripete subito, una volta sola; poi i ripassi del giorno, poi le novità
 * nell'ordine del percorso, poi quelle che si sanno meno.
 */
class ChordPlanner(private val progress: Progress, private val today: Int, private val only: Skill? = null) {
    private val all = if (only == null) progressions else progressions.filter { it in only.items }
    private val played = ArrayList<Pair<Progression, Boolean>>()

    fun next(): Question {
        val last = played.lastOrNull()
        if (last != null && !last.second && played.count { it.first == last.first } == 1) return Question(last.first, Kind.PRACTICE)
        val seen = played.map { it.first }
        due(progress, today).filter { it in all && it !in seen }.minByOrNull { progress.of(it)!!.box }?.let { return Question(it, Kind.REVIEW) }
        (if (only == null) Skill.chords.filter(progress::open) else listOf(only)).flatMap { it.items }.firstOrNull { progress.of(it) == null }?.let { return Question(it, Kind.NEW) }
        val known = all.filter { progress.of(it) != null }
        val item = known.filter { it != last?.first }.ifEmpty { known }.minByOrNull { p -> seen.count { it == p } * 10 + progress.of(p)!!.box }!!
        return Question(item, if (item in seen) Kind.PRACTICE else Kind.REVIEW)
    }

    fun answered(progression: Progression, clean: Boolean) { played += progression to clean }

    companion object {
        private val progressions = Skill.chords.flatMap { it.items }.filterIsInstance<Progression>()

        fun due(progress: Progress, today: Int) = progressions.filter { p -> progress.of(p).let { it != null && it.due <= today } }
    }
}
