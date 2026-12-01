package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "schematics")
data class SchematicEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val format: String,
    val width: Int,
    val height: Int,
    val length: Int,
    val nonAirBlocks: Int,
    val importedAt: Long,
    val binaryFileName: String,
    val lastLayer: Int = 0
)
