package com.airdeck.target.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airdeck.protocol.RightClickBehavior
import com.airdeck.target.TargetApplication
import com.airdeck.target.data.PointerAppearance
import com.airdeck.target.data.TargetSettings
import com.airdeck.target.data.TargetThemeMode
import com.airdeck.target.input.RemoteInputAccessibilityService
import com.airdeck.target.input.RemoteInputMethodService
import com.airdeck.target.network.NetworkAddressHelper
import com.airdeck.target.service.TargetReceiverService
import com.airdeck.target.service.TargetServiceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PermissionChecklistState(
    val overlayGranted: Boolean = false,
    val accessibilityGranted: Boolean = false,
    val imeEnabled: Boolean = false,
    val imeSelected: Boolean = false,
    val notificationGranted: Boolean = true,
    val batteryOptimizationIgnored: Boolean = false
)

data class TargetUiState(
    val settings: TargetSettings = TargetSettings(),
    val serviceStatus: TargetServiceStatus = TargetServiceStatus(),
    val permissions: PermissionChecklistState = PermissionChecklistState(),
    val localIps: List<String> = emptyList()
)

class TargetViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as TargetApplication
    private val repo = app.preferencesRepository

    private val permissionsFlow = MutableStateFlow(readPermissions(application))
    private val localIpsFlow = MutableStateFlow(NetworkAddressHelper.getLocalIpv4Addresses())

    val uiState: StateFlow<TargetUiState> = combine(
        combine(
            repo.settingsFlow,
            TargetReceiverService.status,
            permissionsFlow,
            localIpsFlow
        ) { settings, serviceStatus, permissions, ips ->
            val mergedIps = if (serviceStatus.localIpAddresses.isNotEmpty()) {
                serviceStatus.localIpAddresses
            } else {
                ips
            }
            TargetUiState(
                settings = settings,
                serviceStatus = serviceStatus,
                permissions = permissions,
                localIps = mergedIps
            )
        },
        RemoteInputAccessibilityService.instance,
        RemoteInputMethodService.inputActive
    ) { base, a11yInstance, _ ->
        val ctx = getApplication<Application>()
        val refreshed = readPermissions(ctx).copy(
            accessibilityGranted = a11yInstance != null || isAccessibilityServiceEnabled(ctx)
        )
        base.copy(permissions = refreshed)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TargetUiState()
    )

    init {
        viewModelScope.launch {
            repo.ensureInitialized()
        }
    }

    fun refreshSystemState() {
        val ctx = getApplication<Application>()
        permissionsFlow.value = readPermissions(ctx)
        localIpsFlow.value = NetworkAddressHelper.getLocalIpv4Addresses()
        if (TargetReceiverService.status.value.isRunning) {
            TargetReceiverService.refreshIps(ctx)
        }
    }

    fun startReceiver() {
        TargetReceiverService.start(getApplication())
    }

    fun stopReceiver() {
        TargetReceiverService.stop(getApplication())
    }

    fun disconnectActiveController() {
        TargetReceiverService.disconnectClient(getApplication())
    }

    fun regeneratePin() {
        viewModelScope.launch { repo.regeneratePin() }
    }

    fun updateDeviceName(name: String) {
        viewModelScope.launch { repo.updateDeviceName(name) }
    }

    fun updatePointerVisible(visible: Boolean) {
        viewModelScope.launch { repo.updatePointerVisible(visible) }
    }

    fun updatePointerSizeDp(sizeDp: Float) {
        viewModelScope.launch { repo.updatePointerSizeDp(sizeDp) }
    }

    fun updatePointerAppearance(appearance: PointerAppearance) {
        viewModelScope.launch { repo.updatePointerAppearance(appearance) }
    }

    fun updatePointerColor(argb: Long) {
        viewModelScope.launch { repo.updatePointerColor(argb) }
    }

    fun updatePointerSpeedScale(speed: Float) {
        viewModelScope.launch { repo.updatePointerSpeedScale(speed) }
    }

    fun updatePointerAutoHide(seconds: Int) {
        viewModelScope.launch { repo.updatePointerAutoHide(seconds) }
    }

    fun updateRightClickBehavior(behavior: RightClickBehavior) {
        viewModelScope.launch { repo.updateRightClickBehavior(behavior) }
    }

    fun updateNaturalScroll(natural: Boolean) {
        viewModelScope.launch { repo.updateNaturalScroll(natural) }
    }

    fun updateThemeMode(mode: TargetThemeMode) {
        viewModelScope.launch { repo.updateThemeMode(mode) }
    }

    fun revokeController(controllerId: String) {
        viewModelScope.launch { repo.revokeController(controllerId) }
    }

    private fun readPermissions(context: Context): PermissionChecklistState {
        val overlay = Settings.canDrawOverlays(context)
        val a11y = RemoteInputAccessibilityService.instance.value != null ||
            isAccessibilityServiceEnabled(context)
        val imeEnabled = RemoteInputMethodService.isImeEnabled(context)
        val imeSelected = RemoteInputMethodService.isImeSelected(context)
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryIgnored = pm.isIgnoringBatteryOptimizations(context.packageName)

        return PermissionChecklistState(
            overlayGranted = overlay,
            accessibilityGranted = a11y,
            imeEnabled = imeEnabled,
            imeSelected = imeSelected,
            notificationGranted = notif,
            batteryOptimizationIgnored = batteryIgnored
        )
    }

    private fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val expected = ComponentName(context, RemoteInputAccessibilityService::class.java)
        val enabledByManager = am?.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )?.any {
            val svc = it.resolveInfo?.serviceInfo
            svc != null && svc.packageName == expected.packageName && svc.name == expected.className
        } == true
        if (enabledByManager) return true

        val enabledSetting = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledSetting.split(':').any { entry ->
            val comp = ComponentName.unflattenFromString(entry)
            comp == expected
        }
    }
}

