package dev.jodie.frogcasino.model

import org.apache.commons.csv.CSVFormat
import java.io.IOException
import java.io.UncheckedIOException
import java.time.LocalDate
import java.time.format.DateTimeParseException

private val FORMAT: CSVFormat = CSVFormat.DEFAULT.builder().setTrim(true).get()
private val LINE_BREAKS = Regex("\\s*[\\r\\n]+\\s*")

/** A `yyyy-mm-dd` date, or null if [text] isn't one. */
fun parseIsoDate(text: String): LocalDate? = try {
    LocalDate.parse(text)
} catch (e: DateTimeParseException) {
    null
}

/** Fields are single-line and trimmed, since a line break would split the entry across lines and surrounding space is trimmed away when read. */
fun singleLine(text: String): String = text.replace(LINE_BREAKS, " ").trim()

/** One line of a CSV file. Only [Entry] lines count; the rest are kept exactly as they are. */
sealed interface CsvLine<out T> {
    val raw: String

    data class Entry<out T>(val item: T, override val raw: String) : CsvLine<T>

    /** A comment, a blank line or a header row. */
    data class Ignored(override val raw: String) : CsvLine<Nothing>

    /** Shown as a problem, and never rewritten, so nothing in it is lost. */
    data class Invalid(override val raw: String, val reason: String) : CsvLine<Nothing>
}

/** What a line's fields turned out to be. */
sealed interface Parsed<out T> {
    data class Valid<out T>(val value: T) : Parsed<T>
    data class Invalid(val reason: String) : Parsed<Nothing>
}

/**
 * One kind of CSV file, such as `budget.csv`: one entry per line. Lines starting with `#` are
 * comments, and the first line with fields in it may be a header row.
 *
 * Commons CSV parses each line, but the file is split into lines here rather than handed to it
 * whole: it drops comments and blank lines, and every line has to be kept exactly as written so
 * that adding or removing an entry leaves the rest of the file untouched. An entry therefore
 * can't span lines, which [singleLine] ensures for the fields the app writes.
 */
abstract class CsvSchema<T> {
    abstract val fileName: String

    /** The first line of a new file, saying what the columns are. */
    abstract val headerComment: String

    /** Whether [fields], from the first line with fields in it, are column names rather than an entry. */
    protected abstract fun isHeader(fields: List<String>): Boolean

    protected abstract fun parse(fields: List<String>): Parsed<T>

    protected abstract fun fields(value: T): List<String>

    /** A field starting with `#` is quoted by Commons CSV, so the line can't be mistaken for a comment. */
    fun format(value: T): String = FORMAT.format(*fields(value).toTypedArray())

    fun line(value: T): CsvLine.Entry<T> = CsvLine.Entry(value, format(value))

    fun parseLine(raw: String, headerAllowed: Boolean = false): CsvLine<T> {
        if (isCommentOrBlank(raw)) return CsvLine.Ignored(raw)
        val fields = try {
            FORMAT.parse(raw.reader()).use { it.records.single().values().toList() }
        } catch (e: IOException) {
            return CsvLine.Invalid(raw, "Isn't valid CSV")
        } catch (e: UncheckedIOException) {
            return CsvLine.Invalid(raw, "Isn't valid CSV")
        }
        if (headerAllowed && isHeader(fields)) return CsvLine.Ignored(raw)
        return when (val parsed = parse(fields)) {
            is Parsed.Valid -> CsvLine.Entry(parsed.value, raw)
            is Parsed.Invalid -> CsvLine.Invalid(raw, parsed.reason)
        }
    }

    /** The entry [raw] holds, or null if it isn't one. */
    fun parseEntry(raw: String): CsvLine.Entry<T>? = parseLine(raw) as? CsvLine.Entry<T>

    fun parseDocument(text: String): CsvDocument<T> {
        val separator = if ("\r\n" in text) "\r\n" else "\n"
        val body = text.removeSuffix(separator)
        if (body.isEmpty()) return CsvDocument(this, emptyList(), separator)
        // Only the first line with fields in it can be a header row.
        var headerAllowed = true
        val lines = body.lines().map { raw ->
            parseLine(raw, headerAllowed).also { if (!isCommentOrBlank(raw)) headerAllowed = false }
        }
        return CsvDocument(this, lines, separator)
    }

    private fun isCommentOrBlank(raw: String) = raw.isBlank() || raw.trimStart().startsWith('#')
}

data class CsvDocument<T>(
    val schema: CsvSchema<T>,
    val lines: List<CsvLine<T>>,
    private val lineSeparator: String = "\n",
) {
    // Worked out once each, since the document never changes.

    /** Each entry with its index in [lines]. */
    val entries: List<IndexedValue<CsvLine.Entry<T>>> by lazy { indexed() }

    /** Each problem line with its index in [lines]. */
    val problems: List<IndexedValue<CsvLine.Invalid>> by lazy { indexed() }

    private inline fun <reified L : CsvLine<*>> indexed(): List<IndexedValue<L>> =
        lines.withIndex().mapNotNull { (index, line) -> (line as? L)?.let { IndexedValue(index, it) } }

    fun serialize(): String = if (lines.isEmpty()) "" else lines.joinToString(lineSeparator, postfix = lineSeparator) { it.raw }

    fun add(value: T): CsvDocument<T> {
        val start = if (lines.isEmpty()) listOf(CsvLine.Ignored(schema.headerComment)) else lines
        return copy(lines = start + schema.line(value))
    }

    /** Where [line] is now: at [expectedIndex] unless the file changed, or null if it is gone. */
    fun indexOf(line: CsvLine<T>, expectedIndex: Int): Int? =
        if (lines.getOrNull(expectedIndex) == line) expectedIndex else lines.indexOf(line).takeIf { it >= 0 }

    fun replaceAt(index: Int, line: CsvLine<T>): CsvDocument<T> = copy(lines = lines.toMutableList().apply { set(index, line) })

    fun removeAt(index: Int): CsvDocument<T> = copy(lines = lines.toMutableList().apply { removeAt(index) })

    fun insert(index: Int, line: CsvLine<T>): CsvDocument<T> =
        copy(lines = lines.toMutableList().apply { add(index.coerceIn(0, size), line) })
}
