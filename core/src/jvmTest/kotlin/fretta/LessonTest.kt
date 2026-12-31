package fretta

import fretta.audio.TriadResult
import fretta.lesson.*
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.*

private const val DAY = 20_000

private val Item.note get() = this as Note

class LessonTest {
    private fun item(skill: Skill, note: Int) = skill.items.first { it is Note && it.pitchClass == note } as Note

    /** Fa passare il tempo finché la schermata cambia. */
    private fun Lesson.wait(limit: Int = 20_000): Int = (1..limit).first { onHop() }

    private class Player(val lesson: Lesson) {
        var hop = 0
        fun pass(hops: Int) = repeat(hops) { lesson.onHop(); hop++ }
        fun until(phase: Phase) { var left = 20_000; while (lesson.phase != phase) { check(left-- > 0) { "resta in ${lesson.phase}" }; pass(1) } }
        fun play(midi: Int, struck: Boolean = true) { lesson.onHop(Heard(midi, hop, struck)); hop++ }
        fun right() = play(lesson.target!!.midis.first())
        /** Tutta la lezione: [answer] risponde a ogni nota, [offset] dice di quanti blocchi si sbaglia nei giri a tempo. */
        fun whole(offset: (Beat, Int) -> Double? = { _, _ -> 0.0 }, answer: Player.(Question) -> Unit) {
            while (lesson.phase != Phase.DONE) when (lesson.phase) {
                Phase.ASKING -> answer(lesson.question!!)
                Phase.COUNT -> round { offset(lesson.question!!.item as Beat, it) }
                else -> pass(1)
            }
        }

        /** Un giro intero, con i clic che arrivano al microfono dopo 20 blocchi. */
        fun round(clicks: Boolean = true, offset: (Int) -> Double?) {
            val beat = lesson.question!!.item as Beat
            val number = lesson.roundNumber
            val sent = List(Round.COUNT_IN + Round.BEATS) { hop + 50 + it * beat.beatHops }
            lesson.clicksScheduled(sent)
            val notes = List(Round.BEATS * beat.perBeat) { n -> offset(n)?.let { sent[Round.COUNT_IN] + 20 + n * beat.noteHops + it } }.filterNotNull().toMutableList()
            var next = 0
            while (lesson.phase in setOf(Phase.COUNT, Phase.PLAYING) && lesson.roundNumber == number) {
                while (clicks && next < sent.size && hop >= sent[next] + 25) { lesson.clickHeard(next, sent[next] + 20); next++ }
                val note = notes.firstOrNull()?.takeIf { hop >= it + 10 }
                if (note != null) notes.removeFirst()
                lesson.onHop(note?.let { Heard(45, it.roundToInt()) }); hop++
            }
        }
    }

    private fun lesson(progress: Progress = Progress(), day: Int = DAY, rounds: Int? = null) =
        Player(if (rounds == null) Lesson(progress, day, Random(1)) else Lesson(progress, day, Random(1), rounds = rounds))

    @Test
    fun `le note di ogni corda sono naturali e nei tasti giusti`() {
        assertEquals(listOf(5, 7, 9, 11, 0, 2, 4), Skill.STRING_6.items.map { it.note.pitchClass })
        assertEquals(listOf(3), item(Skill.STRING_5, 0).frets)
        assertEquals(listOf(0, 12), item(Skill.STRING_6, 4).frets)
        assertEquals(28 + 28 + 7 + 30 + 16, Skill.allItems.map { it.id }.toSet().size)
        assertEquals(listOf(6, 8, 10, 1, 3), Skill.SHARPS_6_5.items.take(5).map { it.note.pitchClass })
        assertEquals(listOf(8, 3, 10, 5, 1, 8), Everywhere(0).steps.map { it.frets.first() })
    }

    @Test
    fun `una risposta giusta porta avanti da sola e misura il tempo`() {
        val p = lesson()
        p.until(Phase.ASKING)
        assertEquals(Lesson.SILENCE_HOPS + 1, p.hop)
        val first = p.lesson.question!!
        p.pass(230)
        p.right()
        assertEquals(Phase.RIGHT, p.lesson.phase)
        assertTrue(p.lesson.lastMs!! in 2290..2310)
        p.until(Phase.ASKING)
        assertNotEquals(first.item, p.lesson.question!!.item)
    }

