package com.fernwallet.ui.logo

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable

/** The ground of original-colour artwork: white, where logos are drawn to be seen. */
const val OriginalBackdrop = 0xFFFFFFFFL

enum class LogoCategory { Banks, Wallets, Investing, Cards, Global, Generic }

/** What a logo is drawn with. */
@Immutable
sealed interface LogoArt {
    /** A single-colour glyph (vector drawable): a brand mark, or a generic icon on the account's colour. */
    data class Glyph(@DrawableRes val drawable: Int) : LogoArt

    /**
     * The owner's own artwork in its own colours, never tinted, on [backdrop] (white unless the artwork needs another
     * ground). Only for a logo whose owner permits that use: every one has a `licensed` row in
     * `scripts/logos/bank_logo_audit.tsv`, and none is bundled yet (see LOGO_LICENSES.md).
     */
    @Suppress("DataClassDefaultValues") // white is the ground logos are drawn for; a logo that needs another says so
    data class Original(@DrawableRes val drawable: Int, val backdrop: Long = OriginalBackdrop) : LogoArt

    /** The account name's initials on its colour: the picker's own option, never generated for a brand. */
    data object Initials : LogoArt
}

/**
 * One entry of the logo registry.
 * @param brandColor ARGB of the badge, or null to use the account's colour (generic icons).
 */
@Immutable
@Suppress("DataClassTypedIDs", "DataClassDefaultValues") // the id is a stable string key stored in the database
data class LogoSpec(
    val id: String,
    val name: String,
    val aliases: List<String>,
    val category: LogoCategory,
    val art: LogoArt,
    val brandColor: Long?,
    /** ISO 3166 country of a bank or financial service; null for a global network or a generic icon. */
    val country: String? = null,
    val kind: BankKind? = null,
)

object Logos {
    /** Logo key meaning "the account name's initials on the account colour". */
    const val InitialsKey = "initials"

    /** The registry: the brand glyphs and generic icons, then the worldwide banks and financial services. */
    val all: List<LogoSpec> = BrandLogos.map { it.withOrigin() } + GenericLogos + BankCatalog.specs

    private val byId = all.associateBy { it.id }

    fun find(id: String?): LogoSpec? = id?.let(byId::get)
}

/**
 * Up to two characters for a badge: the first letter or digit of the first two words
 * ("Bank of Baroda" -> "BB", "slice" -> "S", "811" -> "8"); "?" when there are none.
 */
fun initialsOf(name: String): String {
    val words = name.split(' ', '-', '_', '.').mapNotNull { word -> word.firstOrNull { it.isLetterOrDigit() } }
    val significant = words.filterIndexed { index, c -> index == 0 || c.isUpperCase() || c.isDigit() }
        .ifEmpty { words }
    return significant.take(2).joinToString("").uppercase().ifEmpty { "?" }
}
