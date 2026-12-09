package net.kaki87.swile

import kotlin.math.abs

/** Help text shown under the search field. */
const val SEARCH_SYNTAX = "Words match the label, \"quoted phrases\" match exactly, -term excludes.\n" +
    "before:2025-01-31  after:2025-01-01  during:2025-01 (or 2025, 2025-01-15)\n" +
    "amount:12.5  over:10  under:50 (absolute value)\n" +
    "has:wallet  is:credit (money received)"

class SearchQuery internal constructor(private val predicates: List<(OperationItem) -> Boolean>) {
    fun matches(op: OperationItem) = predicates.all { it(op) }
}

private data class Token(val text: String, val quoted: Boolean)

/** Splits on spaces, keeping "quoted text" together, so `from:"a b"` stays one token. */
private fun tokenize(input: String): List<Token> {
    val tokens = mutableListOf<Token>()
    val cur = StringBuilder()
    var inQuote = false
    var quoted = false
    fun flush() {
        if (cur.isNotEmpty() || quoted) tokens.add(Token(cur.toString(), quoted))
        cur.clear()
        quoted = false
    }
    for (c in input) {
        when {
            c == '"' -> {
                if (!inQuote && (cur.isEmpty() || cur.toString() == "-")) quoted = true
                inQuote = !inQuote
            }
            c.isWhitespace() && !inQuote -> flush()
            else -> cur.append(c)
        }
    }
    flush()
    return tokens
}

private val FULL_DATE = Regex("""\d{4}-\d{2}-\d{2}""")
private val PARTIAL_DATE = Regex("""\d{4}(-\d{2}(-\d{2})?)?""")

/** Parses Discord-style search text. Returns a failure carrying a readable message for an invalid operator value. */
fun parseSearch(input: String): Result<SearchQuery> {
    val predicates = mutableListOf<(OperationItem) -> Boolean>()
    for (token in tokenize(input)) {
        var text = token.text
        val negated = text.startsWith("-") && text.length > 1
        if (negated) text = text.substring(1)
        val sep = text.indexOf(':')
        val key = if (token.quoted || sep <= 0) null else text.substring(0, sep).lowercase()
        val value = if (key == null) text else text.substring(sep + 1)

        val predicate: (OperationItem) -> Boolean = when (key) {
            "before" -> {
                if (!FULL_DATE.matches(value)) return fail("before: needs a date like 2025-01-31")
                pred { it.date.take(10) < value }
            }
            "after" -> {
                if (!FULL_DATE.matches(value)) return fail("after: needs a date like 2025-01-31")
                pred { it.date.take(10) > value }
            }
            "during" -> {
                if (!PARTIAL_DATE.matches(value)) return fail("during: needs 2025, 2025-01 or 2025-01-31")
                pred { it.date.startsWith(value) }
            }
            "amount", "over", "under" -> {
                val n = value.replace(',', '.').toDoubleOrNull() ?: return fail("$key: needs a number like 12.5")
                when (key) {
                    "over" -> pred { abs(it.amount) > abs(n) }
                    "under" -> pred { abs(it.amount) < abs(n) }
                    else -> pred { abs(abs(it.amount) - abs(n)) < 0.005 }
                }
            }
            "has" -> when (value.lowercase()) {
                "wallet" -> pred { (it.walletAmount ?: 0.0) != 0.0 }
                else -> return fail("has: needs wallet")
            }
            "is" -> when (value.lowercase()) {
                "credit" -> pred { it.amount > 0.0 }
                else -> return fail("is: needs credit")
            }
            else -> pred { it.label.contains(text, ignoreCase = true) }
        }
        predicates.add(if (negated) pred { !predicate(it) } else predicate)
    }
    return Result.success(SearchQuery(predicates))
}

private fun pred(f: (OperationItem) -> Boolean) = f

private fun fail(message: String) = Result.failure<SearchQuery>(IllegalArgumentException(message))