    @Test
    fun `una nota sbagliata ferma la lezione finché arriva quella giusta`() {
        val progress = Progress()
        val p = lesson(progress)
        p.until(Phase.ASKING)
        val item = p.lesson.question!!.item
        p.play(item.note.midis.first() + 2)
        assertEquals(Phase.WRONG, p.lesson.phase)
        p.pass(500)
        assertEquals(Phase.WRONG, p.lesson.phase)
        p.right()
        assertEquals(Phase.RIGHT, p.lesson.phase)
        assertNull(p.lesson.lastMs)
        assertFalse(progress.of(item)!!.answers.single().clean)
        assertEquals(DAY + 1, progress.of(item)!!.due)
    }

    @Test
    fun `dopo cinque errori la nota resta per un'altra volta`() {
        val p = lesson()
        p.until(Phase.ASKING)
        val wrong = p.lesson.question!!.item.note.midis.first() + 1
        repeat(5) { p.play(wrong) }
        assertEquals(Phase.SKIPPED, p.lesson.phase)
        p.until(Phase.ASKING)
        assertEquals(1, p.lesson.answered)
    }

    @Test
    fun `chi aspetta vede dove si trova la nota, poi la lezione va in pausa e riparte suonando`() {
        val progress = Progress()
        val p = lesson(progress)
        p.until(Phase.ASKING)
        val item = p.lesson.question!!.item
        val start = p.hop
        p.until(Phase.HINT)
        assertEquals(Lesson.NEW_HINT_HOPS, p.hop - start)
        p.until(Phase.PAUSED)
        p.right()
        assertEquals(Phase.RIGHT, p.lesson.phase)
        assertFalse(progress.of(item)!!.answers.single().clean)
    }

    @Test
    fun `la coda della nota di prima, un dito che si alza e un rumore acuto non sono errori`() {
        val progress = Progress()
        Skill.OPEN_STRINGS.items.forEach { progress.answer(it, true, 1000, DAY - 1) }
        val p = lesson(progress)
        p.until(Phase.ASKING)
        while (p.lesson.question!!.item.note.open) { p.right(); p.until(Phase.ASKING) }
        p.lesson.onHop(Heard(50, p.hop - 20)); p.hop++
        p.play(p.lesson.question!!.item.note.midis.first() + 1, struck = false)
        p.play(68)
        assertEquals(Phase.ASKING, p.lesson.phase)
        p.play(68)
        assertEquals(Phase.WRONG, p.lesson.phase)
    }

    @Test
    fun `una nota letta un'ottava sopra vale, un altro Mi a vuoto no`() {
        assertTrue(item(Skill.STRING_5, 9).accepts(57 + 12))
        val low = Skill.OPEN_STRINGS.items.first().note
        assertTrue(low.accepts(52))
        assertFalse(low.accepts(64))
    }

    @Test
    fun `chi sa già le corde a vuoto arriva alla corda 6 il primo giorno`() {
        val progress = Progress()
        val p = lesson(progress)
        p.whole { pass(150); right() }
        assertTrue(progress.acquired(Skill.OPEN_STRINGS))
        assertTrue(Skill.STRING_6.items.any { progress.of(it) != null })
        assertEquals(setOf(DAY), progress.days)
        assertEquals(Lesson.QUESTIONS, p.lesson.summary!!.notes)
    }

    @Test
    fun `chi comincia incontra poche note nuove e le ripete`() {
        val progress = Progress()
        val met = HashSet<Item>()
        val asked = ArrayList<Item>()
        lesson(progress).whole { q -> asked += q.item; if (met.add(q.item)) until(Phase.HINT); right(); if (lesson.phase == Phase.ASKING) pass(1) }
        assertEquals(4, met.size)
        assertTrue(met.all { m -> asked.count { it == m } >= 3 })
        assertTrue(asked.zipWithNext().none { (a, b) -> a == b })
        assertFalse(progress.open(Skill.STRING_6))
    }

