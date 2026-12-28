package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

/** [QuestBook] over a quest book made up here ([InventedQuestBook]), in the layout Hasep's ROM asserts (its include/hasep_app.h). */
class QuestBookTest {
    private val book = InventedQuestBook()

    @Before fun setUp() { RomMissionText.source = book.memory; RomMissionText.clear() }
    @After fun tearDown() { RomMissionText.source = null; RomMissionText.clear() }

    private fun read() = QuestBook.read(book.memory, book.table)
    private fun name(m: Mission) = if (m.name == 0L) "??????" else RomMissionText.text(m.name)

    @Test
    fun `nothing until the game has read its quests once`() {
        book.ready(false)
        assertNull(read())
        book.ready(true)
        assertEquals(5, read()!!.missions.size)
    }

    @Test
    fun `favorites first, then the story's order, and a quest the book doesn't list is left out`() {
        val log = read()!!
        assertEquals(listOf("Lost Lantern", "Garden Helper", "Seed Collector", "Night Owl", "??????"), log.missions.map(::name))
        assertEquals(listOf(true, false, false, false, false), log.missions.map { it.favorite })
        assertEquals(
            listOf(MissionState.REWARD, MissionState.INACTIVE, MissionState.ACTIVE, MissionState.DONE, MissionState.LOCKED),
            log.missions.map { it.state },
        )
    }

    @Test
    fun `a locked quest gives only its place`() {
        val locked = read()!!.missions.last()
        assertEquals(0L, locked.name)
        assertEquals("Old Pier", RomMissionText.text(locked.place))
        assertEquals(0L, locked.text)
        assertEquals(emptyList<MissionLine>(), locked.lines)
    }

    @Test
    fun `the text has the counts and the place the game would print`() {
        val log = read()!!
        assertEquals("Plant 2 of 6 seeds in Quiet Garden.", RomMissionText.description(log.missions[2], log))
    }

    @Test
    fun `a subquest says what the book says and no more`() {
        val seeds = read()!!.missions[2]
        fun line(i: Int) = seeds.lines[i].let { l ->
            listOf(if (l.name == 0L) "??????" else RomMissionText.text(l.name), RomMissionText.text(l.place), RomMissionText.lineText(seeds, l), l.done.toString())
        }
        assertEquals(listOf("Sunny Seed", "Old Pier", "It was under the well.", "true"), line(0))
        assertEquals(listOf("Moon Seed", "Quiet Garden", "It shines at night.", "false"), line(1))   // a hint, its name told
        assertEquals(listOf("??????", "Quiet Garden", "It likes the rain.", "false"), line(2))       // a hint, its name held back
        assertEquals(listOf("??????", "", "", "false"), line(3))                                     // nothing yet
    }

    @Test
    fun `a place that follows the game stands for the hint once it's known`() {
        val owl = read()!!.missions[0]
        assertEquals("Old Pier", RomMissionText.text(owl.lines[0].place))
        assertEquals("", RomMissionText.lineText(owl, owl.lines[0]))
        assertEquals("", RomMissionText.text(owl.lines[1].place))
        assertEquals("Ask around.", RomMissionText.lineText(owl, owl.lines[1]))
    }

    @Test
    fun `another build with the same table and its words moved is read again`() {
        val names = read()!!.missions.map(::name)
        val other = InventedQuestBook(textShift = 5)
        assertEquals(book.table, other.table)
        RomMissionText.source = other.memory
        RomMissionText.clear()   // what the Poller does when the ROM changes
        assertEquals(names, QuestBook.read(other.memory, other.table)!!.missions.map(::name))
    }

    @Test
    fun `the same book is the same log, a change isn't`() {
        val a = read()
        assertSame(a, read())
        book.state(2, 4)
        assertNotSame(a, read())
        assertEquals(MissionState.DONE, read()!!.missions[2].state)
    }
}
