package com.airdeck.controller.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airdeck.controller.ControllerApplication
import com.airdeck.controller.data.ControllerSettings
import com.airdeck.controller.data.ControllerThemeMode
import com.airdeck.controller.data.SavedTargetDevice
import com.airdeck.controller.network.ConnectionState
import com.airdeck.controller.network.ControllerDiscoveryManager
import com.airdeck.controller.network.ControllerWebSocketClient
import com.airdeck.controller.network.DiscoveredTarget
import com.airdeck.protocol.ModifierMask
import com.airdeck.protocol.MouseButton
import com.airdeck.protocol.NavigationType
import com.airdeck.protocol.RemoteKeyCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LayoutMode {
    SPLIT,
    KEYBOARD_ONLY,
    TOUCHPAD_ONLY
}

data class ControllerUiState(
    val settings: ControllerSettings = ControllerSettings(),
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val discoveredTargets: List<DiscoveredTarget> = emptyList(),
    val isScanning: Boolean = false,
    val reachabilityStatus: String? = null,
    val remoteAlert: String? = null
) {
    val layoutMode: LayoutMode
        get() = when {
            settings.keyboardEnabled && settings.mouseEnabled -> LayoutMode.SPLIT
            settings.keyboardEnabled -> LayoutMode.KEYBOARD_ONLY
            else -> LayoutMode.TOUCHPAD_ONLY
        }
}

class ControllerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ControllerApplication
    private val repo = app.preferencesRepository

    private val currentSettings = MutableStateFlow(ControllerSettings())
    private val reachabilityStatus = MutableStateFlow<String?>(null)
    private val remoteAlert = MutableStateFlow<String?>(null)

    private val discoveryManager = ControllerDiscoveryManager(
        context = application,
        scope = viewModelScope,
        controllerNameProvider = { currentSettings.value.controllerName }
    )

    val wsClient = ControllerWebSocketClient(
        scope = viewModelScope,
        controllerIdProvider = { currentSettings.value.controllerId },
        controllerNameProvider = { currentSettings.value.controllerName },
        onAuthenticated = { event ->
            viewModelScope.launch {
                repo.saveTargetDevice(
                    SavedTargetDevice(
                        deviceId = event.targetDeviceId,
                        deviceName = event.targetDeviceName,
                        host = event.host,
                        port = event.port,
                        sessionToken = event.sessionToken,
                        lastConnectedMs = System.currentTimeMillis()
                    )
                )
            }
        }
    )

    val uiState: StateFlow<ControllerUiState> = combine(
        combine(
            repo.settingsFlow,
            wsClient.connectionState,
            discoveryManager.discoveredTargets,
            discoveryManager.isScanning
        ) { settings, connState, discovered, scanning ->
            ControllerUiState(
                settings = settings,
                connectionState = connState,
                discoveredTargets = discovered,
                isScanning = scanning
            )
        },
        reachabilityStatus,
        remoteAlert
    ) { base, reach, alert ->
        base.copy(
            reachabilityStatus = reach,
            remoteAlert = alert
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ControllerUiState()
    )

    init {
        viewModelScope.launch {
            currentSettings.value = repo.ensureInitialized()
            repo.settingsFlow.collect { currentSettings.value = it }
        }
        viewModelScope.launch {
            wsClient.remoteAlerts.collect { alert ->
                remoteAlert.value = alert
            }
        }
        startDiscovery()
    }

    override fun onCleared() {
        discoveryManager.stopScan()
        wsClient.disconnect()
        super.onCleared()
    }

    fun startDiscovery() {
        discoveryManager.startScan()
    }

    fun clearRemoteAlert() {
        remoteAlert.value = null
    }

    fun connectWithReachabilityCheck(host: String, port: Int, savedToken: String? = null, pin: String? = null) {
        val cleanHost = host.trim()
        if (cleanHost.isBlank()) {
            reachabilityStatus.value = "Please enter an IP address"
            return
        }
        viewModelScope.launch {
            reachabilityStatus.value = "Checking reachability to $cleanHost:$port…"
            val reachable = discoveryManager.verifyTcpReachability(cleanHost, port)
            if (!reachable) {
                reachabilityStatus.value = "Target unreachable at $cleanHost:$port. Ensure Wi-Fi/Hotspot and Target Receiver are active."
                return@launch
            }
            reachabilityStatus.value = null
            wsClient.connect(cleanHost, port, savedToken = savedToken, pin = pin)
        }
    }

    fun connectSavedTarget(target: SavedTargetDevice) {
        connectWithReachabilityCheck(
            host = target.host,
            port = target.port,
            savedToken = target.sessionToken
        )
    }

    fun connectDiscoveredTarget(target: DiscoveredTarget) {
        val saved = currentSettings.value.savedTargets.firstOrNull {
            it.deviceId == target.deviceId || (it.host == target.host && it.port == target.port)
        }
        connectWithReachabilityCheck(
            host = target.host,
            port = target.port,
            savedToken = saved?.sessionToken
        )
    }

    fun submitPairingPin(pin: String) {
        wsClient.submitPin(pin)
    }

    fun disconnect() {
        wsClient.disconnect()
    }

    fun removeSavedTarget(deviceId: String) {
        viewModelScope.launch { repo.removeSavedTarget(deviceId) }
    }

    fun toggleKeyboard() {
        val curr = currentSettings.value
        val nextKeyboard = !curr.keyboardEnabled
        val nextMouse = if (!nextKeyboard && !curr.mouseEnabled) true else curr.mouseEnabled
        viewModelScope.launch {
            repo.updateLayoutToggles(
                keyboardEnabled = nextKeyboard,
                mouseEnabled = if (!nextKeyboard) true else nextMouse
            )
        }
    }

    fun toggleMouse() {
        val curr = currentSettings.value
        val nextMouse = !curr.mouseEnabled
        val nextKeyboard = if (!nextMouse && !curr.keyboardEnabled) true else curr.keyboardEnabled
        viewModelScope.launch {
            repo.updateLayoutToggles(
                keyboardEnabled = if (!nextMouse) true else nextKeyboard,
                mouseEnabled = nextMouse
            )
        }
    }

    fun setLayoutMode(mode: LayoutMode) {
        viewModelScope.launch {
            when (mode) {
                LayoutMode.SPLIT -> repo.updateLayoutToggles(keyboardEnabled = true, mouseEnabled = true)
                LayoutMode.KEYBOARD_ONLY -> repo.updateLayoutToggles(keyboardEnabled = true, mouseEnabled = false)
                LayoutMode.TOUCHPAD_ONLY -> repo.updateLayoutToggles(keyboardEnabled = false, mouseEnabled = true)
            }
        }
    }

    fun updateSplitRatio(ratio: Float) {
        viewModelScope.launch { repo.updateSplitRatio(ratio) }
    }

    fun toggleCodingBar() {
        val next = !currentSettings.value.codingBarEnabled
        viewModelScope.launch { repo.updateCodingBarEnabled(next) }
    }

    fun updateCodingBarEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.updateCodingBarEnabled(enabled) }
    }

    fun updateSensitivity(value: Float) {
        viewModelScope.launch { repo.updateSensitivity(value) }
    }

    fun updateAcceleration(enabled: Boolean) {
        viewModelScope.launch { repo.updateAcceleration(enabled) }
    }

    fun updateNaturalScroll(natural: Boolean) {
        viewModelScope.launch { repo.updateNaturalScroll(natural) }
    }

    fun updateTapToClick(enabled: Boolean) {
        viewModelScope.launch { repo.updateTapToClick(enabled) }
    }

    fun updateShowMouseButtons(show: Boolean) {
        viewModelScope.launch { repo.updateShowMouseButtons(show) }
    }

    fun updateHapticFeedback(enabled: Boolean) {
        viewModelScope.launch { repo.updateHapticFeedback(enabled) }
    }

    fun updateThemeMode(mode: ControllerThemeMode) {
        viewModelScope.launch { repo.updateThemeMode(mode) }
    }

    fun sendPointerMove(dx: Float, dy: Float) = wsClient.queuePointerMove(dx, dy)
    fun sendPointerDown(button: MouseButton) = wsClient.sendPointerDown(button)
    fun sendPointerUp(button: MouseButton) = wsClient.sendPointerUp(button)
    fun sendLeftClick() = wsClient.sendLeftClick()
    fun sendRightClick() = wsClient.sendRightClick()
    fun sendDoubleClick() = wsClient.sendDoubleClick()
    fun sendLongPress() = wsClient.sendLongPress()
    fun sendScroll(dx: Float, dy: Float) = wsClient.sendScroll(dx, dy)
    fun sendTextInput(text: String, mask: ModifierMask) = wsClient.sendTextInput(text, mask)
    fun sendKeyPress(code: RemoteKeyCode, mask: ModifierMask) = wsClient.sendKeyPress(code, mask)
    fun sendNavigation(nav: NavigationType) = wsClient.sendNavigation(nav)
}
