package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What Hasep's table names from 2.0.6.PLUS.22 on, and that an older table reads as it did. */
class HasepPlus22Test {
    private fun reader(fixture: String): (Long, Int) -> ByteArray {
        val head = FixtureMemoryReader.bytes("$fixture/rom_head.bin")
        return { addr, len ->
            val off = (addr - 0x08000000L).toInt()
            ByteArray(len) { i -> head.getOrElse(off + i) { 0 } }
        }
    }
    private val rom by lazy { reader("hasep_plus22") }
    private val s by lazy { HasepSymbols.parse(rom)!! }
    private val oldRom by lazy { reader("hasep_wild") }   // PLUS.11's table
    private val old by lazy { HasepSymbols.parse(oldRom)!! }

    @Before fun setGame() { activeGame = GameKind.HEART_AND_SOUL }
    @After fun resetGame() { activeGame = GameKind.FIRERED; runningHasep = null }

    @Test
    fun `the clock's hour is gLocalTime's`() {
        assertEquals(s["gLocalTime"] + 2, hasepConfig(s, rom).guideTables!!.timeOfDayWild!!.hourAddr)
    }

    @Test
    fun `the summary's offsets are the table's, its callback keeps the Thumb bit`() {
        val c = hasepConfig(s, rom)
        assertEquals(s["sMonSummaryScreen"], c.summaryScreen)
        assertEquals(s["gMoveToLearn"], c.moveToLearn)
        assertEquals(1L, c.summaryMainCb and 1L)
        assertEquals(listOf(0x38C0L, 0x38C3L, 0x38CAL), listOf(c.summaryModeOff, c.summaryCurMonOff, c.summaryNewMoveOff))
        assertNotEquals(NATIVE_HEART_AND_SOUL.summaryModeOff, c.summaryModeOff)
    }

    @Test
    fun `USE, GIVE and TAKE go through the ROM's own call`() {
        val fns = hasepFieldItems(s, rom)
        val party = fns.party!!
        assertTrue(fns.bagActions)
        // Not ExecuteTableBasedItemEffect, which knows nothing of the challenge that blocks EV items.
        assertEquals(s.code("HasepApp_UseItemOnMon"), party.itemEffect)
        assertEquals(s["ITEMS_COUNT"].toInt(), party.itemCount)
        assertEquals(setOf(3, 5), party.unholdablePockets)
        assertEquals(4, party.useFuncs.size)
        assertTrue(party.useFuncs.all { it and 1L == 0L })
        assertEquals(party.functions.size, party.codeCrcs.size)
        assertEquals(s["gSpeciesInfo"] + 0xAC, party.formChanges)
        assertEquals(0x10C, party.speciesStride)
        // GetMonData's ids: Hasep's, one past Heart and Soul's.
        assertEquals(listOf(19, 20, 21, 55), listOf(party.speciesField, party.heldItemField, party.move1Field, party.isEggField))
        assertEquals(s.code("GetEvolutionTargetSpecies"), fns.tradeEvo!!.getEvolutionTarget)
        assertEquals(s["gCB2_AfterEvolution"], fns.tradeEvo!!.afterEvolution)
    }

    @Test
    fun `QUICK HATCH's counter is where the table says`() {
        runningHasep = s
        assertEquals(s["SAVEBLOCK1_DAYCARE_STEPS_OFFSET"].toInt(), runningQuickHatchCounterOff(GameKind.HEART_AND_SOUL, "BPEE"))
        runningHasep = old
        assertNull(runningQuickHatchCounterOff(GameKind.HEART_AND_SOUL, "BPEE"))
    }

    @Test
    fun `an older table reads as it did`() {
        val c = hasepConfig(old, oldRom)
        assertEquals(listOf(0L, 0L, 0L, 0L), listOf(c.summaryScreen, c.moveToLearn, c.summaryMainCb, c.pokemonStoragePtr))
        assertNull(c.missions)
        val fns = hasepFieldItems(old, oldRom)
        assertEquals(false, fns.bagActions)
        assertEquals(0L, fns.party!!.itemEffect)
        assertNull(fns.tradeEvo)
        assertEquals(0, hasepEqualizedBaseStat(old) { _, _ -> error("not read") })
        assertNotNull(hasepConfig(s, rom).missions)
    }

