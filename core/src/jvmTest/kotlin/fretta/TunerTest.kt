package fretta

import fretta.audio.*
import fretta.lesson.openMidi
import fretta.tuner.*
import kotlin.math.*
import kotlin.random.Random
import kotlin.test.*

class TunerTest {
    private fun listen(audio: FloatArray, each: (Int, Tuner) -> Unit): Tuner {
        val features = FeatureExtractor(WEB_CONFIG)
        val tuner = Tuner(WEB_CONFIG)
        for (hop in 0 until audio.size / 480) { tuner.process(features.process(audio.copyOfRange(hop * 480, hop * 480 + 480))); each(hop, tuner) }
        return tuner
    }

    /** Un secondo di stanza, poi una corda con sei armonici che si spegne. */
    private fun string(midi: Double, seconds: Double = 2.0, gain: Double = 0.03): FloatArray {
        val hz = 440 * 2.0.pow((midi - 69) / 12)
        val random = Random(1)
        return FloatArray(48_000 + (seconds * 48_000).toInt()) { i ->
            val t = (i - 48_000) / 48_000.0
            val noise = (random.nextFloat() - 0.5f) * 0.0006f
            if (t < 0) noise else noise + (1..6).sumOf { sin(2 * PI * hz * it * t) / it * gain * exp(-t) }.toFloat()
        }
    }

    @Test
    fun `ogni corda si legge entro mezzo centesimo, anche se è stonata`() {
        for (string in 1..6) for (off in listOf(-180, -40, -12, 0, 2, 25, 140)) {
            var read: Reading? = null
            listen(string(openMidi(string) + off / 100.0)) { hop, tuner -> if (hop == 200) read = tuner.reading }
            val r = assertNotNull(read, "corda $string, $off")
            assertEquals(string, r.string)
            assertTrue(abs(r.off - off) < 0.5, "corda $string: ${r.off} invece di $off")
            assertEquals(abs(off) <= 3, r.inTune)
        }
    }

    @Test
    fun `una corda intonata si segna, una stonata no, e la lettura sparisce da sola`() {
        val right = listen(string(45.01, 3.0)) { _, _ -> }
        assertEquals(setOf(5), right.tuned)
        assertEquals(emptySet(), listen(string(44.0, 3.0)) { _, _ -> }.tuned)
        val silence = FloatArray(48_000 * 2) { (Random(it).nextFloat() - 0.5f) * 0.0006f }
        var dimmed = false
        val after = listen(string(45.0, 1.0) + silence) { _, t -> dimmed = dimmed || t.dimmed }
        assertTrue(dimmed)
        assertNull(after.reading)
        assertEquals(setOf(5), after.tuned)
    }

    @Test
    fun `una nota troppo piano lo dice`() {
        var quiet = false
        listen(string(57.0, 1.0, gain = 0.0006)) { _, t -> quiet = quiet || t.tooQuiet }
        assertTrue(quiet)
    }

    @Test
    fun `le corde a vuoto registrate si riconoscono e restano ferme`() {
        for (take in takes.filter { "open-strings" in it.name }) {
            val seen = ArrayList<Reading>()
            listen(take.audio) { _, t -> if (!t.dimmed) t.reading?.let { seen += it } }
            val offs = seen.groupBy({ it.string }, { it.off })
            assertTrue((1..6).all { offs[it].orEmpty().size > 100 }, "${take.name}: ${offs.mapValues { it.value.size }}")
            assertTrue(offs.values.all { abs(it.sorted()[it.size / 2]) < 25 }, take.name)
        }
    }
}
