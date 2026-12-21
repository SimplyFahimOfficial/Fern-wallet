package com.fernwallet.data.backup

import java.io.File

/**
 * The account images (logos and card backgrounds) a backup carries. A seam so the backup code can be
 * tested without Android's image decoder and file layout.
 */
interface BackupMedia {
    /** The private image file [path] (as stored on an account) points to, if it is one of ours and exists. */
    fun fileFor(path: String?): File?

    /**
     * Stores [bytes] as a new private account logo and returns its path. The image is decoded and written again
     * like one the user picked (scaled to at most 256 px, shape and transparency kept), never copied as it is. Throws
     * [BackupImportException] with [ImportFailure.CORRUPTED] if it can't be decoded.
     */
    suspend fun storeLogo(bytes: ByteArray): String

    /** Like [storeLogo] for a card background (at most 1080 px on the long side). */
    suspend fun storeBackground(bytes: ByteArray): String

    /** Removes images stored by [storeLogo] or [storeBackground] that no account ended up using. */
    suspend fun discard(paths: Collection<String>)
}

/** For callers that don't handle images: nothing is exported, and a backup's images are dropped. */
internal object NoBackupMedia : BackupMedia {
    override fun fileFor(path: String?): File? = null

    override suspend fun storeLogo(bytes: ByteArray): String = throw BackupImportException(ImportFailure.CORRUPTED)

    override suspend fun storeBackground(bytes: ByteArray): String =
        throw BackupImportException(ImportFailure.CORRUPTED)

    override suspend fun discard(paths: Collection<String>): Unit = Unit
}
