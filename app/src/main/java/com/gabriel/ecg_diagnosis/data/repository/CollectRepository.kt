package com.gabriel.ecg_diagnosis.data.repository

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.gabriel.ecg_diagnosis.data.db.DatabaseHelper
import com.gabriel.ecg_diagnosis.data.model.CollectEntity

class CollectRepository(context: Context) {

    private val dbHelper: DatabaseHelper = DatabaseHelper(context)

    /**
     * Insere um novo registro. Se já existir um registro com o mesmo path,
     * retorna -1 (não substitui). Para sobrescrever use upsertCollect().
     */
    fun addCollect(collect: CollectEntity): Long {
        val db: SQLiteDatabase = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(DatabaseHelper.COLUMN_FILENAME, collect.filename)
            put(DatabaseHelper.COLUMN_PATH, collect.path)
            put(DatabaseHelper.COLUMN_CLASSIFICATION, collect.classification)
        }
        return db.insert(DatabaseHelper.TABLE_COLLECTS, null, values)
    }

    /**
     * Upsert: insere ou substitui (replace) o registro identificado pelo path.
     * Retorna id (se inserido) ou rowId (se substituído).
     */
    fun upsertCollect(collect: CollectEntity): Long {
        val db: SQLiteDatabase = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(DatabaseHelper.COLUMN_FILENAME, collect.filename)
            put(DatabaseHelper.COLUMN_PATH, collect.path)
            put(DatabaseHelper.COLUMN_CLASSIFICATION, collect.classification)
        }
        // Usa CONFLICT_REPLACE para substituir registro com mesmo path (path é UNIQUE)
        return db.insertWithOnConflict(
            DatabaseHelper.TABLE_COLLECTS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /**
     * Retorna todas as coletas armazenadas.
     */
    fun getAllCollects(): List<CollectEntity> {
        val db: SQLiteDatabase = dbHelper.readableDatabase
        val cursor: Cursor = db.query(
            DatabaseHelper.TABLE_COLLECTS,
            null, // todas as colunas
            null, null, null, null,
            "${DatabaseHelper.COLUMN_ID} DESC" // ordenar por id decrescente (mais recentes primeiro)
        )

        return cursor.use {
            val list = mutableListOf<CollectEntity>()
            while (it.moveToNext()) {
                list.add(cursorToEntity(it))
            }
            list
        }
    }

    /**
     * Busca uma coleta por path (caminho absoluto). Retorna null se não existir.
     */
    fun getCollectByPath(path: String): CollectEntity? {
        val db: SQLiteDatabase = dbHelper.readableDatabase
        val cursor: Cursor = db.query(
            DatabaseHelper.TABLE_COLLECTS,
            null,
            "${DatabaseHelper.COLUMN_PATH} = ?",
            arrayOf(path),
            null, null,
            null,
            "1"
        )

        return cursor.use {
            if (it.moveToFirst()) {
                cursorToEntity(it)
            } else null
        }
    }

    /**
     * Atualiza apenas a classificação para o registro com o path informado.
     * Retorna número de linhas afetadas.
     */
    fun updateClassification(path: String, newClassification: String): Int {
        val db: SQLiteDatabase = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(DatabaseHelper.COLUMN_CLASSIFICATION, newClassification)
        }
        return db.update(
            DatabaseHelper.TABLE_COLLECTS,
            values,
            "${DatabaseHelper.COLUMN_PATH} = ?",
            arrayOf(path)
        )
    }

    /**
     * Atualiza todos os campos (por id).
     */
    fun updateCollect(collect: CollectEntity): Int {
        val db: SQLiteDatabase = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put(DatabaseHelper.COLUMN_FILENAME, collect.filename)
            put(DatabaseHelper.COLUMN_PATH, collect.path)
            put(DatabaseHelper.COLUMN_CLASSIFICATION, collect.classification)
        }
        return db.update(
            DatabaseHelper.TABLE_COLLECTS,
            values,
            "${DatabaseHelper.COLUMN_ID} = ?",
            arrayOf(collect.id.toString())
        )
    }

    /**
     * Remove coleta pelo path. Retorna número de linhas deletadas.
     */
    fun deleteCollectByPath(path: String): Int {
        val db: SQLiteDatabase = dbHelper.writableDatabase
        return db.delete(
            DatabaseHelper.TABLE_COLLECTS,
            "${DatabaseHelper.COLUMN_PATH} = ?",
            arrayOf(path)
        )
    }

    fun deleteCollectById(id: Int): Int {
        val db: SQLiteDatabase = dbHelper.writableDatabase
        return db.delete(
            DatabaseHelper.TABLE_COLLECTS,
            "${DatabaseHelper.COLUMN_ID} = ?",
            arrayOf(id.toString())
        )
    }

    /**
     * Limpa toda a tabela
     */
    fun deleteAllCollects(): Int {
        val db: SQLiteDatabase = dbHelper.writableDatabase
        return db.delete(DatabaseHelper.TABLE_COLLECTS, null, null)
    }

    // ----- auxiliares -----
    private fun cursorToEntity(cursor: Cursor): CollectEntity {
        val id = cursor.getInt(cursor.getColumnIndexOrThrow(DatabaseHelper.COLUMN_ID))
        val filename = cursor.getString(cursor.getColumnIndexOrThrow(DatabaseHelper.COLUMN_FILENAME))
        val path = cursor.getString(cursor.getColumnIndexOrThrow(DatabaseHelper.COLUMN_PATH))
        val classification = cursor.getString(cursor.getColumnIndexOrThrow(DatabaseHelper.COLUMN_CLASSIFICATION))
        return CollectEntity(id = id, filename = filename, path = path, classification = classification)
    }
}