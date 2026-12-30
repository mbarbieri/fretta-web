package fretta.lesson

import kotlin.random.Random

/** Una nota sentita. Con [struck] falso l'altezza è cambiata senza una nuova pennata. */
data class Heard(val midi: Int, val onsetHop: Int, val struck: Boolean = true)

enum class Phase { SILENCE, ASKING, HINT, WRONG, RIGHT, SKIPPED, PAUSED, DONE }

/** La nota migliorata di più nella lezione, con il tempo di oggi e quello di prima; senza tempi se ora riesce al primo colpo. */
data class Improved(val item: Item, val ms: Int?, val beforeMs: Int?)

data class Summary(val clean: Int, val answers: Int, val result: LessonResult, val previous: LessonResult?, val improved: Improved?, val review: Item?)

/**
 * La lezione, che va avanti da sola. Il tempo si conta in blocchi di 10 ms, mai con l'orologio.
 * Giusto: conferma breve e domanda dopo. Sbagliato: si ferma e confronta, finché non arriva la nota giusta.
 * Se passa troppo tempo mostra dove si trova la nota; dopo troppi errori la lascia per un'altra volta.
 */
class Lesson(private val progress: Progress, private val today: Int, random: Random = Random.Default, val total: Int = QUESTIONS) {
    private val planner = Planner(progress, today, random)
    private class Done(val question: Question, val clean: Boolean, val ms: Int?)

    private val done = ArrayList<Done>()
    private val typicalBefore = Skill.allItems.associateWith { progress.of(it)?.typicalMs() }
    private var hop = 0
    private var phaseHop = 0
    private var askedHop = 0
    private var lastSoundHop = 0
    private var timed = true
    private var helped = false
    private var strange = false
    private var beforePause = Phase.HINT

    var phase = Phase.SILENCE; private set
    var question: Question? = null; private set
    var heard: Heard? = null; private set
    var wrongs = 0; private set
    var lastMs: Int? = null; private set
    var summary: Summary? = null; private set
    val answered get() = done.size

    /** Dopo un'interruzione l'ascolto riparte da capo: di nuovo silenzio, poi la stessa domanda, senza misurarne il tempo. */
    fun restart() {
        if (phase == Phase.DONE) return
        if (phase == Phase.RIGHT || phase == Phase.SKIPPED) question = null
        hop = 0
        timed = question == null
        go(Phase.SILENCE)
    }

    /** Un blocco di ascolto, con la nota riconosciuta se ce n'è una. Vero se la schermata cambia. */
    fun onHop(note: Heard? = null): Boolean {
        val now = hop++
        val since = now - phaseHop
        when (phase) {
            Phase.SILENCE -> if (since >= SILENCE_HOPS) return ask(now)
            Phase.RIGHT -> if (since >= RIGHT_HOPS) return ask(now)
            Phase.SKIPPED -> if (since >= SKIPPED_HOPS) return ask(now)
            Phase.ASKING, Phase.HINT, Phase.WRONG, Phase.PAUSED -> {
                // Una nota cominciata prima della domanda è la coda di quella precedente.
                if (note != null && note.onsetHop >= askedHop) return judge(note, now)
                val limit = if (question!!.kind == Kind.NEW) NEW_HINT_HOPS else HINT_HOPS
                if (phase == Phase.ASKING && since >= limit) {
                    helped = true
                    return go(Phase.HINT, now)
                }
                if (phase != Phase.ASKING && phase != Phase.PAUSED && now - lastSoundHop >= PAUSE_HOPS) {
                    beforePause = phase
                    return go(Phase.PAUSED, now)
                }
            }
            Phase.DONE -> {}
        }
        return false
    }

