package fretta.lesson

import fretta.audio.TriadResult
import kotlin.random.Random

/** Una nota sentita. Con [struck] falso l'altezza è cambiata senza una nuova pennata; con [corrects] è la nota di prima, letta meglio. */
data class Heard(val midi: Int, val onsetHop: Int, val struck: Boolean = true, val corrects: Boolean = false)

/** Tre corde suonate insieme. [result] le confronta con l'accordo chiesto in quel momento. */
data class Strum(val result: TriadResult, val onsetHop: Int)

/** In LISTEN suona l'app. COUNT, PLAYING, ROUND e NO_CLICK riguardano i giri a tempo: si entra, si suona, si guarda com'è andata, il clic non si sente. */
enum class Phase { SILENCE, ASKING, HINT, WRONG, RIGHT, SKIPPED, PAUSED, LISTEN, COUNT, PLAYING, ROUND, NO_CLICK, DONE }

/** Ciò che è migliorato di più nella lezione, con i millisecondi di oggi e quelli di prima; senza se ora riesce al primo colpo. */
data class Improved(val item: Item, val ms: Int?, val beforeMs: Int?)

data class Summary(val clean: Int, val notes: Int, val cleanRounds: Int, val rounds: Int, val cleanExtras: Int, val extras: Int, val result: LessonResult, val previous: LessonResult?, val improved: Improved?, val review: Item?)

/**
 * La lezione, che va avanti da sola. Il tempo si conta in blocchi di 10 ms, mai con l'orologio.
 * Giusto: conferma breve e domanda dopo. Sbagliato: si ferma e confronta, finché non arriva la nota giusta.
 * Una domanda può avere più passi: la stessa nota su tutte le corde, una dopo l'altra.
 * Così anche gli accordi di una progressione, che però aspettano senza limite: prepararsi richiede tempo.
 * Se passa troppo tempo mostra dove si trova la nota; dopo troppi errori la lascia per un'altra volta.
 * Con [only] si suona una sola abilità, anche se il percorso non ci è ancora arrivato.
 * Prima le note, poi, quando le corde a vuoto sono acquisite, [rounds] giri a tempo. Un giro non si ferma a metà: si giudica alla fine.
 */
