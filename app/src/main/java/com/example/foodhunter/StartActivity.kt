package com.example.foodhunter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.foodhunter.navigation.AppNavGraph
import com.example.foodhunter.screens.ProfileGateScreen
import com.example.foodhunter.settings.AppPreferences
import com.example.foodhunter.settings.SettingsRepository
import com.example.foodhunter.theme.FoodHunterTheme
import com.example.foodhunter.vm.AppGateViewModel
import com.example.foodhunter.vm.ProfileViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class StartActivity : ComponentActivity() {

    @Inject lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs by settings.preferences.collectAsState(initial = AppPreferences.DEFAULT)
            FoodHunterTheme(themeMode = prefs.themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppRoot()
                }
            }
        }
    }
}

@Composable
private fun AppRoot() {
    val gateVm: AppGateViewModel = hiltViewModel()
    val gateState by gateVm.state.collectAsState()

    when {
        gateState.isLoading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        gateState.activeProfile == null -> {
            val profileVm: ProfileViewModel = hiltViewModel()
            val profileState by profileVm.state.collectAsState()
            ProfileGateScreen(
                profiles = profileState.profiles,
                onCreateProfile = { name, color ->
                    profileVm.createProfile(name, color) { created ->
                        gateVm.activate(created.id)
                    }
                },
                onSelectProfile = { selected -> gateVm.activate(selected.id) }
            )
        }
        else -> AppNavGraph()
    }
}
