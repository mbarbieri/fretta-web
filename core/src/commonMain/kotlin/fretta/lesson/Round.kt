package fretta.lesson

import kotlin.math.abs
import kotlin.math.roundToInt

/** Com'è andato un giro. [offsets] ha un posto per ogni nota attesa: i millisecondi dal battito, negativi se in anticipo, o null se non si è sentita. */
data class RoundResult(val offsets: List<Int?>, val windowMs: Int) {
    val missed get() = offsets.count { it == null }
    val early get() = offsets.count { it != null && it < -windowMs }
    val late get() = offsets.count { it != null && it > windowMs }
    val inTime get() = offsets.size - missed - early - late

    /** Su otto note se ne perdona una, su sedici tre. */
    val clean get() = inTime >= offsets.size * 0.8

    /** La distanza media dal battito, qualunque sia il verso. */
    val distanceMs get() = offsets.filterNotNull().takeIf { it.isNotEmpty() }?.let { o -> o.sumOf { abs(it) }.toDouble() / o.size }?.roundToInt()
}

/**
 * Un giro a tempo: [COUNT_IN] clic per entrare, poi [BEATS] battiti da suonare. I tempi sono in blocchi di 10 ms, con i decimali.
 * Le note si confrontano con i clic sentiti dal microfono, non con quelli mandati all'altoparlante: così il ritardo del telefono non conta.
 */
class Round(val beat: Beat) {
    private var sent: List<Double>? = null
    private val heard = HashMap<Int, Double>()
    private val onsets = ArrayList<Double>()
    private val weak = ArrayList<Double>()

    /** I clic sono in programma a questi tempi. */
    fun scheduled(at: List<Double>) { sent = at }

    fun click(index: Int, at: Double) { heard[index] = at }

    fun note(onset: Double) { onsets += onset }

    /** Una pennata incerta: serve solo dove manca una nota. */
    fun weak(onset: Double) { weak += onset }

    /** Il ritardo tra il clic mandato e quello sentito. Null finché almeno due clic non concordano. */
    fun delay(): Double? {
        val sent = sent ?: return null
        val delays = heard.map { (i, at) -> at - sent[i] }.sorted()
        val middle = delays.getOrNull(delays.size / 2) ?: return null
        return middle.takeIf { delays.count { abs(it - middle) <= AGREE_HOPS } >= 2 }
    }

    /** I clic per entrare sono passati e il microfono ha avuto il tempo di sentirli. */
    fun countedIn(now: Int) = sent.let { it != null && now >= it[COUNT_IN - 1] + minOf(beat.beatHops, LONGEST_DELAY) + 3 }

    fun over(now: Int, delay: Double) = sent.let { it != null && now >= it.last() + beat.beatHops - beat.noteHops + delay + TAIL_HOPS }

    fun result(delay: Double): RoundResult {
        // Il ritardo può cambiare di qualche millesimo durante il giro: ogni battito usa il suo clic, se si è sentito bene.
        val beats = sent!!.mapIndexed { i, at -> heard[i]?.takeIf { abs(it - at - delay) <= DRIFT_HOPS } ?: (at + delay) }.drop(COUNT_IN)
        val expected = beats.flatMap { b -> List(beat.perBeat) { b + it * beat.noteHops } }
        val offsets = arrayOfNulls<Int>(expected.size)
        for (sounds in listOf(onsets, weak)) {
            val used = HashSet<Int>()
            // Prima le coppie più vicine: una nota in più accanto a quella buona non le ruba il posto.
            expected.indices.flatMap { e -> sounds.indices.map { o -> Triple(e, o, sounds[o] - expected[e]) } }
                .filter { offsets[it.first] == null && abs(it.third) <= beat.noteHops / 2 }
                .sortedBy { abs(it.third) }
                .forEach { (e, o, offset) -> if (offsets[e] == null && used.add(o)) offsets[e] = (offset * 10).roundToInt() }
        }
        return RoundResult(offsets.toList(), beat.windowMs)
    }

    companion object {
        const val COUNT_IN = 4
        const val BEATS = 8
        private const val LONGEST_DELAY = 60.0
        private const val AGREE_HOPS = 1.5
        private const val DRIFT_HOPS = 2.5

        /** L'ascolto riconosce una nota fino a 350 ms dopo l'attacco. */
        private const val TAIL_HOPS = 45
    }
}