    private fun judge(note: Heard, now: Int): Boolean {
        val asked = question!!
        lastSoundHop = now
        if (asked.item.accepts(note.midi)) {
            heard = note
            val clean = wrongs == 0 && !helped
            lastMs = if (timed && clean) (note.onsetHop - askedHop) * 10 else null
            finish(asked, clean, lastMs)
            return go(Phase.RIGHT, now)
        }
        val woken = phase == Phase.PAUSED
        if (woken) go(beforePause, now)
        // Togliere un dito fa suonare un po' la corda: non è una risposta.
        if (!note.struck) return woken
        // Le dita fanno anche rumori acuti. Una nota fuori dalle corde basse conta solo se insiste.
        if (!asked.item.open && note.midi > openMidi(asked.item.string) + REACH && !strange) {
            strange = true
            return woken
        }
        heard = note
        wrongs++
        if (wrongs >= MAX_WRONGS) {
            finish(asked, false, null)
            return go(Phase.SKIPPED, now)
        }
        return go(Phase.WRONG, now)
    }

    private fun finish(asked: Question, clean: Boolean, ms: Int?) {
        progress.answer(asked.item, clean, ms, today)
        planner.answered(asked, clean)
        done += Done(asked, clean, ms)
        if (done.size == DAY_ANSWERS) progress.addDay(today)
    }

    private fun ask(now: Int): Boolean {
        heard = null
        if (phase == Phase.SILENCE && question != null) {
            askedHop = now
            lastSoundHop = now
            return go(if (wrongs > 0 || helped) Phase.HINT else Phase.ASKING, now)
        }
        if (done.size >= total) return end(now)
        question = planner.next()
        wrongs = 0
        helped = false
        strange = false
        timed = true
        lastMs = null
        askedHop = now
        lastSoundHop = now
        return go(Phase.ASKING, now)
    }

    private fun end(now: Int): Boolean {
        val fretboard = done.filter { !it.question.item.open && it.question.kind != Kind.NEW && (it.ms != null || !it.clean) }
        val enough = fretboard.size >= SCORED
        val result = LessonResult(
            today,
            score = if (enough) fretboard.map { Progress.points(it.clean, it.ms ?: 0) }.average().toInt() else null,
            ms = if (enough) median(fretboard.mapNotNull { it.ms }) else null,
        )
        val review = review()
        summary = Summary(done.count { it.clean }, done.size, result, progress.lessons.lastOrNull { it.score != null }, improved(except = review), review)
        progress.addLesson(result)
        return go(Phase.DONE, now)
    }

    private fun improved(except: Item?): Improved? {
        val byItem = done.groupBy { it.question.item } - setOfNotNull(except)
        val faster = byItem.mapNotNull { (item, answers) ->
            val before = typicalBefore[item] ?: return@mapNotNull null
            val times = answers.filter { it.clean }.mapNotNull { it.ms }
            if (answers.any { !it.clean } || times.isEmpty()) null else Improved(item, median(times), before)
        }.filter { it.ms!! <= it.beforeMs!! * 0.8 }.minByOrNull { it.ms!!.toDouble() / it.beforeMs!! }
        if (faster != null) return faster
        return byItem.entries.firstOrNull { (_, answers) -> !answers.first().clean && answers.last().clean }?.let { Improved(it.key, null, null) }
    }

    /** La nota sbagliata più volte, o la più lenta. */
    private fun review(): Item? {
        val byItem = done.groupBy { it.question.item }
        return byItem.entries.filter { (_, a) -> a.any { !it.clean } }.maxByOrNull { (_, a) -> a.count { !it.clean } }?.key
            ?: done.filter { (it.ms ?: 0) > Progress.SLOW_MS }.maxByOrNull { it.ms!! }?.question?.item
    }

    private fun go(next: Phase, now: Int = 0): Boolean {
        phase = next
        phaseHop = now
        return true
    }

    companion object {
        const val QUESTIONS = 30

        /** Quante risposte servono perché oggi conti come un giorno con la chitarra. */
        const val DAY_ANSWERS = 5
        const val SCORED = 5
        const val MAX_WRONGS = 5
        const val SILENCE_HOPS = 300
        const val RIGHT_HOPS = 120
        const val SKIPPED_HOPS = 250
        const val HINT_HOPS = 1500
        const val NEW_HINT_HOPS = 600
        const val PAUSE_HOPS = 6000

        /** Fin dove una corda può arrivare senza che si tratti di un rumore: il tasto 14. */
        const val REACH = 14
    }
}
