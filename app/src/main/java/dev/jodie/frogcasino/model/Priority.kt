package dev.jodie.frogcasino.model

enum class Priority(
    val tag: String,
    val displayName: String,
    val emoji: String,
    /** Completing a todo of this priority earns one spin of the prize wheel. */
    val earnsSpin: Boolean,
) {
    URGENT("urgent", "Urgent", "🚨", earnsSpin = true),
    FROG("frog", "Frog", "🐸", earnsSpin = true),
    NORMAL("normal", "Normal", "☑️", earnsSpin = false),
    SNAIL("snail", "Snail", "🐌", earnsSpin = false);

    val fileName: String get() = "toodle_$tag.md"
}
