package com.fernwallet.ui.component

import io.kotest.matchers.shouldBe
import org.junit.Test

class ListEmptyTest {
    @Test
    fun `nothing is said while the data is loading, whatever the list holds so far`() {
        listEmpty(loaded = false, shown = 0, hasAny = false) shouldBe ListEmpty.Loading
        listEmpty(loaded = false, shown = 0, hasAny = true) shouldBe ListEmpty.Loading
    }

    @Test
    fun `a list that shows items is not empty`() {
        listEmpty(loaded = true, shown = 3, hasAny = true) shouldBe ListEmpty.None
    }

    @Test
    fun `no items at all is told apart from a search that matches nothing`() {
        listEmpty(loaded = true, shown = 0, hasAny = false) shouldBe ListEmpty.NoItems
        listEmpty(loaded = true, shown = 0, hasAny = true) shouldBe ListEmpty.NoMatches
    }
}