    /**
     * [head]'s table over a ROM whose code is different at every address. The fixtures are only a ROM's first 8 KB, and
     * zeros past them give every function the same CRC: 1.7.0.1 checked a function at Heart and Soul's address against
     * another one's CRC, every field tool was N/A on a real Hasep, and the tests passed.
     */
    private fun distinct(head: (Long, Int) -> ByteArray, s: HasepSymbols): (Long, Int) -> ByteArray {
        fun at(a: Long): Byte {
            if (a < 0x08002000L) return head(a, 1)[0]
            // Two map groups, for the flight's list of them.
            if (s.has("MAP_GROUP_COUNT") && a - s["MAP_GROUP_COUNT"] in 0L..255L) return if (a - s["MAP_GROUP_COUNT"] < 2) 3 else 0
            if (a - s["gMapGroups"] in 0L..1023L) return byteArrayOf(0, 0, 0x40, 0x08)[((a - s["gMapGroups"]) % 4).toInt()]
            // gSpecials' entry for the PC, which has to be the PC's function.
            val pc = s["gSpecials"] + 4L * FIELD_ITEMS_HEART_AND_SOUL.pc!!.special
            if (a - pc in 0L..3L) return (s["ShowPokemonStorageSystemPC"] ushr (8 * (a - pc).toInt())).toByte()
            return ((a / 4 * 0x9E3779B1L) ushr (8 + 8 * (a % 4).toInt())).toByte()
        }
        return { addr, len -> ByteArray(len) { at(addr + it) } }
    }

    @Test
    fun `the field tools are found on a ROM whose functions all differ`() {
        for ((name, head, table) in listOf(Triple("PLUS.11", oldRom, old), Triple("PLUS.22", rom, s))) {
            val read = distinct(head, table)
            val fns = hasepFieldItems(table, read)
            val all = fns.functions + fns.party!!.functions + fns.fly!!.functions + fns.flight?.functions.orEmpty()
            val at = all.map { it and 1L.inv() }.toSet()
            assertEquals("$name: no two functions alike", at.size, at.map { crc32(read(it, 32)) }.toSet().size)
            assertEquals("$name: a CRC for each party function", fns.party.functions.size, fns.party.codeCrcs.size)
            val support = fieldItemSupport(fns, read)
            assertNotNull("$name: field tools", support)
            assertTrue("$name: FLY", support!!.canFly)
            assertTrue("$name: PC", support.canPc)
            // PLUS.11's bag is its Repels; PLUS.22's items are read from gItemsInfo, which this ROM hasn't got.
            assertTrue("$name: the bag", if (table === old) support.canUse(114) else support.canTake)
            // The flight's names came with PLUS.12.
            assertEquals("$name: TAKE OFF / FLY STYLE", table.has("CB2_Overworld"), support.canFlight)
        }
    }

    private class Boxed(val raw: String, val base: IntArray, val growth: Int, val species: Int, val level: Int, val status: Long,
        val classic: List<Int>, val arceus: List<Int>, val name: String? = null, val shiny: Boolean = false)

