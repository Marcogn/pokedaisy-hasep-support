package com.pokedaisy.app.companion.data

/** Hasep's quest book as its ROM keeps it for the app ([QuestBook]), with invented quests: no game's words, no ROM needed. Shared
 * by [QuestBookTest]'s kind of test and the previews, like [InventedMissions]. [textShift]: another build, its words moved. */
class InventedQuestBook(textShift: Int = 0) {
    private val rom = 0x09E00000L
    private val ram = 0x02020000L
    private val romBytes = ByteArray(0x4000)
    private val ramBytes = ByteArray(0x1000)
    private var text = rom + 0x2000 + textShift

    val memory = object : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            val (b, at) = if (addr >= rom) romBytes to (addr - rom).toInt() else ramBytes to (addr - ram).toInt()
            return ByteArray(size) { b.getOrElse(at + it) { 0 } }
        }
    }

    val table = MissionTable(
        table = rom, maxCount = 6, layout = LAYOUT_QUEST_BOOK,
        book = QuestBookTable(
            quests = ram, rows = ram + 0x100, places = ram + 0x200, texts = ram + 0x300, ready = ram + 0x400,
            rowCount = 16, placeCount = 4, textCount = 2, textSize = 24,
        ),
    )

    private fun put(addr: Long, v: Long, bytes: Int) {
        val (b, at) = if (addr >= rom) romBytes to (addr - rom).toInt() else ramBytes to (addr - ram).toInt()
        for (i in 0 until bytes) b[at + i] = (v shr (8 * i)).toByte()
    }

    /** "#" = {STR_VAR_1}, "@" = {STR_VAR_2}, "%" = {STR_VAR_3}. */
    private fun bytes(s: String): ByteArray = s.fold(ByteArray(0)) { out, c ->
        out + when (c) {
            '#' -> byteArrayOf(0xFD.toByte(), 2)
            '@' -> byteArrayOf(0xFD.toByte(), 3)
            '%' -> byteArrayOf(0xFD.toByte(), 4)
            else -> Gen3Text.encode(c.toString()) ?: error("not in the charset: $c")
        }
    } + 0xFF.toByte()

    private fun str(s: String): Long = text.also { at -> bytes(s).forEach { put(text++, it.toLong(), 1) }; check(at < rom + 0x3F00) }

    private class Sub(val name: String, val desc: String, val place: Long, val hint: String, val row: Int, val livePlace: Long? = null)

    init {
        val garden = str("Quiet Garden")
        val pier = str("Old Pier")
        var nextRow = 0
        var nextPlace = 0
        var subs = rom + 0x400
        fun quest(i: Int, name: String, state: Int, flags: Int, order: Int, place: Long, desc: String?, buffer: Int = 0xFF, list: List<Sub> = emptyList()) {
            val own = list.any { it.livePlace != null }
            val info = rom + 0x34L * i
            put(info, str(name), 4); put(info + 0x11, list.size.toLong(), 1)
            put(info + 0x20, if (list.isEmpty()) 0 else subs, 4); put(info + 0x24, if (own) rom + 1 else 0, 4)
            val q = ram + 0x10L * i
            put(q, state.toLong(), 1); put(q + 2, (flags or if (list.isEmpty()) 0 else 8).toLong(), 1); put(q + 3, order.toLong(), 1)
            put(q + 4, place, 4); put(q + 8, desc?.let(::str) ?: 0, 4)
            put(q + 0xC, nextRow.toLong(), 2); put(q + 0xE, if (own) nextPlace.toLong() else 0xFF, 1); put(q + 0xF, buffer.toLong(), 1)
            list.forEach { sub ->
                put(subs, str(sub.name), 4); put(subs + 4, str(sub.desc), 4); put(subs + 8, sub.place, 4); put(subs + 0x14, str(sub.hint), 4)
                subs += 0x18
                put(ram + 0x100 + nextRow++, sub.row.toLong(), 1)
                if (own) put(ram + 0x200 + 4L * nextPlace++, sub.livePlace ?: 0, 4)
            }
        }
        val named = 0x80
        quest(0, "Night Owl", 4, 1, 9, pier, "You spotted the owl.")
        quest(1, "Garden Helper", 1, 1, 1, garden, "Someone in @ needs a hand.")
        quest(2, "Seed Collector", 2, 1, 4, garden, "Plant # of % seeds in @.", buffer = 0, list = listOf(
            Sub("Sunny Seed", "It was under the well.", pier, "Look down.", 2 or named),
            Sub("Moon Seed", "It was in a tree.", garden, "It shines at night.", 1 or named),
            Sub("Rain Seed", "It was in a pond.", garden, "It likes the rain.", 1),
            Sub("Wind Seed", "It was on a roof.", pier, "It likes the wind.", 0),
        ))
        quest(3, "Lost Lantern", 3, 3, 7, pier, "Your reward is waiting.", list = listOf(
            Sub("First light", "Lit.", 0, "Ask around.", 1 or named, livePlace = pier),
            Sub("Second light", "Lit.", 0, "Ask around.", 1 or named),
        ))
        quest(4, "A secret", 0, 1, 12, pier, null)
        quest(5, "Not in the book", 2, 0, 0, garden, "Nobody should read this.")
        (bytes("2") + bytes("6")).forEachIndexed { i, b -> put(ram + 0x300 + i, b.toLong(), 1) }
        ready(true)
    }

    fun ready(on: Boolean) = put(ram + 0x400, if (on) 1 else 0, 1)
    fun state(quest: Int, state: Int) = put(ram + 0x10L * quest, state.toLong(), 1)

    /** The log over [base], for the previews. */
    fun snapshot(base: SnapshotView): SnapshotView {
        RomMissionText.source = memory
        RomMissionText.clear()
        return base.copy(missions = QuestBook.read(memory, table))
    }
}
