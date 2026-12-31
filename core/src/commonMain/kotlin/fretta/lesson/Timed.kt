package fretta.lesson

import kotlin.math.ceil

/** Un momento in cui ci si aspetta una nota: [beat] conta i battiti dopo l'entrata, [accepts] dice quali note vanno bene. */
class Slot(val beat: Double, val accepts: (Int) -> Boolean = { true })

/** Un giro a tempo: quattro clic per entrare, poi [beats] battiti a [bpm] al minuto. */
interface Timed : Item {
    val bpm: Int
    val perBeat: Int
    val beats: Int

    /** I momenti in cui serve una nota. */
    val slots: List<Slot> get() = List(beats * perBeat) { Slot(it.toDouble() / perBeat) }

    /** Vero se in questo battito, contato dopo l'entrata, il clic suona. */
    fun audible(beat: Int) = true

    /** Quanti blocchi da 10 ms ci sono tra un battito e l'altro, e tra una nota e l'altra. */
    val beatHops get() = 6000.0 / bpm
    val noteHops get() = beatHops / perBeat

    /** Fino a che distanza dal battito una nota è a tempo: più larga quando si va piano. */
    val windowMs get() = (noteHops * 10 * 0.1).toInt().coerceIn(40, 60)

    /** Quante note su cento devono riuscire. */
    val needed get() = 0.8
}

/** Note uguali su una corda a vuoto, [perBeat] per battito. */
data class Beat(override val bpm: Int, override val perBeat: Int) : Timed {
    override val id get() = "t$perBeat-$bpm"
    override val beats get() = Round.BEATS
}

/** Il clic che sparisce: con [form] 1 tace una battuta sì e una no, con 2 due battute su tre, con 3 suona solo sul 2 e sul 4. */
data class Quiet(val form: Int, override val bpm: Int) : Timed {
    override val id get() = "q$form-$bpm"
    override val perBeat get() = 1
    override val beats get() = if (form == 2) 24 else 16
    override fun audible(beat: Int) = when (form) {
        1 -> beat / 4 % 2 == 0
        2 -> beat / 4 % 3 == 0
        else -> beat % 2 == 1
    }

    /** Senza clic ci si sposta un po': la finestra è più larga. */
    override val windowMs get() = 80
}

/**
 * La terza al cambio: a ogni accordo nuovo, sul primo battito, la sua terza. Nel resto della battuta si suona ciò che si vuole.
 * [bars] ha la tonica dell'accordo di ogni battuta: sono tutti di settima.
 */
class Changes(override val id: String, val bars: List<Int>, override val bpm: Int) : Timed {
    override val perBeat get() = 1
    override val beats get() = bars.size * 4
    override val slots get() = bars.indices.filter { it == 0 || bars[it] != bars[it - 1] }.map { bar -> Slot(bar * 4.0) { (it - bars[bar] - 4) % 12 == 0 } }
    override val windowMs get() = 200
    override val needed get() = 0.7
    override fun toString() = id

    companion object {
        /** Le terze di La, Re e Mi, vicine tra loro. */
        val thirds = mapOf(9 to Spot(3, 6), 2 to Spot(2, 7), 4 to Spot(1, 4))
    }
}

/** Improvvisare con tre note, [notes], lasciando vuote le battute [rests] e finendo sulla tonica [root]. */
class Improvise(override val id: String, val root: Int, val notes: List<Spot>, val rests: Set<Int>, override val bpm: Int) : Timed {
    override val perBeat get() = 1
    override val beats get() = BARS * 4
    override val slots get() = emptyList<Slot>()
    override fun toString() = id

    fun allows(midi: Int) = notes.any { (it.midi - midi) % 12 == 0 }

    /** Il battito [at] cade in una pausa. Chi chiude una frase sul primo battito, o attacca in levare la prossima, non sbaglia. */
    fun resting(at: Double) = ceil(at).toInt().let { it / 4 in rests && at % 4 in 0.75..3.4 }

    companion object {
        const val BARS = 8
    }
}

internal val changes = listOf(
    Changes("bl-1", listOf(9, 9, 2, 2, 9, 9, 2, 2), 80),
    Changes("bl-2", listOf(9, 9, 2, 2, 4, 4, 9, 9), 80),
    Changes("bl-3", listOf(9, 9, 9, 9, 2, 2, 9, 9, 4, 2, 9, 4), 90),
)
internal val improvisations = listOf(Spot(4, 7), Spot(3, 5), Spot(3, 7)).let { low ->
    val high = listOf(Spot(2, 8), Spot(1, 5), Spot(1, 8))
    listOf(
        Improvise("im-1", 9, low, setOf(3, 7), 80),
        Improvise("im-2", 9, high, setOf(3, 7), 80),
        Improvise("im-3", 9, low, setOf(2, 3, 6, 7), 80),
    )
}
