package dev.jodie.frogcasino.model

import org.apache.commons.csv.CSVFormat
import java.io.IOException
import java.io.UncheckedIOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException

private val FORMAT: CSVFormat = CSVFormat.DEFAULT.builder().setTrim(true).get()

/** A whole number of cents, so a fraction of a cent can't be represented. */
@JvmInline
value class Cents(val value: Long) {
    val isPositive: Boolean get() = value > 0

    operator fun unaryMinus(): Cents = Cents(Math.negateExact(value))

    fun toBigDecimal(): BigDecimal = BigDecimal.valueOf(value, 2)

    /** As written in the file, such as `-12.50`. */
    override fun toString(): String = toBigDecimal().toPlainString()

    companion object {
        /** Accepts `12`, `-12.5`, `$12.50` and `-$12.50`. Null for anything else, or for a fraction of a cent. */
        fun parse(text: String): Cents? = try {
            val number = text.trim().replaceFirst(Regex("^([+-]?)\\$"), "$1")
            Cents(BigDecimal(number).movePointRight(2).longValueExact())
        } catch (e: NumberFormatException) {
            null
        } catch (e: ArithmeticException) {
            null
        }
    }
}

/** Blank text means no category, so a category is never blank. */
@JvmInline
value class Category private constructor(val name: String) {
    override fun toString(): String = name

    companion object {
        fun of(text: String?): Category? = text?.let(::singleLine)?.takeIf { it.isNotEmpty() }?.let(::Category)
    }
}

/** Fields are single-line and trimmed, since a line break would split the entry across lines and surrounding space is trimmed away when read. */
private fun singleLine(text: String): String = text.replace(Regex("\\s*[\\r\\n]+\\s*"), " ").trim()

class BudgetEntry private constructor(
    val date: LocalDate,
    val description: String,
    /** Negative for money spent. */
    val amount: Cents,
    val category: Category?,
) {
    override fun equals(other: Any?): Boolean = other is BudgetEntry &&
            date == other.date && description == other.description && amount == other.amount && category == other.category

    override fun hashCode(): Int = listOf(date, description, amount, category).hashCode()

    override fun toString(): String = toCsv()

    /** Always starts with the date's digit, so it can't be mistaken for a comment. */
    fun toCsv(): String = if (category == null) {
        FORMAT.format(date.toString(), description, amount.toString())
    } else {
        FORMAT.format(date.toString(), description, amount.toString(), category.name)
    }

    companion object {
        fun of(date: LocalDate, description: String, amount: Cents, category: Category?) =
            BudgetEntry(date, singleLine(description), amount, category)
    }
}

/** One line of the file. Only [Entry] lines count; the rest are kept exactly as they are. */
sealed interface BudgetLine {
    val raw: String

    data class Entry(val entry: BudgetEntry, override val raw: String) : BudgetLine

    /** A comment, a blank line or a header row. */
    data class Ignored(override val raw: String) : BudgetLine

    /** Shown as a problem, and never rewritten, so nothing in it is lost. */
    data class Invalid(override val raw: String, val reason: String) : BudgetLine
}

/**
 * A `budget.csv`: one `date,description,amount[,category]` entry per line, with dates as
 * `yyyy-mm-dd`. Lines starting with `#` are comments.
 *
 * Commons CSV parses each line, but the file is split into lines here rather than handed to it
 * whole: it drops comments and blank lines, and every line has to be kept exactly as written so
 * that adding or removing an entry leaves the rest of the file untouched. An entry therefore
 * can't span lines, which [BudgetEntry] ensures for the ones the app writes.
 */
data class BudgetDocument(val lines: List<BudgetLine>, private val lineSeparator: String = "\n") {

    val entries: List<BudgetLine.Entry> get() = lines.filterIsInstance<BudgetLine.Entry>()

    /** Each problem line with its 1-based line number. */
    val problems: List<Pair<Int, BudgetLine.Invalid>>
        get() = lines.withIndex().mapNotNull { (index, line) -> (line as? BudgetLine.Invalid)?.let { index + 1 to it } }

    val categories: List<Category>
        get() = entries.mapNotNull { it.entry.category }.distinct().sortedBy { it.name.lowercase() }

    /** A BigDecimal, so no number of entries can overflow it. */
    val balance: BigDecimal get() = entries.fold(BigDecimal.ZERO) { sum, line -> sum + line.entry.amount.toBigDecimal() }

    fun serialize(): String = if (lines.isEmpty()) "" else lines.joinToString(lineSeparator, postfix = lineSeparator) { it.raw }

    fun add(entry: BudgetEntry): BudgetDocument {
        val start = if (lines.isEmpty()) listOf(BudgetLine.Ignored(HEADER_COMMENT)) else lines
        return copy(lines = start + BudgetLine.Entry(entry, entry.toCsv()))
    }

    /** Where [line] is now: at [expectedIndex] unless the file changed, or null if it is gone. */
    fun indexOf(line: BudgetLine, expectedIndex: Int): Int? =
        if (lines.getOrNull(expectedIndex) == line) expectedIndex else lines.indexOf(line).takeIf { it >= 0 }

    fun removeAt(index: Int): BudgetDocument = copy(lines = lines.toMutableList().apply { removeAt(index) })

    fun insert(index: Int, line: BudgetLine): BudgetDocument =
        copy(lines = lines.toMutableList().apply { add(index.coerceIn(0, size), line) })

    companion object {
        const val FILE_NAME = "budget.csv"
        const val HEADER_COMMENT = "# date,description,amount,category"

        fun parse(text: String): BudgetDocument {
            val separator = if ("\r\n" in text) "\r\n" else "\n"
            val body = text.removeSuffix(separator)
            val lines = if (body.isEmpty()) emptyList() else body.split(Regex("\r?\n")).map(::parseLine)
            return BudgetDocument(lines, separator)
        }

        fun parseLine(raw: String): BudgetLine {
            if (raw.isBlank() || raw.trimStart().startsWith('#')) return BudgetLine.Ignored(raw)
            val fields = try {
                FORMAT.parse(raw.reader()).use { it.records.single().values().toList() }
            } catch (e: IOException) {
                return BudgetLine.Invalid(raw, "Isn't valid CSV")
            } catch (e: UncheckedIOException) {
                return BudgetLine.Invalid(raw, "Isn't valid CSV")
            }
            if (fields.first().equals("date", ignoreCase = true)) return BudgetLine.Ignored(raw)
            if (fields.size !in 3..4) return BudgetLine.Invalid(raw, "Has ${fields.size} fields instead of date,description,amount[,category]")
            val date = try {
                LocalDate.parse(fields[0])
            } catch (e: DateTimeParseException) {
                return BudgetLine.Invalid(raw, "\"${fields[0]}\" isn't a yyyy-mm-dd date")
            }
            val amount = Cents.parse(fields[2]) ?: return BudgetLine.Invalid(raw, "\"${fields[2]}\" isn't a dollar amount")
            return BudgetLine.Entry(BudgetEntry.of(date, fields[1], amount, Category.of(fields.getOrNull(3))), raw)
        }
    }
}
