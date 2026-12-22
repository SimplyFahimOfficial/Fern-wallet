package com.fernwallet.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.fernwallet.base.media.AccountMedia
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.backup.BackupImportException
import com.fernwallet.data.backup.BackupMedia
import com.fernwallet.data.backup.ImportFailure
import com.fernwallet.data.media.logoimport.ImageSniffer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/** Deletes account media files; a seam so the repository can be tested without files. */
interface AccountMediaFiles {
    suspend fun delete(paths: Collection<String>)
    suspend fun deleteAll()
}

/**
 * Turns a picked image into a small private copy for an account, and deletes copies that are no
 * longer used. Images come from the system Photo Picker, so no storage permission is involved.
 * All work runs on the IO dispatcher.
 */
@Singleton
class AccountMediaStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatchersProvider,
) : AccountMediaFiles, BackupMedia {

    /**
     * A logo, at most [LogoMaxPx] px on its long side: scaled down only, so its shape, colours and transparency stay
     * (it is a PNG). @return its path, or null if the image can't be read.
     */
    suspend fun importLogo(uri: Uri): String? = import(uri, maxSide = LogoMaxPx, square = false, png = true)

    /** A card background, at most [BackgroundMaxPx] px on its long side. */
    suspend fun importBackground(uri: Uri): String? =
        import(uri, maxSide = BackgroundMaxPx, square = false, png = false)

    /**
     * The logo the user confirmed in the one-time URL import: validated again, then stored exactly like a picked
     * image (shape and transparency kept, re-encoded without metadata). Null if it can't be decoded.
     */
    suspend fun importLogo(bytes: ByteArray): String? = importBytes(bytes, maxSide = LogoMaxPx, png = true)

    /** A card background from a confirmed URL import, like [importBackground] for a picked image. */
    suspend fun importBackground(bytes: ByteArray): String? = importBytes(bytes, maxSide = BackgroundMaxPx, png = false)

    override fun fileFor(path: String?): File? = AccountMedia.ownedFile(context, path)?.takeIf { it.isFile }

    // The same decode, crop and re-encode as a picked image; only where the bytes come from differs.
    override suspend fun storeLogo(bytes: ByteArray): String =
        storeBytes(bytes, maxSide = LogoMaxPx, square = false, png = true)

    override suspend fun storeBackground(bytes: ByteArray): String =
        storeBytes(bytes, maxSide = BackgroundMaxPx, square = false, png = false)

    override suspend fun discard(paths: Collection<String>): Unit = delete(paths)

    override suspend fun delete(paths: Collection<String>) {
        withContext(dispatchers.io) {
            paths.mapNotNull { AccountMedia.ownedFile(context, it) }.forEach { it.delete() }
        }
    }

    override suspend fun deleteAll() {
        withContext(dispatchers.io) { AccountMedia.dir(context).deleteRecursively() }
    }

    private suspend fun storeBytes(bytes: ByteArray, maxSide: Int, square: Boolean, png: Boolean): String =
        withContext(dispatchers.io) {
            try {
                write(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), maxSide, square, png)
            } catch (e: IOException) {
                throw BackupImportException(ImportFailure.CORRUPTED, e)
            } catch (e: IllegalArgumentException) {
                throw BackupImportException(ImportFailure.CORRUPTED, e)
            }
        }

    // The bytes come from a website: whatever the decoder throws, the answer is "couldn't import" (no log of content).
    @Suppress("TooGenericExceptionCaught")
    private suspend fun importBytes(bytes: ByteArray, maxSide: Int, png: Boolean): String? =
        withContext(dispatchers.io) {
            try {
                val source = ImageDecoder.createSource(ByteBuffer.wrap(ImageSniffer.normalize(bytes)))
                write(source, maxSide, square = false, png = png, strict = true)
            } catch (e: IOException) {
                Timber.w(e, "Couldn't import account image")
                null
            } catch (e: RuntimeException) {
                Timber.w(e, "Couldn't import account image")
                null
            } catch (_: OutOfMemoryError) {
                null
            }
        }

    private suspend fun import(
        uri: Uri,
        maxSide: Int,
        square: Boolean,
        png: Boolean,
    ): String? = withContext(dispatchers.io) {
        try {
            write(ImageDecoder.createSource(context.contentResolver, uri), maxSide, square, png)
        } catch (e: IOException) {
            Timber.w(e, "Couldn't import account image")
            null
        } catch (e: IllegalArgumentException) {
            Timber.w(e, "Couldn't import account image")
            null
        }
    }

    /**
     * Decodes [source] shrunk (and cropped to a square if [square]) and re-encodes it into a new private file, a PNG
     * (alpha kept) if [png], else a JPEG; returns the file's path. [strict] refuses images beyond the download
     * limits (a downloaded file can't be trusted to be a phone photo).
     */
    private fun write(
        source: ImageDecoder.Source,
        maxSide: Int,
        square: Boolean,
        png: Boolean,
        strict: Boolean = false,
    ): String {
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // Decode already shrunk (never a full 12 MP photo in memory), and in software so
            // the bitmap can be cropped and compressed.
            val (width, height) = info.size.width to info.size.height
            val withinLimits = max(width, height) <= ImageSniffer.MaxSide &&
                width.toLong() * height <= ImageSniffer.MaxPixels
            require(!strict || withinLimits)
            val side = if (square) min(width, height) else max(width, height)
            decoder.setTargetSampleSize(max(1, side / maxSide))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val output = fit(decoded, maxSide, square)
        val dir = AccountMedia.dir(context).apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.${if (png) "png" else "jpg"}")
        try {
            file.outputStream().use { stream ->
                val format = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                check(output.compress(format, if (png) PngQuality else JpegQuality, stream)) { "Couldn't encode" }
            }
        } catch (e: IOException) {
            file.delete() // no half-written image stays behind
            throw e
        } catch (e: IllegalStateException) {
            file.delete()
            throw IOException(e)
        }
        return file.absolutePath
    }

    private companion object {
        const val LogoMaxPx = 256
        const val BackgroundMaxPx = 1080
        const val JpegQuality = 85
        const val PngQuality = 100
    }
}

/** Centre-crops to a square when asked, then scales down so the long side is at most [maxSide]. */
internal fun fit(bitmap: Bitmap, maxSide: Int, square: Boolean): Bitmap {
    val cropped = if (square) {
        val side = min(bitmap.width, bitmap.height)
        Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
    } else {
        bitmap
    }
    val longSide = max(cropped.width, cropped.height)
    if (longSide <= maxSide) return cropped
    val scale = maxSide.toFloat() / longSide
    return Bitmap.createScaledBitmap(
        cropped,
        max(1, (cropped.width * scale).toInt()),
        max(1, (cropped.height * scale).toInt()),
        true,
    )
}
