package com.fernwallet.ui.design

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.fernwallet.ui.R

/** The gallery's categories, in the order they are offered. */
enum class DesignGroup(@StringRes val label: Int) {
    Classic(R.string.card_design_group_classic),
    Minimal(R.string.card_design_group_minimal),
    Matte(R.string.card_design_group_matte),
    Ivory(R.string.card_design_group_ivory),
    Emerald(R.string.card_design_group_emerald),
    Navy(R.string.card_design_group_navy),
    Burgundy(R.string.card_design_group_burgundy),
    Violet(R.string.card_design_group_violet),
    Metal(R.string.card_design_group_metal),
    Geometric(R.string.card_design_group_geometric),
    Curves(R.string.card_design_group_curves),
    Lines(R.string.card_design_group_lines),
    Contour(R.string.card_design_group_contour),
    Frost(R.string.card_design_group_frost),
    Amoled(R.string.card_design_group_amoled),
}

/** What is drawn over a design's colours. Every one is drawn with paths and gradients, no bitmaps. */
enum class DesignPattern { None, Grid, Diamonds, Hex, Triangles, Waves, Arcs, Lines, Contour, Frost, Grain, Glow }

/**
 * A card background of the shared gallery, for accounts and credit cards: one or two colours (a gradient at
 * [angle]) and a [pattern]. [dark] is the colours' side: true means white [ink] reads on them, false black does,
 * at 4.5:1 or more (CardDesignsTest checks every design). The designs are original and imitate no issuer's card.
 */
@Immutable
@Suppress("DataClassTypedIDs", "LongParameterList") // the id is the stable key a card or account stores
data class CardDesign(
    val id: String,
    @StringRes val name: Int,
    val group: DesignGroup,
    /** ARGB, one or two. */
    val colors: List<Long>,
    val angle: Float,
    val pattern: DesignPattern,
    val dark: Boolean,
) {
    val ink: Color get() = if (dark) Color.White else InkOnLight
    val argb: List<Int> get() = colors.map { it.toInt() }

    companion object {
        val InkOnLight = Color(0xFF141414)
    }
}

object CardDesigns {
    val all: List<CardDesign> = CatalogRows

    private val byId = all.associateBy { it.id }

    fun find(id: String?): CardDesign? = id?.let(byId::get)

    fun argbOf(id: String): List<Int>? = find(id)?.argb

    fun inGroup(group: DesignGroup): List<CardDesign> = all.filter { it.group == group }

    /** The Fern classic design that has the same colours as a legacy credit card look, by its enum name. */
    fun classic(legacyName: String): CardDesign? = find("classic_" + legacyName.lowercase())
}

