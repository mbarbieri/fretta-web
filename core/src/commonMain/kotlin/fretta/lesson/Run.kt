package fretta.lesson

import kotlin.math.abs
import kotlin.random.Random

/** Lo svolgimento di un esercizio fatto di più note. La lezione gli passa ogni blocco finché è [over]. */
abstract class Run {
    var phase = Phase.ASKING; protected set
    var over = false; protected set
    var clean = true; protected set
    var ms: Int? = null; protected set
    var wrongs = 0; protected set
    var step = 0; protected set
    abstract val steps: Int

    /** [pitch] è l'altezza che si sente adesso, in semitoni MIDI con i decimali, se si legge bene. */
    abstract fun hop(now: Int, note: Heard?, pitch: Double?): Boolean

    /** Vero se si è arrivati in fondo; falso se dopo troppi errori si lascia per un'altra volta. */
    var solved = false; private set

    protected fun end(solved: Boolean): Boolean { over = true; this.solved = solved; return true }
}

/**
 * Una sequenza di note. Va avanti finché sono giuste; si ferma su una sbagliata e riparte da quella giusta, o da una o due note prima,
 * come viene naturale quando si riprova un passaggio.
 */
class LineRun(val line: Line, private val asked: Int, private val hintHops: Int) : Run() {
    override val steps get() = line.targets.size
    var heard: Int? = null; private set
    private val times = ArrayList<Int>()
    private var last = asked
    private var measured = line.targets.size == 1 || line.hidden
    private var skipped = false
    private var strange = false

    override fun hop(now: Int, note: Heard?, pitch: Double?): Boolean {
        if (note != null && note.onsetHop >= asked) return judge(note)
        if (line.hidden && phase == Phase.ASKING && now - last >= hintHops) {
            clean = false
            phase = Phase.HINT
            return true
        }
        return false
    }

    private fun judge(note: Heard): Boolean {
        val targets = line.targets
        // Dopo un errore va bene anche riprendere da poco prima.
        val from = (if (phase == Phase.WRONG) listOf(step, step - 1, step - 2) else listOf(step)).firstOrNull { it >= 0 && fits(targets[it], note.midi) }
        if (from != null) return accept(from, note)
        // La nota di prima letta meglio, o un dito che si alza, non sono risposte.
        if (note.corrects || !note.struck && !targets[step].legato) return false
        if (step > 0 && targets[step - 1].accepts(note.midi)) return false
        if (ringing && targets.subList(maxOf(0, step - 3), step).any { fits(it, note.midi) }) return false
        // Una volta per sequenza l'ascolto può perdere una nota: se arriva quella dopo, si va avanti.
        if (!skipped && !targets[step].anywhere && phase == Phase.ASKING && targets.getOrNull(step + 1)?.accepts(note.midi) == true) {
            skipped = true
            return accept(step + 1, note)
        }
        if (!targets[step].anywhere && abs(note.midi - targets[step].spot.midi) > FAR && !strange) {
            strange = true
            return false
        }
        heard = note.midi
        clean = false
        measured = false
        wrongs++
        if (wrongs >= MAX_WRONGS) return end(false)
        phase = Phase.WRONG
        return true
    }

    /** Le note di un accordo suonano una sull'altra. */
    private val ringing = line.kind == LineKind.ARPEGGIO || line.kind == LineKind.ZONE

    /**
     * Quando più corde suonano insieme si può leggere una nota molto più grave, di cui quelle vere sono armonici:
     * se quella attesa è tra gli armonici, è lei.
     */
    private fun fits(target: Target, midi: Int) = target.accepts(midi) || ringing && target.spot.midi - midi in HARMONICS

    private fun accept(index: Int, note: Heard): Boolean {
        if (measured) times += (note.onsetHop - last) * 10
        measured = true
        last = note.onsetHop
        heard = note.midi
        phase = Phase.ASKING
        step = index + 1
        if (step < steps) return true
        if (clean) ms = median(times)
        return end(true)
    }

    private companion object {
        const val MAX_WRONGS = 8

        /** Oltre una quinta dalla nota attesa può essere un rumore: conta solo se insiste. */
        const val FAR = 7

        /** I semitoni tra una nota e i suoi armonici, dal secondo all'ottavo. */
        val HARMONICS = setOf(12, 19, 24, 28, 31, 34, 36)
    }
}

/**
 * Ripetere una frase. La pagina la suona ([plays] cambia ogni volta che deve farlo) e intanto non si ascolta: il microfono sentirebbe il telefono.
 * Dopo un errore si risentono la frase suonata e quella giusta.
 */
class PhraseRun(phrase: Phrase, private val asked: Int, random: Random) : Run() {
    override val steps = phrase.length
    val targets: List<Target> = invent(phrase, random)

    /** Le frasi da far sentire adesso, in numeri MIDI. */
    var sounds = listOf(targets.map { it.spot.midi }); private set
    var plays = 1; private set
    val answer = ArrayList<Int>()

