package com.example.foodhunter.db.projection

data class HistoryDishView(
    val profileId: String,
    val dishId: String,
    val openedAt: Long,
    val name: String,
    val thumb: String,
    val category: String?,
    val area: String?
)