// Colours are checked for contrast by CardDesignsTest; ids are stored, so never rename or reuse one.
private val CatalogRows: List<CardDesign> = listOf(
    CardDesign(
        "classic_fern",
        R.string.card_design_classic_fern,
        DesignGroup.Classic,
        listOf(0xFF0B5747, 0xFF13876A),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "classic_midnight",
        R.string.card_design_classic_midnight,
        DesignGroup.Classic,
        listOf(0xFF1B1E2C, 0xFF2E3350),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "classic_ocean",
        R.string.card_design_classic_ocean,
        DesignGroup.Classic,
        listOf(0xFF0D4A73, 0xFF1A6FA3),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "classic_sunset",
        R.string.card_design_classic_sunset,
        DesignGroup.Classic,
        listOf(0xFF7E3511, 0xFFB4561B),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "classic_graphite",
        R.string.card_design_classic_graphite,
        DesignGroup.Classic,
        listOf(0xFF26262A, 0xFF424247),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "classic_rose",
        R.string.card_design_classic_rose,
        DesignGroup.Classic,
        listOf(0xFF6E1B3E, 0xFF9E2E59),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "minimal_sage",
        R.string.card_design_minimal_sage,
        DesignGroup.Minimal,
        listOf(0xFF4F6F5C),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "minimal_sky",
        R.string.card_design_minimal_sky,
        DesignGroup.Minimal,
        listOf(0xFF3E6FA3),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "minimal_clay",
        R.string.card_design_minimal_clay,
        DesignGroup.Minimal,
        listOf(0xFFA4553A),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "minimal_ink",
        R.string.card_design_minimal_ink,
        DesignGroup.Minimal,
        listOf(0xFF24303F),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "minimal_stone",
        R.string.card_design_minimal_stone,
        DesignGroup.Minimal,
        listOf(0xFFA7A9AD),
        0f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "minimal_snow",
        R.string.card_design_minimal_snow,
        DesignGroup.Minimal,
        listOf(0xFFF2F2F0),
        0f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "matte_black",
        R.string.card_design_matte_black,
        DesignGroup.Matte,
        listOf(0xFF121213),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "matte_graphite",
        R.string.card_design_matte_graphite,
        DesignGroup.Matte,
        listOf(0xFF2A2C30),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "matte_slate",
        R.string.card_design_matte_slate,
        DesignGroup.Matte,
        listOf(0xFF3C3F45),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "matte_charcoal",
        R.string.card_design_matte_charcoal,
        DesignGroup.Matte,
        listOf(0xFF1B1C1F, 0xFF34363B),
        90f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "ivory_ivory",
        R.string.card_design_ivory_ivory,
        DesignGroup.Ivory,
        listOf(0xFFF7F3E8),
        0f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "ivory_cream",
        R.string.card_design_ivory_cream,
        DesignGroup.Ivory,
        listOf(0xFFF2E8D5),
        0f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "ivory_pearl",
        R.string.card_design_ivory_pearl,
        DesignGroup.Ivory,
        listOf(0xFFEFEAE0, 0xFFFAF8F2),
        45f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "ivory_sand",
        R.string.card_design_ivory_sand,
        DesignGroup.Ivory,
        listOf(0xFFDCCBA8),
        0f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "emerald_emerald",
        R.string.card_design_emerald_emerald,
        DesignGroup.Emerald,
        listOf(0xFF0F5C45),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "emerald_forest",
        R.string.card_design_emerald_forest,
        DesignGroup.Emerald,
        listOf(0xFF1F3D2B),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "emerald_glade",
        R.string.card_design_emerald_glade,
        DesignGroup.Emerald,
        listOf(0xFF0A5C45, 0xFF167A5C),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "navy_midnight",
        R.string.card_design_navy_midnight,
        DesignGroup.Navy,
        listOf(0xFF0B1530),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "navy_navy",
        R.string.card_design_navy_navy,
        DesignGroup.Navy,
        listOf(0xFF14284B),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "navy_deep",
        R.string.card_design_navy_deep,
        DesignGroup.Navy,
        listOf(0xFF0B1530, 0xFF1E3A6E),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "burgundy_burgundy",
        R.string.card_design_burgundy_burgundy,
        DesignGroup.Burgundy,
        listOf(0xFF5A1224),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "burgundy_wine",
        R.string.card_design_burgundy_wine,
        DesignGroup.Burgundy,
        listOf(0xFF722F37),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "burgundy_ember",
        R.string.card_design_burgundy_ember,
        DesignGroup.Burgundy,
        listOf(0xFF4A0E1C, 0xFF8C1C34),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "violet_violet",
        R.string.card_design_violet_violet,
        DesignGroup.Violet,
        listOf(0xFF4B2A7B),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "violet_lavender",
        R.string.card_design_violet_lavender,
        DesignGroup.Violet,
        listOf(0xFFE6E0F5),
        0f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "violet_dusk",
        R.string.card_design_violet_dusk,
        DesignGroup.Violet,
        listOf(0xFF3B2370, 0xFF6A45A8),
        45f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "metal_gold",
        R.string.card_design_metal_gold,
        DesignGroup.Metal,
        listOf(0xFFB8923A, 0xFFE8CF84),
        45f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "metal_silver",
        R.string.card_design_metal_silver,
        DesignGroup.Metal,
        listOf(0xFFC9CDD2, 0xFFEEF0F2),
        45f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "metal_platinum",
        R.string.card_design_metal_platinum,
        DesignGroup.Metal,
        listOf(0xFFA9AFB8, 0xFFD8DCE2),
        45f,
        DesignPattern.None,
        dark = false
    ),
    CardDesign(
        "geo_grid",
        R.string.card_design_geo_grid,
        DesignGroup.Geometric,
        listOf(0xFF2A2C30),
        0f,
        DesignPattern.Grid,
        dark = true
    ),
    CardDesign(
        "geo_diamonds",
        R.string.card_design_geo_diamonds,
        DesignGroup.Geometric,
        listOf(0xFF14284B),
        0f,
        DesignPattern.Diamonds,
        dark = true
    ),
    CardDesign(
        "geo_hex",
        R.string.card_design_geo_hex,
        DesignGroup.Geometric,
        listOf(0xFF0F5C45),
        0f,
        DesignPattern.Hex,
        dark = true
    ),
    CardDesign(
        "geo_triangles",
        R.string.card_design_geo_triangles,
        DesignGroup.Geometric,
        listOf(0xFF4B2A7B),
        0f,
        DesignPattern.Triangles,
        dark = true
    ),
    CardDesign(
        "curves_waves",
        R.string.card_design_curves_waves,
        DesignGroup.Curves,
        listOf(0xFF0D4A73, 0xFF1A6FA3),
        45f,
        DesignPattern.Waves,
        dark = true
    ),
    CardDesign(
        "curves_dunes",
        R.string.card_design_curves_dunes,
        DesignGroup.Curves,
        listOf(0xFF7E3511, 0xFFB4561B),
        45f,
        DesignPattern.Waves,
        dark = true
    ),
    CardDesign(
        "curves_arcs",
        R.string.card_design_curves_arcs,
        DesignGroup.Curves,
        listOf(0xFF26262A, 0xFF424247),
        45f,
        DesignPattern.Arcs,
        dark = true
    ),
    CardDesign(
        "curves_ribbon",
        R.string.card_design_curves_ribbon,
        DesignGroup.Curves,
        listOf(0xFF6E1B3E, 0xFF9E2E59),
        45f,
        DesignPattern.Arcs,
        dark = true
    ),
    CardDesign(
        "lines_ivory",
        R.string.card_design_lines_ivory,
        DesignGroup.Lines,
        listOf(0xFFF7F3E8),
        0f,
        DesignPattern.Lines,
        dark = false
    ),
    CardDesign(
        "lines_midnight",
        R.string.card_design_lines_midnight,
        DesignGroup.Lines,
        listOf(0xFF0B1530),
        0f,
        DesignPattern.Lines,
        dark = true
    ),
    CardDesign(
        "lines_emerald",
        R.string.card_design_lines_emerald,
        DesignGroup.Lines,
        listOf(0xFF0F5C45),
        0f,
        DesignPattern.Lines,
        dark = true
    ),
    CardDesign(
        "lines_burgundy",
        R.string.card_design_lines_burgundy,
        DesignGroup.Lines,
        listOf(0xFF5A1224),
        0f,
        DesignPattern.Lines,
        dark = true
    ),
    CardDesign(
        "contour_forest",
        R.string.card_design_contour_forest,
        DesignGroup.Contour,
        listOf(0xFF1F3D2B),
        0f,
        DesignPattern.Contour,
        dark = true
    ),
    CardDesign(
        "contour_sand",
        R.string.card_design_contour_sand,
        DesignGroup.Contour,
        listOf(0xFFE8DFD0),
        0f,
        DesignPattern.Contour,
        dark = false
    ),
    CardDesign(
        "contour_navy",
        R.string.card_design_contour_navy,
        DesignGroup.Contour,
        listOf(0xFF14284B),
        0f,
        DesignPattern.Contour,
        dark = true
    ),
    CardDesign(
        "contour_graphite",
        R.string.card_design_contour_graphite,
        DesignGroup.Contour,
        listOf(0xFF2A2C30),
        0f,
        DesignPattern.Contour,
        dark = true
    ),
    CardDesign(
        "frost_blue",
        R.string.card_design_frost_blue,
        DesignGroup.Frost,
        listOf(0xFF9FB6CC, 0xFFD3E0EC),
        45f,
        DesignPattern.Frost,
        dark = false
    ),
    CardDesign(
        "frost_graphite",
        R.string.card_design_frost_graphite,
        DesignGroup.Frost,
        listOf(0xFF2A2C30, 0xFF45484F),
        45f,
        DesignPattern.Frost,
        dark = true
    ),
    CardDesign(
        "frost_rose",
        R.string.card_design_frost_rose,
        DesignGroup.Frost,
        listOf(0xFFE3C3CC, 0xFFF4E4E8),
        45f,
        DesignPattern.Frost,
        dark = false
    ),
    CardDesign(
        "grain_black",
        R.string.card_design_grain_black,
        DesignGroup.Frost,
        listOf(0xFF121213),
        0f,
        DesignPattern.Grain,
        dark = true
    ),
    CardDesign(
        "amoled_black",
        R.string.card_design_amoled_black,
        DesignGroup.Amoled,
        listOf(0xFF000000),
        0f,
        DesignPattern.None,
        dark = true
    ),
    CardDesign(
        "amoled_lines",
        R.string.card_design_amoled_lines,
        DesignGroup.Amoled,
        listOf(0xFF000000),
        0f,
        DesignPattern.Lines,
        dark = true
    ),
    CardDesign(
        "amoled_emerald",
        R.string.card_design_amoled_emerald,
        DesignGroup.Amoled,
        listOf(0xFF000000, 0xFF0C6B4F),
        0f,
        DesignPattern.Glow,
        dark = true
    ),
    CardDesign(
        "amoled_violet",
        R.string.card_design_amoled_violet,
        DesignGroup.Amoled,
        listOf(0xFF000000, 0xFF5A32A0),
        0f,
        DesignPattern.Glow,
        dark = true
    ),
)
