package com.fernwallet.releases

import androidx.compose.runtime.Immutable

/** One line of the bundled CHANGELOG.md, as the Releases screen draws it. */
@Immutable
sealed interface ChangelogLine {
    val text: String

    data class Heading(val level: Int, override val text: String) : ChangelogLine
    data class Bullet(override val text: String) : ChangelogLine
    data class Paragraph(override val text: String) : ChangelogLine
}

private val link = Regex("""\[([^\]]+)]\([^)]*\)""")

/**
 * Reads the small Markdown subset CHANGELOG.md uses: `#` headings, `-` bullets whose text may wrap
 * onto indented lines, and paragraphs. Links keep their text; emphasis and code marks are dropped.
 */
fun parseChangelog(markdown: String): List<ChangelogLine> {
    val lines = mutableListOf<ChangelogLine>()
    for (raw in markdown.lines()) {
        val line = raw.trim()
        val previous = lines.lastOrNull()
        when {
            line.isEmpty() -> lines += ChangelogLine.Paragraph("") // ends a bullet or paragraph
            line.startsWith("#") -> {
                val level = line.takeWhile { it == '#' }.length
                lines += ChangelogLine.Heading(level, clean(line.trimStart('#')))
            }
            line.startsWith("- ") -> lines += ChangelogLine.Bullet(clean(line.removePrefix("- ")))
            previous is ChangelogLine.Bullet ->
                lines[lines.lastIndex] = previous.copy(text = previous.text + " " + clean(line))
            previous is ChangelogLine.Paragraph && previous.text.isNotEmpty() ->
                lines[lines.lastIndex] = previous.copy(text = previous.text + " " + clean(line))
            else -> lines += ChangelogLine.Paragraph(clean(line))
        }
    }
    return lines.filterNot { it is ChangelogLine.Paragraph && it.text.isEmpty() }
}

private fun clean(text: String): String =
    link.replace(text) { it.groupValues[1] }.replace("**", "").replace("`", "").trim()
