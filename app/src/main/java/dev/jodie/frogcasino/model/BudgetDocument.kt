package dev.jodie.frogcasino.model

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException

private val DOLLAR_SIGN = Regex("^([+-]?)\\$")

/** A whole number of cents, so a fraction of a cent can't be represented. */
@JvmInline
value class Cents(val value: Long) {
    val isPositive: Boolean get() = value > 0

    val absolute: Cents get() = if (value < 0) -this else this

    operator fun unaryMinus(): Cents = Cents(Math.negateExact(value))

    fun toBigDecimal(): BigDecimal = BigDecimal.valueOf(value, 2)

    /** As written in the file, such as `-12.50`. */
    override fun toString(): String = toBigDecimal().toPlainString()

    companion object {
        /** Accepts `12`, `-12.5`, `$12.50` and `-$12.50`. Null for anything else, or for a fraction of a cent. */
        fun parse(text: String): Cents? = try {
            val number = text.trim().replaceFirst(DOLLAR_SIGN, "$1")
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

@ConsistentCopyVisibility
data class BudgetEntry private constructor(
    val date: LocalDate,
    val description: String,
    /** Negative for money spent. */
    val amount: Cents,
    val category: Category?,
) {
    override fun toString(): String = BudgetCsv.format(this)

    companion object {
        fun of(date: LocalDate, description: String, amount: Cents, category: Category?) =
            BudgetEntry(date, singleLine(description), amount, category)
    }
}

/** A `budget.csv`: one `description,amount,date[,category]` entry per line, with dates as `yyyy-mm-dd`. */
object BudgetCsv : CsvSchema<BudgetEntry>() {
    override val fileName = "budget.csv"
    override val headerComment = "# description,amount,date,category"

    // Recognised by its date column, whatever the description column is called.
    override fun isHeader(fields: List<String>) = fields.getOrNull(2).equals("date", ignoreCase = true)

    override fun parse(fields: List<String>): Parsed<BudgetEntry> {
        if (fields.size !in 3..4) return Parsed.Invalid("Has ${fields.size} fields instead of description,amount,date[,category]")
        val amount = Cents.parse(fields[1]) ?: return Parsed.Invalid("\"${fields[1]}\" isn't a dollar amount")
        val date = try {
            LocalDate.parse(fields[2])
        } catch (e: DateTimeParseException) {
            return Parsed.Invalid("\"${fields[2]}\" isn't a yyyy-mm-dd date")
        }
        return Parsed.Valid(BudgetEntry.of(date, fields[0], amount, Category.of(fields.getOrNull(3))))
    }

    override fun fields(value: BudgetEntry) =
        listOfNotNull(value.description, value.amount.toString(), value.date.toString(), value.category?.name)
}

typealias BudgetDocument = CsvDocument<BudgetEntry>

val BudgetDocument.categories: List<Category>
    get() = entries.mapNotNull { it.value.item.category }.distinct().sortedBy { it.name.lowercase() }

/** A BigDecimal, so no number of entries can overflow it. */
val BudgetDocument.balance: BigDecimal
    get() = entries.fold(BigDecimal.ZERO) { sum, line -> sum + line.value.item.amount.toBigDecimal() }
