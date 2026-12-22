package dev.jodie.frogcasino.model

enum class Priority(
    val tag: String,
    val displayName: String,
    val earnsSpin: Boolean,
) {
    URGENT("urgent", "Urgent", earnsSpin = true),
    FROG("frog", "Frog", earnsSpin = true),
    NORMAL("normal", "Normal", earnsSpin = false),
    SNAIL("snail", "Snail", earnsSpin = false);

    val fileName: String get() = "toodle_$tag.md"

    /** What deleting one of its done todos takes back: a spin's average win, since which spin it won isn't recorded. */
    val revokedPoints: Long get() = if (earnsSpin) WheelSegment.EXPECTED_POINTS else 0
}
