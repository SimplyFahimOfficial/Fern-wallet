package com.fernwallet.attributions

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import javax.inject.Inject

class AttributionsProvider @Inject constructor() {
    private val attributionItems = persistentListOf(
        // Bundled: Fern is offline, so contributors are credited here and listed on GitHub (opened in the browser).
        AttributionItem.Divider(sectionName = "Fern Wallet"),
        AttributionItem.Attribution(
            name = "Fern Wallet by ${com.fernwallet.base.links.FernLinks.GITHUB_OWNER} & contributors (GPL-3.0)",
            link = com.fernwallet.base.links.FernLinks.CONTRIBUTORS
        ),

        AttributionItem.Divider(sectionName = "Based on"),
        AttributionItem.Attribution(
            name = "Ivy Wallet by Ivy Apps & contributors (GPL-3.0)",
            link = com.fernwallet.base.links.UpstreamLinks.IVY_WALLET_REPOSITORY
        ),

        AttributionItem.Divider(sectionName = "Icons"),
        AttributionItem.Attribution(
            name = "Material Symbols Google",
            link = "https://fonts.google.com/icons"
        ),
        AttributionItem.Attribution(
            name = "Tabler Icons (MIT): icon picker, Copyright (c) 2020-2026 Paweł Kuna",
            link = "https://github.com/tabler/tabler-icons/blob/main/LICENSE"
        ),
        AttributionItem.Attribution(
            name = "coolicons",
            link = "https://github.com/krystonschwarze/coolicons"
        ),
        AttributionItem.Attribution(
            name = "Simple Icons (CC0-1.0): Telegram mark and brand icons",
            link = "https://simpleicons.org"
        ),
        AttributionItem.Attribution(
            name = "cryptocurrency-icons (CC0-1.0): coin glyphs",
            link = "https://github.com/spothq/cryptocurrency-icons"
        ),
        AttributionItem.Attribution(
            name = "Ethereum Classic logo (CC BY 4.0), changed to a single colour",
            link = "https://github.com/ethereumclassic/Media_Kit/blob/master/LICENSE.md"
        ),
        AttributionItem.Attribution(
            name = "The Graph logo, free to use in community designs",
            link = "https://thegraph.com/brand/"
        ),
        AttributionItem.Attribution(
            name = "The Android robot is reproduced or modified from work created and shared by Google " +
                "and used according to terms described in the Creative Commons 3.0 Attribution License.",
            link = "https://creativecommons.org/licenses/by/3.0/"
        ),
        AttributionItem.Attribution(
            name = "HTML5 logo by the W3C (CC BY 3.0)",
            link = "https://www.w3.org/html/logo/"
        ),
        AttributionItem.Attribution(
            name = "JavaScript logo (MIT), Copyright (c) 2011 Christopher Williams",
            link = "https://github.com/voodootikigod/logo.js/blob/master/LICENSE"
        ),

        AttributionItem.Divider(sectionName = "Fonts"),
        AttributionItem.Attribution(
            name = "Open Sans",
            link = "https://fonts.google.com/specimen/Open+Sans"
        ),
        AttributionItem.Attribution(
            name = "Raleway",
            link = "https://fonts.google.com/specimen/Raleway?query=raleway"
        ),
        AttributionItem.Attribution(
            name = "Nunito Sans",
            link = "https://fonts.google.com/specimen/Nunito+Sans?query=nunito"
        ),

        AttributionItem.Divider(sectionName = "Tech Stack"),
        AttributionItem.Attribution(
            name = "Kotlin",
            link = "https://kotlinlang.org"
        ),
        AttributionItem.Attribution(
            name = "Jetpack Compose",
            link = "https://developer.android.com/jetpack/compose"
        ),
        AttributionItem.Attribution(
            name = "Kotlin Coroutines",
            link = "https://kotlinlang.org/docs/coroutines-overview.html"
        ),
        AttributionItem.Attribution(
            name = "Kotlin Flow",
            link = "https://kotlinlang.org/docs/flow.html"
        ),
        AttributionItem.Attribution(
            name = "Hilt",
            link = "https://dagger.dev/hilt"
        ),
        AttributionItem.Attribution(
            name = "ArrowKt",
            link = "https://arrow-kt.io"
        ),
        AttributionItem.Attribution(
            name = "Kotest",
            link = "https://kotest.io"
        ),
        AttributionItem.Attribution(
            name = "DataStore",
            link = "https://developer.android.com/topic/libraries/architecture/datastore"
        ),
        AttributionItem.Attribution(
            name = "Room DB",
            link = "https://developer.android.com/training/data-storage/room"
        ),
        AttributionItem.Attribution(
            name = "KotlinX Serialization",
            link = "https://github.com/Kotlin/kotlinx.serialization"
        ),
        AttributionItem.Attribution(
            name = "Gradle KTS (Kotlin DSL)",
            link = "https://docs.gradle.org/current/userguide/kotlin_dsl.html"
        ),
        AttributionItem.Attribution(
            name = "Fastlane",
            link = "https://fastlane.tools"
        ),
        AttributionItem.Attribution(
            name = "Github Actions",
            link = com.fernwallet.base.links.FernLinks.ACTIONS
        ),
        AttributionItem.Attribution(
            name = "Timber",
            link = "https://github.com/JakeWharton/timber"
        ),
        AttributionItem.Attribution(
            name = "Detekt",
            link = "https://github.com/detekt/detekt"
        ),
        AttributionItem.Attribution(
            name = "Ktlint",
            link = "https://github.com/pinterest/ktlint"
        ),
        AttributionItem.Attribution(
            name = "Slack's compose-lints",
            link = "https://slackhq.github.io/compose-lints"
        )
    )

    fun provideAttributions(): ImmutableList<AttributionItem> {
        return attributionItems
    }
}
