
package com.example.learnflow.documents

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "document_folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val name: String,

    val createdAt: Long = System.currentTimeMillis()
)
