package fretta

import fretta.audio.*
import fretta.lesson.*
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.*

/** I giri a tempo per intero, dal suono al giudizio: corde registrate, clic aggiunti in ritardo come fa un telefono. */
class RhythmListeningTest {
    /** Le tre pennate di ogni corda a vuoto, dal punto in cui il suono comincia a salire. */
    private val plucks: Map<Int, List<FloatArray>> = takes.first { "voice_recognition_open-strings" in it.name }.let { take ->
        fun level(size: Int) = List(take.audio.size / size) { b -> sqrt((b * size until b * size + size).sumOf { take.audio[it].toDouble() * take.audio[it] } / size) }
        val coarse = level(480)
        val fine = level(48)
        val found = ArrayList<Int>()
        for (i in 5 until coarse.size) if (coarse[i] > coarse.max() / 12 && coarse[i] > coarse[i - 3] * 2.5 && i - (found.lastOrNull() ?: -100) > 40) found += i
        check(found.size == take.expected.size)
        found.mapIndexed { n, hop ->
            // Il plettro tocca la corda un po' prima di farla suonare: l'attacco è dove il suono arriva a un terzo della sua forza.
            val top = (hop * 10 - 40..hop * 10 + 60).maxOf { fine[it] }
            val at = (hop * 10 - 40..hop * 10 + 60).first { fine[it] > top / 3 } - 3
            take.expected[n] to take.audio.copyOfRange(at * 48, minOf(take.audio.size, at * 48 + 60_000, (found.getOrNull(n + 1) ?: Int.MAX_VALUE / 480) * 480 - 4_800))
        }.groupBy({ it.first }, { it.second })
    }

    private fun play(beat: Beat, string: Int, offsetMs: (Int) -> Double?, clickGain: Float = 0.1f, random: Random = Random(1)): RoundResult? {
        val rate = 48_000
        val gap = beat.beatHops * 480
        val sent = List(Round.COUNT_IN + Round.BEATS) { (rate + it * gap).toInt() }
        val latency = 9_400
        val audio = FloatArray(sent.last() + rate * 3) { (random.nextFloat() - 0.5f) * 0.0006f }
        val sounds = plucks.getValue(openMidi(string))
        val starts = List(Round.BEATS * beat.perBeat) { n -> offsetMs(n)?.let { (sent[Round.COUNT_IN] + latency + n * gap / beat.perBeat + it * 48).toInt() } }.filterNotNull()
        starts.forEachIndexed { n, start ->
            val sound = sounds[n % sounds.size]
            // Ogni pennata ferma quella prima.
            val end = minOf(sound.size, (starts.getOrNull(n + 1) ?: Int.MAX_VALUE) - start)
            for (i in 0 until end) audio[start + i] += sound[i] * minOf(1f, (end - i) / 240f)
        }
        val click = Click.samples(rate)
        val peak = sounds.maxOf { s -> s.maxOf { abs(it) } }
        for (s in sent) for (i in click.indices) audio[s + latency + i] += clickGain * peak * click[i]

        val features = FeatureExtractor(WEB_CONFIG)
        val segmenter = Segmenter(WEB_CONFIG)
        val tracker = ClickTracker(WEB_CONFIG).apply { schedule(sent) }
        val round = Round(beat).apply { scheduled(sent.map { it / 480.0 }) }
        for (hop in 0 until audio.size / 480) {
            val block = audio.copyOfRange(hop * 480, hop * 480 + 480)
            tracker.add(block)?.let { c -> c.at?.let { round.click(c.index, it / 480.0) } }
            segmenter.process(features.process(block))?.let { if (it.struck && !it.replacesLast) round.note(it.onsetHop.toDouble()) }
            segmenter.weakOnsetHop?.let { round.weak(it.toDouble()) }
        }
        return round.delay()?.let { round.result(it) }
    }

    private val beats = Skill.rhythm.flatMap { it.items }.filterIsInstance<Beat>()

    @Test
    fun `chi è sul clic risulta a tempo, a ogni velocità e su ogni corda richiesta`() {
        for (beat in beats) for (string in Lesson.ROUND_STRINGS) for (gain in listOf(0.1f, 0.5f)) {
            val r = assertNotNull(play(beat, string, { 0.0 }, gain), "clic non sentito")
            assertTrue(r.clean && r.missed == 0 && r.offsets.all { it!! in -30..20 }, "${beat.id} corda $string clic $gain: ${r.offsets}")
        }
    }

    @Test
    fun `anticipi e ritardi si leggono entro 30 ms`() {
        val random = Random(4)
        for (beat in beats) for (string in Lesson.ROUND_STRINGS) {
            val wanted = List(Round.BEATS * beat.perBeat) { random.nextDouble(-90.0, 90.0) }
            val r = play(beat, string, { wanted[it] })!!
            val far = r.offsets.zip(wanted).filter { (read, real) -> read == null || abs(read - real) > 30 }
            assertTrue(far.size <= wanted.size / 8, "${beat.id} corda $string: $far")
        }
    }

    @Test
    fun `le note saltate restano vuote e senza clic non si giudica`() {
        assertEquals(listOf(1, 5), play(Beat(60, 1), 5, { if (it == 1 || it == 5) null else 0.0 })!!.offsets.withIndex().filter { it.value == null }.map { it.index })
        assertNull(play(Beat(60, 1), 5, { 0.0 }, clickGain = 0f))
    }
}
