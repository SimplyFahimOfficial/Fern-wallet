package com.fernwallet.wallet.ui.theme.modal

import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.ui.logo.BankCatalog
import com.fernwallet.ui.logo.LogoCategory
import com.fernwallet.ui.logo.LogoSpec
import com.fernwallet.ui.logo.Logos
import java.util.Locale

/** What the icon and logo picker can hand back. Only the account editor offers more than an [Icon]. */
sealed interface PickerSelection {
    /** An icon of the picker (a stored icon ID). */
    @Suppress("DataClassTypedIDs") // the ID is the name a category or account stores
    data class Icon(val id: String) : PickerSelection

    /** A built-in logo of the registry (an account's `logoKey`). */
    data class Logo(val key: String) : PickerSelection

    /** The account name's initials on its colour. */
    data object Initials : PickerSelection

    /** An image the user picked, as the app-private file it was imported to. */
    data class CustomImage(val path: String) : PickerSelection
}

/**
 * What the account editor offers beyond icons: the logos, the initials and a custom image. The editor owns the image
 * (it imports it with the existing account media store and deletes the ones not kept), the picker only shows it.
 */
class LogoOptions(
    val accountName: String,
    /** The image imported for this account, saved or not yet; null when there is none. */
    val customImagePath: String?,
    /** What is selected again when the custom image is removed. */
    val fallback: PickerSelection?,
    /** Opens the system Photo Picker; null where there is none (previews). */
    val onPickImage: (() -> Unit)?,
    val onRemoveImage: () -> Unit,
    /** Opens the one-time import from a website; null where it isn't offered (previews, no image store). */
    val onImportUrl: (() -> Unit)? = null,
)

/** The picker's selection for an account that has [icon] and [appearance]; a logo or image wins over the icon. */
fun pickerSelectionOf(icon: String?, appearance: AccountAppearance): PickerSelection? = when {
    appearance.customLogoPath != null -> PickerSelection.CustomImage(appearance.customLogoPath!!)
    appearance.logoKey == Logos.InitialsKey -> PickerSelection.Initials
    Logos.find(appearance.logoKey) != null -> PickerSelection.Logo(appearance.logoKey!!)
    else -> icon?.let { PickerSelection.Icon(it) }
}

/** The appearance after [selection] was chosen: an icon, a logo, the initials or an image replace one another. */
fun AccountAppearance.with(selection: PickerSelection): AccountAppearance = when (selection) {
    is PickerSelection.Icon -> copy(logoKey = null, customLogoPath = null)
    is PickerSelection.Logo -> copy(logoKey = selection.key, customLogoPath = null)
    PickerSelection.Initials -> copy(logoKey = Logos.InitialsKey, customLogoPath = null)
    is PickerSelection.CustomImage -> copy(customLogoPath = selection.path)
}

/** An entry of the picker that is a logo, not an icon: its ID is this prefix and the registry key. */
const val LogoEntryPrefix = "logo_"

private val BANKING = categoryIndex("Banking & Payments")
private val SAVINGS = categoryIndex("Savings & Investments")
private val CRYPTO = categoryIndex("Cryptocurrency")

private fun categoryIndex(title: String): Int = ICON_CATEGORIES.indexOfFirst { it.title == title }

/**
 * The registry's logos as picker entries, in the picker's categories. The generic logos (a wallet, a bank, a card ...)
 * are not offered again: the picker has those icons already. Their keys still resolve for the accounts that use one.
 * The worldwide banks and financial services are searchable by name, abbreviation, alias and country, but not listed
 * in the category ([isSearchOnly]): there are too many to browse as icons.
 */
val LOGO_ENTRIES: List<IconEntry> by lazy {
    Logos.all.filter { it.category != LogoCategory.Generic }.map { spec ->
        IconEntry(
            id = LogoEntryPrefix + spec.id,
            category = when {
                spec.id == "bitcoin" || spec.id == "ethereum" -> CRYPTO
                spec.category == LogoCategory.Investing -> SAVINGS
                else -> BANKING
            },
            label = spec.name,
            names = normalizeSearch("${spec.name} ${spec.id}"),
            aliases = normalizeSearch("logo ${spec.aliases.joinToString(" ")} ${spec.countryNames()}"),
        )
    }
}

/** The registry key of a logo entry, or null for an icon. */
fun IconEntry.logoKey(): String? = if (id.startsWith(LogoEntryPrefix)) id.removePrefix(LogoEntryPrefix) else null

// The country in English and in the device's language, so "india" and "indien" both find an Indian bank.
private fun LogoSpec.countryNames(): String =
    country?.let {
        listOf(BankCatalog.countryName(it, Locale.ENGLISH), BankCatalog.countryName(it)).distinct().joinToString(" ")
    }
        .orEmpty()

/** A worldwide bank: found by search, not shown when browsing a category. */
fun IconEntry.isSearchOnly(): Boolean = logoKey()?.let { it in BankCatalog.worldwideIds } == true
