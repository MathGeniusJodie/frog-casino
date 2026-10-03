package dev.jodie.frogcasino.model

import androidx.compose.ui.graphics.Color
import java.util.UUID

enum class Priority(
    val tag: String,
    val displayName: String,
    val fileName: String,
    val color: Color,
    val emoji: String
) {
    URGENT("urgent", "Urgent", "toodle_urgent.md", Color(0xFFD32F2F), "🚨"),
    FROG("frog", "Frog", "toodle_frog.md", Color(0xFF2E7D32), "🐸"),
    NORMAL("normal", "Normal", "toodle_normal.md", Color(0xFFF57C00), "☑️"),
    SNAIL("snail", "Snail", "toodle_snail.md", Color(0xFF1976D2), "🐌");

    companion object {
        fun fromTag(tag: String): Priority? = entries.find { it.tag.equals(tag, ignoreCase = true) }
    }
}

sealed class TodoItem(open val id: String) {
    abstract val text: String
    abstract fun serialize(): String

    data class Checkbox(
        override val text: String,
        val checked: Boolean,
        override val id: String = UUID.randomUUID().toString()
    ) : TodoItem(id) {
        override fun serialize(): String {
            return if (checked) "- [x] $text" else "- [ ] $text"
        }
    }

    data class Plain(
        override val text: String,
        override val id: String = UUID.randomUUID().toString()
    ) : TodoItem(id) {
        override fun serialize(): String = text
    }

    companion object {
        fun parse(line: String): TodoItem {
            val prefixes = listOf(
                "- [x]" to true,
                "- [X]" to true,
                "- [ ]" to false
            )
            for ((prefix, checked) in prefixes) {
                if (line.startsWith(prefix)) {
                    val rest = line.substring(prefix.length).let {
                        if (it.startsWith(" ")) it.substring(1) else it
                    }
                    return Checkbox(text = rest, checked = checked)
                }
            }
            return Plain(text = line)
        }
    }
}

data class PriorityTodos(
    val priority: Priority,
    val items: List<TodoItem>
) {
    val checkedCount: Int
        get() = items.count { it is TodoItem.Checkbox && it.checked && it.text.isNotBlank() }

    val totalActiveCount: Int
        get() = items.count { it is TodoItem.Checkbox && !it.checked && it.text.isNotBlank() }
}
