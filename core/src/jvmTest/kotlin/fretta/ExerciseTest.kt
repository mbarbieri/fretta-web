package fretta

import fretta.lesson.*
import kotlin.random.Random
import fretta.audio.*
import kotlin.math.*
import kotlin.test.*

private const val DAY = 20_000

/** Gli esercizi fatti di più note, suonati da un musicista finto che non sbaglia, tranne dove il test lo dice. */
class ExerciseTest {
    private class Player(val lesson: Lesson) {
        var hop = 0
        fun pass(hops: Int = 1, pitch: Double? = null) = repeat(hops) { lesson.onHop(pitch = pitch); hop++ }
        fun play(midi: Int, struck: Boolean = true, corrects: Boolean = false) { lesson.onHop(Heard(midi, hop, struck, corrects)); hop++ }
        fun until(vararg phases: Phase) { var left = 30_000; while (lesson.phase !in phases) { check(left-- > 0) { "resta in ${lesson.phase}, ${lesson.question}" }; pass() } }
        val run get() = lesson.run!!
        fun bend(pitch: Double) = pass(60, pitch)

        /** Suona il giro in corso: [notes] ha battito e nota, [offset] di quanti blocchi si è fuori. */
        fun round(notes: List<Pair<Double, Int>>, offset: (Double) -> Double = { 0.0 }) {
            val timed = lesson.question!!.item as Timed
            val number = lesson.roundNumber
            val sent = List(Round.COUNT_IN + timed.beats) { hop + 50 + it * timed.beatHops }
            lesson.clicksScheduled(sent)
            val left = notes.map { (beat, midi) -> sent[Round.COUNT_IN] + 20 + beat * timed.beatHops + offset(beat) to midi }.toMutableList()
            while (lesson.phase in setOf(Phase.COUNT, Phase.PLAYING) && lesson.roundNumber == number) {
                sent.forEachIndexed { i, at -> if (hop == at.roundToInt() + 25 && (i < Round.COUNT_IN || timed.audible(i - Round.COUNT_IN))) lesson.clickHeard(i, at + 20) }
                val note = left.firstOrNull()?.takeIf { hop >= it.first + 10 }
                if (note != null) left.removeFirst()
                lesson.onHop(note?.let { Heard(it.second, it.first.roundToInt()) }); hop++
            }
        }

        fun right() {
            val item = lesson.question!!.item
            when {
                item is Timed -> round(notesOf(item))
                lesson.voicing != null -> lesson.voicing!!.midis.let { lesson.onHop(strum = Strum(TriadResult(it, it, 1.0, 0.5, 0.8), hop - 45)); hop++ }
                lesson.target != null && lesson.run == null -> play(lesson.target!!.midis.first())
                else -> when (val run = lesson.run!!) {
                    is LineRun -> { val t = run.line.targets[run.step]; pass(30); play(t.spot.midi, struck = !t.legato) }
                    is PhraseRun -> { play(run.targets[run.answer.size].spot.midi); pass(if (run.answer.size == run.steps) 30 else 20) }
                    is BendRun -> { val b = run.bend; if (run.step == 0) bend(b.goal.midi + 0.1) else { bend(b.from.midi + 0.1); bend(b.goal.midi + 0.15) } }
                }
            }
        }

        fun notesOf(item: Timed): List<Pair<Double, Int>> = when (item) {
            is TimedLine -> item.targets.mapIndexed { i, t -> i.toDouble() / item.perBeat to t.spot.midi }
            is Changes -> item.slots.map { slot -> slot.beat to (60..71).first(slot.accepts) }
            is Improvise -> (0 until item.beats).filter { !item.resting(it.toDouble()) && it % 2 == 0 }.map { it.toDouble() to item.notes.first { n -> n.midi % 12 == item.root }.midi }
            else -> List(item.beats * item.perBeat) { it.toDouble() / item.perBeat to 45 }
        }
    }

    private fun only(skill: Skill, progress: Progress = Progress()) = Player(Lesson(progress, DAY, Random(2), skill))

