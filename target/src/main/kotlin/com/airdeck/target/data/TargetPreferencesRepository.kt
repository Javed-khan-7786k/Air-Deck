package com.airdeck.target.data

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.airdeck.protocol.PairingSecurity
import com.airdeck.protocol.ProtocolConstants
import com.airdeck.protocol.RightClickBehavior
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.targetDataStore by preferencesDataStore(name = "airdeck_target_prefs")

enum class PointerAppearance {
    ARROW,
    DOT,
    RING
}

enum class TargetThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

@Serializable
data class PairedControllerRecord(
    val controllerId: String,
    val controllerName: String,
    val sessionToken: String,
    val pairedAtMs: Long
)

data class TargetSettings(
    val deviceId: String = "",
    val deviceName: String = Build.MODEL ?: "Android Target",
    val pairingPin: String = "000000",
    val wsPort: Int = ProtocolConstants.DEFAULT_WS_PORT,
    val pointerVisible: Boolean = true,
    val pointerSizeDp: Float = 26f,
    val pointerAppearance: PointerAppearance = PointerAppearance.ARROW,
    val pointerColorArgb: Long = 0xFFF59E0B,
    val pointerSpeedScale: Float = 1.0f,
    val pointerAutoHideSeconds: Int = 0,
    val rightClickBehavior: RightClickBehavior = RightClickBehavior.LONG_PRESS_CONTEXT,
    val naturalScroll: Boolean = true,
    val themeMode: TargetThemeMode = TargetThemeMode.SYSTEM,
    val pairedControllers: List<PairedControllerRecord> = emptyList()
)

class TargetPreferencesRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val PAIRING_PIN = stringPreferencesKey("pairing_pin")
        val WS_PORT = intPreferencesKey("ws_port")
        val POINTER_VISIBLE = booleanPreferencesKey("pointer_visible")
        val POINTER_SIZE_DP = floatPreferencesKey("pointer_size_dp")
        val POINTER_APPEARANCE = stringPreferencesKey("pointer_appearance")
        val POINTER_COLOR = stringPreferencesKey("pointer_color_hex")
        val POINTER_SPEED = floatPreferencesKey("pointer_speed")
        val POINTER_AUTO_HIDE = intPreferencesKey("pointer_auto_hide_sec")
        val RIGHT_CLICK_BEHAVIOR = stringPreferencesKey("right_click_behavior")
        val NATURAL_SCROLL = booleanPreferencesKey("natural_scroll")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PAIRED_CONTROLLERS = stringPreferencesKey("paired_controllers_json")
    }

    val settingsFlow: Flow<TargetSettings> = context.targetDataStore.data.map { prefs ->
        val pairedJson = prefs[Keys.PAIRED_CONTROLLERS]
        val paired = if (pairedJson.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<PairedControllerRecord>>(pairedJson) }
                .getOrDefault(emptyList())
        }

        TargetSettings(
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            deviceName = prefs[Keys.DEVICE_NAME] ?: (Build.MODEL ?: "Android Target"),
            pairingPin = prefs[Keys.PAIRING_PIN] ?: "000000",
            wsPort = prefs[Keys.WS_PORT] ?: ProtocolConstants.DEFAULT_WS_PORT,
            pointerVisible = prefs[Keys.POINTER_VISIBLE] ?: true,
            pointerSizeDp = prefs[Keys.POINTER_SIZE_DP] ?: 26f,
            pointerAppearance = prefs[Keys.POINTER_APPEARANCE]
                ?.let { runCatching { PointerAppearance.valueOf(it) }.getOrNull() }
                ?: PointerAppearance.ARROW,
            pointerColorArgb = prefs[Keys.POINTER_COLOR]?.toLongOrNull(16) ?: 0xFFF59E0B,
            pointerSpeedScale = prefs[Keys.POINTER_SPEED] ?: 1.0f,
            pointerAutoHideSeconds = prefs[Keys.POINTER_AUTO_HIDE] ?: 0,
            rightClickBehavior = prefs[Keys.RIGHT_CLICK_BEHAVIOR]
                ?.let { runCatching { RightClickBehavior.valueOf(it) }.getOrNull() }
                ?: RightClickBehavior.LONG_PRESS_CONTEXT,
            naturalScroll = prefs[Keys.NATURAL_SCROLL] ?: true,
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { TargetThemeMode.valueOf(it) }.getOrNull() }
                ?: TargetThemeMode.SYSTEM,
            pairedControllers = paired
        )
    }

    suspend fun ensureInitialized(): TargetSettings {
        val current = settingsFlow.first()
        if (current.deviceId.isNotBlank() && current.pairingPin != "000000") {
            return current
        }
        val newId = current.deviceId.ifBlank { PairingSecurity.generateId() }
        val newPin = if (current.pairingPin == "000000") PairingSecurity.generatePin(6) else current.pairingPin
        context.targetDataStore.edit { prefs ->
            prefs[Keys.DEVICE_ID] = newId
            prefs[Keys.PAIRING_PIN] = newPin
            if (prefs[Keys.DEVICE_NAME].isNullOrBlank()) {
                prefs[Keys.DEVICE_NAME] = Build.MODEL ?: "Android Target"
            }
        }
        return settingsFlow.first()
    }

    suspend fun regeneratePin(): String {
        val pin = PairingSecurity.generatePin(6)
        context.targetDataStore.edit { it[Keys.PAIRING_PIN] = pin }
        return pin
    }

    suspend fun updateDeviceName(name: String) {
        val trimmed = name.trim().take(32)
        if (trimmed.isNotEmpty()) {
            context.targetDataStore.edit { it[Keys.DEVICE_NAME] = trimmed }
        }
    }

    suspend fun updatePointerVisible(visible: Boolean) {
        context.targetDataStore.edit { it[Keys.POINTER_VISIBLE] = visible }
    }

    suspend fun updatePointerSizeDp(sizeDp: Float) {
        context.targetDataStore.edit { it[Keys.POINTER_SIZE_DP] = sizeDp.coerceIn(16f, 52f) }
    }

    suspend fun updatePointerAppearance(appearance: PointerAppearance) {
        context.targetDataStore.edit { it[Keys.POINTER_APPEARANCE] = appearance.name }
    }

    suspend fun updatePointerColor(argb: Long) {
        context.targetDataStore.edit { it[Keys.POINTER_COLOR] = argb.toString(16) }
    }

    suspend fun updatePointerSpeedScale(speed: Float) {
        context.targetDataStore.edit { it[Keys.POINTER_SPEED] = speed.coerceIn(0.4f, 2.5f) }
    }

    suspend fun updatePointerAutoHide(seconds: Int) {
        context.targetDataStore.edit { it[Keys.POINTER_AUTO_HIDE] = seconds.coerceIn(0, 60) }
    }

    suspend fun updateRightClickBehavior(behavior: RightClickBehavior) {
        context.targetDataStore.edit { it[Keys.RIGHT_CLICK_BEHAVIOR] = behavior.name }
    }

    suspend fun updateNaturalScroll(natural: Boolean) {
        context.targetDataStore.edit { it[Keys.NATURAL_SCROLL] = natural }
    }

    suspend fun updateThemeMode(mode: TargetThemeMode) {
        context.targetDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun savePairedController(record: PairedControllerRecord) {
        context.targetDataStore.edit { prefs ->
            val current = prefs[Keys.PAIRED_CONTROLLERS]?.let {
                runCatching { json.decodeFromString<List<PairedControllerRecord>>(it) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = current.filterNot { it.controllerId == record.controllerId } + record
            prefs[Keys.PAIRED_CONTROLLERS] = json.encodeToString(updated)
        }
    }

    suspend fun revokeController(controllerId: String) {
        context.targetDataStore.edit { prefs ->
            val current = prefs[Keys.PAIRED_CONTROLLERS]?.let {
                runCatching { json.decodeFromString<List<PairedControllerRecord>>(it) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = current.filterNot { it.controllerId == controllerId }
            prefs[Keys.PAIRED_CONTROLLERS] = json.encodeToString(updated)
        }
    }

    suspend fun clearAllPairedControllers() {
        context.targetDataStore.edit { prefs ->
            prefs[Keys.PAIRED_CONTROLLERS] = "[]"
        }
    }
}

