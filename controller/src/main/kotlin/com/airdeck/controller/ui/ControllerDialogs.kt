package com.airdeck.controller.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.airdeck.controller.data.ControllerThemeMode
import com.airdeck.controller.data.SavedTargetDevice
import com.airdeck.controller.network.ConnectionState
import com.airdeck.controller.network.DiscoveredTarget
import com.airdeck.protocol.ProtocolConstants

@Composable
fun ConnectTargetDialog(
    state: ControllerUiState,
    onDismiss: () -> Unit,
    onRescan: () -> Unit,
    onConnectDiscovered: (DiscoveredTarget) -> Unit,
    onConnectSaved: (SavedTargetDevice) -> Unit,
    onRemoveSaved: (String) -> Unit,
    onManualConnect: (host: String, port: Int) -> Unit,
    onSubmitPin: (String) -> Unit
) {
    var manualIp by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf(ProtocolConstants.DEFAULT_WS_PORT.toString()) }
    var pinInput by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                .padding(18.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Connect Target Device",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            if (state.connectionState is ConnectionState.AwaitingPin) {
                val awaiting = state.connectionState
                Spacer(Modifier.height(8.dp))
                Text(
                    "Enter 6-digit PIN shown on ${awaiting.targetName}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                awaiting.errorMessage?.let { err ->
                    Spacer(Modifier.height(4.dp))
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pinInput = it },
                        label = { Text("Pairing PIN") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onSubmitPin(pinInput) },
                        enabled = pinInput.length >= 4
                    ) {
                        Text("Pair")
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
            }

            state.reachabilityStatus?.let { status ->
                Spacer(Modifier.height(8.dp))
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (state.connectionState is ConnectionState.Failed) {
                Spacer(Modifier.height(8.dp))
                Text(
                    state.connectionState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Nearby Devices (Wi-Fi / Hotspot)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    OutlinedButton(onClick = onRescan) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Scan")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            if (state.discoveredTargets.isEmpty()) {
                Text(
                    "No targets discovered automatically yet. Make sure AirDeck Target is running on the same Wi-Fi or connected to this phone's hotspot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.discoveredTargets.forEach { target ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { onConnectDiscovered(target) }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Devices, contentDescription = null)
                            Column {
                                Text(target.deviceName, fontWeight = FontWeight.Medium)
                                val res = if (target.screenWidthPx > 0) " • ${target.screenWidthPx}x${target.screenHeightPx}" else ""
                                Text(
                                    "${target.host}:${target.port}$res (${target.source})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        Text("Connect", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (state.settings.savedTargets.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    "Paired Devices",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
                state.settings.savedTargets.forEach { saved ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { onConnectSaved(saved) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(saved.deviceName, fontWeight = FontWeight.Medium)
                            Text(
                                "${saved.host}:${saved.port}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        IconButton(onClick = { onRemoveSaved(saved.deviceId) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Forget")
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Text(
                "Manual IP Connection",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = manualIp,
                    onValueChange = { manualIp = it },
                    label = { Text("Target IP (e.g. 192.168.43.x)") },
                    singleLine = true,
                    modifier = Modifier.weight(1.7f)
                )
                OutlinedTextField(
                    value = manualPort,
                    onValueChange = { if (it.length <= 5 && it.all(Char::isDigit)) manualPort = it },
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.8f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    val p = manualPort.toIntOrNull() ?: ProtocolConstants.DEFAULT_WS_PORT
                    onManualConnect(manualIp, p)
                },
                enabled = manualIp.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Verify & Connect")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControllerSettingsDialog(
    state: ControllerUiState,
    onDismiss: () -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onAccelerationChange: (Boolean) -> Unit,
    onNaturalScrollChange: (Boolean) -> Unit,
    onTapToClickChange: (Boolean) -> Unit,
    onShowMouseButtonsChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onThemeModeChange: (ControllerThemeMode) -> Unit,
    onLayoutModeChange: (LayoutMode) -> Unit,
    onCodingBarChange: (Boolean) -> Unit,
    onSplitRatioPreset: (Float) -> Unit
) {
    val s = state.settings
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Controller Settings", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Layout Mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        LayoutMode.SPLIT to "Split",
                        LayoutMode.KEYBOARD_ONLY to "Keyboard Only",
                        LayoutMode.TOUCHPAD_ONLY to "Touchpad Only"
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = state.layoutMode == mode,
                            onClick = { onLayoutModeChange(mode) },
                            label = { Text(label) }
                        )
                    }
                }

                if (state.layoutMode == LayoutMode.SPLIT) {
                    Text("Landscape Split Preset", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            0.72f to "72 / 28 Coding",
                            0.58f to "58 / 42 Balanced",
                            0.80f to "80 / 20 Max Keys"
                        ).forEach { (ratio, label) ->
                            FilterChip(
                                selected = kotlin.math.abs(s.splitRatio - ratio) < 0.03f,
                                onClick = { onSplitRatioPreset(ratio) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                SettingToggleRow("Coding Symbols Row ({ } [ ] ( ) ; : ' \")", s.codingBarEnabled, onCodingBarChange)

                Text("Pointer Speed: ${"%.2f".format(s.pointerSensitivity)}x")
                Slider(
                    value = s.pointerSensitivity,
                    onValueChange = onSensitivityChange,
                    valueRange = 0.35f..3.2f
                )

                SettingToggleRow("Pointer Acceleration", s.pointerAcceleration, onAccelerationChange)
                SettingToggleRow("Tap to Click", s.tapToClick, onTapToClickChange)
                SettingToggleRow("Natural Scroll", s.naturalScroll, onNaturalScrollChange)
                SettingToggleRow("Show Left / Right Mouse Buttons", s.showMouseButtons, onShowMouseButtonsChange)
                SettingToggleRow("Haptic Feedback", s.hapticFeedback, onHapticsChange)

                Text("Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ControllerThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = s.themeMode == mode,
                            onClick = { onThemeModeChange(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                if (state.connectionState is ConnectionState.Connected) {
                    HorizontalDivider()
                    val c = state.connectionState
                    Text(
                        "Target: ${c.targetDeviceName} (${c.screenWidthPx}x${c.screenHeightPx})\n" +
                            "Backend: ${c.capabilities.backendName}\n" +
                            "Accessibility: ${if (c.capabilities.accessibilityEnabled) "Active" else "Off"} • " +
                            "Overlay: ${if (c.capabilities.overlayEnabled) "Active" else "Off"} • " +
                            "IME: ${if (c.capabilities.imeActive) "Active" else "Fallback"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