    @Test
    fun `ogni abilità si può suonare da sola, anche da chi comincia`() {
        for (skill in Skill.entries) {
            val asked = HashSet<Item>()
            val progress = Progress()
            val p = only(skill, progress)
            while (p.lesson.phase != Phase.DONE) if (p.lesson.phase in setOf(Phase.ASKING, Phase.COUNT)) { asked += p.lesson.question!!.item; p.pass(5); p.right() } else p.pass()
            assertTrue(asked.size >= 2 && skill.items.containsAll(asked), "$skill $asked")
            assertEquals(p.lesson.total, p.lesson.answered, "$skill")
            assertTrue(asked.all { progress.of(it)!!.answers.all { a -> a.clean } }, "$skill")
            assertEquals(progress.save(), Progress(progress.save()).save())
        }
    }

    @Test
    fun `le figure hanno le note giuste, vicine tra loro`() {
        val lines = Skill.allItems.filterIsInstance<Line>()
        for (line in lines.filter { it.kind != LineKind.TONES && it.kind != LineKind.ONE_TONE }) {
            assertTrue(line.highFret - line.lowFret <= 4, line.id)
            assertTrue(line.targets.zipWithNext().all { (a, b) -> a.spot.midi != b.spot.midi || a.root != b.root }, line.id)
        }
        fun intervals(id: String) = lines.single { it.id == id }.targets.map { it.interval }
        assertEquals(listOf(0, 3, 7), intervals("n-Am"))
        assertEquals(listOf(0, 4, 7, 0), intervals("nz-F"))
        assertEquals(listOf(0, 3, 5, 7, 10, 0, 3, 5, 7, 10, 0, 3), intervals("s-m-up"))
        assertEquals(listOf(0, 2, 4, 7, 9, 0, 2, 4, 7, 9, 0, 2), intervals("s-M-up"))
        assertEquals(listOf(5, 8, 5, 7), lines.single { it.id == "s-m-up" }.targets.take(4).map { it.spot.fret })
        for (c in changes) for ((root, spot) in Changes.thirds) assertEquals(4, (spot.midi - root) % 12, c.id)
        for (i in improvisations) assertTrue(i.notes.any { it.midi % 12 == i.root }, i.id)
        assertEquals(Skill.allItems.size, Skill.allItems.map { it.id }.toSet().size)
        assertTrue(Skill.allItems.none { it.id.contains('|') })
    }

    @Test
    fun `una sequenza si ferma sull'errore e si riprende anche da poco prima`() {
        val p = only(Skill.SCALE_MINOR)
        p.until(Phase.ASKING)
        val line = (p.run as LineRun).line
        fun midi(i: Int) = line.targets[i].spot.midi
        repeat(4) { p.pass(30); p.play(midi(it)) }
        // La stessa nota ripetuta, un dito che si alza e un rumore lontano non sono errori.
        p.play(midi(3)); p.play(midi(4) + 1, struck = false); p.play(midi(4) + 30)
        assertEquals(Phase.ASKING, p.lesson.phase)
        p.play(midi(4) + 1)
        assertEquals(Phase.WRONG, p.lesson.phase)
        // Letta meglio, era giusta.
        p.play(midi(4), corrects = true)
        assertEquals(5, p.run.step)
        p.play(midi(5) + 1); p.play(midi(3))
        assertEquals(Phase.ASKING, p.lesson.phase)
        assertEquals(4, p.run.step)
        // L'ascolto perde una nota: una volta si va avanti lo stesso.
        p.play(midi(5))
        assertEquals(6, p.run.step)
        (6 until line.targets.size).forEach { p.pass(30); p.play(midi(it)) }
        assertEquals(Phase.RIGHT, p.lesson.phase)
        assertFalse(p.run.clean)
        assertEquals(Lesson.EXTRA_WEIGHT, p.lesson.answered)
    }

    @Test
    fun `le note di un accordo valgono in ogni ottava, e chi aspetta le vede`() {
        val p = only(Skill.TONES_ORDER)
        p.until(Phase.ASKING)
        p.play(72)
        assertEquals(1, p.run.step)
        p.play(65)
        assertEquals(Phase.WRONG, p.lesson.phase)
        p.play(40)
        p.until(Phase.HINT)
        p.play(55)
        assertEquals(Phase.RIGHT, p.lesson.phase)
    }

