package com.example.foodhunter.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.foodhunter.model.Dish
import com.example.foodhunter.model.DishDetails
import com.example.foodhunter.model.IngredientLine
import com.example.foodhunter.screens.DishScreen
import com.example.foodhunter.screens.HomeScreen
import com.example.foodhunter.theme.FoodHunterTheme
import com.example.foodhunter.vm.DetailState
import com.example.foodhunter.vm.HomeScreenState
import com.example.foodhunter.vm.SearchState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeAndDetailUiIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun clickingDishCardInSearch_navigatesToDetailsForSameId() {
        val dish = Dish(id = "42", name = "Tom Yum", thumb = "", category = "Soup", area = "Thai")

        composeRule.setContent {
            FoodHunterTheme {
                SearchToDetailsTestHost(dish = dish)
            }
        }

        composeRule.onNodeWithText("Tom Yum").assertIsDisplayed()
        composeRule.onNodeWithText("Tom Yum").performClick()
        composeRule.onNodeWithText("Instructions for 42").assertIsDisplayed()
    }

    @Test
    fun retryFromFailure_swapsStateToReady() {
        var retryCount = 0
        composeRule.setContent {
            var state by mutableStateOf<DetailState>(
                DetailState.Failure("Не удалось загрузить блюдо")
            )
            FoodHunterTheme {
                DishScreen(
                    detailState = state,
                    onBack = {},
                    onRetry = {
                        retryCount++
                        state = DetailState.Ready(
                            dish = DishDetails(
                                id = "7",
                                name = "Arrabiata",
                                thumb = "",
                                category = "Pasta",
                                area = "Italian",
                                instructions = "Boil pasta and add sauce",
                                youtube = null,
                                ingredients = listOf(IngredientLine("Tomato", "2 pcs")),
                                fetchedAt = 1L,
                                isStale = false
                            )
                        )
                    },
                    onEditNote = {},
                    onAddToCollection = {}
                )
            }
        }

        composeRule.onNodeWithText("Повторить").performClick()
        assertEquals(1, retryCount)
        composeRule.onNodeWithText("Способ приготовления").assertIsDisplayed()
        composeRule.onNodeWithText("Boil pasta and add sauce").assertIsDisplayed()
    }

    @Composable
    private fun SearchToDetailsTestHost(dish: Dish) {
        val navController = rememberNavController()
        NavHost(navController = navController, startDestination = "home") {
            composable("home") {
                HomeScreen(
                    query = "",
                    homeScreenState = HomeScreenState(searchState = SearchState.Found(listOf(dish))),
                    onQueryChange = {},
                    onSearch = {},
                    onSortOrderChange = {},
                    onDishSelected = { selected -> navController.navigate("detail/${selected.id}") }
                )
            }
            composable(
                route = "detail/{dishId}",
                arguments = listOf(navArgument("dishId") { type = NavType.StringType })
            ) { entry ->
                val id = entry.arguments?.getString("dishId").orEmpty()
                DishScreen(
                    detailState = DetailState.Ready(
                        dish = DishDetails(
                            id = id,
                            name = "Dish $id",
                            thumb = "",
                            category = "Soup",
                            area = "Thai",
                            instructions = "Instructions for $id",
                            youtube = null,
                            ingredients = emptyList(),
                            fetchedAt = 0L,
                            isStale = false
                        )
                    ),
                    onBack = {},
                    onRetry = {},
                    onEditNote = {},
                    onAddToCollection = {}
                )
            }
        }
    }
}
