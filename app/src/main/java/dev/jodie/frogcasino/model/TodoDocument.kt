package dev.jodie.frogcasino.model

import java.util.UUID

@JvmInline
value class ItemId(val value: String) {
    companion object {
        fun random(): ItemId = ItemId(UUID.randomUUID().toString())
    }
}

sealed interface Block {
    val lines: List<String>

    data class Blank(val line: String) : Block {
        init {
            require(line.isBlank() && '\n' !in line)
        }

        override val lines: List<String> get() = listOf(line)
    }

    companion object {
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

        val depth: Int get() = indent.sumOf { if (it == '\t') TAB_COLUMNS else 1 }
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
            private const val TAB_COLUMNS = 4
            private val LINE_BREAKS = Regex("""\s*\R\s*""")

            /** A todo is one line in its file, so line breaks in typed or pasted text are folded into spaces. */
            private fun String.onOneLine(): String = trim().replace(LINE_BREAKS, " ")

            fun matches(line: String): Boolean = LINE.matches(line)

            fun parse(line: String): Checkbox? = if (matches(line)) Checkbox(line) else null

            fun of(text: String): Checkbox = Checkbox("- [ ] ${text.onOneLine()}")
        }
    }

    data class Note(override val lines: List<String>, override val id: ItemId = ItemId.random()) : TodoItem {
        init {
            require(lines.isNotEmpty() && lines.none { it.isBlank() || '\n' in it || Checkbox.matches(it) }) {
                "A note can't contain blank lines or checkbox lines"
            }
        }

        override val text: String get() = lines.joinToString("\n")

        override fun withId(id: ItemId): Note = copy(id = id)
    }

    companion object {
        fun fromUserText(text: String): List<Block> =
            Block.parse(text.lines()).dropWhile { it is Block.Blank }.dropLastWhile { it is Block.Blank }
    }
}

@ConsistentCopyVisibility
data class TodoDocument private constructor(private val blocks: List<Block>) {
    val items: List<TodoItem> = blocks.filterIsInstance<TodoItem>()

    // Lazy: most documents, such as those only read for the done archive, are never restructured.
    private val parents: List<Int?> by lazy {
        buildList {
            var enclosing = emptyList<Int>()
            blocks.forEachIndexed { position, block ->
                val depth = (block as? TodoItem.Checkbox)?.depth
                enclosing = if (depth == null) emptyList() else enclosing.dropLastWhile { (blocks[it] as TodoItem.Checkbox).depth >= depth }
                add(enclosing.lastOrNull())
                if (depth != null) enclosing = enclosing + position
            }
        }
    }

    /** A checked todo with an unchecked sub-task isn't among them. */
    val completed: List<TodoItem.Checkbox>
        get() = blocks.indices.mapNotNull { position ->
            (blocks[position] as? TodoItem.Checkbox)?.takeIf { span(position).all { (blocks[it] as TodoItem.Checkbox).checked } }
        }

    fun serialize(): String = blocks.flatMap { it.lines }.joinToString("\n")

    fun find(id: ItemId): TodoItem? = items.find { it.id == id }

    fun positionOf(id: ItemId): Int? = blocks.indexOfFirst { it is TodoItem && it.id == id }.takeIf { it != -1 }

    fun add(pieces: List<Block>): TodoDocument = splice(blocks.indexOfLast { it is TodoItem } + 1, removed = 0, pieces)

    fun subtree(id: ItemId): List<TodoItem>? = positionOf(id)?.let { blocks.slice(span(it)).filterIsInstance<TodoItem>() }

    fun insert(position: Int, items: List<TodoItem>): TodoDocument = splice(position.coerceIn(0, blocks.size), removed = 0, items)

    /** The first item of [replacement] takes over the id, so the UI stays put. */
    fun replace(id: ItemId, replacement: List<Block>): TodoDocument? {
        val position = positionOf(id) ?: return null
        val heir = replacement.firstNotNullOfOrNull { it as? TodoItem }
        return splice(position, removed = 1, replacement.map { if (heir != null && it === heir) heir.withId(id) else it })
    }

    fun remove(id: ItemId): TodoDocument? = positionOf(id)?.let { splice(it, removed = span(it).count(), emptyList()) }

    /** The items on [id]'s level under the same todo, [id] among them, in order. */
    fun siblings(id: ItemId): List<ItemId>? =
        positionOf(id)?.let { position -> siblingPositions(position).map { (blocks[it] as TodoItem).id } }

    /**
     * Puts [id] at [place] among its siblings, and the siblings in between shift over by one.
     * Moving it to where it already is changes nothing, so the same move can be made twice.
     */
    fun move(id: ItemId, place: Int): TodoDocument? {
        val position = positionOf(id) ?: return null
        val siblings = siblingPositions(position)
        val target = siblings[place.coerceIn(siblings.indices)]
        // Blank lines stay where they are: the item is taken out and put down beside the item
        // whose place it takes.
        val moving = span(position)
        val others = blocks.spliced(moving.first, removed = moving.count(), emptyList())
        val destination = if (target < position) target else span(target).last + 1 - moving.count()
        return withBlocks(others.spliced(destination, removed = 0, blocks.slice(moving)))
    }

    private fun siblingPositions(position: Int): List<Int> =
        blocks.indices.filter { blocks[it] is TodoItem && parents[it] == parents[position] }

    private fun span(position: Int): IntRange {
        val end = (position + 1..blocks.lastIndex).firstOrNull { (parents[it] ?: -1) < position } ?: blocks.size
        return position until end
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
        withBlocks(blocks.spliced(position, removed, pieces))

    private fun List<Block>.spliced(position: Int, removed: Int, pieces: List<Block>): List<Block> =
        take(position) + pieces + drop(position + removed)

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
