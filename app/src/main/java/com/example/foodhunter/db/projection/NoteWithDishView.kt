package com.example.foodhunter.db.projection

data class NoteWithDishView(
    val profileId: String,
    val dishId: String,
    val text: String,
    val updatedAt: Long,
    val dishName: String,
    val dishThumb: String
)
