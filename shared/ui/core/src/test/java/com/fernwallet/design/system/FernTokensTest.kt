package com.fernwallet.design.system

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import io.kotest.matchers.collections.shouldContainOnly
import io.kotest.matchers.shouldBe
import org.junit.Test

class FernTokensTest {
    private val typography = FernMaterialTypography

    private val roles: List<TextStyle> = with(typography) {
        listOf(
            displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall,
            titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall,
            labelLarge, labelMedium, labelSmall,
        )
    }

    @Test
    fun `every Material text role is Raleway, never the default font`() {
        roles.map { it.fontFamily }.toSet() shouldContainOnly setOf(FernTypography.raleway)
    }

    @Test
    fun `Material roles map to the same styles the Fern screens use`() {
        typography.titleLarge shouldBe FernTypography.b1
        typography.bodyLarge shouldBe FernTypography.b2.copy(lineHeight = 24.sp)
        typography.labelMedium shouldBe FernTypography.c
        typography.headlineLarge shouldBe FernTypography.h2
    }

    @Test
    fun `amount styles keep Open Sans with tabular numerals`() {
        val amounts = listOf(
            FernTypography.nH1,
            FernTypography.nH2,
            FernTypography.nB1,
            FernTypography.nB2,
            FernTypography.nC,
        )
        amounts.forEach {
            it.fontFamily shouldBe FernTypography.openSans
            it.fontFeatureSettings shouldBe "tnum"
        }
    }

    @Test
    fun `Material shapes use the Fern radii`() {
        val density = Density(1f)
        val box = Size(100f, 100f)
        fun radius(shape: Shape): Float = ((shape as RoundedCornerShape).topStart as CornerSize).toPx(box, density)

        listOf(
            FernMaterialShapes.extraSmall, FernMaterialShapes.small, FernMaterialShapes.medium,
            FernMaterialShapes.large, FernMaterialShapes.extraLarge,
        ).map(::radius) shouldBe listOf(8f, 12f, 16f, 24f, 32f)
    }
}
