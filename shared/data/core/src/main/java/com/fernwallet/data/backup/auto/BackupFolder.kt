package com.fernwallet.data.backup.auto

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject

/** A file in the backup folder. [id] is whatever the folder needs to find it again (a document URI). */
@Suppress("DataClassTypedIDs") // the id is the provider's document URI, which only it can interpret
data class BackupFolderFile(
    val id: String,
    val name: String,
    val lastModified: Long,
    val size: Long,
)

/** The folder can't be used any more: its permission was revoked, or it was deleted. */
class BackupFolderUnavailableException(cause: Throwable? = null) : IOException("Backup folder unavailable", cause)

/** The provider made a file and then couldn't say its name or remove it, so one may be left that wasn't returned. */
class BackupFolderCleanupException(cause: Throwable? = null) : IOException("A created file couldn't be removed", cause)

/** The folder is full. */
class BackupFolderFullException(cause: Throwable? = null) : IOException("No space left in the backup folder", cause)

/**
 * The folder the user picked, through the Storage Access Framework: no storage permission, and only that tree.
 * An interface so retention, verification and failure handling are tested with a fake folder.
 */
interface BackupFolder {
    /** True if the app may still read and write the folder. */
    fun isAccessible(): Boolean

    fun list(): List<BackupFolderFile>

    /**
     * A new empty file with [name]; the provider may change the name a little to keep it unique. [onCreated] gets the
     * document's id the moment the provider has made it, before anything else is asked of it, so the id can be
     * remembered whatever happens next. Throws [BackupFolderCleanupException] if a file was made that this can't
     * return and couldn't remove.
     */
    fun create(name: String, mimeType: String, onCreated: (id: String) -> Unit = {}): BackupFolderFile

    /** The document with [id] as it is now, asked of the document itself and not a listing; null if it is gone. */
    fun find(id: String): BackupFolderFile?

    fun openWrite(file: BackupFolderFile): OutputStream

    fun openRead(file: BackupFolderFile): InputStream

    /** True if the provider says it can rename [file]. If not, a run publishes with a marker instead. */
    fun canRename(file: BackupFolderFile): Boolean

    /** Renames [file]; null if the provider didn't. It is one step in the provider: never half renamed. */
    fun rename(file: BackupFolderFile, newName: String): BackupFolderFile?

    /** True if the document with [id] is deleted, or was already gone. */
    fun deleteDocument(id: String): Boolean

    fun delete(file: BackupFolderFile): Boolean = deleteDocument(file.id)
}

interface BackupFolders {
    fun open(folderUri: String): BackupFolder

    /**
     * Keeps the app's access to [folderUri] across restarts (a persisted permission). False if the system or
     * the provider refused: the folder can't be used for scheduled backups, and nothing should be saved as if it could.
     */
    fun keepAccess(folderUri: String): Boolean

    /** Gives the permission for [folderUri] back; a no-op if it is already gone. */
    fun releaseAccess(folderUri: String)

    /** The name the picker shows for the folder, or null if the provider doesn't say. */
    fun displayName(folderUri: String): String?
}

