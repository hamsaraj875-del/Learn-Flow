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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(document: DocumentEntity): Long

    @Delete
    suspend fun delete(document: DocumentEntity)

    @Query("DELETE FROM saved_documents WHERE id = :id")
    suspend fun deleteById(id: Long)
}
