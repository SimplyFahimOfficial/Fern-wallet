package com.fernwallet.wallet.ui.theme.modal

import java.text.Normalizer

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
class IconIndex(entries: List<IconEntry>, categories: List<IconCategory>) {
    private class Row(
        val entry: IconEntry,
        val label: String,
        val names: List<String>,
        val aliases: List<String>,
        val category: List<String>,
    )

    private val rows = entries.map { entry ->
        Row(
            entry = entry,
            label = normalizeSearch(entry.label),
            names = entry.names.split(' '),
            aliases = entry.aliases.split(' ').filter { it.isNotEmpty() },
            category = categories[entry.category].terms.split(' '),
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
            row.label == query -> WHOLE_LABEL_BONUS
            row.label.startsWith(query) -> LABEL_PREFIX_BONUS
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

/** The same normalization the generator applies: lower case, no accents, words separated by one space. */
fun normalizeSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(NON_ASCII, "") // accents are combining marks after NFKD; the generator drops them too
        .lowercase()
        .replace(NON_WORD, " ")
        .trim()
        .replace(SPACES, " ")

private val NON_ASCII = Regex("[^\\x00-\\x7F]")
private val NON_WORD = Regex("[^a-z0-9]+")
private val SPACES = Regex(" +")

/** The catalogue's index, built on first use. */
val ICON_INDEX: IconIndex by lazy { IconIndex(ICON_CATALOG, ICON_CATEGORIES) }

/** What back does while the search bar is open: the keyboard first, the search bar next. */
enum class SearchBackStep { HideKeyboard, Collapse }

fun searchBackStep(keyboardVisible: Boolean): SearchBackStep =
    if (keyboardVisible) SearchBackStep.HideKeyboard else SearchBackStep.Collapse