    // Records of Hasep's own (Pokemon given and changed by its SetBoxMonData), with its base stats and what its BoxMonToMon then
    // said: HP now, max HP, ATTACK, DEFENSE, SPEED, SP. ATK, SP. DEF, with ARCEUS FORMULAS off and on.
    private val boxed = listOf(
        // HP lost, a Mint, stats hyper trained, a Tera type over the species.
        Boxed("a9b8612449a49c0fbecfc1ceccc3c9ff3300a202bbbbbbbbbbbbbb0000de0200bb1c5e2bb91ca76bea08f72ee449fd2f1c18fd2be01cfd2be05d482a1c0b3a3de01cfd0bd314fd2b6d59ff2be05afc2b",
            intArrayOf(35, 100, 50, 120, 50, 70), 0, 51, 53, 0, listOf(115, 117, 151, 60, 140, 97, 76), listOf(135, 137, 203, 89, 185, 129, 107)),
        // Put away frozen.
        Boxed("135c1be449a49c0fc1c9cec2c9ccc3cebbff3202bbbbbbbbbbbbbb80b6500000656a87eb3af887eb5abe86eba604d2be0f0487eb5af887eb5ab903eac435ace35af887cb5bf8daeb1bf9ca2979e193ff",
            intArrayOf(60, 45, 70, 55, 75, 85), 3, 575, 4, 32, listOf(22, 22, 12, 12, 9, 11, 15), listOf(145, 145, 101, 62, 48, 66, 120)),
        // Shedinja, fainted: 1 HP at most, 1 lost.
        Boxed("d1d4217949a49c0fcdc2bfbec3c8c4bbff013a02bbbbbbbbbbbbbb008e590500cd8c41239825bd769870bd7698315d7753c6da639870bd766f709d77e1718b349775b27cbc09bd7682ffb5769836bc76",
            intArrayOf(1, 90, 45, 40, 30, 30), 1, 292, 96, 0, listOf(0, 1, 284, 164, 104, 83, 92), listOf(0, 1, 287, 163, 115, 101, 103)),
        // Shiny by its own bit, with frostbite.
        Boxed("336fdf9649a49c0fcdbbc8bebbbdc9c8bebb1202bbbbbbbbbbbbbbb05d6d00407a8ae3985dd264977acb43b9364043997a4ba3867a8d4299869e479d7e3743997acb439971c95e99f3cb18996ec45d93",
            intArrayOf(72, 107, 125, 71, 65, 70), 0, 844, 32, 4096, listOf(110, 110, 83, 87, 49, 47, 79), listOf(187, 187, 141, 149, 82, 84, 143), shiny = true),
        // A nickname of 12.
        Boxed("5306d06449a49c0fbbbcbdbebfc0c1c2c3c48202bbbbbbbbbbbbbb00228705001ae3f46a43afe66d1aa24c4b42aa4c6b1a0cee731ae4cd5a1a5e4c3e4ff74c6b1aa24c6ba3a3db6b28a04a6a1f3646e1",
            intArrayOf(80, 80, 50, 25, 40, 50), 0, 88, 56, 0, listOf(164, 169, 135, 62, 62, 60, 99), listOf(205, 210, 185, 92, 73, 80, 122), name = "ABCDEFGHIJKL"),
    )

    @Test
    fun `a boxed Pokemon has the stats, HP and status the game gives it`() {
        val c = hasepConfig(s, rom)
        assertEquals(s["gPokemonStoragePtr"], c.pokemonStoragePtr)
        assertTrue(c.pcStorage.expansionBox)
        for (b in boxed) for (arceus in listOf(false, true)) {
            val raw = ByteArray(80) { b.raw.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
            val m = decodeBoxMon(
                raw, 0, c.monLayout, { b.base }, growthRate = { b.growth }, speciesMask = c.speciesMask, expMask = 0x1FFFFFL,
                stats = if (arceus) ::hasepArceusStats else { sp, x, iv, ev, n, lv -> gen3Stats(sp, x, iv, ev, n, lv, SPECIES_SHEDINJA_NATIONAL) },
                expansionBox = c.pcStorage.expansionBox,
            )!!
            assertEquals(listOf(b.species, b.level), listOf(m.species, m.level))
            assertEquals("species ${b.species}, ARCEUS FORMULAS $arceus", if (arceus) b.arceus else b.classic, listOf(m.hp) + m.stats!!.stats)
            assertEquals(b.status, m.status)
            assertEquals(b.shiny, m.shiny)
            b.name?.let { assertEquals(it, m.nickname) }
        }
    }
}
