package fretta.lesson

/** La nota a vuoto di ogni corda, dalla 1 alla 6, in numeri MIDI. */
private val OPEN = listOf(64, 59, 55, 50, 45, 40)

fun openMidi(string: Int) = OPEN[string - 1]

/** Le abilità del livello 1, nell'ordine in cui si imparano. I progressi salvano le [Item.id], non questi nomi. */
enum class Skill(val items: List<Item>) {
    OPEN_STRINGS(listOf(6, 5, 4, 3, 2, 1).map { Item(it, null) }),
    STRING_6(naturals(6)),
    STRING_5(naturals(5)),
    ;

    companion object {
        val allItems = entries.flatMap { it.items }
    }
}

/**
 * Una cosa da trovare: una corda a vuoto, o una nota naturale su una corda.
 * Una nota vale in tutti i punti della corda fino al tasto 12: il Mi sulla corda 6 è a vuoto e al 12.
 */
data class Item(val string: Int, private val note: Int?) {
    val open get() = note == null
    val pitchClass get() = note ?: (openMidi(string) % 12)
    val frets get() = if (open) listOf(0) else (0..12).filter { (openMidi(string) + it) % 12 == note }

    /** Compare nei progressi salvati: non va cambiato. */
    val id get() = if (open) "v$string" else "$string-$note"

    val midis get() = frets.map { openMidi(string) + it }

    /**
     * L'ascolto a volte legge un'ottava sopra una corda bassa, quindi vale anche quella.
     * Tra le corde a vuoto non crea dubbi: i due Mi distano due ottave.
     */
    fun accepts(midi: Int) = midi in midis || midi - 12 in midis
}

/** Dal tasto 1 al 12, così si comincia dal fondo del manico. */
private fun naturals(string: Int) = (1..12).map { (openMidi(string) + it) % 12 }.filter { it in setOf(0, 2, 4, 5, 7, 9, 11) }.map { Item(string, it) }
