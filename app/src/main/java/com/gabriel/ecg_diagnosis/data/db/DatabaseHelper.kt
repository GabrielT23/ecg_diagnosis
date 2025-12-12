package com.gabriel.ecg_diagnosis.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "ecg_colects.db"
        private const val DATABASE_VERSION = 1

        const val TABLE_COLLECTS = "colects"
        const val COLUMN_ID = "id"
        const val COLUMN_FILENAME = "filename"
        const val COLUMN_PATH = "path"
        const val COLUMN_CLASSIFICATION = "classification"
    }

    override fun onCreate(db: SQLiteDatabase) {
        // path definido como UNIQUE para possibilitar upsert via CONFLICT_REPLACE
        val createTable = """
            CREATE TABLE $TABLE_COLLECTS (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_FILENAME TEXT NOT NULL,
                $COLUMN_PATH TEXT NOT NULL UNIQUE,
                $COLUMN_CLASSIFICATION TEXT NOT NULL
            )
        """.trimIndent()
        db.execSQL(createTable)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_COLLECTS")
        onCreate(db)
    }
}
