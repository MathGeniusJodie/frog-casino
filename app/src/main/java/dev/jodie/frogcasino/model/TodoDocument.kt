package dev.jodie.frogcasino.model

import java.util.UUID

@JvmInline
value class ItemId(val value: String) {
    companion object {
        fun random(): ItemId = ItemId(UUID.randomUUID().toString())
    }
}

enum class MoveDirection { UP, DOWN }

/**
 * A piece of a todo file, holding its lines exactly as they are in the file. Whatever is shown of
 * a piece is read off those lines, so one that isn't edited is written back unchanged.
 */
sealed interface Block {
    val lines: List<String>

    /** A line of nothing but whitespace. It keeps items apart and is not an item itself. */
    data class Blank(val line: String) : Block {
        init {
            require(line.isBlank() && '\n' !in line)
        }

        override val lines: List<String> get() = listOf(line)
    }

    companion object {
        /** The pieces that a file with these lines is made of. */
        fun parse(lines: List<String>): List<Block> = buildList {
            val note = mutableListOf<String>()

            fun flushNote() {
                if (note.isEmpty()) return
                add(TodoItem.Note(note.toList()))
                note.clear()
            }

            for (line in lines) {
                val checkbox = TodoItem.Checkbox.parse(line)
                when {
                    checkbox != null -> {
                        flushNote()
                        add(checkbox)
                    }
                    line.isBlank() -> {
                        flushNote()
                        add(Blank(line))
                    }
                    else -> note += line
                }
            }
            flushNote()
        }
    }
}

sealed interface TodoItem : Block {
    val id: ItemId
    val text: String

    fun withId(id: ItemId): TodoItem

    data class Checkbox(val line: String, override val id: ItemId = ItemId.random()) : TodoItem {
        private val match = requireNotNull(LINE.matchEntire(line)) { "Not a checkbox line: $line" }

        val indent: String get() = match.groupValues[INDENT]
        val checked: Boolean get() = match.groupValues[MARK] != " "
        override val text: String get() = match.groupValues[TEXT]
        override val lines: List<String> get() = listOf(line)

        private fun replacing(group: Int, value: String): Checkbox =
            copy(line = line.replaceRange(checkNotNull(match.groups[group]).range, value))

        /** Unchanged if it is already in that state, so an `X` isn't rewritten as `x`. */
        fun withChecked(checked: Boolean): Checkbox =
            if (checked == this.checked) this else replacing(MARK, if (checked) "x" else " ")

        fun withText(text: String): Checkbox = replacing(TEXT, text.onOneLine())

        override fun withId(id: ItemId): Checkbox = copy(id = id)

        companion object {
            // A '\r' on the end is left by a file with CRLF line endings. It is not part of the text.
            private val LINE = Regex("""([ \t]*)- \[([ xX])] (.*)\r?""")
            private const val INDENT = 1
            private const val MARK = 2
            private const val TEXT = 3
            private val LINE_BREAKS = Regex("""\s*\R\s*""")

            /** A todo is one line in its file, so line breaks in typed or pasted text are folded into spaces. */
            private fun String.onOneLine(): String = trim().replace(LINE_BREAKS, " ")

            fun parse(line: String): Checkbox? = if (LINE.matches(line)) Checkbox(line) else null

            /** An unchecked todo saying [text]. */
            fun of(text: String): Checkbox = Checkbox("- [ ] ${text.onOneLine()}")
        }
    }

    /** A run of consecutive lines that are neither blank nor checkboxes. */
    data class Note(override val lines: List<String>, override val id: ItemId = ItemId.random()) : TodoItem {
        init {
            require(lines.isNotEmpty() && lines.none { it.isBlank() || '\n' in it || Checkbox.parse(it) != null }) {
                "A note can't contain blank lines or checkbox lines"
            }
        }

        override val text: String get() = lines.joinToString("\n")

        override fun withId(id: ItemId): Note = copy(id = id)
    }

