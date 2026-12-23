package com.nova.mobile.card

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import com.nova.mobile.data.NovaRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

enum class CardFolder { NOVAREC, LUTS }

data class CardFile(
    /** Provider display name as stored on the card (file name). */
    val name: String,
    /** Provider-specific token/URI; opaque to the export logic. */
    val token: String,
    val size: Long? = null,
)

class CardFsException(message: String) : Exception(message)

/**
 * Isolated document-provider operations. Every failure path used by export is
 * reachable through this abstraction so it can be exercised with a fake provider.
 */
interface CardFs {
    fun hasFolder(folder: CardFolder): Boolean
    suspend fun list(folder: CardFolder): List<CardFile>
    suspend fun create(folder: CardFolder, displayName: String, mime: String): CardFile
    suspend fun read(folder: CardFolder, file: CardFile): ByteArray
    suspend fun write(folder: CardFolder, file: CardFile, bytes: ByteArray)
    suspend fun delete(folder: CardFolder, file: CardFile): Boolean
    /** Returns the renamed file, or null when the provider cannot rename. */
    suspend fun rename(folder: CardFolder, file: CardFile, newName: String): CardFile?
}

/** Android Storage Access Framework implementation for separately picked NOVAREC and LUTS trees. */
class SafCardFs(
    private val context: Context,
    private val treeUris: Map<CardFolder, Uri>,
) : CardFs {
    private val resolver = context.contentResolver

    override fun hasFolder(folder: CardFolder): Boolean = treeUris[folder] != null

    private fun tree(folder: CardFolder): Uri =
        treeUris[folder] ?: throw CardFsException("Select the ${folder.name} folder on the SD card first")

    override suspend fun list(folder: CardFolder): List<CardFile> = withContext(Dispatchers.IO) {
        val tree = tree(folder)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree, DocumentsContract.getTreeDocumentId(tree)
        )
        val out = ArrayList<CardFile>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        try {
            resolver.query(childrenUri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0)
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val size = if (c.isNull(3)) null else c.getLong(3)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
                    out.add(CardFile(name, docUri.toString(), size))
                }
            } ?: throw CardFsException("Cannot list ${folder.name} folder (permission lost or provider unavailable)")
        } catch (e: SecurityException) {
            throw CardFsException("Permission to ${folder.name} was lost: re-select the folder")
        }
        out
    }

    override suspend fun create(folder: CardFolder, displayName: String, mime: String): CardFile = withContext(Dispatchers.IO) {
        val tree = tree(folder)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val uri = try {
            DocumentsContract.createDocument(resolver, parentUri, mime, displayName)
        } catch (e: Exception) {
            throw CardFsException("Cannot create '$displayName' in ${folder.name}: ${e.message ?: "provider error"}")
        } ?: throw CardFsException("Cannot create '$displayName' in ${folder.name} (read-only or provider refused)")
        val name = displayNameOf(uri) ?: displayName
        CardFile(name, uri.toString())
    }

    override suspend fun read(folder: CardFolder, file: CardFile): ByteArray = withContext(Dispatchers.IO) {
        val uri = Uri.parse(file.token)
        try {
            resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw CardFsException("Cannot open '${file.name}' for reading")
        } catch (e: SecurityException) {
            throw CardFsException("Permission lost while reading '${file.name}'")
        }
    }

    override suspend fun write(folder: CardFolder, file: CardFile, bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        val uri = Uri.parse(file.token)
        try {
            // fsync before reporting success: a card pulled right after the write must
            // not leave a zero-length file when data was still in the page cache.
            val pfd = resolver.openFileDescriptor(uri, "wt")
                ?: throw CardFsException("Cannot open '${file.name}' for writing")
            ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { os ->
                os.write(bytes)
                os.flush()
                try {
                    os.fd.sync()
                } catch (_: IOException) {
                    // Some document providers do not support fsync on their pipe/FD.
                }
            }
        } catch (e: SecurityException) {
            throw CardFsException("Permission lost while writing '${file.name}'")
        }
    }

    override suspend fun delete(folder: CardFolder, file: CardFile): Boolean = withContext(Dispatchers.IO) {
        try {
            DocumentsContract.deleteDocument(resolver, Uri.parse(file.token))
        } catch (e: Exception) {
            throw CardFsException("Cannot delete '${file.name}': ${e.message ?: "provider error"}")
        }
    }

    override suspend fun rename(folder: CardFolder, file: CardFile, newName: String): CardFile? = withContext(Dispatchers.IO) {
        try {
            val uri = DocumentsContract.renameDocument(resolver, Uri.parse(file.token), newName)
                ?: return@withContext null
            val actual = displayNameOf(uri) ?: newName
            CardFile(actual, uri.toString())
        } catch (e: Exception) {
            null
        }
    }

    private fun displayNameOf(uri: Uri): String? {
        var name: String? = null
        try {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0)
            }
        } catch (_: Exception) {
        }
        return name
    }
}

class FileBackupStore(private val dir: File) {
    fun save(key: String, bytes: ByteArray): String {
        dir.mkdirs()
        val f = File(dir, key.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        f.writeBytes(bytes)
        return f.name
    }

    fun read(key: String): ByteArray? {
        val f = File(dir, key.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        return if (f.isFile) f.readBytes() else null
    }
}

object Fingerprints {
    fun sha256(bytes: ByteArray): String = NovaRepository.sha256Hex(bytes)
}
