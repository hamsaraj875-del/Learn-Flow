package com.example.learnflow.documents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class DocumentStorageManager(context: Context) {
    private val appContext = context.applicationContext
    private val dao = DocumentDatabase.getInstance(appContext).documentDao()

    suspend fun savePdfFromUri(uri: Uri, source: String): DocumentEntity {
        require(source in VALID_SOURCES)
        val displayName = getDisplayName(uri) ?: "Document.pdf"
        val destination = createDestination(source, displayName)
        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: error("Unable to read selected PDF")
            input.use { stream ->
                FileOutputStream(destination).use { output -> stream.copyTo(output) }
            }
            check(destination.length() > 0) { "Selected PDF is empty" }
            val item = DocumentEntity(
                name = displayName,
                localPath = destination.absolutePath,
                source = source,
                sizeBytes = destination.length()
            )
            return item.copy(id = dao.insert(item))
        } catch (e: Exception) {
            destination.delete()
            throw e
        }
    }

    suspend fun savePdfFromFile(file: File, displayName: String, source: String): DocumentEntity {
        require(source in VALID_SOURCES)
        require(file.isFile) { "Source file does not exist" }
        val destination = createDestination(source, displayName)
        try {
            FileInputStream(file).use { input ->
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            }
            val item = DocumentEntity(
                name = displayName,
                localPath = destination.absolutePath,
                source = source,
                sizeBytes = destination.length()
            )
            return item.copy(id = dao.insert(item))
        } catch (e: Exception) {
            destination.delete()
            throw e
        }
    }

    suspend fun getExistingDocuments(): List<DocumentEntity> {
        val valid = mutableListOf<DocumentEntity>()
        dao.getAll().forEach { item ->
            if (File(item.localPath).isFile) valid.add(item) else dao.deleteById(item.id)
        }
        return valid
    }

    suspend fun deleteDocument(item: DocumentEntity) {
        File(item.localPath).delete()
        dao.delete(item)
    }

    private fun createDestination(source: String, name: String): File {
        val folder = File(appContext.filesDir, "documents/${source.lowercase()}")
        check(folder.exists() || folder.mkdirs()) { "Could not create document folder" }
        val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Document.pdf" }
        val base = safe.substringBeforeLast('.', safe)
        val extension = safe.substringAfterLast('.', "pdf")
        var target = File(folder, safe)
        var suffix = 1
        while (target.exists()) {
            target = File(folder, "${base}_$suffix.$extension")
            suffix++
        }
        return target
    }

    private fun getDisplayName(uri: Uri): String? {
        appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && index >= 0) return cursor.getString(index)
        }
        return null
    }

    companion object {
        const val MANUAL = "MANUAL"
        const val CHAT = "CHAT"
        const val TEST = "TEST"
        private val VALID_SOURCES = setOf(MANUAL, CHAT, TEST)
    }
}
