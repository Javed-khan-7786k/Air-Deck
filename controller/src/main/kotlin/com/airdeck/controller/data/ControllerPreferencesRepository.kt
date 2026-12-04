package com.airdeck.controller.data

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.airdeck.protocol.PairingSecurity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.controllerDataStore by preferencesDataStore(name = "airdeck_controller_prefs")

enum class ControllerThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

@Serializable
data class SavedTargetDevice(
    val deviceId: String,
    val deviceName: String,
    val host: String,
    val port: Int,
    val sessionToken: String,
    val lastConnectedMs: Long
)

data class ControllerSettings(
    val controllerId: String = "",
    val controllerName: String = Build.MODEL ?: "Android Controller",
    val pointerSensitivity: Float = 1.25f,
    val pointerAcceleration: Boolean = true,
    val naturalScroll: Boolean = true,
    val tapToClick: Boolean = true,
    val showMouseButtons: Boolean = true,
    val hapticFeedback: Boolean = true,
    val keyboardEnabled: Boolean = true,
    val mouseEnabled: Boolean = true,
    val codingBarEnabled: Boolean = true,
    val splitRatio: Float = 0.72f,
    val themeMode: ControllerThemeMode = ControllerThemeMode.DARK,
    val savedTargets: List<SavedTargetDevice> = emptyList()
)

class ControllerPreferencesRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val CONTROLLER_ID = stringPreferencesKey("controller_id")
        val CONTROLLER_NAME = stringPreferencesKey("controller_name")
        val SENSITIVITY = floatPreferencesKey("pointer_sensitivity")
        val ACCELERATION = booleanPreferencesKey("pointer_acceleration")
        val NATURAL_SCROLL = booleanPreferencesKey("natural_scroll")
        val TAP_TO_CLICK = booleanPreferencesKey("tap_to_click")
        val SHOW_MOUSE_BUTTONS = booleanPreferencesKey("show_mouse_buttons")
        val HAPTICS = booleanPreferencesKey("haptic_feedback")
        val KEYBOARD_ENABLED = booleanPreferencesKey("keyboard_enabled")
        val MOUSE_ENABLED = booleanPreferencesKey("mouse_enabled")
        val CODING_BAR_ENABLED = booleanPreferencesKey("coding_bar_enabled")
        val SPLIT_RATIO = floatPreferencesKey("split_ratio")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SAVED_TARGETS = stringPreferencesKey("saved_targets_json")
    }

    val settingsFlow: Flow<ControllerSettings> = context.controllerDataStore.data.map { prefs ->
        val savedJson = prefs[Keys.SAVED_TARGETS]
        val saved = if (savedJson.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<SavedTargetDevice>>(savedJson) }
                .getOrDefault(emptyList())
                .sortedByDescending { it.lastConnectedMs }
        }

        ControllerSettings(
            controllerId = prefs[Keys.CONTROLLER_ID] ?: "",
            controllerName = prefs[Keys.CONTROLLER_NAME] ?: (Build.MODEL ?: "Android Controller"),
            pointerSensitivity = prefs[Keys.SENSITIVITY] ?: 1.25f,
            pointerAcceleration = prefs[Keys.ACCELERATION] ?: true,
            naturalScroll = prefs[Keys.NATURAL_SCROLL] ?: true,
            tapToClick = prefs[Keys.TAP_TO_CLICK] ?: true,
            showMouseButtons = prefs[Keys.SHOW_MOUSE_BUTTONS] ?: true,
            hapticFeedback = prefs[Keys.HAPTICS] ?: true,
            keyboardEnabled = prefs[Keys.KEYBOARD_ENABLED] ?: true,
            mouseEnabled = prefs[Keys.MOUSE_ENABLED] ?: true,
            codingBarEnabled = prefs[Keys.CODING_BAR_ENABLED] ?: true,
            splitRatio = prefs[Keys.SPLIT_RATIO] ?: 0.72f,
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ControllerThemeMode.valueOf(it) }.getOrNull() }
                ?: ControllerThemeMode.DARK,
            savedTargets = saved
        )
    }

    suspend fun ensureInitialized(): ControllerSettings {
        val current = settingsFlow.first()
        if (current.controllerId.isNotBlank()) return current
        val generated = PairingSecurity.generateId()
        context.controllerDataStore.edit { prefs ->
            prefs[Keys.CONTROLLER_ID] = generated
            if (prefs[Keys.CONTROLLER_NAME].isNullOrBlank()) {
                prefs[Keys.CONTROLLER_NAME] = Build.MODEL ?: "Android Controller"
            }
        }
        return settingsFlow.first()
    }

    suspend fun updateSensitivity(value: Float) {
        context.controllerDataStore.edit { it[Keys.SENSITIVITY] = value.coerceIn(0.3f, 3.5f) }
    }

    suspend fun updateAcceleration(enabled: Boolean) {
        context.controllerDataStore.edit { it[Keys.ACCELERATION] = enabled }
    }

    suspend fun updateNaturalScroll(natural: Boolean) {
        context.controllerDataStore.edit { it[Keys.NATURAL_SCROLL] = natural }
    }

    suspend fun updateTapToClick(enabled: Boolean) {
        context.controllerDataStore.edit { it[Keys.TAP_TO_CLICK] = enabled }
    }

    suspend fun updateShowMouseButtons(show: Boolean) {
        context.controllerDataStore.edit { it[Keys.SHOW_MOUSE_BUTTONS] = show }
    }

    suspend fun updateHapticFeedback(enabled: Boolean) {
        context.controllerDataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun updateLayoutToggles(keyboardEnabled: Boolean, mouseEnabled: Boolean) {
        val k = if (!keyboardEnabled && !mouseEnabled) true else keyboardEnabled
        context.controllerDataStore.edit {
            it[Keys.KEYBOARD_ENABLED] = k
            it[Keys.MOUSE_ENABLED] = mouseEnabled
        }
    }

    suspend fun updateCodingBarEnabled(enabled: Boolean) {
        context.controllerDataStore.edit { it[Keys.CODING_BAR_ENABLED] = enabled }
    }

    suspend fun updateSplitRatio(ratio: Float) {
        context.controllerDataStore.edit { it[Keys.SPLIT_RATIO] = ratio.coerceIn(0.42f, 0.82f) }
    }

    suspend fun updateThemeMode(mode: ControllerThemeMode) {
        context.controllerDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun saveTargetDevice(device: SavedTargetDevice) {
        context.controllerDataStore.edit { prefs ->
            val existing = prefs[Keys.SAVED_TARGETS]?.let {
                runCatching { json.decodeFromString<List<SavedTargetDevice>>(it) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = existing.filterNot {
                it.deviceId == device.deviceId || (it.host == device.host && it.port == device.port)
            } + device
            prefs[Keys.SAVED_TARGETS] = json.encodeToString(updated)
        }
    }

    suspend fun removeSavedTarget(deviceId: String) {
        context.controllerDataStore.edit { prefs ->
            val existing = prefs[Keys.SAVED_TARGETS]?.let {
                runCatching { json.decodeFromString<List<SavedTargetDevice>>(it) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = existing.filterNot { it.deviceId == deviceId }
            prefs[Keys.SAVED_TARGETS] = json.encodeToString(updated)
        }
    }
}

