package dev.jodie.frogcasino.model

import java.util.UUID

@JvmInline
value class ItemId(val value: String) {
    companion object {
        fun random(): ItemId = ItemId(UUID.randomUUID().toString())
    }
}

enum class MoveDirection { UP, DOWN, TOP, BOTTOM }

sealed interface TodoItem {
    val id: ItemId
    val text: String

    /** Blank lines that precede this item in the file, kept verbatim so rewriting the file doesn't reformat it. */
    val gapBefore: List<String>

    /** The item's own lines, exactly as they appear in the file. */
    fun lines(): List<String>
    fun withId(id: ItemId): TodoItem
    fun withGap(gapBefore: List<String>): TodoItem

    data class Checkbox(
        override val text: String,
        val mark: Mark = Mark.UNCHECKED,
        val indent: String = "",
        override val gapBefore: List<String> = emptyList(),
        override val id: ItemId = ItemId.random(),
    ) : TodoItem {
        /** `X` is kept distinct from `x` only so an untouched line is written back unchanged. */
        enum class Mark(val char: Char) { UNCHECKED(' '), CHECKED('x'), CHECKED_UPPER('X') }

        init {
            require(LINE.matchEntire(lines().single())?.groupValues == listOf(lines().single(), indent, mark.char.toString(), text)) {
                "Checkbox text must fit on one line"
            }
            require(gapBefore.all { it.isBlank() })
        }

        val checked: Boolean get() = mark != Mark.UNCHECKED

        fun toggled(): Checkbox = copy(mark = if (checked) Mark.UNCHECKED else Mark.CHECKED)

        override fun lines(): List<String> = listOf("$indent- [${mark.char}] $text")
        override fun withId(id: ItemId): Checkbox = copy(id = id)
        override fun withGap(gapBefore: List<String>): Checkbox = copy(gapBefore = gapBefore)

        companion object {
            private val LINE = Regex("""([ \t]*)- \[([ xX])] (.*)""")
            private val LINE_BREAKS = Regex("""\s*\R\s*""")

            fun parseLine(line: String): Checkbox? {
                val (indent, mark, text) = LINE.matchEntire(line)?.destructured ?: return null
                return Checkbox(text, Mark.entries.first { it.char == mark.single() }, indent)
            }

            /** Builds an unchecked todo from typed or pasted text, folding line breaks into spaces. */
            fun fromUserText(text: String): Checkbox = Checkbox(text.trim().replace(LINE_BREAKS, " "))
        }
    }

    /** A run of consecutive lines that are neither blank nor checkboxes. */
    data class Note(
        override val text: String,
        override val gapBefore: List<String> = emptyList(),
        override val id: ItemId = ItemId.random(),
    ) : TodoItem {
        init {
            require(lines().none { it.isBlank() || Checkbox.parseLine(it) != null }) {
                "A note can't contain blank lines or checkbox lines"
            }
            require(gapBefore.all { it.isBlank() })
        }

        override fun lines(): List<String> = text.split("\n")
        override fun withId(id: ItemId): Note = copy(id = id)
        override fun withGap(gapBefore: List<String>): Note = copy(gapBefore = gapBefore)
    }

    companion object {
        /**
         * Splits free text into the items it would be read back as from a file, so what is held
         * in memory always matches what a reload would produce.
         */
        fun fromUserText(text: String): List<TodoItem> {
            val lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n")
            val items = parseLines(lines).first
            return items.mapIndexed { index, item -> if (index == 0) item.withGap(emptyList()) else item }
        }

        internal fun parseLines(lines: List<String>): Pair<List<TodoItem>, List<String>> {
            val items = mutableListOf<TodoItem>()
            val gap = mutableListOf<String>()
            val note = mutableListOf<String>()

            fun flushNote() {
                if (note.isEmpty()) return
                items += Note(note.joinToString("\n"), gap.toList())
                note.clear()
                gap.clear()
            }

            for (line in lines) {
                val checkbox = Checkbox.parseLine(line)
                when {
                    checkbox != null -> {
                        flushNote()
                        items += checkbox.copy(gapBefore = gap.toList())
                        gap.clear()
                    }
                    line.isBlank() -> {
                        flushNote()
                        gap += line
                    }
                    else -> note += line
                }
            }
            flushNote()
            return items to gap.toList()
        }
    }
}

