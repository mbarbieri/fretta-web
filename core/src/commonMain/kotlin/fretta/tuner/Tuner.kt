package fretta.tuner

import fretta.audio.Frame
import fretta.audio.NoiseFloor
import fretta.audio.PipelineConfig
import fretta.lesson.openMidi
import fretta.music.A4_HZ
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

/**
 * Una lettura: la nota più vicina [midi] con i suoi [cents], a La = 440 Hz; la corda a vuoto più vicina [string]
 * e quanti centesimi mancano a lei, [off], negativi se è troppo bassa. [inTune] riguarda la corda.
 */
data class Reading(val midi: Int, val cents: Double, val string: Int, val off: Double, val inTune: Boolean)

/**
 * L'accordatore, con le regole di quello dell'app Android: legge l'altezza a ogni blocco di 10 ms, non le note.
 * Mostra la mediana delle ultime letture buone; quando la nota si spegne l'ultima resta un po', attenuata.
 * A differenza di quello Android guarda la corda più vicina: una corda un semitono sotto non è mai intonata.
 */
class Tuner(private val config: PipelineConfig) {
    private val calibrationHops = config.hops(config.calibrationMs)
    private val holdHops = config.hops(config.tunerHoldMs)
    private var noiseFloor = NoiseFloor(config)
    private val counted = ArrayDeque<Double>()
    private var lastCounted: Int? = null
    private var lastQuiet: Int? = null
    private var steady = 0

    var reading: Reading? = null; private set

    /** La nota si è spenta: si vede ancora l'ultima lettura. */
    var dimmed = false; private set

    /** Si sente una nota, ma troppo piano per fidarsi. */
    var tooQuiet = false; private set

    /** Le corde che sono rimaste intonate per un momento. Una torna fuori se poi suona stonata a lungo. */
    val tuned = HashSet<Int>()

    fun process(frame: Frame) {
        val hop = frame.hop
        if (reading == null) noiseFloor = noiseFloor.add(frame.levelDb)
        val above = if (hop >= calibrationHops) noiseFloor.floorDb?.let { frame.levelDb - it } else null
        val hz = frame.pitch.f0Hz?.takeIf { frame.pitch.confidence >= config.tunerMinConfidence && it in config.minFrequencyHz..config.maxFrequencyHz }
        if (hz != null && above != null) {
            if (above >= config.gateOpenMarginDb) lastQuiet = null else if (above >= config.gateCloseMarginDb) lastQuiet = hop
        }
        tooQuiet = lastQuiet?.let { hop - it <= holdHops } ?: false
        if (hz != null && above != null && above >= config.tunerLevelMarginDb) {
            lastCounted = hop
            counted.addLast(hz)
            if (counted.size > config.tunerMedianFrames) counted.removeFirst()
            if (counted.size == config.tunerMedianFrames) read(counted.sorted()[counted.size / 2])
            return
        }
        dimmed = reading != null
        if (lastCounted.let { it == null || hop - it > holdHops }) {
            lastCounted = null
            counted.clear()
            reading = null
            dimmed = false
            steady = 0
        }
    }

    private fun read(hz: Double) {
        val pitch = 69 + 12 * log2(hz / A4_HZ)
        val midi = pitch.roundToInt()
        val string = (6 downTo 1).minBy { abs(openMidi(it) - pitch) }
        val off = (pitch - openMidi(string)) * 100
        val before = reading?.takeIf { it.string == string }
        val inTune = abs(off) <= if (before?.inTune == true) config.tunerOutOfTuneCents else config.tunerInTuneCents
        steady = if (before?.inTune == inTune) steady + 1 else 0
        if (inTune && steady >= TUNED_HOPS) tuned += string
        // Dopo la pennata una corda è un po' alta per 300 ms: solo se resta fuori non è più intonata.
        if (!inTune && steady >= UNTUNED_HOPS && abs(off) < 100) tuned -= string
        reading = Reading(midi, (pitch - midi) * 100, string, off, inTune)
        dimmed = false
    }

    private companion object {
        const val TUNED_HOPS = 40
        const val UNTUNED_HOPS = 80
    }
}