class Lesson(
    private val progress: Progress,
    private val today: Int,
    private val random: Random = Random.Default,
    private val only: Skill? = null,
    private val rounds: Int = roundsFor(progress, only),
    private val notes: Int = if (only != null) (if (only in Skill.notes) ONLY_NOTES else 0) else if (rounds > 0) QUESTIONS_WITH_ROUNDS else QUESTIONS,
    private val extras: Int = if (only == null) ExtraPlanner(progress, today).daily() else if (rounds + notes > 0) 0 else EXTRAS,
) {
    private val planner = Planner(progress, today, random, only)
    private val rhythm = RhythmPlanner(progress, today, only)
    private val extra = ExtraPlanner(progress, today, only)
    private enum class Part { NOTES, EXTRAS, ROUNDS }
    private class Done(val question: Question, val clean: Boolean, val ms: Int?, val part: Part)

    /** La parte della lezione in corso: prima le note, poi gli esercizi più lunghi, poi i giri a tempo. */
    private var part = Part.NOTES

    private val done = ArrayList<Done>()
    private val typicalBefore = Skill.allItems.associateWith { progress.of(it)?.typicalMs() }
    private var hop = 0
    private var phaseHop = 0
    private var askedHop = 0
    private var lastSoundHop = 0
    private var timed = true
    private var helped = false
    private var strange = false

    /** Vero se la domanda è già andata storta, anche in un passo precedente. */
    private var failed = false
    private val stepTimes = ArrayList<Int>()
    private var beforePause = Phase.HINT

    var phase = Phase.SILENCE; private set
    var question: Question? = null; private set
    var heard: Heard? = null; private set

    /** Le note da suonare per rispondere, una per volta: di solito una, sei quando si cerca una nota ovunque. */
    var steps: List<Note> = emptyList(); private set
    var step = 0; private set
    val target: Note? get() = if (part == Part.NOTES) steps.getOrNull(step) else null

    /** L'accordo da suonare adesso, se la domanda è una progressione. */
    val voicing: Voicing? get() = (question?.item as? Progression)?.chords?.getOrNull(step)
    var strum: Strum? = null; private set
    private val lastStep get() = (question?.item as? Progression)?.chords?.lastIndex ?: steps.lastIndex

    /** Vero se la nota con il diesis si chiede con il nome del bemolle. */
    var flat = false; private set
    var wrongs = 0; private set
    var lastMs: Int? = null; private set

    /** Il tempo tipico di un passo nell'ultima domanda finita, se è andata bene. */
    var typicalMs: Int? = null; private set
    var summary: Summary? = null; private set

    /** A che punto è la lezione: una nota su tutte le corde vale per tre domande, perché dura di più, e un esercizio lungo per quattro. */
    val answered get() = done.sumOf(::weight)
    var total = notes + extras * EXTRA_WEIGHT + rounds; private set

    private fun weight(done: Done) = if (done.part == Part.EXTRAS) EXTRA_WEIGHT else if (done.question.item is Everywhere) EVERYWHERE_WEIGHT else 1

    /** Quanto si è già fatto dell'esercizio in corso, che non è ancora in [answered]. */
    val inside: Double get() {
        if (part != Part.EXTRAS || phase == Phase.SKIPPED || phase == Phase.DONE || phase == Phase.ROUND) return 0.0
        run?.let { return if (it.over) 0.0 else EXTRA_WEIGHT.toDouble() * it.step / it.steps }
        val chords = (question?.item as? Progression)?.chords ?: return 0.0
        return if (phase == Phase.RIGHT && step == lastStep) 0.0 else EXTRA_WEIGHT.toDouble() * step / chords.size
    }

    /** L'esercizio in corso, se è una sequenza, una frase o un bending. */
    var run: Run? = null; private set

    /** Il giro in corso. [roundNumber] cambia ogni volta che la pagina deve suonare i clic da capo, dopo [leadHops]. */
    private var round: Round? = null
    private var delay: Double? = null
    private var unheard = 0
    var roundNumber = 0; private set
    var leadHops = FIRST_LEAD_HOPS; private set
    var roundString = 5; private set
    var roundResult: RoundResult? = null; private set

    /** La pagina ha messo in programma i clic del giro, ai tempi [at]. */
    fun clicksScheduled(at: List<Double>) { round?.scheduled(at) }

    /** Il clic [index] è arrivato nel microfono. */
    fun clickHeard(index: Int, at: Double) { round?.click(index, at) }

    /** Una pennata troppo debole per essere una nota: conta solo nei giri a tempo. */
    fun weakOnset(at: Int) { round?.weak(at.toDouble()) }

    /** Dopo un'interruzione l'ascolto riparte da capo: di nuovo silenzio, poi la stessa domanda, senza misurarne il tempo. */
    fun restart() {
        if (phase == Phase.DONE) return
        if (phase == Phase.RIGHT && step < lastStep) startStep(step + 1)
        else if (phase == Phase.RIGHT || phase == Phase.SKIPPED || phase == Phase.ROUND) question = null
        round = null
        delay = null
        run = null
        hop = 0
        timed = question == null
        go(Phase.SILENCE)
    }

    /** Un blocco di ascolto, con la nota o l'accordo riconosciuto, se ce n'è uno. Vero se la schermata cambia. */
    fun onHop(note: Heard? = null, strum: Strum? = null, pitch: Double? = null): Boolean {
        val now = hop++
        val since = now - phaseHop
        run?.let { if (!it.over) return play(it, note, pitch, now) }
        when (phase) {
            Phase.SILENCE -> if (since >= SILENCE_HOPS) return ask(now)
            Phase.RIGHT -> if (run == null && step < lastStep) {
                if (since >= if (voicing != null) CHORD_STEP_HOPS else STEP_HOPS) return nextStep(now)
            } else if (since >= RIGHT_HOPS) return ask(now)
            Phase.SKIPPED -> if (since >= SKIPPED_HOPS) return ask(now)
            Phase.ROUND -> if (since >= if (question!!.item is Improvise || question!!.item is Changes) LONG_ROUND_HOPS else if (roundResult!!.clean) CLEAN_ROUND_HOPS else ROUND_HOPS) return ask(now)
            Phase.NO_CLICK -> if (since >= NO_CLICK_HOPS) return if (unheard < MAX_UNHEARD) count(now) else end(now)
            Phase.COUNT, Phase.PLAYING -> return play(note, now)
            Phase.ASKING, Phase.HINT, Phase.WRONG, Phase.PAUSED, Phase.LISTEN -> {
                if (question!!.item is Timed) return note != null && note.struck && note.onsetHop >= phaseHop && count(now)
                if (voicing != null) {
                    if (strum != null) return judge(strum, now)
                    if (phase != Phase.ASKING || since < if (question!!.kind == Kind.NEW) NEW_HINT_HOPS else CHORD_HINT_HOPS) return false
                    helped = true
                    return go(Phase.HINT, now)
                }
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

    private fun count(now: Int): Boolean {
        round = Round(question!!.item as Timed)
        leadHops = if (roundNumber == 0 || phase == Phase.PAUSED) FIRST_LEAD_HOPS else LEAD_HOPS
        roundNumber++
        return go(Phase.COUNT, now)
    }

    private fun start(item: Item, kind: Kind, now: Int): Run? = when (item) {
        is Line -> LineRun(item, now, if (kind == Kind.NEW) NEW_HINT_HOPS else HINT_HOPS)
        is Phrase -> PhraseRun(item, now, random)
        is Bend -> BendRun(item, now)
        else -> null
    }

    private fun play(run: Run, note: Heard?, pitch: Double?, now: Int): Boolean {
        if (!run.hop(now, note, pitch)) return false
        if (!run.over) {
            phase = run.phase
            return true
        }
        // Chi sbaglia fino in fondo la lascia per un'altra volta; chi arriva alla fine ha comunque suonato tutto.
        finish(question!!, run.clean, run.ms)
        return go(if (run.solved) Phase.RIGHT else Phase.SKIPPED, now)
    }

    /** Fa risentire la frase, senza contarlo come un errore. */
    fun again(): Boolean = (run as? PhraseRun)?.again(hop)?.also { if (it) phase = Phase.LISTEN } ?: false

    private fun play(note: Heard?, now: Int): Boolean {
        val round = round!!
        if (note != null && (note.struck || note.corrects)) round.note(note.onsetHop.toDouble(), note.midi, note.corrects)
        if (phase == Phase.COUNT) {
            if (!round.countedIn(now)) return false
            if (round.delay() == null && delay == null) {
                unheard++
                return go(Phase.NO_CLICK, now)
            }
            return go(Phase.PLAYING, now)
        }
        // Se in questo giro i clic si sono sentiti male, vale il ritardo di quello prima.
        val delay = round.delay() ?: delay!!
        if (!round.over(now, delay)) return false
        this.delay = delay
        val result = round.result(delay)
        // Non ha suonato nessuno: si aspetta, senza contarlo come un errore.
        if (result.silent) return go(Phase.PAUSED, now)
        roundResult = result
        finish(question!!, result.clean, result.distanceMs.takeIf { result.clean })
        return go(Phase.ROUND, now)
    }

    private fun judge(note: Heard, now: Int): Boolean {
        val asked = question!!
        val item = target!!
        lastSoundHop = now
        if (item.accepts(note.midi)) {
            heard = note
            if (wrongs > 0 || helped) failed = true
            lastMs = if (timed && wrongs == 0 && !helped) (note.onsetHop - askedHop) * 10 else null
            lastMs?.let { stepTimes += it }
            // Il tempo di una nota su tutte le corde è quello tipico di un passo, se se ne sono misurati abbastanza.
            if (step == steps.lastIndex) finish(asked, !failed, if (!failed && stepTimes.size * 2 > steps.size) median(stepTimes) else null)
            return go(Phase.RIGHT, now)
        }
        val woken = phase == Phase.PAUSED
        if (woken) go(beforePause, now)
        // Togliere un dito fa suonare un po' la corda: non è una risposta.
        if (!note.struck) return woken
        // Le dita fanno anche rumori acuti. Una nota fuori dalle corde basse conta solo se insiste.
        if (!item.open && note.midi > openMidi(item.string) + REACH && !strange) {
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

    private fun judge(played: Strum, now: Int): Boolean {
        val asked = question!!
        // Chi va spedito può suonare l'accordo mentre quello di prima viene ancora confermato.
        if (played.onsetHop < askedHop - (if (step > 0) CHORD_STEP_HOPS else 0)) return false
        if (played.result.correct) {
            strum = played
            if (wrongs > 0 || helped) failed = true
            lastMs = if (timed && wrongs == 0 && !helped) ((played.onsetHop - askedHop) * 10).coerceAtLeast(0) else null
            lastMs?.let { stepTimes += it }
            if (step == lastStep) finish(asked, !failed, if (!failed && stepTimes.size * 2 > step) median(stepTimes) else null)
            return go(Phase.RIGHT, now)
        }
        // Le dita sulle corde, o l'accordo di prima ripetuto subito: non sono risposte.
        if (played.result.noise) return false
        val before = (asked.item as Progression).chords.getOrNull(step - 1)
        if (wrongs == 0 && played.onsetHop < askedHop + REPEAT_HOPS && played.result.heard == before?.midis) return false
        strum = played
        wrongs++
        if (wrongs < MAX_WRONGS) return go(Phase.WRONG, now)
        finish(asked, false, null)
        return go(Phase.SKIPPED, now)
    }

    /** Chi suona lascia l'esercizio per un'altra volta. */
    fun skip(): Boolean {
        if (voicing == null && run?.over != false || phase !in setOf(Phase.ASKING, Phase.HINT, Phase.WRONG, Phase.LISTEN)) return false
        run = null
        finish(question!!, false, null)
        return go(Phase.SKIPPED, hop)
    }

    private fun finish(asked: Question, clean: Boolean, ms: Int?) {
        progress.answer(asked.item, clean, ms, today)
        typicalMs = ms
        when (part) {
            Part.ROUNDS -> rhythm.answered(asked.item as Timed, clean)
            Part.EXTRAS -> extra.answered(asked.item, clean)
            Part.NOTES -> planner.answered(asked, clean)
        }
        done += Done(asked, clean, ms, part)
        if (answered >= DAY_ANSWERS) progress.addDay(today)
    }

    private fun ask(now: Int): Boolean {
        heard = null
        strum = null
        if (phase == Phase.SILENCE && question != null) {
            askedHop = now
            lastSoundHop = now
            if (question!!.item is Timed) return count(now)
            run = start(question!!.item, question!!.kind, now)
            run?.let { return go(it.phase, now) }
            return go(if (wrongs > 0 || helped) Phase.HINT else Phase.ASKING, now)
        }
        run = null
        fun count(part: Part) = done.filter { it.part == part }
        part = if (count(Part.NOTES).sumOf(::weight) < notes) Part.NOTES else if (count(Part.EXTRAS).size < extras) Part.EXTRAS else Part.ROUNDS
        if (part == Part.EXTRAS) {
            total = answered + (extras - count(Part.EXTRAS).size) * EXTRA_WEIGHT + rounds
            val next = extra.next()
            question = next
            failed = false
            stepTimes.clear()
            startStep(0)
            if (next.item is Timed) return count(now)
            run = start(next.item, next.kind, now)
            return run?.let { go(it.phase, now) } ?: listen(now)
        }
        if (part == Part.ROUNDS) {
            val left = rounds - count(Part.ROUNDS).size
            if (left == 0) return end(now)
            total = answered + left
            question = rhythm.next()
            roundString = if (question!!.kind == Kind.NEW) 5 else ROUND_STRINGS.random(random)
            return count(now)
        }
        question = planner.next()
        val item = question!!.item
        steps = if (item is Everywhere) item.steps else listOf(item as Note)
        flat = random.nextBoolean()
        failed = false
        stepTimes.clear()
        startStep(0)
        return listen(now)
    }

    private fun startStep(index: Int) {
        step = index
        wrongs = 0
        helped = false
        strange = false
        timed = true
        lastMs = null
        heard = null
        strum = null
    }

    private fun nextStep(now: Int): Boolean {
        startStep(step + 1)
        return listen(now)
    }

    private fun listen(now: Int): Boolean {
        askedHop = now
        lastSoundHop = now
        return go(Phase.ASKING, now)
    }

    private fun end(now: Int): Boolean {
        total = answered
        val fretboard = done.filter { (it.question.item is Everywhere || it.question.item is Note && !it.question.item.open) && it.question.kind != Kind.NEW && (it.ms != null || !it.clean) }
        val enough = fretboard.size >= SCORED
        val result = LessonResult(
            today,
            score = if (enough) fretboard.map { Progress.points(it.clean, it.ms ?: 0) }.average().toInt() else null,
            ms = if (enough) median(fretboard.mapNotNull { it.ms }) else null,
        )
        val review = review()
        val rounds = done.filter { it.part == Part.ROUNDS }
        val chords = done.filter { it.part == Part.EXTRAS }
        val notes = done.filter { it.part == Part.NOTES }
        summary = Summary(notes.count { it.clean }, notes.size, rounds.count { it.clean }, rounds.size, chords.count { it.clean }, chords.size, result, progress.lessons.lastOrNull { it.score != null }, improved(except = review), review)
        // Chi suona una sola abilità ha ancora davanti la lezione di oggi.
        if (only == null) progress.addLesson(result)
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

    /** Ciò che è andato male più volte, o la nota più lenta. */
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
        private fun roundsFor(progress: Progress, only: Skill?) = when {
            only == null -> if (progress.open(Skill.BEATS)) ROUNDS else 0
            only.items.any { it !is Timed } -> 0
            else -> if (only.level == 8) LONG_ROUNDS else ROUNDS
        }

        /** Quando si suona una sola abilità. */
        const val ONLY_NOTES = 15
        const val EXTRAS = 4
        const val EXTRA_WEIGHT = 4
        const val LONG_ROUNDS = 3
        const val LONG_ROUND_HOPS = 900

        /** Meno di quanto serve per riconoscere un accordo: così quello dopo si può suonare subito. */
        const val CHORD_STEP_HOPS = 40
        const val CHORD_HINT_HOPS = 2000
        const val REPEAT_HOPS = 200
        const val QUESTIONS = 30
        const val QUESTIONS_WITH_ROUNDS = 20
        const val ROUNDS = 5
        const val EVERYWHERE_WEIGHT = 3

        /** Quante risposte servono perché oggi conti come un giorno con la chitarra. */
        const val DAY_ANSWERS = 5
        const val SCORED = 5
        const val MAX_WRONGS = 5
        const val SILENCE_HOPS = 300
        const val RIGHT_HOPS = 120
        const val STEP_HOPS = 60
        const val SKIPPED_HOPS = 250
        const val HINT_HOPS = 1500
        const val NEW_HINT_HOPS = 600
        const val PAUSE_HOPS = 6000

        /** Prima dei clic: di più la prima volta, per leggere che cosa fare. */
        const val FIRST_LEAD_HOPS = 400
        const val LEAD_HOPS = 150
        const val CLEAN_ROUND_HOPS = 350
        const val ROUND_HOPS = 650
        const val NO_CLICK_HOPS = 600
        const val MAX_UNHEARD = 3

        /** Le corde su cui, nelle registrazioni, l'ascolto sente anche le pennate ripetute in fretta. */
        val ROUND_STRINGS = listOf(5, 3)

        /** Fin dove una corda può arrivare senza che si tratti di un rumore: il tasto 14. */
        const val REACH = 14
    }
}