    @Test
    fun `in poche settimane chi risponde giusto finisce i primi livelli, e le note tornano sempre più di rado`() {
        val progress = Progress()
        for (day in DAY until DAY + 21) lesson(progress, day).whole { q -> if (progress.of(q.item) == null) until(Phase.HINT) else pass(200); right() }
        val early = Skill.entries.filter { it.level in 1..2 }
        assertTrue(early.all(progress::acquired))
        assertTrue(early.flatMap { it.items }.all { progress.of(it)!!.box >= 1 }, early.flatMap { it.items }.joinToString { "${it.id}:${progress.of(it)?.box}" })
        assertEquals(21, progress.days.size)
    }

    @Test
    fun `una nota giusta ma lenta torna il giorno dopo`() {
        val progress = Progress()
        val item = item(Skill.STRING_6, 7)
        progress.answer(item, false, null, DAY)
        progress.answer(item, true, 9000, DAY + 1)
        assertEquals(DAY + 2, progress.of(item)!!.due)
        progress.answer(item, true, 3000, DAY + 2)
        assertEquals(DAY + 2 + 7, progress.of(item)!!.due)
        progress.answer(item, false, null, DAY + 9)
        assertEquals(0, progress.of(item)!!.box)
    }

    @Test
    fun `il punteggio unisce precisione e tempo`() {
        assertEquals(100, Progress.points(true, 1500))
        assertEquals(75, Progress.points(true, 6000))
        assertEquals(50, Progress.points(true, 40_000))
        assertEquals(0, Progress.points(false, 0))
    }

    @Test
    fun `il riassunto confronta con la lezione prima e nomina che cosa è migliorato`() {
        val progress = Progress()
        for (item in Skill.OPEN_STRINGS.items + Skill.STRING_6.items) progress.answer(item, true, 5000, DAY - 3)
        progress.addLesson(LessonResult(DAY - 3, 70, 5000))
        val p = lesson(progress)
        var failed = false
        p.whole { q -> pass(200); if (!failed && !q.item.note.open && q.kind != Kind.NEW) { failed = true; play(q.item.note.midis.first() + 1) }; right() }
        val s = p.lesson.summary!!
        assertEquals(70, s.previous!!.score)
        assertTrue(s.result.score!! in 60..99, "${s.result}")
        assertTrue(s.result.ms!! in 1900..2100)
        assertEquals(5000, s.improved!!.beforeMs)
        assertNotEquals(s.improved.item, assertNotNull(s.review))
        assertEquals(s.result, progress.lessons.last())
    }

    @Test
    fun `dopo un'interruzione torna la stessa domanda senza tempo`() {
        val p = lesson()
        p.until(Phase.ASKING)
        val question = p.lesson.question
        p.pass(100)
        p.lesson.restart()
        p.hop = 0
        p.until(Phase.ASKING)
        assertEquals(question, p.lesson.question)
        p.right()
        assertEquals(Phase.RIGHT, p.lesson.phase)
        assertNull(p.lesson.lastMs)
    }

    @Test
    fun `i progressi si salvano, si rileggono e sopportano righe rovinate`() {
        val progress = Progress()
        lesson(progress).whole { pass(300); right() }
        val saved = progress.save()
        assertEquals(saved, Progress(saved).save())
        assertEquals(saved, Progress("nota|boh|1\nnota|v6\nlezione|x\n\u0000\n$saved").save())
    }

    /** Chi ha già le corde a vuoto: la lezione arriva subito ai giri. */
    private fun rhythm(progress: Progress = Progress()): Player {
        Skill.OPEN_STRINGS.items.forEach { progress.answer(it, true, 1000, DAY - 1) }
        return lesson(progress).apply { while (lesson.phase != Phase.COUNT) if (lesson.phase == Phase.ASKING) right() else pass(1) }
    }

    @Test
    fun `i giri a tempo arrivano dopo le corde a vuoto, in fondo alla lezione`() {
        assertEquals(30, lesson().lesson.total)
        val p = rhythm()
        assertEquals(20, p.lesson.answered)
        assertEquals(25, p.lesson.total)
        assertEquals(Beat(60, 1), p.lesson.question!!.item)
        p.whole { right() }
        val s = p.lesson.summary!!
        assertEquals(listOf(20, 5, 5), listOf(s.notes, s.rounds, s.cleanRounds))
    }