    /** Vero dopo qualche errore: si vedono anche le altre note. */
    var shown = false; private set
    private var until = asked + length()
    private var last = 0

    init { phase = Phase.LISTEN }

    private fun length() = LEAD_HOPS + sounds.sumOf { it.size * NOTE_HOPS + GAP_HOPS } + LATENCY_HOPS

    fun again(now: Int): Boolean {
        if (over || phase != Phase.ASKING) return false
        sounds = listOf(targets.map { it.spot.midi })
        play(now, Phase.LISTEN)
        return true
    }

    private fun play(now: Int, next: Phase) {
        plays++
        phase = next
        until = now + length()
    }

    override fun hop(now: Int, note: Heard?, pitch: Double?): Boolean {
        if (phase != Phase.ASKING) {
            if (now < until) return false
            answer.clear()
            step = 0
            last = now
            phase = Phase.ASKING
            return true
        }
        if (note != null && note.onsetHop >= until - LATENCY_HOPS / 2) {
            if (note.corrects && answer.isNotEmpty()) answer[answer.lastIndex] = note.midi
            else if (note.struck && answer.size < steps) answer += note.midi
            else return false
            last = now
            step = answer.size
            return true
        }
        // Si giudica alla fine: subito dopo l'ultima nota, o quando la frase resta a metà.
        if (answer.isEmpty() || now - last < if (answer.size == steps) SETTLE_HOPS else UNFINISHED_HOPS) return false
        val wanted = targets.map { it.spot.midi }
        if (answer == wanted) return end(true)
        clean = false
        wrongs++
        if (wrongs >= MAX_WRONGS) return end(false)
        shown = wrongs >= SHOW_AFTER
        sounds = listOf(answer.toList(), wanted)
        play(now, Phase.WRONG)
        return true
    }

    companion object {
        /** Prima delle note, per ogni nota, tra due frasi; e quanto può tardare l'altoparlante. */
        const val LEAD_HOPS = 40
        const val NOTE_HOPS = 55
        const val GAP_HOPS = 50
        const val LATENCY_HOPS = 40
        private const val SETTLE_HOPS = 25
        private const val UNFINISHED_HOPS = 400
        private const val SHOW_AFTER = 2
        private const val MAX_WRONGS = 5

        private fun invent(phrase: Phrase, random: Random): List<Target> {
            val notes = phraseNotes
            var at = random.nextInt(2, notes.size - 2)
            return List(phrase.length) { i ->
                if (i > 0) {
                    val steps = if (phrase.jumps) listOf(-3, -2, -1, 1, 2, 3) else listOf(-1, 1)
                    at = steps.map { at + it }.filter { it in notes.indices }.random(random)
                }
                notes[at]
            }
        }
    }
}

/**
 * Un bending. Prima si suona la nota d'arrivo premendo il tasto: è il riferimento, così l'accordatura della chitarra non conta.
 * Poi si parte dal tasto più basso e si tira la corda fino a lì. Si giudica l'altezza quando resta ferma.
 */
class BendRun(val bend: Bend, private val asked: Int) : Run() {
    override val steps get() = 2

    /** Di quanti centesimi l'ultimo bending era lontano dalla nota d'arrivo. */
    var cents: Int? = null; private set
    private var reference = 0.0
    private var started = false
    private var settled = false
    private var lost = 0
    private val held = ArrayDeque<Double>()

    override fun hop(now: Int, note: Heard?, pitch: Double?): Boolean {
        if (now < asked) return false
        if (pitch == null) {
            // La corda si è fermata: il prossimo bending riparte dal basso.
            if (++lost >= LOST_HOPS) { held.clear(); started = false; settled = false }
            return false
        }
        lost = 0
        held.addLast(pitch)
        if (held.size > HOLD_HOPS) held.removeFirst()
        if (step == 1 && abs(pitch - bend.from.midi) < 0.5) started = true
        if (held.size < HOLD_HOPS || held.max() - held.min() > STEADY) return false
        val at = held.sorted()[held.size / 2]
        if (step == 0) {
            if (abs(at - bend.goal.midi) > 0.45) return false
            reference = at
            step = 1
            held.clear()
            return true
        }
        val off = at - reference
        // Prima di tirare la corda sta ferma sulla nota di partenza: non è ancora una risposta.
        if (!started || off < -bend.semitones + 0.3) return false
        if (abs(off) <= IN_TUNE) {
            cents = (off * 100).toInt()
            step = 2
            return end(true)
        }
        // Un bending sbagliato conta una volta sola, anche se la nota resta lì; ma si può ancora correggere.
        if (settled) return false
        settled = true
        cents = (off * 100).toInt()
        clean = false
        wrongs++
        if (wrongs >= MAX_WRONGS) return end(false)
        phase = Phase.WRONG
        return true
    }

    private companion object {
        const val HOLD_HOPS = 35
        const val LOST_HOPS = 12
        const val STEADY = 0.3
        const val IN_TUNE = 0.25
        const val MAX_WRONGS = 8
    }
}
