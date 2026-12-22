package com.fernwallet.data.media.logoimport

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max

/** Decodes downloaded bytes with the platform decoder, shrunk and in software, refusing oversized images. */
object LogoImageDecoding {
    /** [bytes] as a bitmap with a long side of about [maxPx] (never upscaled), or null if it can't be decoded. */
    @Suppress("TooGenericExceptionCaught") // the bytes come from a website: any failure just means "not an image"
    fun thumbnail(bytes: ByteArray, maxPx: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(
            ImageDecoder.createSource(ByteBuffer.wrap(ImageSniffer.normalize(bytes)))
        ) { decoder, info, _ ->
            val (width, height) = info.size.width to info.size.height
            // The header was already checked, but a file can claim one size and carry another.
            require(width <= ImageSniffer.MaxSide && height <= ImageSniffer.MaxSide)
            require(width.toLong() * height <= ImageSniffer.MaxPixels)
            decoder.setTargetSampleSize(max(1, max(width, height) / maxPx))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    fun canDecode(bytes: ByteArray): Boolean = thumbnail(bytes, ProbePx) != null

    private const val ProbePx = 64
}