    @Test
    fun `chi va a tempo sale un gradino alla volta, dal più lento`() {
        val p = rhythm()
        val asked = ArrayList<Item>()
        p.whole({ beat, _ -> if (asked.lastOrNull() != beat) asked += beat; 1.0 }) { right() }
        assertEquals(listOf<Item>(Beat(60, 1), Beat(80, 1), Beat(100, 1), Beat(120, 1), Beat(50, 2)), asked)
    }

    @Test
    fun `un giro fuori tempo si vede, si ripete e dopo tre volte rallenta`() {
        val progress = Progress()
        val p = rhythm(progress)
        p.round { 0.0 }
        p.until(Phase.COUNT)
        repeat(3) {
            assertEquals(Beat(80, 1), p.lesson.question!!.item)
            p.round { n -> if (n % 2 == 0) -9.0 else 1.0 }
            assertEquals(Phase.ROUND, p.lesson.phase)
            val r = p.lesson.roundResult!!
            assertEquals(listOf(4, 0, 0, 4), listOf(r.early, r.late, r.missed, r.inTime))
            assertFalse(r.clean)
            p.until(Phase.COUNT)
        }
        assertEquals(Beat(60, 1), p.lesson.question!!.item)
        assertEquals(DAY + 1, progress.of(Beat(80, 1))!!.due)
    }

    @Test
    fun `se il clic non si sente lo dice, riprova da sola e poi finisce senza giudicare`() {
        val progress = Progress()
        val p = rhythm(progress)
        repeat(3) {
            p.round(clicks = false) { 0.0 }
            assertEquals(Phase.NO_CLICK, p.lesson.phase)
            while (p.lesson.phase == Phase.NO_CLICK) p.pass(1)
        }
        assertEquals(Phase.DONE, p.lesson.phase)
        assertNull(progress.of(Beat(60, 1)))
        assertEquals(0, p.lesson.summary!!.rounds)
        assertEquals(20, p.lesson.total)
    }

    @Test
    fun `chi non suona trova la pausa, e il giro riparte con la prima nota`() {
        val progress = Progress()
        val p = rhythm(progress)
        p.round { null }
        assertEquals(Phase.PAUSED, p.lesson.phase)
        assertNull(progress.of(Beat(60, 1)))
        val before = p.lesson.roundNumber
        p.play(45)
        assertEquals(Phase.COUNT, p.lesson.phase)
        assertEquals(before + 1, p.lesson.roundNumber)
    }

    @Test
    fun `dopo un'interruzione il giro riparte dai clic`() {
        val p = rhythm()
        p.pass(80)
        p.lesson.restart()
        p.hop = 0
        assertEquals(Phase.SILENCE, p.lesson.phase)
        p.until(Phase.COUNT)
        p.round { 0.0 }
        assertTrue(p.lesson.roundResult!!.clean)
    }

    @Test
    fun `una nota in più non ruba il posto a quella buona, e una mancata resta vuota`() {
        val round = Round(Beat(60, 1))
        round.scheduled(List(12) { 100.0 * it })
        for (i in 0 until 12) round.click(i, 100.0 * i + 20)
        listOf(390.0, 422.0, 521.0, 720.0, 820.0, 920.0, 1020.0, 1127.0).forEach(round::note)
        assertEquals(listOf(20, 10, null, 0, 0, 0, 0, 70), round.result(round.delay()!!).offsets)
    }

    /** Una lezione di sole note per chi ha già imparato tutto ciò che viene prima di [skill]. */
    private fun upTo(skill: Skill, progress: Progress = Progress()): Player {
        Skill.entries.filter { it.level != 2 && it.ordinal < skill.ordinal }.flatMap { it.items }.forEach { progress.answer(it, true, 1000, DAY - 1) }
        return Player(Lesson(progress, DAY, Random(1), rounds = 0)).apply { until(Phase.ASKING) }
    }

