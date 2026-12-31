package fretta

import fretta.audio.*
import fretta.lesson.*
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.*

private const val RATE = 48_000

/** Accordi composti con le note singole delle registrazioni: quelli suonati davvero sono stati provati a parte, sul telefono. */
class ChordListeningTest {
    private val config = WEB_CONFIG

    /** Una nota registrata, portata all'altezza [midi], che dura un secondo. */
    private fun recorded(midi: Int, random: Random): FloatArray {
        val (from, sound) = singles.minByOrNull { abs(it.first - midi) + 2 * random.nextDouble() }!!
        val speed = 2.0.pow((midi - from + random.nextDouble(-0.08, 0.08)) / 12)
        val loud = sqrt(sound.drop(2000).take(10_000).map { it * it }.average())
        return FloatArray(RATE) { i -> val at = i * speed; val k = at.toInt(); if (k + 1 < sound.size) ((sound[k] + (sound[k + 1] - sound[k]) * (at - k)) / loud * 0.02).toFloat() else 0f }
    }

    private fun strum(notes: List<Int>, random: Random): FloatArray {
        val out = FloatArray(RATE) { (random.nextFloat() - 0.5f) * 0.0006f }
        notes.forEachIndexed { n, midi ->
            val sound = recorded(midi, random)
            val gain = 10.0.pow(random.nextDouble(-4.0, 4.0) / 20).toFloat()
            val late = n * random.nextInt(1200)
            for (i in 0 until RATE - late) out[i + late] += gain * sound[i]
        }
        return out
    }

    /** Tutti gli accordi delle progressioni. */
    private val triads = Skill.chords.flatMap { it.items }.flatMap { (it as Progression).chords }.map { it.midis }.distinct()

    @Test
    fun `una triade giusta si riconosce, una con una nota sbagliata o mancante no`() {
        val judge = TriadJudge(RATE)
        val random = Random(6)
        val right = triads.flatMap { t -> List(6) { judge.judge(strum(t, random), t) } }
        val moved = triads.flatMap { t -> (0..2).flatMap { i -> listOf(-2, -1, 1, 2).map { d -> t.mapIndexed { j, n -> if (i == j) n + d else n } } }.filter { it.toSet().size == 3 }.map { judge.judge(strum(it, random), t) } }
        val other = triads.flatMap { t -> triads.filter { o -> o.map { it % 12 }.toSet() != t.map { it % 12 }.toSet() }.map { judge.judge(strum(it, random), t) } }
        val missing = triads.flatMap { t -> (0..2).map { i -> judge.judge(strum(t.filterIndexed { j, _ -> j != i }, random), t) } }
        fun count(name: String, list: List<TriadResult>) = list.count { it.correct }.also { println("triadi $name: accettate $it su ${list.size}") }
        val chords = (right + moved + other + missing).map { it.explained }.sorted()
        println("    spiegato dagli accordi: minimo ${"%.2f".format(chords.first())}, 5% ${"%.2f".format(chords[chords.size / 20])}")
        assertEquals(0, (right + moved + other).count { it.noise })
        assertTrue(count("giuste", right) >= right.size * 0.9)
        assertTrue(count("con una nota spostata", moved) <= moved.size * 0.05)
        assertTrue(count("altre", other) <= other.size * 0.02)
        assertTrue(count("con una nota in meno", missing) <= missing.size * 0.1)
    }

    @Test
    fun `una pennata si trova dal volume, anche se le tre corde partono una dopo l'altra`() {
        val random = Random(7)
        // Tra i due accordi le dita si spostano: rumori brevi, più piano di una pennata, l'ultimo appena prima.
        val fingers = FloatArray(RATE * 2) { i -> (random.nextFloat() - 0.5f) * if (i % 24_000 in 16_000..17_500) 0.02f else 0.0006f }
        val audio = FloatArray(RATE) { (random.nextFloat() - 0.5f) * 0.0006f } + strum(triads[0], random) + fingers + strum(triads[2], random)
        val features = FeatureExtractor(config)
        val segmenter = Segmenter(config)
        val finder = StrumFinder(480)
        val found = (0 until audio.size / 480).mapNotNull { hop ->
            val block = audio.copyOfRange(hop * 480, hop * 480 + 480)
            val frame = features.process(block)
            segmenter.process(frame)
            finder.add(block, frame.levelDb, segmenter.noiseFloorDb!!)
        }
        val results = found.map { TriadJudge(RATE).judge(it, triads[2]) }
        println("    spiegato: ${results.map { "%.2f".format(it.explained) }}")
        assertEquals(listOf(triads[0], triads[2]), results.filter { !it.noise }.map { it.heard })
        assertTrue(results.last().correct)
        assertTrue(results.size > 2)
    }

    private companion object {
        /** Le note singole delle registrazioni che durano almeno mezzo secondo. */
        private val singles by lazy {
            takes.flatMap { take ->
                val features = FeatureExtractor(WEB_CONFIG)
                val segmenter = Segmenter(WEB_CONFIG)
                val events = (0 until take.audio.size / 480).mapNotNull { segmenter.process(features.process(take.audio.copyOfRange(it * 480, it * 480 + 480))) }
                val matches = align(take.expected, events.map { it.pitch.midi }).filter { it.outcome == Outcome.CORRECT }.map { it.heard!! }
                matches.map { i ->
                    val start = events[i].onsetHop * 480
                    val end = (events.getOrNull(i + 1)?.onsetHop?.times(480) ?: take.audio.size) - 1500
                    events[i].pitch.midi to take.audio.copyOfRange(start, maxOf(start, end))
                }
            }.filter { it.second.size > 26_000 }
        }
    }
}
