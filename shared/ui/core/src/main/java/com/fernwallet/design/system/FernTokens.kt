package com.fernwallet.design.system

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fernwallet.design.system.motion.TabularNumbers
import com.fernwallet.ui.R

/**
 * The one definition of Fern's type scale (DSN-01). The old design system's `UI.typo` reads these styles and
 * [FernMaterialTypography] maps them to Material roles, so a Material component and a Fern screen draw
 * the same text. Raleway for words, Open Sans (tabular numerals) for amounts.
 */
object FernTypography {
    private const val OpenSansBaselineShift = 0.075f
    private const val RalewayBaselineShift = 0.2f

    val openSans = FontFamily(
        Font(R.font.opensans_regular, FontWeight.Normal),
        Font(R.font.opensans_regular, FontWeight.Medium),
        Font(R.font.opensans_bold, FontWeight.Black),
        Font(R.font.opensans_semibold, FontWeight.SemiBold),
        Font(R.font.opensans_bold, FontWeight.Bold),
        Font(R.font.opensans_extrabold, FontWeight.ExtraBold),
    )

    val raleway = FontFamily(
        Font(R.font.raleway_regular, FontWeight.Normal),
        Font(R.font.raleway_medium, FontWeight.Medium),
        Font(R.font.raleway_black, FontWeight.Black),
        Font(R.font.raleway_light, FontWeight.Light),
        Font(R.font.raleway_semibold, FontWeight.SemiBold),
        Font(R.font.raleway_bold, FontWeight.Bold),
        Font(R.font.raleway_extrabold, FontWeight.ExtraBold),
    )

    private fun words(weight: FontWeight, size: Int): TextStyle = TextStyle(
        fontFamily = raleway,
        fontWeight = weight,
        fontSize = size.sp,
        baselineShift = BaselineShift(RalewayBaselineShift),
    )

    private fun numbers(weight: FontWeight, size: Int): TextStyle = TextStyle(
        fontFamily = openSans,
        fontWeight = weight,
        fontSize = size.sp,
        baselineShift = BaselineShift(OpenSansBaselineShift),
        fontFeatureSettings = TabularNumbers,
    )

    val h1 = words(FontWeight.Black, size = 40)
    val h2 = words(FontWeight.ExtraBold, size = 32)
    val b1 = words(FontWeight.Bold, size = 20)
    val b2 = words(FontWeight.Medium, size = 16)
    val c = words(FontWeight.ExtraBold, size = 12)

    /** Button and field labels: between [b2] and [c]. */
    val label = words(FontWeight.SemiBold, size = 14)

    val nH1 = numbers(FontWeight.Bold, size = 40)
    val nH2 = numbers(FontWeight.Bold, size = 32)
    val nB1 = numbers(FontWeight.Bold, size = 20)
    val nB2 = numbers(FontWeight.Normal, size = 16)
    val nC = numbers(FontWeight.Bold, size = 12)
}

/** Material's text roles from [FernTypography]; no component falls back to Roboto. */
internal val FernMaterialTypography = Typography(
    displayLarge = FernTypography.h1,
    displayMedium = FernTypography.h2,
    displaySmall = FernTypography.h2,
    headlineLarge = FernTypography.h2,
    headlineMedium = FernTypography.b1,
    headlineSmall = FernTypography.b1,
    titleLarge = FernTypography.b1,
    titleMedium = FernTypography.b2.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = FernTypography.label,
    // Line heights follow the plan's token table (body 24 sp); Fern's own screens keep their styles unchanged.
    bodyLarge = FernTypography.b2.copy(lineHeight = 24.sp),
    bodyMedium = FernTypography.b2.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = FernTypography.c.copy(fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    labelLarge = FernTypography.label,
    labelMedium = FernTypography.c,
    labelSmall = FernTypography.c.copy(fontSize = 11.sp),
)

/** Corner radii (DSN-01): the old `UI.shapes.r1` to `r4` and Material's shape roles use the same values. */
object FernRadius {
    val r1 = 32.dp
    val r2 = 24.dp
    val r3 = 20.dp
    val r4 = 16.dp
    val small = 8.dp
    val medium = 12.dp
}

internal val FernMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(FernRadius.small),
    small = RoundedCornerShape(FernRadius.medium),
    medium = RoundedCornerShape(FernRadius.r4),
    large = RoundedCornerShape(FernRadius.r2),
    extraLarge = RoundedCornerShape(FernRadius.r1),
)

/** Spacing steps for new and migrated layouts; existing screens keep their literals until they move. */
object FernSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}
