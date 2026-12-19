package fern.automate.base.model

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.matchers.shouldBe
import fern.automate.base.github.model.NotBlankTrimmedString
import org.junit.Test

class NotBlankTrimmedStringTest {
    @Test
    fun `invalid - blank string`() {
        NotBlankTrimmedString.from("").shouldBeLeft()
        NotBlankTrimmedString.from(" ").shouldBeLeft()
        NotBlankTrimmedString.from("  ").shouldBeLeft()
    }

    @Test
    fun valid() {
        // given
        val token = " abc "

        // when
        val res = NotBlankTrimmedString.from(token)

        // then
        res.shouldBeRight().value shouldBe "abc"
    }
}
