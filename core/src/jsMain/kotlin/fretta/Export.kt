@file:OptIn(ExperimentalJsExport::class)

package fretta

import fretta.audio.FeatureExtractor
import fretta.audio.Segmenter
import fretta.audio.WEB_CONFIG
import fretta.lesson.Heard
import fretta.lesson.Item
import fretta.lesson.Lesson
import fretta.lesson.LessonResult
import fretta.lesson.Progress
import fretta.lesson.Skill
import fretta.lesson.openMidi

/** L'ascolto e la lezione insieme: un blocco di microfono alla volta, nel worker. Gli oggetti che restituisce sono semplici, per postMessage. */
@JsExport
class LessonRunner(saved: String, private val today: Int) {
    private val progress = Progress(saved)
    private val lesson = Lesson(progress, today)
    private var features = FeatureExtractor(WEB_CONFIG)
    private var segmenter = Segmenter(WEB_CONFIG)

    /** Quanto il suono supera il rumore della stanza, in decibel. */
    var loudness = 0.0; private set

    /** Vero se la schermata cambia. */
    fun listen(block: FloatArray): Boolean {
        val frame = features.process(block)
        val event = segmenter.process(frame)
        loudness = segmenter.noiseFloorDb?.let { frame.levelDb - it } ?: 0.0
        return lesson.onHop(event?.let { Heard(it.pitch.midi, it.onsetHop, it.struck) })
    }

    /** Dopo un'interruzione del microfono. */
    fun restart() {
        features = FeatureExtractor(WEB_CONFIG)
        segmenter = Segmenter(WEB_CONFIG)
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
        lesson.question?.let { o.kind = it.kind.name; o.item = view(it.item) }
        lesson.heard?.let { heard ->
            val item = lesson.question!!.item
            o.heard = heard.midi
            // Lo scarto dal punto giusto più vicino, in tasti.
            o.gap = item.midis.map { heard.midi - it }.minByOrNull { kotlin.math.abs(it) }
        }
        lesson.summary?.let { s ->
            val r = obj()
            r.clean = s.clean
            r.answers = s.answers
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
