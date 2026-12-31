package fretta.lesson

import kotlin.math.abs
import kotlin.math.roundToInt

/** Com'è andato un giro. [offsets] ha un posto per ogni nota attesa: i millisecondi dal battito, negativi se in anticipo, o null se non si è sentita. */
data class RoundResult(
    val offsets: List<Int?>,
    val windowMs: Int,
    /** Per ogni posto, la nota sbagliata che si è sentita, se c'è. */
    val wrong: List<Int?> = offsets.map { null },
    private val needed: Double = 0.8,
    /** Di quanto ci si è spostati mentre il clic taceva: negativo se si è accelerato. */
    val driftMs: Int? = null,
    val improvised: Improvised? = null,
) {
    val missed get() = offsets.count { it == null }
    private fun played(test: (Int) -> Boolean) = offsets.indices.count { i -> wrong[i] == null && offsets[i]?.let(test) == true }
    val early get() = played { it < -windowMs }
    val late get() = played { it > windowMs }
    val inTime get() = played { abs(it) <= windowMs }

    /** Vero se non si è suonato niente. */
    val silent get() = if (improvised != null) improvised.notes == 0 else missed == offsets.size

    /** Su otto note se ne perdona una, su sedici tre. */
    val clean get() = improvised?.clean ?: (inTime >= offsets.size * needed)

    /** La distanza media dal battito, qualunque sia il verso. */
    val distanceMs get() = offsets.filterIndexed { i, _ -> wrong[i] == null }.filterNotNull().takeIf { it.isNotEmpty() }?.let { o -> o.sumOf { abs(it) }.toDouble() / o.size }?.roundToInt()
}

/** Il compito di un'improvvisazione: note fuori dalle tre permesse, note nelle pause, e se l'ultima è la tonica. */
data class Improvised(val notes: Int, val outside: Int, val resting: Int, val home: Boolean) {
    val clean get() = notes >= 6 && outside <= 1 && resting == 0 && home
}

/**
 * Un giro a tempo: [COUNT_IN] clic per entrare, poi i battiti da suonare. I tempi sono in blocchi di 10 ms, con i decimali.
 * Le note si confrontano con i clic sentiti dal microfono, non con quelli mandati all'altoparlante: così il ritardo del telefono non conta.
 */
class Round(val beat: Timed) {
    private class Played(val at: Double, var midi: Int?)

    private var sent: List<Double>? = null
    private val heard = HashMap<Int, Double>()
    private val onsets = ArrayList<Played>()
    private val weak = ArrayList<Played>()

    /** I clic sono in programma a questi tempi. */
    fun scheduled(at: List<Double>) { sent = at }

    fun click(index: Int, at: Double) { heard[index] = at }

    /** Una nota, o con [corrects] la nota di prima letta meglio. */
    fun note(onset: Double, midi: Int? = null, corrects: Boolean = false) {
        if (corrects) onsets.lastOrNull()?.midi = midi else onsets += Played(onset, midi)
    }

    /** Una pennata incerta: serve solo dove manca una nota. */
    fun weak(onset: Double) { weak += Played(onset, null) }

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
        fun time(at: Double) = at.toInt().let { b -> beats[b] + (at - b) * beat.beatHops }
        if (beat is Improvise) return RoundResult(emptyList(), beat.windowMs, improvised = improvised(beat, beats))
        val slots = beat.slots
        val expected = slots.map { time(it.beat) }
        val offsets = arrayOfNulls<Int>(slots.size)
        val wrong = arrayOfNulls<Int>(slots.size)
        // Quanto lontano può essere una nota per contare: metà strada verso quella accanto, o un battito se le altre sono lontane.
        val reach = minOf(beat.beatHops, expected.zipWithNext { a, b -> (b - a) / 2 }.minOrNull() ?: beat.beatHops)
        fun match(sounds: List<Played>, fits: (Slot, Played) -> Boolean, use: (Int, Played, Int) -> Unit) {
            // Prima le coppie più vicine: una nota in più accanto a quella buona non le ruba il posto.
            slots.indices.flatMap { e -> sounds.filter { fits(slots[e], it) }.map { Triple(e, it, it.at - expected[e]) } }
                .filter { offsets[it.first] == null && abs(it.third) <= reach }
                .sortedBy { abs(it.third) }
                .forEach { (e, sound, offset) -> if (offsets[e] == null && used.add(sound)) { use(e, sound, (offset * 10).roundToInt()) } }
        }
        used.clear()
        match(onsets, { slot, sound -> sound.midi.let { it == null || slot.accepts(it) } }) { e, sound, offset ->
            // A volte la nota si riconosce solo un po' dopo la pennata: se una pennata incerta c'era proprio sul battito, era lei.
            val soft = if (offset > beat.windowMs) weak.filter { sound.at - it.at in 0.0..LATE_HOPS && abs(it.at - expected[e]) * 10 <= beat.windowMs }.minByOrNull { abs(it.at - expected[e]) } else null
            offsets[e] = soft?.let { ((it.at - expected[e]) * 10).roundToInt() } ?: offset
        }
        // Una nota sbagliata sul battito vale più di una pennata incerta, che si sente insieme a lei.
        match(onsets.filter { it !in used && it.midi != null }, { slot, sound -> abs(sound.at - expected[slots.indexOf(slot)]) * 10 <= beat.windowMs }) { e, sound, offset -> offsets[e] = offset; wrong[e] = sound.midi }
        match(weak, { _, _ -> true }) { e, _, offset -> offsets[e] = offset }
        match(onsets.filter { it !in used }, { _, _ -> true }) { e, sound, offset -> offsets[e] = offset; wrong[e] = sound.midi }
        return RoundResult(offsets.toList(), beat.windowMs, wrong.toList(), beat.needed, drift(offsets))
    }

    private val used = HashSet<Played>()

    /** Lo spostamento tipico alla fine di ogni silenzio, rispetto alle note suonate con il clic. */
    private fun drift(offsets: Array<Int?>): Int? {
        if (beat !is Quiet) return null
        val (heard, alone) = offsets.indices.partition { beat.audible(it) }
        val ends = alone.filter { it + 1 !in alone }
        val with = median(heard.mapNotNull { offsets[it] }) ?: return null
        return median(ends.mapNotNull { offsets[it] })?.let { it - with }
    }

    private fun improvised(beat: Improvise, beats: List<Double>): Improvised {
        fun position(at: Double) = beats.indexOfLast { it <= at + 3 }.let { b -> if (b < 0) -1.0 else b + (at - beats[b]) / beat.beatHops }
        val played = onsets.map { position(it.at) to it.midi!! }.filter { it.first in -0.5..beat.beats.toDouble() }
        return Improvised(played.size, played.count { !beat.allows(it.second) }, played.count { beat.resting(it.first) }, played.lastOrNull()?.let { (it.second - beat.root) % 12 == 0 } == true)
    }

    companion object {
        const val COUNT_IN = 4
        const val BEATS = 8
        private const val LONGEST_DELAY = 60.0
        private const val AGREE_HOPS = 1.5
        private const val DRIFT_HOPS = 2.5

        private const val LATE_HOPS = 25.0

        /** L'ascolto riconosce una nota fino a 350 ms dopo l'attacco. */
        private const val TAIL_HOPS = 45
    }
}
