package com.example.foodhunter.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.foodhunter.model.Profile
import com.example.foodhunter.settings.AppPreferences
import com.example.foodhunter.settings.ThemeMode
import com.example.foodhunter.vm.SortOrder

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    profiles: List<Profile>,
    ttlOptions: List<Int>,
    onActivateProfile: (String) -> Unit,
    onCreateProfile: () -> Unit,
    onDeleteProfile: (String) -> Unit,
    onChangeCacheTtl: (Int) -> Unit,
    onChangeTheme: (ThemeMode) -> Unit,
    onChangeBackgroundSync: (Boolean) -> Unit,
    onChangeDefaultSort: (SortOrder) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        SectionTitle("Профили")
        ProfilesSection(
            profiles = profiles,
            activeProfileId = preferences.activeProfileId,
            onActivate = onActivateProfile,
            onCreate = onCreateProfile,
            onDelete = onDeleteProfile
        )

        HorizontalDivider()

        SectionTitle("Тема")
        ThemeSection(current = preferences.themeMode, onChange = onChangeTheme)

        HorizontalDivider()

        SectionTitle("Сортировка по умолчанию")
        SortSection(current = preferences.defaultSortOrder, onChange = onChangeDefaultSort)

        HorizontalDivider()

        SectionTitle("Кеш и офлайн")
        CacheTtlSection(current = preferences.cacheTtlHours, options = ttlOptions, onChange = onChangeCacheTtl)
        Spacer(Modifier.height(8.dp))
        BackgroundSyncRow(enabled = preferences.backgroundSyncEnabled, onChange = onChangeBackgroundSync)

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun ProfilesSection(
    profiles: List<Profile>,
    activeProfileId: String?,
    onActivate: (String) -> Unit,
    onCreate: () -> Unit,
    onDelete: (String) -> Unit
) {
    var pendingDelete by remember { mutableStateOf<Profile?>(null) }
    val canDelete = profiles.size > 1

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        profiles.forEach { profile ->
            ProfileSettingsRow(
                profile = profile,
                isActive = profile.id == activeProfileId,
                canDelete = canDelete,
                onActivate = { onActivate(profile.id) },
                onDeleteRequest = { pendingDelete = profile }
            )
        }
        TextButton(onClick = onCreate) {
            Icon(Icons.Default.AddCircle, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Создать профиль")
        }
    }

    pendingDelete?.let { target ->
        DeleteProfileConfirmDialog(
            profile = target,
            isActive = target.id == activeProfileId,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                onDelete(target.id)
            }
        )
    }
}

@Composable
private fun ProfileSettingsRow(
    profile: Profile,
    isActive: Boolean,
    canDelete: Boolean,
    onActivate: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(colorHex = profile.colorHex, label = profile.name.first().toString().uppercase())
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(profile.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = if (isActive) "Активный профиль" else "Нажмите, чтобы выбрать",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!isActive) {
            AssistChip(
                onClick = onActivate,
                label = { Text("Выбрать") },
                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            Spacer(Modifier.width(4.dp))
        }
        if (canDelete) {
            IconButton(onClick = onDeleteRequest) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Удалить профиль",
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@Composable
private fun DeleteProfileConfirmDialog(
    profile: Profile,
    isActive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Удалить профиль «${profile.name}»?") },
        text = {
            Text(
                text = if (isActive) {
                    "Это активный профиль. После удаления вся его история, " +
                        "коллекции и заметки будут потеряны, а активным станет другой профиль."
                } else {
                    "Вся история, коллекции и заметки этого профиля будут удалены без возможности восстановления."
                },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Удалить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

@Composable
private fun ThemeSection(current: ThemeMode, onChange: (ThemeMode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ThemeMode.entries.forEach { mode ->
            FilterChip(
                selected = mode == current,
                onClick = { onChange(mode) },
                label = { Text(mode.toLabel()) }
            )
        }
    }
}

private fun ThemeMode.toLabel(): String = when (this) {
    ThemeMode.SYSTEM -> "Системная"
    ThemeMode.LIGHT -> "Светлая"
    ThemeMode.DARK -> "Тёмная"
}

@Composable
private fun SortSection(current: SortOrder, onChange: (SortOrder) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SortOrder.entries.forEach { order ->
            FilterChip(
                selected = order == current,
                onClick = { onChange(order) },
                label = { Text(order.label, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}

@Composable
private fun CacheTtlSection(
    current: Int,
    options: List<Int>,
    onChange: (Int) -> Unit
) {
    Column {
        Text(
            "Сколько хранить детали блюд",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            "После этого срока кешированные данные считаются устаревшими, фоновая задача обновит их.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { hours ->
                FilterChip(
                    selected = current == hours,
                    onClick = { onChange(hours) },
                    label = { Text(formatTtl(hours)) }
                )
            }
        }
    }
}

private fun formatTtl(hours: Int): String = when {
    hours < 24 -> "${hours}ч"
    hours == 24 -> "1д"
    hours % 24 == 0 -> "${hours / 24}д"
    else -> "${hours}ч"
}

@Composable
private fun BackgroundSyncRow(
    enabled: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Фоновая актуализация",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                "WorkManager раз в 6 часов обновит кеш блюд из ваших коллекций и истории",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = enabled, onCheckedChange = onChange)
    }
}
