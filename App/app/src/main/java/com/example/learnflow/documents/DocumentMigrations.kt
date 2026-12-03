package com.example.learnflow.documents

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

val MIGRATION_1_2 = object : Migration(1, 2) {

    override suspend fun migrate(connection: SQLiteConnection) {

        connection.execSQL(
            "ALTER TABLE saved_documents ADD COLUMN folderId INTEGER"
        )

        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS document_folders (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}