/**
 * One todo file. `parse(text).serialize() == text` for every input, so editing one item never
 * disturbs the rest of the file.
 */
data class TodoDocument(
    val items: List<TodoItem>,
    val trailingBlankLines: List<String> = emptyList(),
    val lineSeparator: String = "\n",
    val endsWithNewline: Boolean = true,
) {
    init {
        // Two notes with nothing between them would be read back as one.
        require(items.zipWithNext().none { (a, b) -> a is TodoItem.Note && b is TodoItem.Note && b.gapBefore.isEmpty() })
    }

    fun serialize(): String {
        val lines = items.flatMap { it.gapBefore + it.lines() } + trailingBlankLines
        if (lines.isEmpty()) return ""
        return lines.joinToString(lineSeparator) + if (endsWithNewline) lineSeparator else ""
    }

    fun find(id: ItemId): TodoItem? = items.find { it.id == id }

    fun add(newItems: List<TodoItem>): TodoDocument = withItems(items + newItems)

    fun insert(index: Int, item: TodoItem): TodoDocument =
        withItems(items.toMutableList().apply { add(index.coerceIn(0, size), item) })

    /** Replaces the item with [replacement] (possibly empty). Null if the item isn't here. */
    fun replace(id: ItemId, replacement: List<TodoItem>): TodoDocument? {
        val index = items.indexOfFirst { it.id == id }
        if (index == -1) return null
        val placed = replacement.mapIndexed { i, item -> if (i == 0) item.withGap(items[index].gapBefore) else item }
        return withItems(items.take(index) + placed + items.drop(index + 1))
    }

    fun remove(id: ItemId): TodoDocument? = replace(id, emptyList())

    /** Null if the item isn't here; unchanged if it is already at that end. */
    fun move(id: ItemId, direction: MoveDirection): TodoDocument? {
        val index = items.indexOfFirst { it.id == id }
        if (index == -1) return null
        val target = when (direction) {
            MoveDirection.UP -> index - 1
            MoveDirection.DOWN -> index + 1
            MoveDirection.TOP -> 0
            MoveDirection.BOTTOM -> items.lastIndex
        }
        if (target !in items.indices || target == index) return this
        return withItems(items.toMutableList().apply { add(target, removeAt(index)) })
    }

    /**
     * Carries item ids over from an earlier read of the same file, matching by content, so a
     * reload doesn't invalidate what the UI is pointing at.
     */
    fun adoptIdsFrom(previous: TodoDocument): TodoDocument {
        val available = previous.items.groupByTo(mutableMapOf(), { it::class to it.text }, { it.id })
        return copy(items = items.map { item ->
            available[item::class to item.text]?.removeFirstOrNull()?.let(item::withId) ?: item
        })
    }

    private fun withItems(newItems: List<TodoItem>): TodoDocument = copy(
        items = newItems.mapIndexed { index, item ->
            val followsNote = newItems.getOrNull(index - 1) is TodoItem.Note
            if (item is TodoItem.Note && followsNote && item.gapBefore.isEmpty()) item.withGap(listOf("")) else item
        }
    )

    companion object {
        val EMPTY = TodoDocument(emptyList())

        fun parse(content: String): TodoDocument {
            if (content.isEmpty()) return EMPTY
            // Only a file that uses CRLF throughout is treated as CRLF; in a mixed file the stray
            // '\r' stays inside its line so the bytes still round-trip.
            val crlf = "\r\n" in content && '\n' !in content.replace("\r\n", "")
            val separator = if (crlf) "\r\n" else "\n"
            val endsWithNewline = content.endsWith(separator)
            val body = if (endsWithNewline) content.dropLast(separator.length) else content
            val (items, trailing) = TodoItem.parseLines(body.split(separator))
            return TodoDocument(items, trailing, separator, endsWithNewline)
        }
    }
}