    @Test
    fun `una frase si ascolta, si ripete, e dopo un errore si risentono tutte e due`() {
        val p = only(Skill.EAR_NEAR)
        p.until(Phase.LISTEN)
        val run = p.run as PhraseRun
        val wanted = run.targets.map { it.spot.midi }
        p.play(50)
        assertEquals(emptyList(), run.answer.toList())
        p.until(Phase.ASKING)
        p.play(wanted[0]); p.pass(20); p.play(wanted[1] + 1)
        p.until(Phase.WRONG)
        assertEquals(listOf(listOf(wanted[0], wanted[1] + 1), wanted), run.sounds)
        assertEquals(2, run.plays)
        p.until(Phase.ASKING)
        assertTrue(p.lesson.again())
        assertEquals(Phase.LISTEN, p.lesson.phase)
        p.until(Phase.ASKING)
        // Una nota letta un'ottava sopra e poi corretta va bene.
        p.play(wanted[0]); p.pass(20); p.play(wanted[1] + 12); p.play(wanted[1], corrects = true)
        p.until(Phase.RIGHT, Phase.WRONG)
        assertEquals(Phase.RIGHT, p.lesson.phase)
        assertFalse(run.clean)
    }

    @Test
    fun `un bending si confronta con la nota premuta, e si corregge finché arriva`() {
        val p = only(Skill.BEND_WHOLE)
        p.until(Phase.ASKING)
        val b = (p.run as BendRun).bend
        // La chitarra è calante di venti centesimi.
        p.bend(b.goal.midi - 0.2)
        assertEquals(1, p.run.step)
        // Suonare la nota premuta non è un bending.
        p.bend(b.goal.midi - 0.2)
        assertEquals(Phase.ASKING, p.lesson.phase)
        p.pass(20)
        p.bend(b.from.midi - 0.2); p.bend(b.from.midi + 1.2)
        assertEquals(Phase.WRONG, p.lesson.phase)
        assertTrue((p.run as BendRun).cents!! in -62..-58)
        p.bend(b.goal.midi - 0.1)
        assertEquals(Phase.RIGHT, p.lesson.phase)
        assertFalse(p.run.clean)
    }

    @Test
    fun `quando il clic tace si vede se si accelera`() {
        val p = only(Skill.QUIET_ONE)
        p.until(Phase.COUNT)
        val item = p.lesson.question!!.item as Quiet
        assertEquals(listOf(true, false, true, false), (0 until 16 step 4).map(item::audible))
        p.round(List(16) { it.toDouble() to 45 }) { beat -> if (item.audible(beat.toInt())) 0.0 else -3.0 * (beat % 4 + 1) }
        val r = p.lesson.roundResult!!
        assertTrue(r.driftMs!! in -125..-110, "${r.driftMs}")
        assertTrue(r.offsets.subList(4, 8).zipWithNext().all { (a, b) -> b!! < a!! }, "${r.offsets}")
        assertFalse(r.clean)
    }

    @Test
    fun `a tempo contano anche le note, non solo il momento`() {
        val p = only(Skill.SCALE_MINOR_TIMED)
        p.until(Phase.COUNT)
        val item = p.lesson.question!!.item as TimedLine
        p.round(p.notesOf(item).mapIndexed { i, n -> if (i in setOf(3, 4, 7, 9)) n.first to n.second + 1 else n })
        val r = p.lesson.roundResult!!
        assertEquals(listOf(3, 4, 7, 9), r.wrong.indices.filter { r.wrong[it] != null })
        assertEquals(12, r.inTime)
        assertFalse(r.clean)
    }

    @Test
    fun `la terza al cambio lascia libere le altre note`() {
        val p = only(Skill.THIRDS)
        p.until(Phase.COUNT)
        val item = p.lesson.question!!.item as Changes
        val free = listOf(1.0, 2.0, 5.0, 9.0, 11.0).map { it to 57 }
        p.round((p.notesOf(item) + free).sortedBy { it.first })
        assertTrue(p.lesson.roundResult!!.clean)
        p.until(Phase.COUNT)
        val next = p.lesson.question!!.item as Changes
        p.round(next.slots.map { it.beat to 57 })
        assertFalse(p.lesson.roundResult!!.clean)
    }

