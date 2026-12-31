@file:OptIn(ExperimentalJsExport::class)

package fretta

import fretta.audio.Click
import fretta.audio.ClickTracker
import fretta.audio.FeatureExtractor
import fretta.audio.Segmenter
import fretta.audio.WEB_CONFIG
import fretta.lesson.Beat
import fretta.lesson.Everywhere
import fretta.lesson.Heard
import fretta.lesson.Item
import fretta.lesson.Lesson
import fretta.lesson.LessonResult
import fretta.lesson.Note
import fretta.lesson.Progress
import fretta.lesson.Round
import fretta.lesson.Skill
import fretta.lesson.openMidi

/** L'ascolto e la lezione insieme: un blocco di microfono alla volta, nel worker. Gli oggetti che restituisce sono semplici, per postMessage. */
@JsExport
class LessonRunner(saved: String, private val today: Int) {
    private val progress = Progress(saved)
    private val lesson = Lesson(progress, today)
    private var features = FeatureExtractor(WEB_CONFIG)
    private var segmenter = Segmenter(WEB_CONFIG)
    private var clicks = ClickTracker(WEB_CONFIG)
    private var firstFrame = -1.0

    /** Quanto il suono supera il rumore della stanza, in decibel. */
    var loudness = 0.0; private set

    /** [frame] è il numero del primo campione, sull'orologio che suona i clic. Vero se la schermata cambia. */
    fun listen(block: FloatArray, frame: Double): Boolean {
        if (firstFrame < 0) firstFrame = frame
        clicks.add(block)?.let { click -> click.at?.let { lesson.clickHeard(click.index, it.toDouble() / WEB_CONFIG.hopSamples) } }
        val sound = features.process(block)
        val event = segmenter.process(sound)
        segmenter.weakOnsetHop?.let(lesson::weakOnset)
        loudness = segmenter.noiseFloorDb?.let { sound.levelDb - it } ?: 0.0
        return lesson.onHop(event?.let { Heard(it.pitch.midi, it.onsetHop, it.struck, it.replacesLast) })
    }

    /** La pagina suonerà i clic del giro [round] a partire da questi campioni. */
    fun schedule(round: Int, frames: DoubleArray) {
        if (round != lesson.roundNumber || firstFrame < 0) return
        val starts = frames.map { (it - firstFrame).toInt() }
        clicks.schedule(starts)
        lesson.clicksScheduled(starts.map { it.toDouble() / WEB_CONFIG.hopSamples })
    }

    /** Dopo un'interruzione del microfono. */
    fun restart() {
        features = FeatureExtractor(WEB_CONFIG)
        segmenter = Segmenter(WEB_CONFIG)
        clicks = ClickTracker(WEB_CONFIG)
        firstFrame = -1.0
        lesson.restart()
    }

    fun save(): String = progress.save()

    fun view(): dynamic {
        val o = obj()
        o.phase = lesson.phase.name
        o.answered = lesson.answered
        o.total = lesson.total
        o.wrongs = lesson.wrongs
        o.ms = lesson.lastMs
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
        if (lesson.question?.item is Beat) {
            o.round = lesson.roundNumber
            o.leadMs = lesson.leadHops * 10
            o.string = lesson.roundString
            o.countIn = Round.COUNT_IN
            o.beats = Round.BEATS
            lesson.roundResult?.let { result ->
                o.offsets = result.offsets.toTypedArray()
                o.windowMs = result.windowMs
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
    if (item is Beat) {
        o.bpm = item.bpm
        o.perBeat = item.perBeat
    }
    if (item is Everywhere) {
        o.everywhere = true
        o.note = item.note
    }
    if (item !is Note) return o
    o.string = item.string
    o.open = item.open
    o.note = item.pitchClass
    o.frets = item.frets.toTypedArray()
    o.openMidi = openMidi(item.string)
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