    @Test
    fun `una nota su tutte le corde si cerca un passo alla volta e conta una volta sola`() {
        val progress = Progress()
        val p = upTo(Skill.EVERYWHERE, progress)
        val item = p.lesson.question!!.item
        assertEquals(Everywhere(0), item)
        for (string in 6 downTo 1) {
            assertEquals(string, p.lesson.target!!.string)
            assertEquals(0, p.lesson.answered)
            p.pass(150 + string * 10)
            p.right()
            assertEquals(Phase.RIGHT, p.lesson.phase)
            if (string > 1) p.until(Phase.ASKING)
        }
        assertEquals(Lesson.EVERYWHERE_WEIGHT, p.lesson.answered)
        val answer = progress.of(item)!!.answers.single()
        assertTrue(answer.clean && answer.ms!! in 1500..2200, "$answer")
        p.until(Phase.ASKING)
        assertNotEquals(item, p.lesson.question!!.item)
    }

    @Test
    fun `un errore su una corda sola fa tornare tutta la nota, e un'interruzione non fa ripartire dalla prima`() {
        val progress = Progress()
        val p = upTo(Skill.EVERYWHERE, progress)
        p.right(); p.until(Phase.ASKING)
        p.play(p.lesson.target!!.midis.first() + 1)
        assertEquals(Phase.WRONG, p.lesson.phase)
        p.right(); p.until(Phase.ASKING)
        assertEquals(2, p.lesson.step)
        p.right()
        p.lesson.restart(); p.hop = 0
        p.until(Phase.ASKING)
        assertEquals(3, p.lesson.step)
        repeat(3) { p.right(); if (p.lesson.step < 5) p.until(Phase.ASKING) }
        assertFalse(progress.of(Everywhere(0))!!.answers.single().clean)
    }

    @Test
    fun `con i giri a tempo una lezione di note ovunque resta intera`() {
        val progress = Progress()
        Skill.entries.filter { it.ordinal < Skill.SHARPS_6_5.ordinal }.flatMap { it.items }.forEach { progress.answer(it, true, 1000, DAY - 3) }
        val p = lesson(progress)
        p.whole { pass(150); right() }
        val s = p.lesson.summary!!
        assertEquals(5, s.rounds)
        assertEquals(p.lesson.answered, p.lesson.total)
        assertTrue(p.lesson.answered in 25..27)
    }

    @Test
    fun `chi risponde giusto finisce anche il terzo livello`() {
        val progress = Progress()
        for (day in DAY until DAY + 45) lesson(progress, day).whole { pass(200); right() }
        val levels = Skill.entries - Skill.chords.toSet()
        assertTrue(levels.all(progress::acquired), Skill.entries.joinToString { "$it ${progress.fraction(it)}" })
        println("livelli finiti: " + (0..45).first { d -> levels.flatMap { it.items }.all { i -> progress.of(i)!!.answers.first().day <= DAY + d } })
    }

    // ---------- Accordi ----------

    /** L'ascolto ha riconosciuto le note [heard] mentre la lezione aspettava l'accordo di adesso. */
    private fun Player.strum(heard: List<Int> = lesson.voicing!!.midis, noise: Boolean = false, late: Int = 45) {
        val expected = lesson.voicing!!.midis
        lesson.onHop(strum = Strum(TriadResult(heard, expected, if (heard == expected) 1.0 else 0.6, 0.5, if (noise) 0.4 else 0.8), hop - late)); hop++
    }

    private fun chords(progress: Progress = Progress(), skill: Skill = Skill.CHORDS_C_321) = Player(Lesson(progress, DAY, Random(1), skill)).apply { until(Phase.ASKING) }

    @Test
    fun `ogni accordo ha le sue note e in quei tasti si suona in un modo solo`() {
        for (p in Skill.chords.flatMap { it.items }.map { it as Progression }) {
            assertTrue(p.highFret - p.lowFret <= 4, p.id)
            for (v in p.chords) {
                fun tones(midis: List<Int>) = midis.map { it % 12 }.toSet()
                assertEquals(setOf(v.root, (v.root + if (v.minor) 3 else 4) % 12, (v.root + 7) % 12), tones(v.midis), "${p.id} $v")
                val range = p.lowFret..p.highFret
                val ways = range.flatMap { a -> range.flatMap { b -> range.map { c -> v.copy(frets = listOf(a, b, c)) } } }.filter { tones(it.midis) == tones(v.midis) }
                assertEquals(listOf(v), ways, p.id)
            }
            assertTrue(p.chords.zipWithNext().all { (a, b) -> a.frets.zip(b.frets).all { (x, y) -> kotlin.math.abs(x - y) <= 4 } }, p.id)
        }
        assertEquals("a3-C.Am.F.G", Skill.CHORDS_C_321.items[1].id)
    }

