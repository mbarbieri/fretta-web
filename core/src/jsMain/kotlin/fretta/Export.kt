@file:OptIn(ExperimentalJsExport::class)

package fretta

import fretta.audio.Click
import fretta.audio.ClickTracker
import fretta.audio.FeatureExtractor
import fretta.audio.Segmenter
import fretta.audio.StrumFinder
import fretta.audio.TriadJudge
import fretta.audio.WEB_CONFIG
import fretta.music.A4_HZ
import fretta.tuner.Tuner
import fretta.lesson.*
import kotlin.math.log2

/**
 * L'ascolto e la lezione insieme: un blocco di microfono alla volta, nel worker. Gli oggetti che restituisce sono semplici, per postMessage.
 * Con [only], il nome di una [Skill], si suona solo quella; se il percorso non ci è ancora arrivato è una prova, e i progressi restano com'erano.
 */
@JsExport
class LessonRunner(private val saved: String, private val today: Int, only: String?) {
    private val skill = Skill.entries.find { it.name == only }
    private val progress = Progress(saved)
    private val lesson = Lesson(progress, today, only = skill)
    private val trial = skill != null && !progress.open(skill)
    private var features = FeatureExtractor(WEB_CONFIG)
    private var segmenter = Segmenter(WEB_CONFIG)
    private var clicks = ClickTracker(WEB_CONFIG)
    private var strums = StrumFinder(WEB_CONFIG.hopSamples)
    private val judge = TriadJudge(WEB_CONFIG.sampleRate)
    private var firstFrame = -1.0

    /** Quanto il suono supera il rumore della stanza, in decibel. */
    var loudness = 0.0; private set

    /** Durante un bending, di quanti semitoni si è sopra la nota di partenza; altrimenti NaN. */
    var bent = Double.NaN; private set

    /** [frame] è il numero del primo campione, sull'orologio che suona i clic. Vero se la schermata cambia. */
    fun listen(block: FloatArray, frame: Double): Boolean {
        if (firstFrame < 0) firstFrame = frame
        clicks.add(block)?.let { click -> click.at?.let { lesson.clickHeard(click.index, it.toDouble() / WEB_CONFIG.hopSamples) } }
        val sound = features.process(block)
        val event = segmenter.process(sound)
        segmenter.weakOnsetHop?.let(lesson::weakOnset)
        loudness = segmenter.noiseFloorDb?.let { sound.levelDb - it } ?: 0.0
        val hz = sound.pitch.f0Hz
        val pitch = if (hz != null && loudness >= WEB_CONFIG.tunerLevelMarginDb && sound.pitch.confidence >= WEB_CONFIG.tunerMinConfidence) 69 + 12 * log2(hz / A4_HZ) else null
        bent = (lesson.run as? BendRun)?.let { run -> pitch?.minus(run.bend.from.midi) } ?: Double.NaN
        return lesson.onHop(event?.let { Heard(it.pitch.midi, it.onsetHop, it.struck, it.replacesLast) }, strum(block, sound.levelDb, sound.hop), pitch)
    }

    /** Un accordo suonato per intero, quando la lezione ne chiede uno. */
    private fun strum(block: FloatArray, level: Double, hop: Int): Strum? {
        val expected = lesson.voicing ?: return null
        val audio = strums.add(block, level, segmenter.noiseFloorDb ?: return null) ?: return null
        return Strum(judge.judge(audio, expected.midis), hop + 1 - audio.size / WEB_CONFIG.hopSamples)
    }

    /** La pagina suonerà i clic del giro [round] a partire da questi campioni. */
    fun schedule(round: Int, frames: DoubleArray) {
        if (round != lesson.roundNumber || firstFrame < 0) return
        val starts = frames.map { (it - firstFrame).toInt() }
        val timed = lesson.question?.item as? Timed ?: return
        val audible = starts.indices.filter { it < Round.COUNT_IN || timed.audible(it - Round.COUNT_IN) }
        clicks.schedule(audible.map { starts[it] }, audible)
        lesson.clicksScheduled(starts.map { it.toDouble() / WEB_CONFIG.hopSamples })
    }

    /** Dopo un'interruzione del microfono. */
    fun restart() {
        features = FeatureExtractor(WEB_CONFIG)
        segmenter = Segmenter(WEB_CONFIG)
        clicks = ClickTracker(WEB_CONFIG)
        strums = StrumFinder(WEB_CONFIG.hopSamples)
        firstFrame = -1.0
        lesson.restart()
    }

    /** Fa risentire la frase da ripetere. */
    fun again(): Boolean = lesson.again()

    /** Lascia l'esercizio per un'altra volta. */
    fun skip(): Boolean = lesson.skip()

    fun save(): String = if (trial) saved else progress.save()

