package dev.jodie.frogcasino.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.BreakIterator
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale

private val TIME = Regex("^(?:(\\d+)\\s*h)?\\s*(?:(\\d+)\\s*min)?$", RegexOption.IGNORE_CASE)

/** What a treat costs. Always more than nothing. */
sealed interface Price {
    val frogpoints: Long

    /** Something to buy with money, paid for at [FROGPOINTS_PER_DOLLAR]. */
    @ConsistentCopyVisibility
    data class Money private constructor(val amount: Cents) : Price {
        // Rounded up, so a part of a frogpoint is never given away.
        override val frogpoints: Long =
            amount.toBigDecimal().multiply(BigDecimal.valueOf(FROGPOINTS_PER_DOLLAR)).setScale(0, RoundingMode.CEILING).longValueExact()

        override fun toString(): String = "$$amount"

        companion object {
            fun of(amount: Cents): Money? = if (amount.isPositive) Money(amount) else null
        }
    }

    /** Time spent on something fun, paid for at [FROGPOINTS_PER_MINUTE]. */
    @ConsistentCopyVisibility
    data class Time private constructor(val minutes: Long) : Price {
        override val frogpoints: Long = Math.multiplyExact(minutes, FROGPOINTS_PER_MINUTE)

        /** Like `90min`, which reads back the same. */
        override fun toString(): String = "${minutes}min"

        companion object {
            fun of(minutes: Long): Time? = if (minutes > 0) Time(minutes) else null
        }
    }

    companion object {
        const val FROGPOINTS_PER_DOLLAR = 10L
        const val FROGPOINTS_PER_MINUTE = 1L

        /** `$12.50` is money; `30min`, `2h` and `1h30min` are time. A bare number is refused, since it could mean either. */
        fun parse(text: String): Price? {
            val trimmed = text.trim()
            if (trimmed.startsWith('$')) return Cents.parse(trimmed)?.let(Money::of)
            val match = TIME.matchEntire(trimmed)?.takeIf { it.value.isNotBlank() } ?: return null
            val (hours, minutes) = match.destructured
            return try {
                Time.of(Math.addExact(Math.multiplyExact(hours.ifEmpty { "0" }.toLong(), 60L), minutes.ifEmpty { "0" }.toLong()))
            } catch (e: ArithmeticException) {
                null
            } catch (e: NumberFormatException) {
                null
            }
        }
    }
}

/** A treat's picture: one character as it's drawn, such as 🍰 or 👩‍🍳, which is several code points. */
@JvmInline
value class Emoji private constructor(val text: String) {
    override fun toString(): String = text

    companion object {
        /** Null unless [text] is exactly one visible character. */
        fun of(text: String): Emoji? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            val characters = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(trimmed) }
            characters.first()
            return if (characters.next() == trimmed.length) Emoji(trimmed) else null
        }
    }
}

@ConsistentCopyVisibility
data class Treat private constructor(val name: String, val price: Price, val emoji: Emoji?) {
    companion object {
        /** Null for a blank name. */
        fun of(name: String, price: Price, emoji: Emoji? = null): Treat? =
            singleLine(name).takeIf { it.isNotEmpty() }?.let { Treat(it, price, emoji) }
    }
}

/** A `treats.csv`: one `treat,price` per line, the price being like `$12.50` or `30min`, then an optional emoji. */
object TreatsCsv : CsvSchema<Treat>() {
    override val fileName = "treats.csv"
    override val headerComment = "# treat,price,emoji (\$12.50 is money, 30min or 1h30min is time; the emoji can be left off)"

    override fun isHeader(fields: List<String>) = fields.getOrNull(1).equals("price", ignoreCase = true)

    override fun parse(fields: List<String>): Parsed<Treat> {
        if (fields.size !in 2..3) return Parsed.Invalid("Has ${fields.size} fields instead of treat,price,emoji")
        val price = Price.parse(fields[1]) ?: return Parsed.Invalid("\"${fields[1]}\" isn't a price like \$12.50 or 30min")
        val emoji = when (val parsed = parseEmojiField(fields.getOrNull(2))) {
            is Parsed.Valid -> parsed.value
            is Parsed.Invalid -> return parsed
        }
        val treat = Treat.of(fields[0], price, emoji) ?: return Parsed.Invalid("Has no name")
        return Parsed.Valid(treat)
    }

    // A treat without an emoji is written without the third field, as it would be typed.
    override fun fields(value: Treat) = listOfNotNull(value.name, value.price.toString(), value.emoji?.text)
}

/** A missing or blank field is no emoji. */
private fun parseEmojiField(text: String?): Parsed<Emoji?> = when {
    text.isNullOrBlank() -> Parsed.Valid(null)
    else -> Emoji.of(text)?.let { Parsed.Valid(it) } ?: Parsed.Invalid("\"$text\" isn't a single emoji")
}

/** A treat that was bought, with the frogpoints it cost then, since prices and rates can change. */
@ConsistentCopyVisibility
data class Purchase private constructor(val date: LocalDate, val treat: Treat, val frogpoints: Long) {
    companion object {
        /** Bought at the treat's price now. */
        fun of(date: LocalDate, treat: Treat): Purchase = Purchase(date, treat, treat.price.frogpoints)

        /** Null unless [frogpoints] is positive, as every price is. */
        fun of(date: LocalDate, treat: Treat, frogpoints: Long): Purchase? =
            if (frogpoints > 0) Purchase(date, treat, frogpoints) else null
    }
}

/** A `treat_log.csv`: every treat bought, oldest first, as `date,treat,price,frogpoints` and an optional emoji. */
object TreatLogCsv : CsvSchema<Purchase>() {
    override val fileName = "treat_log.csv"
    override val headerComment = "# date,treat,price,frogpoints,emoji (every treat bought)"

    override fun isHeader(fields: List<String>) = fields.getOrNull(0).equals("date", ignoreCase = true)

    override fun parse(fields: List<String>): Parsed<Purchase> {
        if (fields.size !in 4..5) return Parsed.Invalid("Has ${fields.size} fields instead of date,treat,price,frogpoints,emoji")
        val date = try {
            LocalDate.parse(fields[0])
        } catch (e: DateTimeParseException) {
            return Parsed.Invalid("\"${fields[0]}\" isn't a yyyy-mm-dd date")
        }
        val price = Price.parse(fields[2]) ?: return Parsed.Invalid("\"${fields[2]}\" isn't a price like \$12.50 or 30min")
        val emoji = when (val parsed = parseEmojiField(fields.getOrNull(4))) {
            is Parsed.Valid -> parsed.value
            is Parsed.Invalid -> return parsed
        }
        val treat = Treat.of(fields[1], price, emoji) ?: return Parsed.Invalid("Has no name")
        val purchase = fields[3].toLongOrNull()?.let { Purchase.of(date, treat, it) }
            ?: return Parsed.Invalid("\"${fields[3]}\" isn't a positive number of frogpoints")
        return Parsed.Valid(purchase)
    }

    override fun fields(value: Purchase) = listOfNotNull(
        value.date.toString(), value.treat.name, value.treat.price.toString(), value.frogpoints.toString(), value.treat.emoji?.text,
    )
}
