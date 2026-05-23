package com.example.foodhunter.db.projection

data class CollectionWithCount(
    val id: String,
    val profileId: String,
    val name: String,
    val colorHex: String,
    val sortIndex: Int,
    val createdAt: Long,
    val dishCount: Int
)
