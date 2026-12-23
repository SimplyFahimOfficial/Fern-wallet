package com.fernwallet.ui.component

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.ui.Modifier
import com.fernwallet.design.system.motion.FernMotion

/**
 * What a row of a keyed lazy list does when the list changes: it fades in when added, fades out when removed and
 * the others glide to their new place. It only reacts to changes of the list, never to scrolling, so rows entering
 * the screen while the user scrolls don't animate. Give every row of the list a stable `key`, and put this on the
 * one layout that holds all of the row's nodes (a row with a spacer and a card needs a wrapping `Column`).
 */
fun LazyItemScope.listItemMotion(): Modifier = Modifier.animateItem(
    fadeInSpec = FernMotion.standard(FernMotion.Duration.Medium),
    placementSpec = FernMotion.Springs.surface(),
    fadeOutSpec = FernMotion.standard(FernMotion.Duration.Short),
)
