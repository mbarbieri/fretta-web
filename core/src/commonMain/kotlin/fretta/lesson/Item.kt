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
    QUIET_ONE(2, listOf(70, 80, 90).map { Quiet(1, it) }, HALF_BEATS),
    QUIET_TWO(2, listOf(70, 80, 90).map { Quiet(2, it) }, QUIET_ONE),
    QUIET_BACKBEAT(2, listOf(70, 80, 90).map { Quiet(3, it) }, QUIET_TWO),
    SCALE_MINOR(4, minorPentatonic.plain, SHARPS_2_1),
    SCALE_MAJOR(4, majorPentatonic.plain, SCALE_MINOR),
    SCALE_MINOR_PATTERNS(4, minorPentatonic.patterns, SCALE_MAJOR),
    SCALE_MAJOR_PATTERNS(4, majorPentatonic.patterns, SCALE_MINOR_PATTERNS),
    SCALE_MINOR_TIMED(4, minorPentatonic.timed, SCALE_MAJOR),
    SCALE_MAJOR_TIMED(4, majorPentatonic.timed, SCALE_MINOR_TIMED),
    BEND_HALF(5, listOf(Bend(3, 7, 1), Bend(2, 8, 1), Bend(1, 8, 1)), SCALE_MAJOR),
    BEND_WHOLE(5, listOf(Bend(3, 7, 2), Bend(2, 8, 2), Bend(1, 8, 2)), BEND_HALF),
    LEGATO(6, legato, BEND_WHOLE),
    EAR_NEAR(7, listOf(2, 3, 4, 5).map { Phrase(it, false) }, STRING_5),
    EAR_JUMPS(7, listOf(3, 4, 5).map { Phrase(it, true) }, EAR_NEAR),
    THIRDS(8, changes, LEGATO),
    THREE_NOTES(8, improvisations, SCALE_MAJOR),
    TONES_ORDER(0, chordTones, null),
    TONES_ONE(0, singleTones, TONES_ORDER),
    TONES_ZONE(0, zoneTones, TONES_ONE),
    CHORDS_C_321(0, progressions(3, "C F G C", "C Am F G", "Dm G Em Am", "Am F C G"), null),
    CHORDS_C_432(0, progressions(4, "C F G C", "C Am F G", "Dm G Em Am", "Am F C G"), CHORDS_C_321),
    CHORDS_G_321(0, progressions(3, "G C D G", "G Em C D", "Am D G Em", "Em C G D"), CHORDS_C_432),
    CHORDS_G_432(0, progressions(4, "G C D G", "G Em C D", "Am D G Em", "Em C G D"), CHORDS_G_321),
    CHANGES_321(0, pairs(3, "C F", "C G", "Am F", "G Em", "Dm G"), CHORDS_C_321),
    CHANGES_432(0, pairs(4, "C F", "C G", "Am F", "G Em", "Dm G"), CHANGES_321),
    ARPEGGIO_ONE(0, arpeggiosOne, CHORDS_C_321),
    ARPEGGIO_321(0, arpeggios(3), ARPEGGIO_ONE),
    ARPEGGIO_432(0, arpeggios(4), ARPEGGIO_321),
    ;

    companion object {
        val notes = entries.filter { s -> s.items.all { it is Note || it is Everywhere } }
        val rhythm = entries.filter { it.level == 2 }
        /** Tutto il resto: esercizi più lunghi, pochi per lezione. */
        val extras = entries - notes.toSet() - rhythm.toSet()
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

/** Una triade su tre corde vicine: [lowest] è la corda più grave, [frets] i tasti dalla più grave alla più acuta. */
data class Voicing(val root: Int, val minor: Boolean, val lowest: Int, val frets: List<Int>) {
    val midis get() = frets.mapIndexed { i, fret -> openMidi(lowest - i) + fret }
}

/** Una progressione di accordi, tutti in posizioni vicine sulle stesse tre corde. */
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

/** Due accordi soli, quattro volte avanti e indietro. */
private fun pairs(lowest: Int, vararg names: String) = names.map { pair -> Progression(List(4) { pair }.joinToString(" "), lowest) }

private fun progressions(lowest: Int, vararg names: String) = names.map { Progression(it, lowest) }

private val NATURALS = setOf(0, 2, 4, 5, 7, 9, 11)

/** Dal tasto 1 al 12, così si comincia dal fondo del manico. */
private fun naturals(string: Int) = (1..12).map { (openMidi(string) + it) % 12 }.filter { it in NATURALS }.map { Note(string, it) }

private fun sharps(string: Int) = (1..12).map { (openMidi(string) + it) % 12 }.filter { it !in NATURALS }.map { Note(string, it) }
