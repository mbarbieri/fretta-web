package fretta

import fretta.audio.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Le registrazioni di Fretta, risuonate attraverso l'ascolto del browser. */
class ListeningTest {
    class Take(val name: String, val audio: FloatArray, val expected: List<Int>)

    private val config = WEB_CONFIG

    private fun listen(audio: FloatArray): List<NoteEvent> {
        val features = FeatureExtractor(config)
        val segmenter = Segmenter(config)
        val events = ArrayList<NoteEvent>()
        for (start in 0..audio.size - 480 step 480) segmenter.process(features.process(audio.copyOfRange(start, start + 480)))?.let { if (it.replacesLast) events.removeLast(); events += it }
        return events
    }

    private fun score(): Map<Outcome, Int> =
        takes.parallelStream().map { take -> align(take.expected, listen(take.audio).map { it.pitch.midi }) }.toList().flatten().groupingBy { it.outcome }.eachCount()

    @Test
    fun `le registrazioni danno almeno il 94 per cento di note giuste`() {
        val plain = score()
        println("registrazioni: $plain")
        assertEquals(192, takes.sumOf { it.expected.size })
        assertTrue(plain.getValue(Outcome.CORRECT) >= 181, "$plain")
        assertTrue((plain[Outcome.EXTRA] ?: 0) <= 14, "$plain")
    }

    /** Mezzo secondo di silenzio, poi una nota che in ogni blocco ha l'altezza data da [midi]. */
    private fun events(midi: (Int) -> Double): List<NoteEvent> {
        val segmenter = Segmenter(config)
        return (0 until 150).mapNotNull { hop ->
            val note = hop - 60
            val hz = if (note < 0) null else 440.0 * Math.pow(2.0, (midi(note) - 69) / 12)
            segmenter.process(Frame(hop, if (note < 0) -90.0 else -50.0, if (note == 0) 5.0 else 0.0, PitchEstimate(hz, 0.95)))
        }
    }

    @Test
    fun `una nota letta un'ottava sopra si corregge subito`() {
        val events = events { if (it < 12) 67.05 else 55.05 }
        assertEquals(listOf(67, 55), events.map { it.pitch.midi })
        assertEquals(listOf(false, true), events.map { it.replacesLast })
        assertEquals(events[0].onsetHop, events[1].onsetHop)
    }

    @Test
    fun `un rumore che oscilla non è una nota, una corda ferma sì`() {
        assertEquals(emptyList(), events { if (it % 2 == 0) 68.3 else 68.6 })
        assertEquals(listOf(68), events { 68.1 + (it % 2) * 0.05 }.map { it.pitch.midi })
    }

    private companion object {
        private val takes = File(System.getProperty("recordings")).let { dir ->
            dir.listFiles { f -> f.extension == "wav" }!!.sorted().map { wav ->
                fun read(f: File) = Properties().apply { f.reader().use(::load) }
                val script = read(File(dir, wav.nameWithoutExtension + ".properties")).getProperty("script")
                val open = listOf(64, 59, 55, 50, 45, 40)
                val expected = read(File(dir, "scripts/$script.script")).getProperty("expected").trim().split(" ").map { open[it[1].digitToInt() - 1] + it.substring(3).toInt() }
                val bytes = ByteBuffer.wrap(wav.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
                var at = 12
                while (String(bytes.array(), at, 4) != "data") at += 8 + bytes.getInt(at + 4)
                Take(wav.name, FloatArray(bytes.getInt(at + 4) / 2) { bytes.getShort(at + 8 + 2 * it) / 32768f }, expected)
            }
        }
    }
}
