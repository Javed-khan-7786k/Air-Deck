package com.airdeck.target

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airdeck.target.ui.AirDeckTargetTheme
import com.airdeck.target.ui.TargetMainScreen
import com.airdeck.target.ui.TargetViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: TargetViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshSystemState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            AirDeckTargetTheme(themeMode = state.settings.themeMode) {
                TargetMainScreen(
                    state = state,
                    onStartReceiver = { viewModel.startReceiver() },
                    onStopReceiver = { viewModel.stopReceiver() },
                    onDisconnectClient = { viewModel.disconnectActiveController() },
                    onRegeneratePin = { viewModel.regeneratePin() },
                    onUpdateDeviceName = { viewModel.updateDeviceName(it) },
                    onOpenOverlaySettings = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                    },
                    onOpenAccessibilitySettings = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onOpenAppInfoSettings = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                    },
                    onOpenImeSettings = {
                        startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    },
                    onShowImePicker = {
                        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.showInputMethodPicker()
                    },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenBatterySettings = {
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    },
                    onPointerVisibleChange = { viewModel.updatePointerVisible(it) },
                    onPointerSizeChange = { viewModel.updatePointerSizeDp(it) },
                    onPointerAppearanceChange = { viewModel.updatePointerAppearance(it) },
                    onPointerColorChange = { viewModel.updatePointerColor(it) },
                    onPointerSpeedChange = { viewModel.updatePointerSpeedScale(it) },
                    onPointerAutoHideChange = { viewModel.updatePointerAutoHide(it) },
                    onRightClickBehaviorChange = { viewModel.updateRightClickBehavior(it) },
                    onNaturalScrollChange = { viewModel.updateNaturalScroll(it) },
                    onThemeModeChange = { viewModel.updateThemeMode(it) },
                    onRevokeController = { viewModel.revokeController(it) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemState()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            viewModel.refreshSystemState()
        }
    }
}

