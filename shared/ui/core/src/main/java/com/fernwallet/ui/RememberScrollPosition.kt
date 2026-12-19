package com.fernwallet.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * A list state that keeps its scroll position while its screen is on the back stack and across
 * process death. The position belongs to the screen visit (NavigationRoot saves each entry's
 * state), so two visits of the same screen don't share it.
 *
 * @param key kept for the callers' readability; the entry-scoped saved state does the keeping
 * @param params arguments that tell apart different content of one screen; a change starts at the top
 * @param initialFirstVisibleItemIndex see [LazyListState.firstVisibleItemIndex]
 * @param initialFirstVisibleItemScrollOffset see [LazyListState.firstVisibleItemScrollOffset]
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun rememberScrollPositionListState(
    key: String,
    params: String = "",
    initialFirstVisibleItemIndex: Int = 0,
    initialFirstVisibleItemScrollOffset: Int = 0
): LazyListState = rememberSaveable(params, saver = LazyListState.Saver) {
    LazyListState(initialFirstVisibleItemIndex, initialFirstVisibleItemScrollOffset)
}
