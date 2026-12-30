package fretta

import fretta.lesson.*
import kotlin.random.Random
import kotlin.test.*

private const val DAY = 20_000

class LessonTest {
    private fun item(skill: Skill, note: Int) = skill.items.first { it.pitchClass == note }

    /** Fa passare il tempo finché la schermata cambia. */
    private fun Lesson.wait(limit: Int = 20_000): Int = (1..limit).first { onHop() }

    private class Player(val lesson: Lesson) {
        var hop = 0
        fun pass(hops: Int) = repeat(hops) { lesson.onHop(); hop++ }
        fun until(phase: Phase) { var left = 20_000; while (lesson.phase != phase) { check(left-- > 0) { "resta in ${lesson.phase}" }; pass(1) } }
        fun play(midi: Int, struck: Boolean = true) { lesson.onHop(Heard(midi, hop, struck)); hop++ }
        fun right() = play(lesson.question!!.item.midis.first())
        /** Tutta la lezione: [answer] risponde a ogni domanda. */
        fun whole(answer: Player.(Question) -> Unit) {
            while (lesson.phase != Phase.DONE) { if (lesson.phase == Phase.ASKING) answer(lesson.question!!) else pass(1) }
        }
    }

    private fun lesson(progress: Progress = Progress(), day: Int = DAY, total: Int = Lesson.QUESTIONS) = Player(Lesson(progress, day, Random(1), total))

    @Test
    fun `le note di ogni corda sono naturali e nei tasti giusti`() {
        assertEquals(listOf(5, 7, 9, 11, 0, 2, 4), Skill.STRING_6.items.map { it.pitchClass })
        assertEquals(listOf(3), item(Skill.STRING_5, 0).frets)
        assertEquals(listOf(0, 12), item(Skill.STRING_6, 4).frets)
        assertEquals(20, Skill.allItems.map { it.id }.toSet().size)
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
        p.play(item.midis.first() + 2)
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
        val wrong = p.lesson.question!!.item.midis.first() + 1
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
        while (p.lesson.question!!.item.open) { p.right(); p.until(Phase.ASKING) }
        p.lesson.onHop(Heard(50, p.hop - 20)); p.hop++
        p.play(p.lesson.question!!.item.midis.first() + 1, struck = false)
        p.play(68)
        assertEquals(Phase.ASKING, p.lesson.phase)
        p.play(68)
        assertEquals(Phase.WRONG, p.lesson.phase)
    }

    @Test
    fun `una nota letta un'ottava sopra vale, un altro Mi a vuoto no`() {
        assertTrue(item(Skill.STRING_5, 9).accepts(57 + 12))
        val low = Skill.OPEN_STRINGS.items.first()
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
        assertEquals(Lesson.QUESTIONS, p.lesson.summary!!.answers)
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
    fun `in poche settimane chi risponde giusto finisce il livello, e le note tornano sempre più di rado`() {
        val progress = Progress()
        for (day in DAY until DAY + 21) lesson(progress, day).whole { q -> if (progress.of(q.item) == null) until(Phase.HINT) else pass(200); right() }
        assertTrue(Skill.entries.all(progress::acquired))
        assertTrue(Skill.allItems.all { progress.of(it)!!.box >= 2 }, Skill.allItems.joinToString { "${it.id}:${progress.of(it)?.box}" })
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
        p.whole { q -> pass(200); if (!failed && !q.item.open && q.kind != Kind.NEW) { failed = true; play(q.item.midis.first() + 1) }; right() }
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
}
