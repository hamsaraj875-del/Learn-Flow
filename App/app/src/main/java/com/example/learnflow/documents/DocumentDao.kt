package com.example.learnflow.documents

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query

@Dao
interface DocumentDao {

    @Query("SELECT * FROM saved_documents ORDER BY addedAt DESC")
    suspend fun getAll(): List<DocumentEntity>

    @Query("""
        SELECT * FROM saved_documents
        WHERE folderId = :folderId
        ORDER BY addedAt DESC
    """)
    suspend fun getDocumentsInFolder(folderId: Long): List<DocumentEntity>

    @Query("""
        SELECT * FROM saved_documents
        WHERE folderId IS NULL
        ORDER BY addedAt DESC
    """)
    suspend fun getRootDocuments(): List<DocumentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(document: DocumentEntity): Long

    @Query("""
    SELECT * FROM saved_documents
    WHERE source = :source
    ORDER BY addedAt DESC
""")
    suspend fun getDocumentsBySource(source: String): List<DocumentEntity>

    @Query("UPDATE saved_documents SET folderId = :folderId WHERE id = :documentId")
    suspend fun moveDocument(documentId: Long, folderId: Long?)

    // One statement: move every document of a folder back to root
    @Query("UPDATE saved_documents SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolder(folderId: Long)

    @Delete
    suspend fun delete(document: DocumentEntity)

    @Query("DELETE FROM saved_documents WHERE id = :id")
    suspend fun deleteById(id: Long)
}