package com.fernwallet.wallet

import androidx.appcompat.content.res.AppCompatResources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldNotBe
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import org.robolectric.annotation.GraphicsMode

/** The library's screenshots show the neutral stand-ins, so this is what loads the real artwork. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrandLogosTest {
    @Test
    fun `every brand drawable loads`() {
        val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()
        val names = File("src/brandLogos/res").walk().filter { it.isFile }.map { it.nameWithoutExtension }.toList()

        names.shouldNotBeEmpty()
        names.forEach { name ->
            val id = app.resources.getIdentifier(name, "drawable", app.packageName)
            withClue(name) { AppCompatResources.getDrawable(app, id) shouldNotBe null }
        }
    }
}
