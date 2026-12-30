package io.github.x1wer.ytdlpstudio.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import io.github.x1wer.ytdlpstudio.core.ErrorType
import io.github.x1wer.ytdlpstudio.core.Finalize
import java.io.File

/** Egy elmentett fájl a közös tárhelyen (megnyitható, megosztható). */
data class SavedFile(val uri: Uri, val name: String, val mime: String, val size: Long)

/**
 * A kész fájlok kimásolása a felhasználó által látható helyre: alapból a
 * Letöltések/YTDLP Studio mappába (MediaStore, engedély nélkül), vagy a Beállításokban
 * kiválasztott mappába (Storage Access Framework).
 */
class Saver(private val context: Context, private val treeUri: Uri?) {
    companion object {
        const val FOLDER = "YTDLP Studio"
    }

    /** A mentés helye a telefon belső tárhelyén van (a munkamappával közös a szabad hely). */
    val sameStorage: Boolean get() = treeUri == null

    /** A videó-, hang- és feliratfájlok saját típusa, egyébként a rendszeré a kiterjesztés szerint. */
    private fun mimeOf(name: String): String = Finalize.mimeOf(name).takeIf { it != Finalize.UNKNOWN_MIME }
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        ?: Finalize.UNKNOWN_MIME

    fun locationLabel(subfolder: String): String {
        val tree = treeUri?.let { DocumentFile.fromTreeUri(context, it) }
        val root = tree?.name ?: "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER"
        return if (subfolder.isEmpty()) root else "$root/$subfolder"
    }

    fun save(groups: List<Finalize.Group>, files: Map<String, File>, subfolder: String): List<SavedFile> {
        val saved = mutableListOf<SavedFile>()
        val target = treeUri?.let { openTree(it, subfolder) }
        for (group in groups) {
            val names = if (target != null) Finalize.freeNames(group) { target.findFile(it) != null }
            else Finalize.freeNames(group) { mediaStoreExists(it, subfolder) }
            if (names.first().second != group.members.first()) AppLog.i("Name already existed, saving as: ${names.first().second}")
            for ((member, name) in names) {
                val file = files[member] ?: continue
                saved += if (target != null) saveToTree(target, file, name) else saveToDownloads(file, name, subfolder)
            }
        }
        return saved
    }

    private fun openTree(uri: Uri, subfolder: String): DocumentFile {
        val root = DocumentFile.fromTreeUri(context, uri)
        if (root == null || !root.canWrite()) throw EngineException(ErrorType.SAVE_FAILED, "folder not writable: $uri")
        if (subfolder.isEmpty()) return root
        return root.findFile(subfolder)?.takeIf { it.isDirectory } ?: root.createDirectory(subfolder)
            ?: throw EngineException(ErrorType.SAVE_FAILED, "cannot create folder $subfolder")
    }

    private fun saveToTree(dir: DocumentFile, file: File, name: String): SavedFile {
        val mime = mimeOf(name)
        val doc = dir.createFile(mime, name) ?: throw EngineException(ErrorType.SAVE_FAILED, "cannot create $name")
        try {
            copy(file, doc.uri)
        } catch (e: Exception) {
            doc.delete()
            throw e
        }
        return SavedFile(doc.uri, doc.name ?: name, mime, file.length())
    }

    private fun relativePath(subfolder: String): String =
        "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER/" + if (subfolder.isEmpty()) "" else "$subfolder/"

    private fun mediaStoreExists(name: String, subfolder: String): Boolean {
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
        return runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, arrayOf(name, relativePath(subfolder)), null,
            )?.use { it.count > 0 } ?: false
        }.getOrDefault(false)
    }

    private fun saveToDownloads(file: File, name: String, subfolder: String): SavedFile {
        val mime = mimeOf(name)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath(subfolder))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw EngineException(ErrorType.SAVE_FAILED, "MediaStore insert failed for $name")
        try {
            copy(file, uri)
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        val actual = runCatching {
            resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: name
        return SavedFile(uri, actual, mime, file.length())
    }

    private fun copy(file: File, uri: Uri) {
        try {
            context.contentResolver.openOutputStream(uri, "w")?.use { out ->
                file.inputStream().use { it.copyTo(out, 1 shl 16) }
            } ?: throw EngineException(ErrorType.SAVE_FAILED, "cannot open $uri")
        } catch (e: EngineException) {
            throw e
        } catch (e: Exception) {
            val type = if ("ENOSPC" in e.toString() || "No space" in e.toString()) ErrorType.NO_SPACE else ErrorType.SAVE_FAILED
            throw EngineException(type, e.toString())
        }
    }
}
