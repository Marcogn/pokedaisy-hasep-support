package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * Hasep's quest book (from 2.0.6.PLUS.22): 54 quests whose state the game works out from flags, vars, the Pokédex and the
 * bag, with rules of its own for what the player may see. The ROM applies them and keeps the outcome in RAM
 * (its src/hasep_app.c, include/hasep_app.h: the ROM asserts the layout), so a name, a place or a hint the book holds back
 * isn't there to be read. Addresses and sizes from its table ([hasepMissions]).
 */
data class QuestBookTable(
    /** struct HasepQuest[QUEST_COUNT]: state, step, flags, story order (bytes), place and text (pointers), first row (u16),
     * first place, text row (bytes, 0xFF = none). */
    val quests: Long,
    /** A byte a subquest: 1 = its hint, 2 = done, 0x80 = its name shows. */
    val rows: Long,
    /** Pointers: the places that depend on the game's state. */
    val places: Long,
    /** What the texts' {FD}02 and {FD}04 read, one after the other. */
    val texts: Long,
    /** A byte: every quest has been read since the game was started. */
    val ready: Long,
    val rowCount: Int,
    val placeCount: Int,
    val textCount: Int,
    val textSize: Int,
)

object QuestBook {
    private val lock = SynchronizedObject()
    private var lastTable: MissionTable? = null
    private var lastRaw: ByteArray? = null
    private var lastLog: MissionLog? = null

    // struct QuestInfo and QuestSubquestInfo (sQuests), which never change: read once a ROM.
    private var infoTable: MissionTable? = null
    private var infos: List<Info> = emptyList()

    /** Another ROM may be running: two builds of a hack can have their tables at the same addresses and their words moved. */
    fun clear() = synchronized(lock) {
        lastTable = null; lastRaw = null; lastLog = null
        infoTable = null; infos = emptyList()
    }

    private class Info(val name: Long, val subs: List<Sub>, val ownPlaces: Boolean)
    private class Sub(val name: Long, val desc: Long, val map: Long, val hint: Long)

    /** The book as the ROM keeps it now: every quest it lists, favorites first, then in the story's order. Null until the
     * game has read them all (a second into the field). */
    fun read(c: MemoryReader, t: MissionTable): MissionLog? {
        val b = t.book ?: return null
        if (c.readCoreMemory(b.ready, 1)[0].toInt() == 0) return null
        val quests = c.readCoreMemory(b.quests, t.maxCount * QUEST_SIZE)
        val rows = c.readCoreMemory(b.rows, b.rowCount)
        val places = c.readCoreMemory(b.places, b.placeCount * 4)
        val texts = c.readCoreMemory(b.texts, b.textCount * b.textSize)
        val raw = quests + rows + places + texts
        return synchronized(lock) {
            if (lastTable == t && lastRaw?.contentEquals(raw) == true) return lastLog
            if (infoTable != t) {
                infos = readInfos(c, t)
                infoTable = t
            }
            val log = MissionLog(null, null, build(t, b, quests, rows, places, texts), table = t)
            lastTable = t; lastRaw = raw; lastLog = log
            log
        }
    }

    private fun build(
        t: MissionTable, b: QuestBookTable, quests: ByteArray, rows: ByteArray, places: ByteArray, texts: ByteArray,
    ): List<Mission> {
        fun u8(a: ByteArray, i: Int) = a[i].toInt() and 0xFF
        val listed = (0 until t.maxCount).filter { u8(quests, it * QUEST_SIZE + 2) and FLAG_LISTED != 0 }
            .sortedWith(compareBy({ u8(quests, it * QUEST_SIZE + 2) and FLAG_FAVORITE == 0 }, { u8(quests, it * QUEST_SIZE + 3) }))
        return listed.map { q ->
            val o = q * QUEST_SIZE
            val info = infos[q]
            val flags = u8(quests, o + 2)
            val state = STATES.getOrElse(u8(quests, o)) { MissionState.LOCKED }
            val firstRow = u16le(quests, o + 0x0C)
            val firstPlace = u8(quests, o + 0x0E)
            val text = u8(quests, o + 0x0F)
            val lines = if (flags and FLAG_LIST == 0) emptyList() else info.subs.mapIndexedNotNull { i, sub ->
                val row = if (firstRow + i < rows.size) u8(rows, firstRow + i) else return@mapIndexedNotNull null
                val shown = row and ROW_SHOWN
                val place = when {
                    shown == 0 -> 0L
                    !info.ownPlaces -> sub.map
                    (firstPlace + i) * 4 + 4 <= places.size -> u32le(places, (firstPlace + i) * 4)
                    else -> 0L
                }
                MissionLine(
                    name = if (row and ROW_NAMED != 0) sub.name else 0L,
                    place = place,
                    // A place that depends on the game's state stands for the hint once it's known, as in the book.
                    text = when {
                        shown == ROW_DONE -> sub.desc
                        shown == ROW_HINT && !(info.ownPlaces && place != 0L) -> sub.hint
                        else -> 0L
                    },
                    done = shown == ROW_DONE,
                )
            }
            Mission(
                index = q, state = state, value = u8(quests, o + 1), text = u32le(quests, o + 8), number = null, remaining = null,
                name = if (state == MissionState.LOCKED) 0L else info.name, place = u32le(quests, o + 4),
                buffers = if (text < b.textCount) buffers(texts, text * b.textSize, b.textSize) else emptyMap(),
                lines = lines, favorite = flags and FLAG_FAVORITE != 0,
            )
        }
    }

    /** {STR_VAR_1} and {STR_VAR_3} (Emerald's {FD}02 and {FD}04): two strings, each ended by 0xFF. */
    private fun buffers(texts: ByteArray, at: Int, size: Int): Map<Int, String> {
        val row = texts.copyOfRange(at, at + size)
        val end = row.indexOf(EOS).takeIf { it >= 0 } ?: return emptyMap()
        return mapOf(
            2 to Gen3Text.decode(row.copyOfRange(0, end + 1)),
            4 to Gen3Text.decode(row.copyOfRange(end + 1, size)),
        )
    }

    private fun readInfos(c: MemoryReader, t: MissionTable): List<Info> {
        val head = c.readCoreMemory(t.table, t.maxCount * INFO_SIZE)
        return List(t.maxCount) { q ->
            val o = q * INFO_SIZE
            val count = head[o + 0x11].toInt() and 0xFF
            val subs = u32le(head, o + 0x20)
            val b = if (count > 0 && Gfx.inRom(subs)) c.readCoreMemory(subs, count * SUB_SIZE) else ByteArray(0)
            Info(
                name = u32le(head, o),
                subs = List(b.size / SUB_SIZE) { i ->
                    val s = i * SUB_SIZE
                    Sub(u32le(b, s), u32le(b, s + 4), u32le(b, s + 8), u32le(b, s + 0x14))
                },
                ownPlaces = u32le(head, o + 0x24) != 0L,
            )
        }
    }

    // QUEST_STATE_*: locked, unlocked, active, reward, completed.
    private val STATES = listOf(MissionState.LOCKED, MissionState.INACTIVE, MissionState.ACTIVE, MissionState.REWARD, MissionState.DONE)
    private const val QUEST_SIZE = 0x10
    private const val INFO_SIZE = 0x34
    private const val SUB_SIZE = 0x18
    private const val FLAG_LISTED = 1
    private const val FLAG_FAVORITE = 2
    private const val FLAG_LIST = 8
    private const val ROW_SHOWN = 3
    private const val ROW_HINT = 1
    private const val ROW_DONE = 2
    private const val ROW_NAMED = 0x80
    private const val EOS = 0xFF.toByte()
}
