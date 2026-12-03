package com.example.learnflow.documents

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query

@Dao
interface FolderDao {

    @Query("SELECT * FROM document_folders ORDER BY createdAt ASC")
    suspend fun getAllFolders(): List<FolderEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Query("SELECT * FROM document_folders WHERE id = :folderId")
    suspend fun getFolderById(folderId: Long): FolderEntity?

    @Query("UPDATE document_folders SET name = :newName WHERE id = :folderId")
    suspend fun renameFolder(folderId: Long, newName: String)

    @Delete
    suspend fun deleteFolder(folder: FolderEntity)

    @Query("SELECT COUNT(*) FROM saved_documents WHERE folderId = :folderId")
    suspend fun getDocumentCount(folderId: Long): Int

    // Case-insensitive duplicate check when creating
    @Query("SELECT COUNT(*) FROM document_folders WHERE name = :name COLLATE NOCASE")
    suspend fun countByName(name: String): Int

    // Same check when renaming (ignore the folder being renamed)
    @Query("""
        SELECT COUNT(*) FROM document_folders
        WHERE name = :name COLLATE NOCASE AND id != :excludeId
    """)
    suspend fun countByNameExcluding(name: String, excludeId: Long): Int
}