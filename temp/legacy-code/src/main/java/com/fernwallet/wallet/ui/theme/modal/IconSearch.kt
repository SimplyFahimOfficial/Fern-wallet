package com.fernwallet.wallet.ui.theme.modal

import java.text.Normalizer
import java.util.Locale

/**
 * Offline search over the icon picker's catalogue ([ICON_CATALOG]).
 *
 * Everything a query is compared with is normalized when the catalogue is generated (lower case, no accents), so
 * a search only splits the query and compares words. A word of the query has to match a word of the icon's name
 * (label, file name, words of the stored ID), of its aliases (synonyms, brand and coin names, tags) or of its
 * category; every word of the query has to match something. An exact word ranks above a prefix, a prefix above a
 * partial match, a name above an alias and an alias above the category, so "car" finds the car before the car wash,
 * and "food" finds the food icons before everything the Food & Groceries category adds.
 */
class IconIndex(
    entries: List<IconEntry>,
    categories: List<IconCategory>,
    /** The icon's name in the user's language, where the app has one (see [localizedIconIndex]). */
    localizedName: (IconEntry) -> String? = { null },
    /** What the user's language calls a category, where the app has words for it. */
    localizedCategory: (Int) -> String? = { null },
) {
    private class Row(
        val entry: IconEntry,
        val label: String,
        val names: List<String>,
        val aliases: List<String>,
        val category: List<String>,
        val localizedLabel: String,
    )

    private val categoryWords = categories.indices.map { index ->
        words(categories[index].terms + " " + normalizeSearch(localizedCategory(index).orEmpty()))
    }

    private val rows = entries.map { entry ->
        val localized = normalizeSearch(localizedName(entry).orEmpty())
        Row(
            entry = entry,
            label = normalizeSearch(entry.label),
            names = words(entry.names + " " + localized),
            aliases = words(entry.aliases),
            category = categoryWords[entry.category],
            localizedLabel = localized,
        )
    }

    /** The icons matching [query], best first; nothing for a blank query (the picker then shows its categories). */
    fun search(query: String): List<IconEntry> {
        val normalized = normalizeSearch(query)
        if (normalized.isEmpty()) return emptyList()
        val words = normalized.split(' ')
        val scored = ArrayList<Pair<Int, Row>>()
        for (row in rows) {
            val score = score(row, words, normalized)
            if (score > 0) scored += score to row
        }
        // sortedByDescending is stable: equal scores keep the picker's order.
        return scored.sortedByDescending { it.first }.map { it.second.entry }
    }

    private fun score(row: Row, words: List<String>, query: String): Int {
        var total = 0
        for (word in words) {
            val best = maxOf(
                best(word, row.names, NAME),
                best(word, row.aliases, ALIAS),
                best(word, row.category, CATEGORY),
            )
            if (best == 0) return 0
            total += best
        }
        return total + when {
            row.label == query || row.localizedLabel == query -> WHOLE_LABEL_BONUS
            row.label.startsWith(query) || row.localizedLabel.startsWith(query) -> LABEL_PREFIX_BONUS
            else -> 0
        }
    }

    private fun best(word: String, candidates: List<String>, weights: Weights): Int {
        var best = 0
        for (candidate in candidates) {
            val score = when {
                candidate == word -> weights.exact
                candidate.startsWith(word) -> weights.prefix
                // A partial match inside a word needs three letters: "ar" must not find every "car".
                word.length >= MIN_PARTIAL && candidate.contains(word) -> weights.partial
                else -> 0
            }
            if (score > best) best = score
        }
        return best
    }

    private fun words(text: String): List<String> = text.split(' ').filter { it.isNotEmpty() }

    private class Weights(val exact: Int, val prefix: Int, val partial: Int)

    private companion object {
        val NAME = Weights(exact = 100, prefix = 80, partial = 60)
        val ALIAS = Weights(exact = 70, prefix = 55, partial = 40)
        val CATEGORY = Weights(exact = 30, prefix = 20, partial = 10)
        const val WHOLE_LABEL_BONUS = 50
        const val LABEL_PREFIX_BONUS = 25
        const val MIN_PARTIAL = 3
    }
}

/**
 * The same normalization the generator applies: lower case, no accents on Latin letters, words separated by one space.
 * Other scripts are kept as they are (Cyrillic, Greek, Arabic, Devanagari, Thai, Chinese, Japanese, Korean ...), with
 * their own marks: a Devanagari vowel sign or an Arabic mark is part of the word, a Latin accent is not.
 */
fun normalizeSearch(text: String): String {
    val decomposed = foldLatin(Normalizer.normalize(text, Normalizer.Form.NFKD).lowercase(Locale.ROOT))
    val out = StringBuilder(decomposed.length)
    var afterLatinLetter = false
    var i = 0
    while (i < decomposed.length) {
        val cp = decomposed.codePointAt(i)
        i += Character.charCount(cp)
        val type = Character.getType(cp)
        when {
            // A mark right after a Latin letter is an accent: drop it, so "cafe" finds "café".
            type == Character.NON_SPACING_MARK.toInt() && afterLatinLetter -> Unit
            isMark(type) -> out.appendCodePoint(cp)
            isLetterOrNumber(type) -> {
                out.appendCodePoint(cp)
                afterLatinLetter = Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN
            }
            else -> {
                out.append(' ')
                afterLatinLetter = false
            }
        }
    }
    return Normalizer.normalize(out, Normalizer.Form.NFC).trim().replace(SPACES, " ")
}

private fun isMark(type: Int): Boolean = type == Character.NON_SPACING_MARK.toInt() ||
    type == Character.COMBINING_SPACING_MARK.toInt() ||
    type == Character.ENCLOSING_MARK.toInt()

private fun isLetterOrNumber(type: Int): Boolean = when (type.toByte()) {
    Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
    Character.MODIFIER_LETTER, Character.OTHER_LETTER,
    Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
    else -> false
}

// Latin letters that have no decomposition but are the same letter without the stroke or the ligature.
private val LATIN_FOLDS = mapOf(
    '\u0142' to "l", '\u00f8' to "o", '\u0111' to "d", '\u00f0' to "d", '\u0131' to "i",
    '\u00df' to "ss", '\u00e6' to "ae", '\u0153' to "oe", '\u00fe' to "th",
)

private fun foldLatin(text: String): String =
    if (text.none { it in LATIN_FOLDS }) text else buildString { text.forEach { append(LATIN_FOLDS[it] ?: it) } }

private val SPACES = Regex(" +")

/** The catalogue's index, built on first use. */
val ICON_INDEX: IconIndex by lazy { IconIndex(ICON_CATALOG, ICON_CATEGORIES) }

/** What back does while the search bar is open: the keyboard first, the search bar next. */
enum class SearchBackStep { HideKeyboard, Collapse }

fun searchBackStep(keyboardVisible: Boolean): SearchBackStep =
    if (keyboardVisible) SearchBackStep.HideKeyboard else SearchBackStep.Collapse
