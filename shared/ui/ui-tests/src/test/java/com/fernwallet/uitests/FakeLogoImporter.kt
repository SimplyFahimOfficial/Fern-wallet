package com.fernwallet.uitests

import android.graphics.Bitmap
import android.graphics.Color
import com.fernwallet.data.media.logoimport.ImageFormat
import com.fernwallet.data.media.logoimport.ImageInfo
import com.fernwallet.data.media.logoimport.LogoCandidate
import com.fernwallet.data.media.logoimport.LogoDiscovery
import com.fernwallet.data.media.logoimport.LogoImporter
import com.fernwallet.data.media.logoimport.LogoSource
import java.io.ByteArrayOutputStream

/** The website of the UI tests: one answer, no network. Records what was asked and whether it was closed. */
class FakeLogoImporter : LogoImporter {
    val asked = mutableListOf<String>()
    var closed = false

    override suspend fun discover(address: String): LogoDiscovery {
        asked += address
        return LogoDiscovery(listOf(candidate()), emptyList())
    }

    override suspend fun allow(host: String): LogoDiscovery = discover(host)

    override fun close() {
        closed = true
    }

    companion object {
        /** A wide, half transparent PNG, like a real logo. */
        fun png(): ByteArray {
            val bitmap = Bitmap.createBitmap(90, 30, Bitmap.Config.ARGB_8888)
            for (x in 45 until 90) for (y in 0 until 30) bitmap.setPixel(x, y, Color.rgb(0, 128, 96))
            return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }

        fun candidate(): LogoCandidate =
            LogoCandidate("fake-image", png(), ImageInfo(ImageFormat.Png, 90, 30, true), LogoSource.AppleTouch, 100)
    }
}