    fun view(): dynamic {
        val o = obj()
        o.phase = lesson.phase.name
        o.trial = trial
        o.answered = lesson.answered
        o.inside = lesson.inside
        o.total = lesson.total
        o.wrongs = lesson.wrongs
        o.ms = lesson.lastMs
        o.typicalMs = lesson.typicalMs
        lesson.question?.let { question ->
            o.kind = question.kind.name
            // Quando si cerca una nota ovunque, la pagina riceve la nota da suonare adesso.
            val everywhere = question.item is Everywhere
            o.item = view(if (everywhere) lesson.target!! else question.item)
            o.flat = lesson.flat
            if (everywhere) {
                o.step = lesson.step
                o.steps = lesson.steps.map(::view).toTypedArray()
            }
        }
        lesson.voicing?.let { voicing ->
            o.step = lesson.step
            o.chord = view(voicing)
            lesson.strum?.result?.takeIf { !it.correct }?.let { result ->
                o.missing = result.incomplete
                o.sameNotes = result.sameNotes
                // Per ogni corda, dalla più grave, di quanti tasti è lontana la nota sentita.
                o.gaps = result.heard.zip(result.expected) { a, b -> a - b }.toTypedArray()
                (0..11).firstNotNullOfOrNull { root -> listOf(false, true).firstOrNull { minor -> result.heard.map { it % 12 }.toSet() == setOf(root, (root + if (minor) 3 else 4) % 12, (root + 7) % 12) }?.let { root to it } }?.let { (root, minor) ->
                    val h = obj()
                    h.root = root
                    h.minor = minor
                    o.heardChord = h
                }
            }
        }
        lesson.run?.let { o.run = view(it) }
        (lesson.question?.item as? Timed)?.let { timed ->
            o.round = lesson.roundNumber
            o.leadMs = lesson.leadHops * 10
            o.string = lesson.roundString
            o.countIn = Round.COUNT_IN
            o.beats = timed.beats
            o.audible = Array(timed.beats) { timed.audible(it) }
            lesson.roundResult?.let { result ->
                o.offsets = result.offsets.toTypedArray()
                o.windowMs = result.windowMs
                o.wrong = result.wrong.toTypedArray()
                o.driftMs = result.driftMs
                result.improvised?.let { done ->
                    val i = obj()
                    i.notes = done.notes
                    i.outside = done.outside
                    i.resting = done.resting
                    i.home = done.home
                    o.improvised = i
                }
                o.clean = result.clean
                o.early = result.early
                o.late = result.late
                o.missed = result.missed
            }
        }
        val item = lesson.target
        val heard = lesson.heard
        if (heard != null && item != null) {
            o.heard = heard.midi
            // Lo scarto dal punto giusto più vicino, in tasti.
            o.gap = item.midis.map { heard.midi - it }.minByOrNull { kotlin.math.abs(it) }
        }
        lesson.summary?.let { s ->
            val r = obj()
            r.clean = s.clean
            r.notes = s.notes
            r.cleanRounds = s.cleanRounds
            r.rounds = s.rounds
            r.cleanExtras = s.cleanExtras
            r.extras = s.extras
            r.result = view(s.result)
            r.previous = s.previous?.let(::view)
            s.improved?.let { improved ->
                val i = obj()
                i.item = view(improved.item)
                i.ms = improved.ms
                i.beforeMs = improved.beforeMs
                r.improved = i
            }
            r.review = s.review?.let(::view)
            o.summary = r
        }
        return o
    }
}

/** L'accordatore: un blocco di 10 ms alla volta, come la lezione. */
@JsExport
class TunerRunner {
    private val features = FeatureExtractor(WEB_CONFIG)
    private val tuner = Tuner(WEB_CONFIG)

    fun listen(block: FloatArray) = tuner.process(features.process(block))

    fun view(): dynamic {
        val o = obj()
        o.tooQuiet = tuner.tooQuiet
        o.tuned = tuner.tuned.toTypedArray()
        tuner.reading?.let {
            o.midi = it.midi
            o.cents = it.cents
            o.string = it.string
            o.off = it.off
            o.inTune = it.inTune
            o.dimmed = tuner.dimmed
        }
        return o
    }
}

@JsExport fun blockSamples(): Int = WEB_CONFIG.hopSamples
@JsExport fun sampleRate(): Int = WEB_CONFIG.sampleRate

/** Il suono del metronomo. */
@JsExport fun click(): FloatArray = Click.samples(WEB_CONFIG.sampleRate)

