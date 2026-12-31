package fretta.lesson

/** La nota a vuoto di ogni corda, dalla 1 alla 6, in numeri MIDI. */
private val OPEN = listOf(64, 59, 55, 50, 45, 40)

fun openMidi(string: Int) = OPEN[string - 1]

/**
 * Le abilità, nell'ordine in cui compaiono. Gli accordi sono un percorso a parte, senza livello (0): si può cominciare quando si vuole. Ognuna si apre dopo [after]: il tempo chiede solo le corde a vuoto, quindi va avanti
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
    CHORDS_C_321(0, progressions(3, "C F G C", "C Am F G", "Dm G Em Am", "Am F C G"), null),
    CHORDS_C_432(0, progressions(4, "C F G C", "C Am F G", "Dm G Em Am", "Am F C G"), CHORDS_C_321),
    CHORDS_G_321(0, progressions(3, "G C D G", "G Em C D", "Am D G Em", "Em C G D"), CHORDS_C_432),
    CHORDS_G_432(0, progressions(4, "G C D G", "G Em C D", "Am D G Em", "Em C G D"), CHORDS_G_321),
    ;

    companion object {
        val notes = entries.filter { it.level == 1 || it.level == 3 }
        val rhythm = entries.filter { it.level == 2 }
        val chords = entries.filter { it.level == 0 }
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

/** Una triade su tre corde vicine: [lowest] è la corda più grave, [frets] i tasti dalla più grave alla più acuta. */
data class Voicing(val root: Int, val minor: Boolean, val lowest: Int, val frets: List<Int>) {
    val midis get() = frets.mapIndexed { i, fret -> openMidi(lowest - i) + fret }
}

/** Una progressione di quattro accordi, tutti in posizioni vicine sulle stesse tre corde. */
data class Progression(private val names: String, val lowest: Int) : Item {
    override val id get() = "a$lowest-${names.replace(' ', '.')}"
    val chords = names.split(" ").map { name -> Voicing(ROOTS.getValue(name.first()), name.endsWith("m"), lowest, SHAPES.getValue(lowest).getValue(name)) }

    /** I tasti tra cui stanno tutti: ogni accordo vi si trova in un modo solo. */
    val lowFret get() = chords.minOf { it.frets.min() }
    val highFret get() = chords.maxOf { it.frets.max() }
}

private val ROOTS = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9)
private val SHAPES = mapOf(
    3 to mapOf("C" to listOf(5, 5, 3), "Dm" to listOf(7, 6, 5), "D" to listOf(7, 7, 5), "Em" to listOf(4, 5, 3), "F" to listOf(5, 6, 5), "G" to listOf(4, 3, 3), "Am" to listOf(5, 5, 5)),
    4 to mapOf("C" to listOf(5, 5, 5), "Dm" to listOf(7, 7, 6), "D" to listOf(7, 7, 7), "Em" to listOf(5, 4, 5), "F" to listOf(7, 5, 6), "G" to listOf(5, 4, 3), "Am" to listOf(7, 5, 5)),
)

private fun progressions(lowest: Int, vararg names: String) = names.map { Progression(it, lowest) }

private val NATURALS = setOf(0, 2, 4, 5, 7, 9, 11)

/** Dal tasto 1 al 12, così si comincia dal fondo del manico. */
private fun naturals(string: Int) = (1..12).map { (openMidi(string) + it) % 12 }.filter { it in NATURALS }.map { Note(string, it) }

private fun sharps(string: Int) = (1..12).map { (openMidi(string) + it) % 12 }.filter { it !in NATURALS }.map { Note(string, it) }