    companion object {
        /**
         * Splits typed text into the pieces it would be read back as from a file, so what is held
         * in memory always matches what a reload would produce. Blank lines around it are dropped.
         */
        fun fromUserText(text: String): List<Block> =
            Block.parse(text.lines()).dropWhile { it is Block.Blank }.dropLastWhile { it is Block.Blank }
    }
}

/**
 * One todo file. `parse(text).serialize() == text` for every input, and an edit rewrites only
 * the lines of the item it is about.
 */
@ConsistentCopyVisibility
data class TodoDocument private constructor(private val blocks: List<Block>) {
    val items: List<TodoItem> = blocks.filterIsInstance<TodoItem>()

    fun serialize(): String = blocks.flatMap { it.lines }.joinToString("\n")

    fun find(id: ItemId): TodoItem? = items.find { it.id == id }

    /** Where the item is in the file, for [insert] to put it back there. Null if it isn't here. */
    fun positionOf(id: ItemId): Int? = blocks.indexOfFirst { it is TodoItem && it.id == id }.takeIf { it != -1 }

    /** Adds [pieces] after the last item, ahead of any blank lines the file ends with. */
    fun add(pieces: List<Block>): TodoDocument = splice(blocks.indexOfLast { it is TodoItem } + 1, removed = 0, pieces)

    /** Puts [item] at a position that [positionOf] gave, or as near to it as the file now allows. */
    fun insert(position: Int, item: TodoItem): TodoDocument = splice(position.coerceIn(0, blocks.size), removed = 0, listOf(item))

    /**
     * Puts [replacement] (possibly nothing) where the item is. Its first item takes over the id,
     * so the UI stays put. Null if the item isn't here.
     */
    fun replace(id: ItemId, replacement: List<Block>): TodoDocument? {
        val position = positionOf(id) ?: return null
        val heir = replacement.firstNotNullOfOrNull { it as? TodoItem }
        return splice(position, removed = 1, replacement.map { if (heir != null && it === heir) heir.withId(id) else it })
    }

    fun remove(id: ItemId): TodoDocument? = replace(id, emptyList())

    /** Null if the item isn't here; unchanged if it is already at that end. */
    fun move(id: ItemId, direction: MoveDirection): TodoDocument? {
        val index = items.indexOfFirst { it.id == id }
        if (index == -1) return null
        val target = when (direction) {
            MoveDirection.UP -> index - 1
            MoveDirection.DOWN -> index + 1
        }
        if (target !in items.indices) return this
        // Blank lines stay where they are: the item is taken out and put down beside the item
        // whose place it takes.
        val item = items[index]
        val others = blocks - item
        val position = others.indexOf(items[target]) + if (target > index) 1 else 0
        return withBlocks(others.take(position) + item + others.drop(position))
    }

    /**
     * Carries item ids over from an earlier read of the same file, matching by content, so a
     * reload doesn't invalidate what the UI is pointing at.
     */
    fun adoptIdsFrom(previous: TodoDocument): TodoDocument {
        val available = previous.items.groupByTo(mutableMapOf(), { it::class to it.text }, { it.id })
        return copy(blocks = blocks.map { block ->
            if (block !is TodoItem) return@map block
            available[block::class to block.text]?.removeFirstOrNull()?.let(block::withId) ?: block
        })
    }

    private fun splice(position: Int, removed: Int, pieces: List<Block>): TodoDocument =
        withBlocks(blocks.take(position) + pieces + blocks.drop(position + removed))

    /** Two notes with nothing between them would be read back as one, so they get a blank line between them. */
    private fun withBlocks(newBlocks: List<Block>): TodoDocument = copy(
        blocks = buildList {
            for (block in newBlocks) {
                if (block is TodoItem.Note && lastOrNull() is TodoItem.Note) add(Block.Blank(""))
                add(block)
            }
        }
    )

    companion object {
        val EMPTY = parse("")

        /** Lines are split on '\n' alone: a '\r' before it stays on the end of its line, so CRLF files round-trip too. */
        fun parse(text: String): TodoDocument = TodoDocument(Block.parse(text.split("\n")))
    }
}
