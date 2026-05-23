package com.example.foodhunter.settings

import com.example.foodhunter.vm.SortOrder

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppPreferences(
    val activeProfileId: String?,
    val cacheTtlHours: Int,
    val backgroundSyncEnabled: Boolean,
    val themeMode: ThemeMode,
    val defaultSortOrder: SortOrder,
    val hasBootstrapped: Boolean
) {
    companion object {
        val DEFAULT = AppPreferences(
            activeProfileId = null,
            cacheTtlHours = 24,
            backgroundSyncEnabled = true,
            themeMode = ThemeMode.SYSTEM,
            defaultSortOrder = SortOrder.DEFAULT,
            hasBootstrapped = false
        )
    }
}