    @Test
    fun `improvvisando contano le note permesse, le pause e il finale`() {
        fun result(change: (List<Pair<Double, Int>>) -> List<Pair<Double, Int>>): Improvised {
            val p = only(Skill.THREE_NOTES)
            p.until(Phase.COUNT)
            p.round(change(p.notesOf(p.lesson.question!!.item as Timed)))
            return p.lesson.roundResult!!.improvised!!
        }
        assertTrue(result { it }.clean)
        assertEquals(1, result { (it + (13.5 to 57)).sortedBy { n -> n.first } }.resting)
        assertFalse(result { it.dropLast(1) + (it.last().first to 60) }.home)
        assertEquals(3, result { it.mapIndexed { i, n -> if (i < 3) n.first to 58 else n } }.outside)
    }

    @Test
    fun `nella lezione del giorno arrivano un ripasso e le novità dei livelli, al massimo due`() {
        val progress = Progress()
        for (day in DAY until DAY + 40) {
            val p = Player(Lesson(progress, day, Random(day)))
            while (p.lesson.phase != Phase.DONE) if (p.lesson.phase in setOf(Phase.ASKING, Phase.COUNT)) { p.pass(5); p.right() } else p.pass()
            assertTrue(p.lesson.summary!!.extras <= 2)
            assertEquals(p.lesson.total, p.lesson.answered)
        }
        val met = Skill.extras.filter { s -> s.items.any { progress.of(it) != null } }
        println("dopo 40 giorni: $met")
        assertTrue(Skill.SCALE_MINOR in met && met.none { it.level == 0 })
    }

    @Test
    fun `gli arpeggi si leggono anche se le corde continuano a suonare`() {
        val take = takes.first { "voice_recognition_open-strings" in it.name }
        val opens = take.expected.withIndex().filter { it.index % 3 == 1 }
        fun level(i: Int) = sqrt((i * 480 until i * 480 + 480).sumOf { take.audio[it].toDouble() * take.audio[it] } / 480)
        val levels = List(take.audio.size / 480, ::level)
        val found = ArrayList<Int>()
        for (i in 5 until levels.size) if (levels[i] > levels.max() / 12 && levels[i] > levels[i - 3] * 2.5 && i - (found.lastOrNull() ?: -100) > 40) found += i
        val lines = listOf(Skill.ARPEGGIO_ONE, Skill.ARPEGGIO_321, Skill.ARPEGGIO_432).flatMap { it.items }.filterIsInstance<Line>()
        // [off] è la nota suonata un tasto più in là.
        fun play(line: Line, off: Int? = null): LineRun {
            val gap = 24_000
            val random = Random(3)
            val audio = FloatArray(48_000 + line.targets.size * gap + 48_000) { (random.nextFloat() - 0.5f) * 0.0006f }
            line.targets.forEachIndexed { n, target ->
                val midi = target.spot.midi + if (n == off) 1 else 0
                val open = opens.minBy { abs(it.value - midi) }
                val speed = 2.0.pow((midi - open.value) / 12.0)
                // Una corda suona finché non la si suona di nuovo.
                val next = (n + 1 until line.targets.size).firstOrNull { line.targets[it].spot.string == target.spot.string } ?: line.targets.size
                for (i in 0 until minOf((next - n) * gap, 50_000)) audio[48_000 + n * gap + i] += take.audio[(found[open.index] - 3) * 480 + (i * speed).toInt()] * minOf(1f, ((next - n) * gap - i) / 240f)
            }
            val features = FeatureExtractor(WEB_CONFIG)
            val segmenter = Segmenter(WEB_CONFIG)
            val run = LineRun(line, 60, 100_000)
            for (hop in 0 until audio.size / 480) {
                val event = segmenter.process(features.process(audio.copyOfRange(hop * 480, hop * 480 + 480)))
                if (!run.over) run.hop(hop, event?.let { Heard(it.pitch.midi, it.onsetHop, it.struck, it.replacesLast) }, null)
            }
            return run
        }
        for (line in lines) play(line).let { assertTrue(it.solved && it.clean, "${line.id}: passo ${it.step}, errori ${it.wrongs}, sentita ${it.heard}") }
        val noticed = lines.sumOf { line -> (0..5).count { !play(line, it).clean } }
        assertTrue(noticed >= lines.size * 6 * 0.85, "note sbagliate viste: $noticed su ${lines.size * 6}")
    }
}
