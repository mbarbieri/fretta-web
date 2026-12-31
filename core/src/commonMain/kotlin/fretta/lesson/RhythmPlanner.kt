package fretta.lesson

/**
 * Sceglie i giri a tempo. Un tempo nuovo arriva solo quando quello più lento è riuscito.
 * Un giro non riuscito si ripete subito; dopo tre di fila si rallenta, se c'è un tempo più lento.
 */
class RhythmPlanner(private val progress: Progress, private val today: Int, private val only: Skill? = null) {
    private val beats = (if (only == null) Skill.rhythm else listOf(only)).flatMap { it.items }.filterIsInstance<Beat>()
    private val played = ArrayList<Pair<Beat, Boolean>>()

    fun next(): Question {
        val last = played.lastOrNull()
        if (last != null && !last.second) {
            val fails = played.takeLastWhile { it == last }.size
            return Question(if (fails % MAX_FAILS == 0) slower(last.first) ?: last.first else last.first, Kind.PRACTICE)
        }
        val known = beats.filter { progress.of(it) != null }
        val seen = played.map { it.first }
        val due = known.filter { it !in seen && progress.of(it)!!.due <= today }.minByOrNull { progress.of(it)!!.box }
        val new = (if (only == null) Skill.rhythm.filter(progress::open) else listOf(only)).firstNotNullOfOrNull(::newIn)
        return when {
            due != null && (new == null || seen.distinct().size < REVIEWS_FIRST) -> Question(due, Kind.REVIEW)
            new != null -> Question(new, Kind.NEW)
            else -> {
                val item = known.filter { it != last?.first }.ifEmpty { known }.minByOrNull { b -> seen.count { it == b } * 10 + progress.of(b)!!.box }!!
                Question(item, if (item in seen) Kind.PRACTICE else Kind.REVIEW)
            }
        }
    }

    fun answered(beat: Beat, clean: Boolean) { played += beat to clean }

    /** Il primo tempo mai provato, se quello prima è riuscito l'ultima volta. */
    private fun newIn(skill: Skill): Beat? {
        val index = skill.items.indexOfFirst { progress.of(it) == null }
        if (index < 0) return null
        return (skill.items[index] as Beat).takeIf { index == 0 || progress.of(skill.items[index - 1])!!.answers.last().clean }
    }

    private fun slower(beat: Beat): Beat? = beats.filter { it.perBeat == beat.perBeat && it.bpm < beat.bpm }.maxByOrNull { it.bpm }

    private companion object {
        const val MAX_FAILS = 3
        const val REVIEWS_FIRST = 3
    }
}
