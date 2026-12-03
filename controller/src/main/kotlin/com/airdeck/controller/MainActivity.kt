package com.airdeck.controller

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airdeck.controller.ui.AirDeckControllerTheme
import com.airdeck.controller.ui.ControllerScreen
import com.airdeck.controller.ui.ControllerViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: ControllerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            AirDeckControllerTheme(themeMode = state.settings.themeMode) {
                ControllerScreen(
                    state = state,
                    viewModel = viewModel
                )
            }
        }
    }
}

