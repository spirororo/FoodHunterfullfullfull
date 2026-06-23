package com.example.foodhunter.db.projection

data class CollectionDishView(
    val dishId: String,
    val name: String,
    val thumb: String,
    val category: String?,
    val area: String?,
    val addedAt: Long
)
