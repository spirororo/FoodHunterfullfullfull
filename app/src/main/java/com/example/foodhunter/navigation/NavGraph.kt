package com.example.foodhunter.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.foodhunter.screens.AddToCollectionSheet
import com.example.foodhunter.screens.CollectionDetailScreen
import com.example.foodhunter.screens.CollectionsScreen
import com.example.foodhunter.screens.DishScreen
import com.example.foodhunter.screens.HistoryScreen
import com.example.foodhunter.screens.HomeScreen
import com.example.foodhunter.screens.NoteEditorDialog
import com.example.foodhunter.screens.NotesScreen
import com.example.foodhunter.screens.SettingsScreen
import com.example.foodhunter.ui.AvatarColors
import com.example.foodhunter.vm.AddToCollectionViewModel
import com.example.foodhunter.vm.CollectionDetailViewModel
import com.example.foodhunter.vm.CollectionsViewModel
import com.example.foodhunter.vm.DetailState
import com.example.foodhunter.vm.DishDetailViewModel
import com.example.foodhunter.vm.HistoryViewModel
import com.example.foodhunter.vm.HomeViewModel
import com.example.foodhunter.vm.NotesViewModel
import com.example.foodhunter.vm.ProfileViewModel
import com.example.foodhunter.vm.SettingsViewModel

object Routes {
    const val HOME = "home"
    const val COLLECTIONS = "collections"
    const val NOTES = "notes"
    const val HISTORY = "history"
    const val SETTINGS = "settings"

    const val DISH = "dish/{dishId}"
    fun dish(id: String) = "dish/$id"

    const val COLLECTION_DETAIL = "collection/{collectionId}"
    fun collectionDetail(id: String) = "collection/$id"
}

private data class Tab(
    val route: String,
    val label: String,
    val icon: @Composable () -> Unit
)

private val TABS = listOf(
    Tab(Routes.HOME, "Поиск") { Icon(Icons.Default.Home, "Поиск") },
    Tab(Routes.COLLECTIONS, "Коллекции") { Icon(Icons.Default.Bookmark, "Коллекции") },
    Tab(Routes.NOTES, "Заметки") { Icon(Icons.Default.EditNote, "Заметки") },
    Tab(Routes.HISTORY, "История") { Icon(Icons.AutoMirrored.Filled.List, "История") },
    Tab(Routes.SETTINGS, "Настройки") { Icon(Icons.Default.Settings, "Настройки") }
)

private val BOTTOM_BAR_ROUTES = TABS.map { it.route }.toSet()

