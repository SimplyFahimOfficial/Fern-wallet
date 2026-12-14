package com.ivy.design.api.systems

import androidx.compose.foundation.shape.RoundedCornerShape
import com.ivy.base.legacy.Theme
import com.ivy.design.api.IvyDesign
import com.ivy.design.l0_system.*
import com.ivy.design.system.FernRadius
import com.ivy.design.system.FernTypography

@Deprecated("Old design system. Use `:ivy-design` and Material3")
abstract class IvyWalletDesign : IvyDesign {
    @Deprecated("Old design system. Use `:ivy-design` and Material3")
    override fun typography(): IvyTypography = object : IvyTypography {
        override val h1 = FernTypography.h1
        override val h2 = FernTypography.h2
        override val b1 = FernTypography.b1
        override val b2 = FernTypography.b2
        override val c = FernTypography.c
        override val nH1 = FernTypography.nH1
        override val nH2 = FernTypography.nH2
        override val nB1 = FernTypography.nB1
        override val nB2 = FernTypography.nB2
        override val nC = FernTypography.nC
    }

    @Deprecated("Old design system. Use `:ivy-design` and Material3")
    override fun colors(theme: Theme, isDarkModeEnabled: Boolean): IvyColors {
        return when (theme) {
            Theme.LIGHT -> object : IvyColors {
                override val pure = White
                override val pureInverse = Black
                override val gray = Gray
                override val medium = MediumWhite
                override val mediumInverse = MediumBlack

                override val primary = Purple
                override val primary1 = IvyDark

                override val green = Green
                override val green1 = GreenLight

                override val orange = Orange
                override val orange1 = OrangeLight

                override val red = Red
                override val red1 = RedLight
                override val red1Inverse = RedDark

                override val isLight = true
            }

            Theme.DARK -> object : IvyColors {
                override val pure = Black
                override val pureInverse = White
                override val gray = Gray
                override val medium = MediumBlack
                override val mediumInverse = MediumWhite

                override val primary = Purple
                override val primary1 = IvyLight

                override val green = Green
                override val green1 = GreenDark

                override val orange = Orange
                override val orange1 = OrangeDark

                override val red = Red
                override val red1 = RedDark
                override val red1Inverse = RedLight

                override val isLight = false
            }

            Theme.AMOLED_DARK -> object : IvyColors {
                override val pure = TrueBlack
                override val pureInverse = White
                override val gray = Gray
                override val medium = MediumBlack
                override val mediumInverse = MediumWhite

                override val primary = Purple
                override val primary1 = IvyLight

                override val green = Green
                override val green1 = GreenDark

                override val orange = Orange
                override val orange1 = OrangeDark

                override val red = Red
                override val red1 = RedDark
                override val red1Inverse = RedLight

                override val isLight = false
            }

            Theme.AUTO -> if (isDarkModeEnabled) {
                colors(Theme.DARK, true)
            } else {
                colors(
                    Theme.LIGHT,
                    false
                )
            }
        }
    }

    @Deprecated("Old design system. Use `:ivy-design` and Material3")
    override fun shapes(): IvyShapes {
        return object : IvyShapes() {
            override val r1 = RoundedCornerShape(FernRadius.r1)
            override val r1Top = RoundedCornerShape(topStart = FernRadius.r1, topEnd = FernRadius.r1)
            override val r1Bot = RoundedCornerShape(bottomStart = FernRadius.r1, bottomEnd = FernRadius.r1)

            override val r2 = RoundedCornerShape(FernRadius.r2)
            override val r2Top = RoundedCornerShape(topStart = FernRadius.r2, topEnd = FernRadius.r2)
            override val r2Bot = RoundedCornerShape(bottomStart = FernRadius.r2, bottomEnd = FernRadius.r2)

            override val r3 = RoundedCornerShape(FernRadius.r3)
            override val r3Top = RoundedCornerShape(topStart = FernRadius.r3, topEnd = FernRadius.r3)
            override val r3Bot = RoundedCornerShape(bottomStart = FernRadius.r3, bottomEnd = FernRadius.r3)

            override val r4 = RoundedCornerShape(FernRadius.r4)
            override val r4Top = RoundedCornerShape(topStart = FernRadius.r4, topEnd = FernRadius.r4)
            override val r4Bot = RoundedCornerShape(bottomStart = FernRadius.r4, bottomEnd = FernRadius.r4)
        }
    }
}