class SafBackupFolders @Inject constructor(
    @ApplicationContext private val context: Context,
) : BackupFolders {
    override fun open(folderUri: String): BackupFolder = SafBackupFolder(context.contentResolver, Uri.parse(folderUri))

    override fun keepAccess(folderUri: String): Boolean = try {
        context.contentResolver.takePersistableUriPermission(Uri.parse(folderUri), READ_WRITE)
        true
    } catch (e: SecurityException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    }

    override fun releaseAccess(folderUri: String) {
        try {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(folderUri), READ_WRITE)
        } catch (e: SecurityException) {
            // The permission was already gone.
        }
    }

    override fun displayName(folderUri: String): String? = try {
        val tree = Uri.parse(folderUri)
        val document = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        context.contentResolver.query(
            document,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: SecurityException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private companion object {
        const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}

/**
 * [DocumentsContract] on a tree URI. Every provider failure that means "gone" becomes
 * [BackupFolderUnavailableException].
 */
internal class SafBackupFolder(
    private val resolver: ContentResolver,
    private val tree: Uri,
) : BackupFolder {
    private val rootDocument: Uri
        get() = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    override fun isAccessible(): Boolean {
        val granted = resolver.persistedUriPermissions.any {
            it.uri == tree && it.isReadPermission && it.isWritePermission
        }
        if (!granted) return false
        return try {
            resolver.query(rootDocument, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                ?.use { it.moveToFirst() } == true
        } catch (e: SecurityException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        }
    }

    override fun list(): List<BackupFolderFile> = guarded {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree,
            DocumentsContract.getTreeDocumentId(tree)
        )
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val files = mutableListOf<BackupFolderFile>()
        resolver.query(children, columns, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(MIME_COLUMN) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                val documentId = cursor.getString(ID_COLUMN)
                files += BackupFolderFile(
                    id = DocumentsContract.buildDocumentUriUsingTree(tree, documentId).toString(),
                    name = cursor.getString(NAME_COLUMN).orEmpty(),
                    lastModified = if (cursor.isNull(MODIFIED_COLUMN)) 0L else cursor.getLong(MODIFIED_COLUMN),
                    size = if (cursor.isNull(SIZE_COLUMN)) -1L else cursor.getLong(SIZE_COLUMN),
                )
            }
        }
        files
    }

    override fun create(name: String, mimeType: String, onCreated: (String) -> Unit): BackupFolderFile = guarded {
        val uri = DocumentsContract.createDocument(resolver, rootDocument, mimeType, name)
            ?: throw IOException("The provider didn't create the file")
        try {
            onCreated(uri.toString())
        } catch (e: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw e
        }
        // The provider may have changed the name to keep it unique. The document is asked for its name, not looked
        // up in a listing, which a provider may answer from a cache that doesn't have it yet. If it can't say, the
        // file is removed again: the name is what tells a finished backup from an unfinished one.
        val described = runCatching { describe(uri) }.getOrNull()
        if (described != null) return@guarded described
        val removed = runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)
        if (removed) throw IOException("The provider didn't say the name of the file it created")
        throw BackupFolderCleanupException()
    }

    private fun describe(document: Uri): BackupFolderFile? {
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        return resolver.query(document, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) return@use null
            BackupFolderFile(
                id = document.toString(),
                name = cursor.getString(0),
                lastModified = if (cursor.isNull(1)) 0L else cursor.getLong(1),
                size = if (cursor.isNull(2)) -1L else cursor.getLong(2),
            )
        }
    }

    override fun openWrite(file: BackupFolderFile): OutputStream = guarded {
        // "wt": truncate, so nothing of an older file can stay behind the new bytes.
        resolver.openOutputStream(Uri.parse(file.id), "wt") ?: throw IOException("The provider has no stream")
    }

    override fun openRead(file: BackupFolderFile): InputStream = guarded {
        resolver.openInputStream(Uri.parse(file.id)) ?: throw IOException("The provider has no stream")
    }

    override fun canRename(file: BackupFolderFile): Boolean = try {
        val flags = arrayOf(DocumentsContract.Document.COLUMN_FLAGS)
        resolver.query(Uri.parse(file.id), flags, null, null, null)?.use {
            it.moveToFirst() && it.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_RENAME != 0
        } == true
    } catch (e: SecurityException) {
        throw BackupFolderUnavailableException(e)
    } catch (e: IllegalArgumentException) {
        false
    }

    override fun rename(file: BackupFolderFile, newName: String): BackupFolderFile? = try {
        DocumentsContract.renameDocument(resolver, Uri.parse(file.id), newName)
            ?.let { file.copy(id = it.toString(), name = newName) }
    } catch (e: UnsupportedOperationException) {
        null
    } catch (e: FileNotFoundException) {
        null
    } catch (e: SecurityException) {
        throw BackupFolderUnavailableException(e)
    }

    override fun find(id: String): BackupFolderFile? = guarded {
        try {
            describe(Uri.parse(id))
        } catch (e: FileNotFoundException) {
            null
        }
    }

    override fun deleteDocument(id: String): Boolean = try {
        DocumentsContract.deleteDocument(resolver, Uri.parse(id))
    } catch (e: FileNotFoundException) {
        true // already gone
    } catch (e: UnsupportedOperationException) {
        false
    } catch (e: SecurityException) {
        throw BackupFolderUnavailableException(e)
    }

    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: SecurityException) {
        throw BackupFolderUnavailableException(e)
    } catch (e: IllegalArgumentException) {
        // A tree URI whose provider or document no longer exists.
        throw BackupFolderUnavailableException(e)
    } catch (e: IOException) {
        if (e.isNoSpace()) throw BackupFolderFullException(e) else throw e
    }

    private companion object {
        const val ID_COLUMN = 0
        const val NAME_COLUMN = 1
        const val MODIFIED_COLUMN = 2
        const val SIZE_COLUMN = 3
        const val MIME_COLUMN = 4
    }
}

/** ENOSPC reaches Java as an `IOException` with the errno text; there is no typed exception for it. */
internal fun IOException.isNoSpace(): Boolean {
    var current: Throwable? = this
    while (current != null) {
        val text = current.message.orEmpty()
        if (text.contains("ENOSPC") || text.contains("No space left", ignoreCase = true)) return true
        current = current.cause
    }
    return false
}
