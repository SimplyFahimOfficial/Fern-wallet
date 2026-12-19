package com.fernwallet.releases

import io.kotest.matchers.shouldBe
import org.junit.Test
import java.io.File

class ChangelogTest {
    @Test
    fun `headings, wrapped bullets, paragraphs and inline marks`() {
        val markdown = """
            # Changelog

            Notes are on the [Releases page](https://example.org). This file sums up.

            ## Unreleased
            ### Offline
            - **Fern is offline.** It never
              connects to the internet; `INTERNET` is gone.
            - Second
        """.trimIndent()

        parseChangelog(markdown) shouldBe listOf(
            ChangelogLine.Heading(1, "Changelog"),
            ChangelogLine.Paragraph("Notes are on the Releases page. This file sums up."),
            ChangelogLine.Heading(2, "Unreleased"),
            ChangelogLine.Heading(3, "Offline"),
            ChangelogLine.Bullet("Fern is offline. It never connects to the internet; INTERNET is gone."),
            ChangelogLine.Bullet("Second"),
        )
    }

    // The file the screen bundles (see build.gradle.kts).
    @Test
    fun `the bundled changelog parses without leftover markup`() {
        val lines = parseChangelog(File("../../CHANGELOG.md").readText())
        lines.first() shouldBe ChangelogLine.Heading(1, "Changelog")
        lines.any { it is ChangelogLine.Bullet } shouldBe true
        lines.none { it.text.contains("**") || it.text.contains("](") } shouldBe true
    }
}
