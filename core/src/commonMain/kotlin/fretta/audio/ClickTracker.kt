package fretta.audio

import kotlin.math.abs
import kotlin.math.roundToInt

/** Il clic numero [index] è stato sentito al campione [at]; null se non si distingue dal resto. */
data class HeardClick(val index: Int, val at: Int?)

/**
 * Ritrova nel microfono i clic suonati dall'altoparlante. I campioni si contano dal primo blocco ricevuto.
 * Il ritardo del telefono non serve saperlo: la prima volta si cerca in tutto lo spazio fino al clic dopo, poi solo lì intorno.
 */
class ClickTracker(private val config: PipelineConfig) {
    private val finder = ClickFinder(config.sampleRate)
    private val ring = FloatArray(config.sampleRate * 2)
    private var written = 0
    private var pending = ArrayDeque<Pair<Int, Int>>()
    private var reach = 0
    private var last: Int? = null
    private var delay: Int? = null

    /** I clic del prossimo giro, con il campione in cui partono. Quelli del giro prima non si cercano più. [indices] li numera, se alcuni battiti sono muti. */
    fun schedule(starts: List<Int>, indices: List<Int> = starts.indices.toList()) {
        pending = ArrayDeque(indices.zip(starts))
        val gap = starts.zipWithNext { a, b -> b - a }.minOrNull() ?: config.sampleRate
        reach = minOf(gap, samples(MAX_DELAY_MS)) - samples(MARGIN_MS)
        last = null
        delay = null
    }

    /** Un blocco di microfono. Restituisce il clic trovato o dato per perso, se ce n'è uno. */
    fun add(block: FloatArray): HeardClick? {
        for (x in block) ring[written++ % ring.size] = x
        val (index, start) = pending.firstOrNull() ?: return null
        val from = maxOf(0, start + (delay?.let { it - samples(AROUND_MS) } ?: 0), written - ring.size)
        val to = start + (delay?.let { it + samples(AROUND_MS) } ?: reach) + samples(CLICK_MS)
        if (to > written) return null
        pending.removeFirst()
        if (to <= from) return HeardClick(index, null)
        val at = finder.find(FloatArray(to - from) { ring[(from + it) % ring.size] })?.let { from + it.offset }
        if (at != null) {
            // Un clic solo può sbagliare: il ritardo si fissa quando due di fila concordano.
            val now = at - start
            if (last.let { it != null && abs(it - now) < samples(AGREE_MS) }) delay = now
            last = now
        }
        return HeardClick(index, at)
    }

    private fun samples(ms: Double) = (config.sampleRate * ms / 1000).roundToInt()

    private companion object {
        const val MAX_DELAY_MS = 630.0
        const val MARGIN_MS = 30.0
        const val AROUND_MS = 80.0
        const val CLICK_MS = 21.0
        const val AGREE_MS = 10.0
    }
}
