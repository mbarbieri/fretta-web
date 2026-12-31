package fretta.lesson

/** Un punto della tastiera. */
data class Spot(val string: Int, val fret: Int) {
    val midi get() = openMidi(string) + fret
}

/**
 * Una nota da suonare, con la tonica da cui si conta il suo intervallo. Con [anywhere] vale in qualunque punto del manico, e [spot] è solo
 * un esempio da mostrare. Con [legato] si suona senza plettro: l'ascolto non sa distinguerlo con certezza, quindi si mostra e basta.
 */
data class Target(val spot: Spot, val root: Int, val minor: Boolean = false, val anywhere: Boolean = false, val legato: Boolean = false) {
    val interval get() = (spot.midi - root + 120) % 12

    /** Sulle corde basse l'ascolto a volte legge un'ottava sopra. */
    fun accepts(midi: Int) = if (anywhere) (midi - spot.midi) % 12 == 0 else midi == spot.midi || spot.string >= 4 && midi - 12 == spot.midi
}

enum class LineKind { TONES, ONE_TONE, ZONE, ARPEGGIO, SCALE, LEGATO }

/** Una sequenza di note da suonare una dopo l'altra, senza tempo. [pattern] dice come si percorre: serve alla pagina per il nome. */
class Line(override val id: String, val kind: LineKind, val pattern: String, val targets: List<Target>) : Item {
    /** Le posizioni si mostrano solo dopo un po': sono la risposta. */
    val hidden get() = kind == LineKind.TONES || kind == LineKind.ONE_TONE || kind == LineKind.ZONE
    val lowFret get() = targets.minOf { it.spot.fret }
    val highFret get() = targets.maxOf { it.spot.fret }
    override fun toString() = id
}

/** Una sequenza suonata con il clic, dopo quattro clic per entrare. */
class TimedLine(override val id: String, val pattern: String, val targets: List<Target>, override val bpm: Int, override val perBeat: Int) : Timed {
    override val beats get() = targets.size / perBeat
    override val slots get() = targets.mapIndexed { i, t -> Slot(i.toDouble() / perBeat, t::accepts) }
    override fun toString() = id
}

/** Un bending: dal tasto [fret] su di [semitones] semitoni, fino alla nota che si trova [semitones] tasti più in su. */
data class Bend(val string: Int, val fret: Int, val semitones: Int) : Item {
    override val id get() = "bd-$string-$fret-$semitones"
    val from get() = Spot(string, fret)
    val goal get() = Spot(string, fret + semitones)
}

/** Una frase di [length] note che l'app suona e che si ripete a orecchio. È nuova ogni volta. Con [jumps] le note non sono sempre vicine. */
data class Phrase(val length: Int, val jumps: Boolean) : Item {
    override val id get() = "f-$length${if (jumps) "s" else ""}"
}

// ---------- Le figure ----------

/** La triade sulla tonica [root], dalla nota più bassa: ogni nota è la prima più in alto che si trova tra i tasti di [window]. */
private fun climb(root: Int, tones: List<Int>, window: IntRange): List<Spot> {
    val spots = (6 downTo 1).flatMap { s -> window.map { Spot(s, it) } }.sortedBy { it.midi }
    val first = spots.first { it.midi % 12 == root }
    return tones.map { tone -> spots.first { it.midi == first.midi + tone } }
}

/** Tutte le note della scala tra i tasti di [window], dalla più grave. */
private fun box(root: Int, tones: Set<Int>, window: IntRange) =
    (6 downTo 1).flatMap { s -> window.map { Spot(s, it) } }.filter { (it.midi - root + 120) % 12 in tones }.sortedBy { it.midi }.distinctBy { it.midi }

private class Tones(val name: String, val root: Int, val minor: Boolean, window: IntRange) {
    val third = if (minor) 3 else 4
    val spots = climb(root, listOf(0, third, 7, 12), window)
}

private val TRIADS = listOf(
    Tones("C", 0, false, 2..5), Tones("F", 5, false, 5..8), Tones("G", 7, false, 2..5),
    Tones("Am", 9, true, 5..8), Tones("Dm", 2, true, 5..8), Tones("Em", 4, true, 7..10),
)

