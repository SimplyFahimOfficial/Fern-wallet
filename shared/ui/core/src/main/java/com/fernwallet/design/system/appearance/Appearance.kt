package com.fernwallet.design.system.appearance

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/** What a colour token is used for, in the order the Appearance screen shows them. */
enum class ColorGroup { Surfaces, Text, Accents, Navigation, Money, Progress }

/**
 * Every colour the user can customise. Each one is read by real components (see the KDoc).
 * The enum name is persisted: renaming an entry drops users' saved value for it.
 */
enum class ColorToken(val group: ColorGroup) {
    /** Screen background, bottom bar backdrop. */
    Background(ColorGroup.Surfaces),

    /** Cards and list rows (transactions, header cards, inputs). */
    Card(ColorGroup.Surfaces),

    /** Dialogs, bottom sheets, menus. */
    Elevated(ColorGroup.Surfaces),
    TextPrimary(ColorGroup.Text),
    TextSecondary(ColorGroup.Text),

    /** Borders and dividers. */
    Outline(ColorGroup.Text),

    /** Primary buttons, switches, selection, links. */
    Accent(ColorGroup.Accents),

    /** Secondary Material components (chips, tonal buttons). */
    AccentSecondary(ColorGroup.Accents),
    NavBar(ColorGroup.Navigation),
    NavSelected(ColorGroup.Navigation),
    NavUnselected(ColorGroup.Navigation),
    Fab(ColorGroup.Navigation),
    Income(ColorGroup.Money),
    Expense(ColorGroup.Money),
    Transfer(ColorGroup.Money),

    /** Upcoming and pending payments, warnings. */
    Upcoming(ColorGroup.Money),

    /** Overdue payments, overspending and errors. */
    Overdue(ColorGroup.Money),
    BudgetProgress(ColorGroup.Progress),
    SavingsProgress(ColorGroup.Progress),
}

/**
 * The resolved colours the UI draws with. [overridden] are the tokens whose colour is the user's own, not the
 * preset's (see [expenseInk]).
 */
@Immutable
data class FernPalette(
    val colors: Map<ColorToken, Color>,
    val isLight: Boolean,
    val overridden: Set<ColorToken>,
)

operator fun FernPalette.get(token: ColorToken): Color = colors.getValue(token)

/**
 * The token that colours expense *actions and charts* (add-expense, pay, swipe to delete, the Net worth and trend
 * charts): the user's own Expense colour when they picked one, else the calm text colour these always had. The
 * default red of [ColorToken.Expense] is for the money itself (amounts, badges and totals on the transaction lists
 * and Home), so adding a red there does not recolour every button and chart that mentions expenses.
 */
fun FernPalette.expenseInk(): ColorToken =
    if (ColorToken.Expense in overridden) ColorToken.Expense else ColorToken.TextPrimary

/** Built-in starting points. The name is persisted. */
enum class AppearancePreset { Fern, Ivy, Midnight, Ember, System }

/**
 * The user's appearance choice: a preset plus their own colours on top of it. Light and dark
 * keep separate custom colours because a colour picked for one rarely works on the other.
 */
@Immutable
data class AppearanceSettings(
    val preset: AppearancePreset,
    val lightOverrides: Map<ColorToken, Color>,
    val darkOverrides: Map<ColorToken, Color>,
) {
    companion object {
        val Default = AppearanceSettings(AppearancePreset.Fern, emptyMap(), emptyMap())
    }
}

fun AppearanceSettings.overrides(dark: Boolean): Map<ColorToken, Color> =
    if (dark) darkOverrides else lightOverrides

/** [systemScheme] is the wallpaper scheme; only the System preset reads it (Fern's colours without it). */
fun AppearanceSettings.resolve(dark: Boolean, trueBlack: Boolean, systemScheme: ColorScheme? = null): FernPalette {
    val base = preset.colors(dark).toMutableMap()
    val keepBlack = dark && trueBlack
    if (keepBlack) {
        base[ColorToken.Background] = Color.Black
        base[ColorToken.NavBar] = Color.Black
    }
    val palette = FernPalette(base, isLight = !dark, overridden = emptySet())
    val themed = if (preset == AppearancePreset.System && systemScheme != null) {
        palette.withSystemColors(systemScheme, keepBlack)
    } else {
        palette
    }
    // A stored colour that can't be read on this theme (after the rules were tightened, a theme or a wallpaper
    // changed) is not applied and not deleted: the preset's colour is used, and the setting stays as it is.
    return themed.withReadableOverrides(overrides(dark))
}

/** The stored colours of [overrides] that [this] (a resolved palette) is not showing because they would not read. */
fun FernPalette.ignoredOverrides(overrides: Map<ColorToken, Color>): Set<ColorToken> =
    overrides.filter { (token, color) -> this[token] != color }.keys

/** Pass null to go back to the preset's colour. */
fun AppearanceSettings.withColor(dark: Boolean, token: ColorToken, color: Color?): AppearanceSettings {
    val updated = overrides(dark).toMutableMap().apply {
        if (color == null) remove(token) else put(token, color)
    }
    return if (dark) copy(darkOverrides = updated) else copy(lightOverrides = updated)
}

fun AppearanceSettings.resetGroup(dark: Boolean, group: ColorGroup): AppearanceSettings {
    val updated = overrides(dark).filterKeys { it.group != group }
    return if (dark) copy(darkOverrides = updated) else copy(lightOverrides = updated)
}

/** A preset is a fresh start: picking one drops custom colours. */
fun AppearanceSettings.withPreset(preset: AppearancePreset): AppearanceSettings =
    AppearanceSettings(preset, emptyMap(), emptyMap())

// region Persistence: "v1;preset=Fern;L.Income=FF14CC9E;D.Background=FF000000"
private const val FormatVersion = "v1"

fun AppearanceSettings.encode(): String = buildList {
    add(FormatVersion)
    add("preset=${preset.name}")
    lightOverrides.forEach { (token, color) -> add("L.${token.name}=${color.toHex(withAlpha = true)}") }
    darkOverrides.forEach { (token, color) -> add("D.${token.name}=${color.toHex(withAlpha = true)}") }
}.joinToString(";")

/** Never throws: unknown or corrupt parts are skipped so a bad value can't stop the app starting. */
fun decodeAppearance(raw: String?): AppearanceSettings {
    val parts = raw?.split(";").orEmpty()
    if (parts.firstOrNull() != FormatVersion) return AppearanceSettings.Default
    val entries = parts.drop(1).associate { it.substringBefore("=") to it.substringAfter("=", "") }
    fun overrides(prefix: String) = ColorToken.entries.mapNotNull { token ->
        entries["$prefix.${token.name}"]?.let(::parseHexColor)?.let { token to it }
    }.toMap()
    return AppearanceSettings(
        preset = AppearancePreset.entries.firstOrNull { it.name == entries["preset"] } ?: AppearancePreset.Fern,
        lightOverrides = overrides("L"),
        darkOverrides = overrides("D"),
    )
}
// endregion

@Suppress("CompositionLocalAllowlist")
val LocalFernPalette = compositionLocalOf {
    AppearanceSettings.Default.resolve(dark = false, trueBlack = false)
}

/** Semantic colours of the current theme. */
object FernTheme {
    val palette: FernPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalFernPalette.current
}
