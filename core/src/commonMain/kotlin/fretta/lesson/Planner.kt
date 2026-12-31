package fretta.lesson

import kotlin.random.Random

enum class Kind { NEW, REVIEW, PRACTICE }

data class Question(val item: Item, val kind: Kind)

/**
 * Sceglie una nota da trovare alla volta, guardando come sono andate le precedenti: prima ciò che va ripetuto adesso, poi i ripassi
 * del giorno e le novità alternate, poi le note che si sanno meno.
 * Una nota nuova si chiede senza spiegarla: chi la sa già risponde subito e passa avanti, agli altri la lezione la mostra.
 */
class Planner(private val progress: Progress, private val today: Int, private val random: Random) {
    private class Seen(var count: Int, var last: Int, var again: Int?)

    private val seen = HashMap<Note, Seen>()
    private var index = 0
    private var lastNew = -NEW_GAP
    private var hard = 0

    fun next(): Question {
        val previous = seen.entries.maxByOrNull { it.value.last }?.key
        val again = seen.filter { (item, s) -> item != previous && s.again.let { it != null && it <= index } }.minByOrNull { it.value.again!! }?.key
        val known = notes.filter { progress.of(it) != null }
        val due = known.filter { it !in seen && progress.of(it)!!.due <= today }.shuffled(random)
            .minByOrNull { progress.of(it)!!.let { r -> r.box * 100_000 - (r.typicalMs() ?: 0) } }
        val new = newItem()
        val question = when {
            again != null -> Question(again, Kind.PRACTICE)
            new != null && (index - lastNew >= NEW_GAP || due == null && known.all { it in seen }) && known.size - seen.size < REVIEWS_FIRST -> Question(new, Kind.NEW)
            due != null -> Question(due, Kind.REVIEW)
            new != null && known.none { it != previous } -> Question(new, Kind.NEW)
            else -> {
                // Quelle viste meno in questa lezione, e tra loro le più deboli.
                val choices = known.filter { it != previous }.ifEmpty { known }.shuffled(random)
                val item = choices.minByOrNull { (seen[it]?.count ?: 0) * 10 + progress.of(it)!!.box }!!
                Question(item, if (item in seen) Kind.PRACTICE else Kind.REVIEW)
            }
        }
        if (question.kind == Kind.NEW) lastNew = index
        return question
    }

    /** Da chiamare dopo ogni risposta. Quella sbagliata torna dopo due domande, quella nuova e giusta dopo quattro. */
    fun answered(question: Question, clean: Boolean) {
        val s = seen.getOrPut(question.item as Note) { Seen(0, index, null) }
        s.count++
        s.last = index
        s.again = when {
            !clean -> index + 3
            question.kind == Kind.NEW -> index + 5
            else -> null
        }
        if (question.kind == Kind.NEW && !clean) hard++
        index++
    }

    private fun newItem(): Note? {
        if (hard >= MAX_HARD || notes.count { progress.of(it)?.answers?.firstOrNull()?.day == today } >= MAX_NEW) return null
        return Skill.notes.filter(progress::open).flatMap { it.items }.firstOrNull { progress.of(it) == null } as Note?
    }

    private companion object {
        val notes = Skill.notes.flatMap { it.items }.filterIsInstance<Note>()
        const val NEW_GAP = 3
        /** In una lezione, quante note nuove davvero nuove e quante in tutto. */
        const val MAX_HARD = 4
        const val MAX_NEW = 10
        /** Con molti ripassi arretrati le novità aspettano. */
        const val REVIEWS_FIRST = 12
    }
}
