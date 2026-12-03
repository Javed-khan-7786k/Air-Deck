package com.airdeck.target.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airdeck.protocol.RightClickBehavior
import com.airdeck.target.data.PointerAppearance
import com.airdeck.target.data.TargetThemeMode
import kotlin.math.roundToInt

private val PointerPalette = listOf(
    0xFFF59E0B, // Amber
    0xFF38BDF8, // Sky
    0xFF10B981, // Emerald
    0xFFF43F5E, // Rose
    0xFFFFFFFF  // White
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TargetMainScreen(
    state: TargetUiState,
    onStartReceiver: () -> Unit,
    onStopReceiver: () -> Unit,
    onDisconnectClient: () -> Unit,
    onRegeneratePin: () -> Unit,
    onUpdateDeviceName: (String) -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onOpenImeSettings: () -> Unit,
    onShowImePicker: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onPointerVisibleChange: (Boolean) -> Unit,
    onPointerSizeChange: (Float) -> Unit,
    onPointerAppearanceChange: (PointerAppearance) -> Unit,
    onPointerColorChange: (Long) -> Unit,
    onPointerSpeedChange: (Float) -> Unit,
    onPointerAutoHideChange: (Int) -> Unit,
    onRightClickBehaviorChange: (RightClickBehavior) -> Unit,
    onNaturalScrollChange: (Boolean) -> Unit,
    onThemeModeChange: (TargetThemeMode) -> Unit,
    onRevokeController: (String) -> Unit
) {
    val scrollState = rememberScrollState()
    var editingName by remember(state.settings.deviceName) {
        mutableStateOf(state.settings.deviceName)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("AirDeck Target", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (state.serviceStatus.isRunning) {
                                if (state.serviceStatus.activeSession != null) {
                                    "Connected to ${state.serviceStatus.activeSession.controllerName}"
                                } else {
                                    "Receiver active • Waiting for controller"
                                }
                            } else {
                                "Receiver stopped"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        TargetThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.settings.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            TargetThemeMode.SYSTEM -> "Auto"
                                            TargetThemeMode.DARK -> "Dark"
                                            TargetThemeMode.LIGHT -> "Light"
                                        },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Receiver & Network Status Card
            SectionCard(title = "Receiver & Pairing") {
                val running = state.serviceStatus.isRunning
                val session = state.serviceStatus.activeSession

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        session != null -> Color(0xFF10B981)
                                        running -> Color(0xFFF59E0B)
                                        else -> Color(0xFF64748B)
                                    }
                                )
                        )
                        Text(
                            text = when {
                                session != null -> "Controller Connected"
                                running -> "Listening on Local Network"
                                else -> "Offline"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = if (running) onStopReceiver else onStartReceiver,
                        colors = if (running) {
                            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        } else {
                            ButtonDefaults.buttonColors()
                        }
                    ) {
                        Icon(
                            Icons.Rounded.PowerSettingsNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (running) "Stop" else "Start")
                    }
                }

                if (session != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(session.controllerName, fontWeight = FontWeight.Medium)
                            Text(
                                "IP: ${session.remoteAddress}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = onDisconnectClient) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Disconnect")
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))

                // Pairing PIN + Local IP Addresses
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "Pairing PIN",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            state.settings.pairingPin,
                            style = MaterialTheme.typography.headlineMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedButton(onClick = onRegeneratePin) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New PIN")
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    "Local IP & Port (Wi-Fi or Hotspot)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                if (state.localIps.isEmpty()) {
                    Text(
                        "No active Wi-Fi or Hotspot interface detected. Connect to Wi-Fi or Controller Hotspot.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    state.localIps.forEach { ip ->
                        Text(
                            "$ip:${state.settings.wsPort}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = editingName,
                        onValueChange = { editingName = it },
                        label = { Text("Target Device Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onUpdateDeviceName(editingName) },
                        enabled = editingName.isNotBlank() && editingName != state.settings.deviceName
                    ) {
                        Text("Save")
                    }
                }

                state.serviceStatus.lastError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Server notice: $err",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // 2. System Permissions Checklist
            SectionCard(title = "Android Permissions & Input Services") {
                val p = state.permissions
                PermissionRow(
                    title = "Pointer Overlay (SYSTEM_ALERT_WINDOW)",
                    subtitle = "Displays the movable cursor on top of apps.",
                    granted = p.overlayGranted,
                    actionLabel = if (p.overlayGranted) "Granted" else "Grant",
                    onAction = onOpenOverlaySettings
                )
                PermissionRow(
                    title = "Accessibility Gesture Service",
                    subtitle = "Executes clicks, drags, scrolling, Back, Home, Recents.",
                    granted = p.accessibilityGranted,
                    actionLabel = if (p.accessibilityGranted) "Active" else "Enable",
                    onAction = onOpenAccessibilitySettings
                )
                if (!p.accessibilityGranted) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Blocked by \"Restricted setting\" on Android 13–15?\nTap App Info → ⋮ (top right) → Allow restricted settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        OutlinedButton(onClick = onOpenAppInfoSettings) {
                            Text("App Info")
                        }
                    }
                }
                PermissionRow(
                    title = "AirDeck Remote Keyboard (IME)",
                    subtitle = when {
                        p.imeSelected -> "Active input method — full key & text input ready."
                        p.imeEnabled -> "Enabled, but not selected as active keyboard."
                        else -> "Recommended for full typing, Enter, Tab, Arrows, Shortcuts."
                    },
                    granted = p.imeSelected,
                    actionLabel = if (p.imeEnabled) "Switch" else "Enable",
                    onAction = if (p.imeEnabled) onShowImePicker else onOpenImeSettings
                )
                PermissionRow(
                    title = "Foreground Service Notification",
                    subtitle = "Keeps receiver alive while controlling other apps.",
                    granted = p.notificationGranted,
                    actionLabel = if (p.notificationGranted) "Allowed" else "Allow",
                    onAction = onRequestNotifications
                )
                PermissionRow(
                    title = "Unrestricted Battery (Recommended)",
                    subtitle = "Prevents OEM background throttling during long sessions.",
                    granted = p.batteryOptimizationIgnored,
                    actionLabel = if (p.batteryOptimizationIgnored) "Unrestricted" else "Review",
                    onAction = onOpenBatterySettings
                )
            }

            // 3. Pointer Customization
            SectionCard(title = "Pointer Appearance & Input Behavior") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show Pointer Overlay", fontWeight = FontWeight.Medium)
                        Text(
                            "Visible on screen while a controller is connected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.pointerVisible,
                        onCheckedChange = onPointerVisibleChange
                    )
                }

                Spacer(Modifier.height(12.dp))
                // Live Pointer Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(86.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0E121A))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    PointerPreviewCanvas(
                        appearance = state.settings.pointerAppearance,
                        sizeDp = state.settings.pointerSizeDp,
                        color = Color(state.settings.pointerColorArgb)
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text("Pointer Style", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PointerAppearance.entries.forEach { style ->
                        FilterChip(
                            selected = state.settings.pointerAppearance == style,
                            onClick = { onPointerAppearanceChange(style) },
                            label = { Text(style.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Pointer Color", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PointerPalette.forEach { argb ->
                        val selected = state.settings.pointerColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray,
                                    shape = CircleShape
                                )
                                .clickable { onPointerColorChange(argb) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Pointer Size: ${state.settings.pointerSizeDp.roundToInt()} dp")
                Slider(
                    value = state.settings.pointerSizeDp,
                    onValueChange = onPointerSizeChange,
                    valueRange = 16f..52f
                )

                Text("Target Pointer Speed: ${"%.2f".format(state.settings.pointerSpeedScale)}x")
                Slider(
                    value = state.settings.pointerSpeedScale,
                    onValueChange = onPointerSpeedChange,
                    valueRange = 0.4f..2.5f
                )

                Text(
                    "Auto-hide Idle Pointer: " +
                        if (state.settings.pointerAutoHideSeconds == 0) "Off"
                        else "${state.settings.pointerAutoHideSeconds}s"
                )
                Slider(
                    value = state.settings.pointerAutoHideSeconds.toFloat(),
                    onValueChange = { onPointerAutoHideChange(it.roundToInt()) },
                    valueRange = 0f..30f
                )

                Spacer(Modifier.height(6.dp))
                Text("Two-Finger Tap / Right-Click Mapping", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        RightClickBehavior.LONG_PRESS_CONTEXT to "Long Press (Context)",
                        RightClickBehavior.BACK_NAVIGATION to "Back Action",
                        RightClickBehavior.DISABLED to "Disabled"
                    ).forEach { (behavior, label) ->
                        FilterChip(
                            selected = state.settings.rightClickBehavior == behavior,
                            onClick = { onRightClickBehaviorChange(behavior) },
                            label = { Text(label) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Natural Scroll Direction", fontWeight = FontWeight.Medium)
                    Switch(
                        checked = state.settings.naturalScroll,
                        onCheckedChange = onNaturalScrollChange
                    )
                }
            }

            // 4. Paired Controllers
            if (state.settings.pairedControllers.isNotEmpty()) {
                SectionCard(title = "Paired Controllers") {
                    state.settings.pairedControllers.forEach { rec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(rec.controllerName, fontWeight = FontWeight.Medium)
                                Text(
                                    "ID: ${rec.controllerId.take(10)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onRevokeController(rec.controllerId) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Revoke")
                            }
                        }
                    }
                }
            }

            // 5. Honest Android API Capabilities & Limitations
            SectionCard(title = "Android Platform Notes") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "• Standard Android apps cannot inject raw hardware mouse secondary-click events without ADB/Shizuku. Right-click maps to Long Press (context menu) or Back.\n" +
                            "• Overlay cursors are hidden by Android over system permission prompts and secure screens.\n" +
                            "• Activate AirDeck Remote Keyboard for full typing in browsers, search bars, and terminal apps; otherwise Accessibility fallback supports standard text fields.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (granted) Color(0xFF10B981) else Color(0xFFF59E0B),
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        OutlinedButton(onClick = onAction) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun PointerPreviewCanvas(
    appearance: PointerAppearance,
    sizeDp: Float,
    color: Color
) {
    Canvas(modifier = Modifier.size(72.dp)) {
        val sizePx = sizeDp.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f

        when (appearance) {
            PointerAppearance.ARROW -> {
                val ox = cx - sizePx * 0.3f
                val oy = cy - sizePx * 0.45f
                val path = Path().apply {
                    moveTo(ox, oy)
                    lineTo(ox, oy + sizePx * 0.96f)
                    lineTo(ox + sizePx * 0.27f, oy + sizePx * 0.72f)
                    lineTo(ox + sizePx * 0.45f, oy + sizePx * 1.04f)
                    lineTo(ox + sizePx * 0.59f, oy + sizePx * 0.96f)
                    lineTo(ox + sizePx * 0.41f, oy + sizePx * 0.65f)
                    lineTo(ox + sizePx * 0.72f, oy + sizePx * 0.64f)
                    close()
                }
                drawPath(path, color = color)
                drawPath(path, color = Color.White, style = Stroke(width = 2.dp.toPx()))
            }

            PointerAppearance.DOT -> {
                val r = sizePx * 0.34f
                drawCircle(color = color, radius = r, center = Offset(cx, cy))
                drawCircle(
                    color = Color.White,
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            PointerAppearance.RING -> {
                val outer = sizePx * 0.44f
                drawCircle(
                    color = color,
                    radius = outer,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.6.dp.toPx())
                )
                drawCircle(color = Color.White, radius = sizePx * 0.12f, center = Offset(cx, cy))
            }
        }
    }
}

