package fretta.lesson

/** La nota a vuoto di ogni corda, dalla 1 alla 6, in numeri MIDI. */
private val OPEN = listOf(64, 59, 55, 50, 45, 40)

fun openMidi(string: Int) = OPEN[string - 1]

/**
 * Le abilità, nell'ordine in cui compaiono. Ognuna si apre dopo [after]: il tempo chiede solo le corde a vuoto, quindi va avanti
 * insieme alle note sulla tastiera. I progressi salvano gli [Item.id], non questi nomi.
 */
enum class Skill(val level: Int, val items: List<Item>, val after: Skill?) {
    OPEN_STRINGS(1, listOf(6, 5, 4, 3, 2, 1).map { Note(it, null) }, null),
    STRING_6(1, naturals(6), OPEN_STRINGS),
    STRING_5(1, naturals(5), STRING_6),
    BEATS(2, listOf(60, 80, 100, 120).map { Beat(it, 1) }, OPEN_STRINGS),
    HALF_BEATS(2, listOf(50, 60, 70, 80).map { Beat(it, 2) }, BEATS),
    NATURALS_4_3(3, naturals(4) + naturals(3), STRING_5),
    NATURALS_2_1(3, naturals(2) + naturals(1), NATURALS_4_3),
    EVERYWHERE(3, listOf(0, 7, 2, 9, 4, 11, 5).map(::Everywhere), NATURALS_2_1),
    SHARPS_6_5(3, sharps(6) + sharps(5), EVERYWHERE),
    SHARPS_4_3(3, sharps(4) + sharps(3), SHARPS_6_5),
    SHARPS_2_1(3, sharps(2) + sharps(1), SHARPS_4_3),
    ;

    companion object {
        val notes = entries.filter { it.level != 2 }
        val rhythm = entries.filter { it.level == 2 }
        val allItems = entries.flatMap { it.items }
    }
}

/** Una cosa da imparare, che torna nei ripassi. */
sealed interface Item {
    /** Compare nei progressi salvati: non va cambiato. */
    val id: String
}

/**
 * Una nota da trovare: una corda a vuoto, o una nota su una corda.
 * Una nota vale in tutti i punti della corda fino al tasto 12: il Mi sulla corda 6 è a vuoto e al 12.
 */
data class Note(val string: Int, private val note: Int?) : Item {
    val open get() = note == null
    val pitchClass get() = note ?: (openMidi(string) % 12)
    val frets get() = if (open) listOf(0) else (0..12).filter { (openMidi(string) + it) % 12 == note }

    override val id get() = if (open) "v$string" else "$string-$note"

    val midis get() = frets.map { openMidi(string) + it }

    /**
     * L'ascolto a volte legge un'ottava sopra una corda bassa, quindi vale anche quella.
     * Tra le corde a vuoto non crea dubbi: i due Mi distano due ottave.
     */
    fun accepts(midi: Int) = midi in midis || midi - 12 in midis
}

/** La stessa nota su tutte le corde, una dopo l'altra, dalla 6 alla 1. */
data class Everywhere(val note: Int) : Item {
    override val id get() = "o-$note"
    val steps get() = (6 downTo 1).map { Note(it, note) }
}

/** Un giro a tempo: [perBeat] note per battito, a [bpm] battiti al minuto. */
data class Beat(val bpm: Int, val perBeat: Int) : Item {
    override val id get() = "t$perBeat-$bpm"

    /** Quanti blocchi da 10 ms ci sono tra un battito e l'altro, e tra una nota e l'altra. */
    val beatHops get() = 6000.0 / bpm
    val noteHops get() = beatHops / perBeat

    /** Fino a che distanza dal battito una nota è a tempo: più larga quando si va piano. */
    val windowMs get() = (noteHops * 10 * 0.1).toInt().coerceIn(40, 60)
}

private val NATURALS = setOf(0, 2, 4, 5, 7, 9, 11)

/** Dal tasto 1 al 12, così si comincia dal fondo del manico. */
private fun naturals(string: Int) = (1..12).map { (openMidi(string) + it) % 12 }.filter { it in NATURALS }.map { Note(string, it) }

private fun sharps(string: Int) = (1..12).map { (openMidi(string) + it) % 12 }.filter { it !in NATURALS }.map { Note(string, it) }