/** Ciò che mostrano Percorso e Progressi. */
@JsExport
fun overview(saved: String, today: Int): dynamic {
    val progress = Progress(saved)
    val o = obj()
    o.days = progress.days.toTypedArray()
    o.lessons = progress.lessons.map(::view).toTypedArray()
    o.skills = Skill.entries.map { skill ->
        val s = obj()
        s.id = skill.name
        s.level = skill.level
        s.after = skill.after?.name
        s.open = progress.open(skill)
        s.acquired = progress.acquired(skill)
        s.started = skill.items.any { progress.of(it) != null }
        s.fraction = progress.fraction(skill)
        s.due = skill.items.mapNotNull { progress.of(it)?.due }.minOrNull()
        s.items = skill.items.map { item ->
            val i = view(item)
            val record = progress.of(item)
            i.seen = record != null
            i.acquired = progress.acquired(item)
            i.weak = record != null && record.answers.takeLast(3).any { !it.clean }
            i.ms = record?.typicalMs()
            // Il tempo delle prime risposte giuste, per confronto, quando ce ne sono abbastanza da non essere le stesse.
            i.firstMs = record?.answers?.filter { it.clean && it.ms != null }?.takeIf { it.size >= 8 }?.let { record.typicalMs(it.take(3)) }
            i
        }.toTypedArray()
        s
    }.toTypedArray()
    return o
}

private fun view(item: Item): dynamic {
    val o = obj()
    o.id = item.id
    if (item is Timed) {
        o.bpm = item.bpm
        o.perBeat = item.perBeat
    }
    // [form] dice alla pagina di che esercizio si tratta, e come chiamarlo.
    when (item) {
        is Quiet -> { o.form = "quiet"; o.quiet = item.form }
        is TimedLine -> { o.form = "scale"; o.pattern = item.pattern; o.minor = item.targets.first().minor; o.root = item.targets.first().root; o.targets = item.targets.map(::view).toTypedArray() }
        is Changes -> {
            o.form = "changes"
            o.bars = item.bars.toTypedArray()
            o.thirds = item.bars.distinct().map { root ->
                val spot = Changes.thirds.getValue(root)
                view(Target(spot, root))
            }.toTypedArray()
        }
        is Improvise -> { o.form = "improvise"; o.root = item.root; o.targets = item.notes.map { view(Target(it, item.root, true)) }.toTypedArray(); o.rests = item.rests.toTypedArray(); o.bars = Improvise.BARS }
        is Line -> {
            o.form = "line"
            o.kind = item.kind.name
            o.pattern = item.pattern
            o.hidden = item.hidden
            o.targets = item.targets.map(::view).toTypedArray()
            o.lowFret = item.lowFret
            o.highFret = item.highFret
        }
        is Phrase -> { o.form = "phrase"; o.length = item.length; o.jumps = item.jumps }
        is Bend -> { o.form = "bend"; o.string = item.string; o.semitones = item.semitones; o.from = view(Target(item.from, item.from.midi % 12)); o.goal = view(Target(item.goal, item.from.midi % 12)) }
        else -> {}
    }
    if (item is Everywhere) {
        o.everywhere = true
        o.note = item.note
    }
    if (item is Progression) {
        o.chords = item.chords.map(::view).toTypedArray()
        o.lowest = item.lowest
        o.lowFret = item.lowFret
        o.highFret = item.highFret
    }
    if (item !is Note) return o
    o.string = item.string
    o.open = item.open
    o.note = item.pitchClass
    o.frets = item.frets.toTypedArray()
    o.openMidi = openMidi(item.string)
    return o
}

private fun view(run: Run): dynamic {
    val o = obj()
    o.step = run.step
    o.steps = run.steps
    when (run) {
        is LineRun -> o.heard = run.heard
        is BendRun -> o.cents = run.cents
        is PhraseRun -> {
            o.targets = run.targets.map(::view).toTypedArray()
            o.answer = run.answer.toTypedArray()
            o.shown = run.shown
            o.plays = run.plays
            o.sounds = run.sounds.map { it.toTypedArray() }.toTypedArray()
            o.leadMs = PhraseRun.LEAD_HOPS * 10
            o.noteMs = PhraseRun.NOTE_HOPS * 10
            o.gapMs = PhraseRun.GAP_HOPS * 10
        }
    }
    return o
}

private fun view(target: Target): dynamic {
    val o = obj()
    o.string = target.spot.string
    o.fret = target.spot.fret
    o.note = target.spot.midi % 12
    o.midi = target.spot.midi
    o.interval = target.interval
    o.root = target.root
    o.minor = target.minor
    o.legato = target.legato
    return o
}

private fun view(voicing: Voicing): dynamic {
    val o = obj()
    o.root = voicing.root
    o.minor = voicing.minor
    o.dots = voicing.midis.mapIndexed { i, midi ->
        val d = obj()
        d.string = voicing.lowest - i
        d.fret = voicing.frets[i]
        d.note = midi % 12
        d
    }.toTypedArray()
    return o
}

private fun view(result: LessonResult): dynamic {
    val o = obj()
    o.day = result.day
    o.score = result.score
    o.ms = result.ms
    return o
}

private fun obj(): dynamic = js("({})")
