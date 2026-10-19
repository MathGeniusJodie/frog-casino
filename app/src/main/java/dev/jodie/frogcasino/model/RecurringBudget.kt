package dev.jodie.frogcasino.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.SortedMap
import java.util.TreeMap

/** A month is the Gregorian average, so the countdown runs at the same speed all year. */
private val MONTH_NANOS: BigDecimal = BigDecimal.valueOf(ChronoUnit.MONTHS.duration.toNanos())

/** `budget.conf` as read, where null [text] means there is no such file, which is the same as having no recurring expenses. */
data class RecurringFile(val text: String?) {
    val budget: RecurringBudget by lazy { RecurringBudget.parse(text.orEmpty()) }

    /** What the editor starts with: the file, or [RecurringBudget.TEMPLATE] until there is one. */
    val editableText: String get() = text ?: RecurringBudget.TEMPLATE
}

/** A line of `budget.conf` that was skipped. [line] counts from 1. */
data class ConfProblem(val line: Int, val raw: String, val reason: String)

/** The monthly expenses that apply from one `[date]` header until the next. */
data class RecurringExpenses(val expenses: Map<String, Cents>) {
    /** Negative expenses are income, so this can be negative too. */
    val monthly: BigDecimal by lazy { expenses.values.fold(BigDecimal.ZERO) { sum, cents -> sum + cents.toBigDecimal() } }
}

/**
 * A `budget.conf`: monthly expenses, like `Rent = 700`, under `[yyyy-mm-dd]` headers. From each
 * header's date until the next header's, money is spent continuously at that section's monthly
 * rate. Lines starting with `#` or `;` are comments.
 *
 * Parsed here rather than with an INI library: they forget line numbers, which the problems need,
 * and quietly merge or override repeated headers and keys, which here are mistakes worth showing.
 */
data class RecurringBudget(val periods: SortedMap<LocalDate, RecurringExpenses>, val problems: List<ConfProblem>) {

    /** Everything spent from the first header's date until [now], in dollars. */
    fun spentBy(now: Instant, zone: ZoneId): BigDecimal {
        val starts = periods.entries.toList()
        return starts.withIndex().fold(BigDecimal.ZERO) { total, (i, period) ->
            val from = period.key.atStartOfDay(zone).toInstant()
            val next = starts.getOrNull(i + 1)?.key?.atStartOfDay(zone)?.toInstant()
            val until = if (next != null && next < now) next else now
            if (until <= from) {
                total
            } else {
                val nanos = BigDecimal.valueOf(Duration.between(from, until).toNanos())
                total + (period.value.monthly * nanos).divide(MONTH_NANOS, 10, RoundingMode.HALF_EVEN)
            }
        }
    }

    /** The section in effect on [today], or null before the first one starts. */
    fun current(today: LocalDate): RecurringExpenses? = periods.headMap(today.plusDays(1)).values.lastOrNull()

    companion object {
        const val FILE_NAME = "budget.conf"

        /** All comments, so saving it unchanged starts no countdown. Lines are short to fit the editor on a phone. */
        val TEMPLATE = """
            # Monthly expenses, taken off
            # the balance continuously.
            #
            # Each [yyyy-mm-dd] section
            # counts down from its date
            # until the next section's.
            # List every expense in each.
            # Negative amounts are income.
            #
            # Remove the # to use these:
            #
            # [2026-10-01]
            # Rent = 700
            # Phone = 50
            #
            # [2027-01-01]
            # Rent = 750
            # Phone = 50
            """.trimIndent() + "\n"

        private val HEADER = Regex("^\\[(.*)]$")

        /** Where a line is while parsing. */
        private sealed interface Section {
            data object BeforeFirstHeader : Section

            /** Under a header that was skipped, so its lines are too. */
            data object Skipped : Section

            data class Open(val expenses: MutableMap<String, Cents>) : Section
        }

        fun parse(text: String): RecurringBudget {
            val periods = TreeMap<LocalDate, MutableMap<String, Cents>>()
            val problems = mutableListOf<ConfProblem>()
            var section: Section = Section.BeforeFirstHeader

            text.lines().forEachIndexed { index, raw ->
                fun problem(reason: String) = problems.add(ConfProblem(index + 1, raw, reason))
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith('#') || line.startsWith(';')) return@forEachIndexed

                val header = HEADER.matchEntire(line)
                if (header != null) {
                    val dateText = header.groupValues[1].trim()
                    val date = try {
                        LocalDate.parse(dateText)
                    } catch (e: DateTimeParseException) {
                        null
                    }
                    section = when {
                        date == null -> Section.Skipped.also { problem("\"$dateText\" isn't a yyyy-mm-dd date, so this section is skipped") }
                        date in periods -> Section.Skipped.also { problem("[$date] is already a header above, so this section is skipped") }
                        else -> Section.Open(mutableMapOf<String, Cents>().also { periods[date] = it })
                    }
                    return@forEachIndexed
                }

                val current = when (val open = section) {
                    Section.BeforeFirstHeader -> {
                        problem("Isn't under a [yyyy-mm-dd] header")
                        return@forEachIndexed
                    }
                    // Its header already says so.
                    Section.Skipped -> return@forEachIndexed
                    is Section.Open -> open.expenses
                }
                val name = line.substringBefore('=', missingDelimiterValue = "").trim()
                val amountText = line.substringAfter('=', missingDelimiterValue = "").trim()
                when {
                    '=' !in line -> problem("Isn't an \"expense = amount\" line")
                    name.isEmpty() -> problem("Has no expense name before the =")
                    name in current -> problem("$name is already listed in this section")
                    else -> when (val amount = Cents.parse(amountText)) {
                        null -> problem("\"$amountText\" isn't a dollar amount")
                        else -> current[name] = amount
                    }
                }
            }
            return RecurringBudget(TreeMap(periods.mapValues { RecurringExpenses(it.value) }), problems)
        }
    }
}