internal val chordTones = TRIADS.map { c -> Line("n-${c.name}", LineKind.TONES, "up", c.spots.take(3).map { Target(it, c.root, c.minor, anywhere = true) }) }
internal val singleTones = listOf(1, 2).flatMap { i -> TRIADS.map { c -> Line("n-${c.name}-${if (i == 1) 3 else 5}", LineKind.ONE_TONE, "one", listOf(Target(c.spots[i], c.root, c.minor, anywhere = true))) } }
internal val zoneTones = TRIADS.map { c -> Line("nz-${c.name}", LineKind.ZONE, "up", c.spots.map { Target(it, c.root, c.minor) }) }

/** Le tre note di ogni accordo, una alla volta. [pattern] elenca le corde, dalla più grave. */
private fun arpeggio(progression: Progression, pattern: List<Int>) = progression.chords.flatMap { v -> pattern.map { i -> Target(Spot(v.lowest - i, v.frets[i]), v.root, v.minor) } }

internal val arpeggiosOne = listOf("C", "F", "G", "Am").map { name -> Line("ar3-$name", LineKind.ARPEGGIO, "updown", arpeggio(Progression(name, 3), listOf(0, 1, 2, 1, 0, 1, 2, 1))) }
internal fun arpeggios(lowest: Int) = listOf("C F G C", "C Am F G", "Dm G Em Am", "Am F C G").map { names ->
    Line("ar$lowest-${names.replace(' ', '.')}", LineKind.ARPEGGIO, "up", arpeggio(Progression(names, lowest), listOf(0, 1, 2)))
}

internal class Scale(val id: String, private val root: Int, tones: Set<Int>, window: IntRange) {
    private val notes = box(root, tones, window).map { Target(it, root, id == "m") }
    private fun of(steps: List<Int>) = steps.map { notes[it] }

    val plain = listOf(line("up", notes.indices.toList()), line("down", notes.indices.reversed().toList()))
    val patterns = listOf(
        line("thirds", (0..7).flatMap { listOf(it, it + 2) }),
        line("threes", (0..5).flatMap { listOf(it, it + 1, it + 2) }),
        line("fours", (0..4).flatMap { listOf(it, it + 1, it + 2, it + 3) }),
    )

    /** Su per nove note e giù per sette: sedici in tutto, senza ripetere quella in cima. */
    val timed = listOf(60 to 1, 70 to 1, 80 to 1, 90 to 1, 50 to 2, 60 to 2, 70 to 2, 80 to 2).map { (bpm, perBeat) -> TimedLine("s-$id-$bpm-$perBeat", "updown", of((0..8) + (7 downTo 1)), bpm, perBeat) }

    private fun line(pattern: String, steps: List<Int>) = Line("s-$id-$pattern", LineKind.SCALE, pattern, of(steps))
}

internal val minorPentatonic = Scale("m", 9, setOf(0, 3, 5, 7, 10), 5..8)
internal val majorPentatonic = Scale("M", 7, setOf(0, 2, 4, 7, 9), 2..5)

/** Hammer-on, pull-off e tutti e due, sulle corde della pentatonica di La minore. */
internal val legato = run {
    val pairs = listOf(4 to 7, 3 to 7, 2 to 8, 1 to 8)
    fun line(id: String, notes: (Spot, Spot) -> List<Target>) = Line("lg-$id", LineKind.LEGATO, id, pairs.flatMap { (s, high) -> notes(Spot(s, 5), Spot(s, high)) })
    fun note(spot: Spot, legato: Boolean = false) = Target(spot, 9, true, legato = legato)
    listOf(
        line("hammer") { low, high -> listOf(note(low), note(high, true)) },
        line("pull") { low, high -> listOf(note(high), note(low, true)) },
        line("both") { low, high -> listOf(note(low), note(high, true), note(low, true)) },
    )
}

/** Le note tra cui nascono le frasi da ripetere: la pentatonica di La minore sulle quattro corde acute. */
internal val phraseNotes = box(9, setOf(0, 3, 5, 7, 10), 5..8).filter { it.string <= 4 }.map { Target(it, 9, true) }
