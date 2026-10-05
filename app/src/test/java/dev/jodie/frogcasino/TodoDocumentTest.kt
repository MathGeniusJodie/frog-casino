package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.TodoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoDocumentTest {

    private val awkwardFiles = listOf(
        "",
        "\n",
        "\n\n\n",
        "- [ ] a\n",
        "- [ ] a",
        "# Heading\n\n- [ ] a\n\n\n- [x] b\n\n## Sub\ntext\n   \n- [X] c\n\n",
        "  - [ ] indented\n\t- [x] tabbed\n",
        "- [x]no space\n- [ ]\n- []\n* [ ] star\n",
        "- [ ] \n",
        "- [ ] a\r\n\r\n- [x] b\r\nnote\r\n",
        "- [ ] a\r\n- [ ] b\n",
        "- [ ] a\r\n  - [x] b\r\nnote\r\n- [ ] c\n",
        "\uFEFF",
        "\uFEFF- [ ] a\n- [ ] b\n",
        "\uFEFF- [ ] a\r\n",
        "note one\nnote two\n\nnote three",
        "trailing spaces   \n- [ ] keep trailing   \n",
    )

    @Test
    fun parsingThenSerializingReproducesEveryFileExactly() {
        for (file in awkwardFiles) {
            assertEquals(file, TodoDocument.parse(file).serialize())
        }
    }

    @Test
    fun whatIsHeldInMemoryMatchesWhatAReloadWouldProduce() {
        for (file in awkwardFiles) {
            val document = TodoDocument.parse(file)
            assertEquals(document.shape(), TodoDocument.parse(document.serialize()).shape())
        }
    }

    @Test
    fun recognisesTodosNotesAndTheBlankLinesBetweenThem() {
        val document = TodoDocument.parse("# Urgent Notes\nRemember to test on phone!\n\n- [ ] Task 1\n  - [X] Task 2\nClosing note here.\n")

        assertEquals(
            listOf(
                "note:# Urgent Notes\nRemember to test on phone!",
                "todo[ ]:Task 1",
                "todo[x]:Task 2",
                "note:Closing note here.",
            ),
            document.shape()
        )
        assertEquals("  ", (document.items[2] as TodoItem.Checkbox).indent)
    }

    @Test
    fun togglingOneTodoChangesOnlyThatLine() {
        val file = "# Heading\n\n- [ ] a\n\n  - [ ] b\n\nnote\n"
        val document = TodoDocument.parse(file)
        val b = document.items.filterIsInstance<TodoItem.Checkbox>().single { it.text == "b" }

        val toggled = document.replace(b.id, listOf(b.withChecked(true)))!!

        assertEquals("# Heading\n\n- [ ] a\n\n  - [x] b\n\nnote\n", toggled.serialize())
    }

    @Test
    fun togglingKeepsWhateverElseIsOnTheLine() {
        val shouted = TodoItem.Checkbox("\t- [X] done by hand  ")

        assertEquals(shouted, shouted.withChecked(true))
        assertEquals("\t- [ ] done by hand  ", shouted.withChecked(false).line)
        assertEquals("\t- [X] renamed", shouted.withText("renamed").line)
    }

    @Test
    fun typedTodoTextIsFoldedOntoOneLine() {
        assertEquals("first second third", TodoItem.Checkbox.of("  first\nsecond\r\n  third ").text)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aTodoCannotHoldALineBreak() {
        TodoItem.Checkbox("- [ ] first\nsecond")
    }

    @Test(expected = IllegalArgumentException::class)
    fun aNoteCannotHoldACheckboxLine() {
        TodoItem.Note(listOf("text", "- [ ] sneaky"))
    }

    @Test
    fun typedNoteTextBecomesThePiecesItWouldBeReadBackAs() {
        val pieces = TodoItem.fromUserText("\n  \nintro\r\nmore\n\n- [ ] a todo\nafter\n")

        assertEquals("intro\nmore\n\n- [ ] a todo\nafter", TodoDocument.EMPTY.add(pieces).serialize().trimEnd('\n'))
        assertEquals(listOf("note:intro\nmore", "todo[ ]:a todo", "note:after"), pieces.filterIsInstance<TodoItem>().shape())
        assertTrue(TodoItem.fromUserText(" \n\n").isEmpty())
    }

    @Test
    fun aNoteAddedAfterANoteStaysASeparateNote() {
        val document = TodoDocument.parse("first\n").add(listOf(TodoItem.Note(listOf("second"))))

        assertEquals("first\n\nsecond\n", document.serialize())
        assertEquals(2, TodoDocument.parse(document.serialize()).items.size)
    }

    @Test
    fun movesItemsAndLeavesItemsAtTheEdgesAlone() {
        val document = TodoDocument.parse("- [ ] A\n- [ ] B\n- [ ] C\n")
        val (a, b, c) = document.items.map { it.id }

        assertEquals("- [ ] B\n- [ ] A\n- [ ] C\n", document.move(b, MoveDirection.UP)!!.serialize())
        assertEquals("- [ ] A\n- [ ] C\n- [ ] B\n", document.move(b, MoveDirection.DOWN)!!.serialize())
        assertEquals(document, document.move(a, MoveDirection.UP))
        assertEquals(document, document.move(c, MoveDirection.DOWN))
        assertNull(TodoDocument.EMPTY.move(a, MoveDirection.UP))
    }

    @Test
    fun blankLinesStayWhereTheyAreWhenItemsMoveOrGo() {
        val document = TodoDocument.parse("- [ ] A\n\n- [ ] B\n- [ ] C\n\n")
        val (a, b) = document.items.map { it.id }

        assertEquals("- [ ] B\n- [ ] A\n\n- [ ] C\n\n", document.move(b, MoveDirection.UP)!!.serialize())
        assertEquals("\n- [ ] B\n- [ ] A\n- [ ] C\n\n", document.move(a, MoveDirection.DOWN)!!.serialize())
        assertEquals("- [ ] A\n\n- [ ] C\n\n", document.remove(b)!!.serialize())
        assertEquals("- [ ] A\n\n- [ ] B\n- [ ] C\n- [ ] D\n\n", document.add(listOf(TodoItem.Checkbox.of("D"))).serialize())
    }

    @Test
    fun notesMovedNextToEachOtherStaySeparateNotes() {
        val document = TodoDocument.parse("first\n- [ ] between\nsecond\n")

        val moved = document.move(document.items[1].id, MoveDirection.DOWN)!!

        assertEquals("first\n\nsecond\n- [ ] between\n", moved.serialize())
        assertEquals(document.items.map { it.id }.toSet(), TodoDocument.parse(moved.serialize()).adoptIdsFrom(moved).items.map { it.id }.toSet())
    }

    @Test
    fun aRemovedItemCanBePutBackWhereItWas() {
        val document = TodoDocument.parse("- [ ] A\n\n- [ ] B\n\n- [ ] C\n")
        val b = document.items[1]

        val restored = document.remove(b.id)!!.insert(document.positionOf(b.id)!!, b)

        assertEquals(document, restored)
        assertEquals("- [ ] A\n- [ ] B", TodoDocument.parse("- [ ] A").insert(99, b).serialize())
    }

    @Test
    fun whatReplacesAnItemTakesOverItsId() {
        val document = TodoDocument.parse("- [ ] A\nnote\n- [ ] B\n")
        val note = document.items[1].id

        val replaced = document.replace(note, TodoItem.fromUserText("one\n\ntwo"))!!

        assertEquals("- [ ] A\none\n\ntwo\n- [ ] B\n", replaced.serialize())
        assertEquals(note, replaced.items[1].id)
        assertFalse(replaced.items[2].id == note)
        assertNull(replaced.replace(ItemId.random(), emptyList()))
    }

    @Test
    fun aReloadKeepsTheIdsOfItemsThatAreStillThere() {
        val before = TodoDocument.parse("- [ ] same\n- [ ] same\n- [ ] toggled\nnote\n")
        val after = TodoDocument.parse("- [ ] new\n- [x] toggled\n- [ ] same\nnote\n- [ ] same\n").adoptIdsFrom(before)

        assertFalse(after.items[0].id in before.items.map { it.id })
        assertEquals(before.items[2].id, after.items[1].id)
        assertEquals(before.items[0].id, after.items[2].id)
        assertEquals(before.items[3].id, after.items[3].id)
        assertEquals(before.items[1].id, after.items[4].id)
    }

    private fun TodoDocument.shape(): List<String> = items.shape()

    private fun List<TodoItem>.shape(): List<String> = map {
        when (it) {
            is TodoItem.Checkbox -> "todo[${if (it.checked) "x" else " "}]:${it.text}"
            is TodoItem.Note -> "note:${it.text}"
        }
    }

    @Test
    fun todosInAFileWithCrlfLineEndingsAreStillTodos() {
        val document = TodoDocument.parse("- [ ] one\r\n  - [x] two\r\n- [ ] three\n")

        assertEquals(listOf("todo[ ]:one", "todo[x]:two", "todo[ ]:three"), document.shape())

        val toggled = document.replace(document.items[0].id, listOf((document.items[0] as TodoItem.Checkbox).withChecked(true)))!!
        assertEquals("- [x] one\r\n  - [x] two\r\n- [ ] three\n", toggled.serialize())
    }
}