@Composable
fun AppNavGraph() {
    val nav = rememberNavController()
    val backStackEntry by nav.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in BOTTOM_BAR_ROUTES

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = backStackEntry?.destination?.hierarchy?.any { it.route == tab.route } == true,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = tab.icon,
                            label = { Text(tab.label, style = androidx.compose.material3.MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = nav,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.HOME) {
                val vm: HomeViewModel = hiltViewModel()
                val query by vm.query.collectAsState()
                val state by vm.homeScreenState.collectAsState()
                HomeScreen(
                    query = query,
                    homeScreenState = state,
                    onQueryChange = vm::changeQuery,
                    onSearch = vm::doSearch,
                    onSortOrderChange = vm::changeSortOrder,
                    onDishSelected = { dish -> nav.navigate(Routes.dish(dish.id)) }
                )
            }

            composable(Routes.COLLECTIONS) {
                val vm: CollectionsViewModel = hiltViewModel()
                val state by vm.state.collectAsState()
                CollectionsScreen(
                    collections = state.collections,
                    onCollectionSelected = { nav.navigate(Routes.collectionDetail(it.id)) },
                    onCreate = vm::createCollection
                )
            }

            composable(
                route = Routes.COLLECTION_DETAIL,
                arguments = listOf(navArgument("collectionId") { type = NavType.StringType })
            ) { entry ->
                val collectionId = entry.arguments?.getString("collectionId").orEmpty()
                val vm: CollectionDetailViewModel = hiltViewModel()
                LaunchedEffect(collectionId) { vm.bind(collectionId) }
                val state by vm.state.collectAsState()
                CollectionDetailScreen(
                    collection = state.collection,
                    dishes = state.dishes,
                    onBack = { nav.popBackStack() },
                    onDishSelected = { nav.navigate(Routes.dish(it.id)) },
                    onRemoveDish = vm::removeDish,
                    onRename = vm::rename,
                    onChangeColor = vm::changeColor,
                    onDelete = {
                        vm.deleteCollection()
                        nav.popBackStack()
                    }
                )
            }

            composable(Routes.NOTES) {
                val vm: NotesViewModel = hiltViewModel()
                val state by vm.state.collectAsState()
                NotesScreen(
                    notes = state.notes,
                    onDishSelected = { dishId -> nav.navigate(Routes.dish(dishId)) },
                    onDelete = vm::deleteNote
                )
            }

            composable(Routes.HISTORY) {
                val vm: HistoryViewModel = hiltViewModel()
                val state by vm.state.collectAsState()
                HistoryScreen(
                    entries = state.entries,
                    onDishSelected = { dishId -> nav.navigate(Routes.dish(dishId)) },
                    onRemove = vm::remove,
                    onClearAll = vm::clearAll
                )
            }

            composable(Routes.SETTINGS) {
                val settingsVm: SettingsViewModel = hiltViewModel()
                val profileVm: ProfileViewModel = hiltViewModel()
                val prefs by settingsVm.state.collectAsState()
                val profileState by profileVm.state.collectAsState()
                var showCreateDialog by remember { mutableStateOf(false) }

                SettingsScreen(
                    preferences = prefs,
                    profiles = profileState.profiles,
                    ttlOptions = settingsVm.ttlOptions,
                    onActivateProfile = profileVm::activate,
                    onCreateProfile = { showCreateDialog = true },
                    onDeleteProfile = profileVm::deleteProfile,
                    onChangeCacheTtl = settingsVm::setCacheTtlHours,
                    onChangeTheme = settingsVm::setTheme,
                    onChangeBackgroundSync = settingsVm::setBackgroundSync,
                    onChangeDefaultSort = settingsVm::setDefaultSort
                )

                if (showCreateDialog) {
                    com.example.foodhunter.screens.CreateProfileDialog(
                        onDismiss = { showCreateDialog = false },
                        onConfirm = { name, color ->
                            showCreateDialog = false
                            profileVm.createProfile(name, color) { created ->
                                profileVm.activate(created.id)
                            }
                        }
                    )
                }
            }

            composable(
                route = Routes.DISH,
                arguments = listOf(navArgument("dishId") { type = NavType.StringType })
            ) { entry ->
                val dishId = entry.arguments?.getString("dishId")
                val vm: DishDetailViewModel = hiltViewModel()
                val detailState by vm.detailState.collectAsState()
                var showNoteEditor by remember { mutableStateOf(false) }
                var showCollectionsSheet by remember { mutableStateOf(false) }

                LaunchedEffect(dishId) { vm.openDish(dishId) }

                DishScreen(
                    detailState = detailState,
                    onBack = { nav.popBackStack() },
                    onRetry = vm::retry,
                    onEditNote = { showNoteEditor = true },
                    onAddToCollection = { showCollectionsSheet = true }
                )

                if (showNoteEditor) {
                    val readyState = detailState as? DetailState.Ready
                    NoteEditorDialog(
                        initialText = readyState?.noteText,
                        onDismiss = { showNoteEditor = false },
                        onSave = { text ->
                            vm.setNote(text)
                            showNoteEditor = false
                        },
                        onDelete = {
                            vm.setNote("")
                            showNoteEditor = false
                        }
                    )
                }

                if (showCollectionsSheet) {
                    val addVm: AddToCollectionViewModel = hiltViewModel()
                    LaunchedEffect(dishId) { dishId?.let(addVm::bind) }
                    val addState by addVm.state.collectAsState()
                    AddToCollectionSheet(
                        collections = addState.collections,
                        containingIds = addState.containingIds,
                        onToggle = addVm::toggle,
                        onCreate = { name, color -> addVm.createCollection(name, color) },
                        onDismiss = { showCollectionsSheet = false }
                    )
                }
            }
        }
    }
}

// Расширение: палитра дефолтных цветов для UI диалогов
internal fun defaultColor(): String = AvatarColors.default()
