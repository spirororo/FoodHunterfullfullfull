package com.example.foodhunter.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.foodhunter.components.DishCard
import com.example.foodhunter.components.EmptyMessage
import com.example.foodhunter.components.FailureMessage
import com.example.foodhunter.components.LoadingBox
import com.example.foodhunter.model.Dish
import com.example.foodhunter.vm.HomeScreenState
import com.example.foodhunter.vm.SearchSource
import com.example.foodhunter.vm.SearchState
import com.example.foodhunter.vm.SortOrder

@Composable
fun HomeScreen(
    query: String,
    homeScreenState: HomeScreenState,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onDishSelected: (Dish) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (!homeScreenState.isOnline) OfflineBanner()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Введите название блюда") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() })
            )
            IconButton(onClick = onSearch) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = "Найти блюдо",
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        if (homeScreenState.searchState is SearchState.Found) {
            SortChips(
                currentOrder = homeScreenState.sortOrder,
                onOrderChange = onSortOrderChange
            )
            if (homeScreenState.searchState.source == SearchSource.Cache) {
                CacheSourceBanner()
            }
        }

        when (val state = homeScreenState.searchState) {
            is SearchState.Empty -> EmptyMessage(state.msg)
            is SearchState.Loading -> LoadingBox()
            is SearchState.Failure -> FailureMessage(
                message = state.msg,
                onRetry = onSearch,
                retryLabel = "Повторить поиск"
            )
            is SearchState.Found -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.dishes, key = { it.id }) { dish ->
                        DishCard(
                            dish = dish,
                            isViewed = dish.id in homeScreenState.viewedDishIds,
                            isInCollection = dish.id in homeScreenState.collectedDishIds,
                            onClick = { onDishSelected(dish) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineBanner() {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Нет подключения. Доступны только сохранённые блюда.",
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun CacheSourceBanner() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Результаты из локального кеша",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun SortChips(
    currentOrder: SortOrder,
    onOrderChange: (SortOrder) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SortOrder.entries.forEach { order ->
            FilterChip(
                selected = order == currentOrder,
                onClick = { onOrderChange(order) },
                label = { Text(order.label, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}
