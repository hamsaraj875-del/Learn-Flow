
package com.example.learnflow.documents

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "saved_documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val name: String,
    val localPath: String,
    val source: String,
    val sizeBytes: Long,
    val addedAt: Long = System.currentTimeMillis(),

    val folderId: Long? = null
)
