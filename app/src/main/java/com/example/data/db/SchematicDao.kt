package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SchematicDao {
    @Query("SELECT * FROM schematics ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<SchematicEntity>>

    @Query("SELECT * FROM schematics WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SchematicEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SchematicEntity)

    @Query("UPDATE schematics SET lastLayer = :layer WHERE id = :id")
    suspend fun updateLastLayer(id: String, layer: Int)

    @Query("DELETE FROM schematics WHERE id = :id")
    suspend fun deleteById(id: String)
}