    @Test
    fun `una progressione aspetta senza limite, ignora i rumori e si ferma sull'accordo sbagliato`() {
        val progress = Progress()
        val p = chords(progress)
        val item = p.lesson.question!!.item
        p.pass(100); p.strum(noise = true, heard = listOf(50, 54, 57))
        assertEquals(Phase.ASKING, p.lesson.phase)
        p.play(64)
        assertEquals(Phase.ASKING, p.lesson.phase)
        p.until(Phase.HINT)
        p.pass(30_000)
        assertEquals(Phase.HINT, p.lesson.phase)
        val first = p.lesson.voicing!!.midis
        p.strum()
        assertEquals(Phase.RIGHT, p.lesson.phase)
        p.until(Phase.ASKING)
        assertEquals(1, p.lesson.step)
        // Lo stesso accordo ripetuto subito non è un errore, più tardi sì.
        p.pass(60); p.strum(first)
        assertEquals(Phase.ASKING, p.lesson.phase)
        p.pass(250); p.strum(first)
        assertEquals(Phase.WRONG, p.lesson.phase)
        p.strum(); p.until(Phase.ASKING); p.strum(late = 35)
        assertEquals(Phase.RIGHT, p.lesson.phase)
        p.until(Phase.ASKING); p.strum(late = 20)
        assertEquals(Lesson.PROGRESSION_WEIGHT, p.lesson.answered)
        assertFalse(progress.of(item)!!.answers.single().clean)
        // Non era riuscita: si ripete, una volta sola.
        p.until(Phase.ASKING)
        assertEquals(item, p.lesson.question!!.item)
        p.lesson.skip()
        assertEquals(Phase.SKIPPED, p.lesson.phase)
        p.until(Phase.ASKING)
        assertNotEquals(item, p.lesson.question!!.item)
    }

    @Test
    fun `le progressioni imparate tornano nella lezione del giorno`() {
        val progress = Progress()
        val p = chords(progress)
        while (p.lesson.phase != Phase.DONE) if (p.lesson.phase == Phase.ASKING) { p.pass(300); p.strum() } else p.pass(1)
        assertEquals(4, p.lesson.summary!!.cleanProgressions)
        assertTrue(progress.acquired(Skill.CHORDS_C_321) && progress.open(Skill.CHORDS_C_432))
        assertEquals(emptyList(), progress.lessons)
        assertEquals(setOf(DAY), progress.days)
        for (day in listOf(DAY + 1, DAY + 3)) {
            val q = lesson(Progress(progress.save()), day)
            while (q.lesson.phase != Phase.DONE) if (q.lesson.phase == Phase.ASKING) { q.pass(100); if (q.lesson.voicing != null) q.strum() else q.right() } else q.pass(1)
            assertEquals(if (day == DAY + 1) 0 else 1, q.lesson.summary!!.progressions)
            assertEquals(q.lesson.total, q.lesson.answered)
        }
    }

    @Test
    fun `ogni abilità si può suonare da sola, anche da chi comincia`() {
        for (skill in Skill.entries) {
            val asked = HashSet<Item>()
            val p = Player(Lesson(Progress(), DAY, Random(2), skill))
            while (p.lesson.phase != Phase.DONE) when {
                p.lesson.phase == Phase.COUNT -> { asked += p.lesson.question!!.item; p.round { 0.0 } }
                p.lesson.phase == Phase.ASKING -> { asked += p.lesson.question!!.item; p.pass(700); if (p.lesson.voicing != null) p.strum() else p.right() }
                else -> p.pass(1)
            }
            assertTrue(asked.size >= 2 && skill.items.containsAll(asked), "$skill $asked")
            assertEquals(p.lesson.total, p.lesson.answered)
        }
    }
}
