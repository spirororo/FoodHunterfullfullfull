package com.example.foodhunter.db.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "collections",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profileId")]
)
data class CollectionEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val name: String,
    val colorHex: String,
    val sortIndex: Int,
    val createdAt: Long
)
