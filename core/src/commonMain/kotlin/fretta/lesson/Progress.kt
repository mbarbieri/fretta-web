package fretta.lesson

import kotlin.math.roundToInt

/** Una risposta: il giorno, se era giusta al primo colpo e senza aiuti, e quanti millisecondi ([ms], null se non si sono
 * misurati): per una nota il tempo per trovarla, per un giro a tempo la distanza media dal battito. */
data class Answer(val day: Int, val clean: Boolean, val ms: Int?)

/**
 * Che cosa si sa di una nota. [box] è il gradino del ripasso, [due] il giorno in cui torna, [moved] l'ultimo giorno in cui
 * il gradino è cambiato: in un giorno si sale una volta sola.
 */
data class Record(val box: Int, val due: Int, val moved: Int, val answers: List<Answer>) {
    /** Il tempo tipico delle ultime risposte giuste. */
    fun typicalMs(answers: List<Answer> = this.answers.takeLast(RECENT)) = median(answers.filter { it.clean }.mapNotNull { it.ms })

    companion object {
        const val RECENT = 5
    }
}

/** Una lezione finita. [score] e [ms] riguardano solo le note sulla tastiera: null se erano troppo poche. */
data class LessonResult(val day: Int, val score: Int?, val ms: Int?)

fun median(values: List<Int>): Int? = if (values.isEmpty()) null else values.sorted()[values.size / 2]

/** I progressi. Ogni giorno è un numero, contato dal 1º gennaio 1970. Si salvano come testo, una riga per cosa. */
class Progress(saved: String = "") {
    private val records = LinkedHashMap<String, Record>()
    private val dayList = LinkedHashSet<Int>()
    private val lessonList = ArrayList<LessonResult>()

    val days: Set<Int> get() = dayList
    val lessons: List<LessonResult> get() = lessonList

    init {
        for (line in saved.lines()) read(line.split("|"))
    }

    fun of(item: Item): Record? = records[item.id]

    /** Registra la risposta a [item] e decide quando torna. */
    fun answer(item: Item, clean: Boolean, ms: Int?, today: Int) {
        val old = records[item.id]
        val slow = ms != null && ms > SLOW_MS
        val answers = (old?.answers.orEmpty() + Answer(today, clean, ms)).takeLast(KEPT)
        records[item.id] = when {
            !clean -> Record(0, today + 1, today, answers)
            // Giusta e veloce la prima volta che si incontra: la si sapeva già.
            old == null -> if (slow) Record(0, today + 1, today, answers) else Record(1, today + INTERVALS[1], today, answers)
            old.moved == today || old.due > today -> old.copy(answers = answers)
            else -> {
                val box = (old.box + 1).coerceAtMost(INTERVALS.lastIndex)
                // Una nota giusta ma lenta torna presto lo stesso.
                Record(box, today + if (slow) 1 else INTERVALS[box], today, answers)
            }
        }
    }

    fun addDay(day: Int) { dayList += day }

    fun addLesson(result: LessonResult) { lessonList += result }

    /** Una nota è acquisita quando è stata giusta in due giorni diversi, o subito la prima volta. */
    fun acquired(item: Item) = (of(item)?.box ?: 0) >= 1

    fun acquired(skill: Skill) = skill.items.all(::acquired)

    /** Un'abilità si apre quando quella prima è stata incontrata per intero e quasi tutta acquisita. Un errore di oggi non la richiude. */
    fun open(skill: Skill): Boolean = skill.items.any { of(it) != null } ||
        skill.after.let { before -> before == null || open(before) && before.items.all { of(it) != null } && before.items.count { !acquired(it) } <= 1 }

    /** Da 0 a 1: metà per averla incontrata, tutta per averla acquisita. */
    fun fraction(skill: Skill) = skill.items.sumOf { if (acquired(it)) 1.0 else if (of(it) != null) 0.5 else 0.0 } / skill.items.size

    fun save(): String = buildString {
        append("fretta-web|1\n")
        for ((id, r) in records) append("nota|$id|${r.box}|${r.due}|${r.moved}|${r.answers.joinToString(",") { "${it.day}:${if (it.clean) 1 else 0}:${it.ms ?: ""}" }}\n")
        for (day in dayList) append("giorno|$day\n")
        for (l in lessonList) append("lezione|${l.day}|${l.score ?: ""}|${l.ms ?: ""}\n")
    }

    /** Una riga che non si legge si salta: meglio perdere una nota che tutti i progressi. */
    private fun read(f: List<String>) {
        when (f[0]) {
            "nota" -> {
                val item = Skill.allItems.find { it.id == f.getOrNull(1) } ?: return
                val box = f.getOrNull(2)?.toIntOrNull()?.coerceIn(0, INTERVALS.lastIndex) ?: return
                val due = f.getOrNull(3)?.toIntOrNull() ?: return
                val moved = f.getOrNull(4)?.toIntOrNull() ?: return
                val answers = f.getOrNull(5).orEmpty().split(",").mapNotNull { a ->
                    val p = a.split(":")
                    p[0].toIntOrNull()?.let { Answer(it, p.getOrNull(1) == "1", p.getOrNull(2)?.toIntOrNull()) }
                }
                records[item.id] = Record(box, due, moved, answers)
            }
            "giorno" -> f.getOrNull(1)?.toIntOrNull()?.let { dayList += it }
            "lezione" -> f.getOrNull(1)?.toIntOrNull()?.let { lessonList += LessonResult(it, f.getOrNull(2)?.toIntOrNull(), f.getOrNull(3)?.toIntOrNull()) }
        }
    }

    companion object {
        /** Dopo quanti giorni torna una nota a ogni gradino, come in Recha. */
        val INTERVALS = listOf(1, 3, 7, 14, 30)

        /** Oltre questo tempo una risposta giusta è lenta. */
        const val SLOW_MS = 6000

        private const val KEPT = 30

        /** Da 100, per una risposta entro 2 secondi, a 50, dai 10 in su. Una risposta non giusta al primo colpo vale 0. */
        fun points(clean: Boolean, ms: Int): Int = if (!clean) 0 else (100 - 50.0 * ((ms - 2000) / 8000.0).coerceIn(0.0, 1.0)).roundToInt()
    }
}
