package com.airdeck.controller.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airdeck.controller.network.ConnectionState
import com.airdeck.protocol.NavigationType
import kotlinx.coroutines.delay

@Composable
fun ControllerScreen(
    state: ControllerUiState,
    viewModel: ControllerViewModel
) {
    var showConnectDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    // Automatically dismiss connect modal once paired & connected
    LaunchedEffect(state.connectionState) {
        if (state.connectionState is ConnectionState.Connected) {
            showConnectDialog = false
        } else if (state.connectionState is ConnectionState.AwaitingPin) {
            showConnectDialog = true
        }
    }

    // Auto-clear transient remote alerts
    LaunchedEffect(state.remoteAlert) {
        if (state.remoteAlert != null) {
            delay(4000L)
            viewModel.clearRemoteAlert()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TopControlBar(
            state = state,
            onOpenConnect = {
                viewModel.startDiscovery()
                showConnectDialog = true
            },
            onDisconnect = { viewModel.disconnect() },
            onToggleCodingBar = { viewModel.toggleCodingBar() },
            onToggleKeyboard = { viewModel.toggleKeyboard() },
            onToggleMouse = { viewModel.toggleMouse() },
            onOpenSettings = { showSettingsDialog = true },
            onNav = { viewModel.sendNavigation(it) }
        )

        AnimatedVisibility(visible = state.remoteAlert != null) {
            state.remoteAlert?.let { msg ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                        .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                        .clickable { viewModel.clearRemoteAlert() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Main Workspace: Dynamic Split / Keyboard-Only / Touchpad-Only in Landscape & Portrait
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val isLandscape = maxWidth >= maxHeight
            val totalWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val mode = state.layoutMode
            val splitWeight by animateFloatAsState(
                targetValue = state.settings.splitRatio,
                animationSpec = tween(durationMillis = 180),
                label = "splitWeight"
            )

            when (mode) {
                LayoutMode.KEYBOARD_ONLY -> {
                    KeyboardArea(
                        modifier = Modifier.fillMaxSize(),
                        codingBarEnabled = state.settings.codingBarEnabled,
                        hapticsEnabled = state.settings.hapticFeedback,
                        onTextInput = { text, mask -> viewModel.sendTextInput(text, mask) },
                        onKeyPress = { code, mask -> viewModel.sendKeyPress(code, mask) },
                        onNavigation = { viewModel.sendNavigation(it) }
                    )
                }

                LayoutMode.TOUCHPAD_ONLY -> {
                    TouchpadArea(
                        modifier = Modifier.fillMaxSize(),
                        sensitivity = state.settings.pointerSensitivity,
                        accelerationEnabled = state.settings.pointerAcceleration,
                        naturalScroll = state.settings.naturalScroll,
                        tapToClick = state.settings.tapToClick,
                        showMouseButtons = state.settings.showMouseButtons,
                        hapticsEnabled = state.settings.hapticFeedback,
                        isConnected = state.connectionState is ConnectionState.Connected,
                        onPointerMove = { dx, dy -> viewModel.sendPointerMove(dx, dy) },
                        onPointerDown = { viewModel.sendPointerDown(it) },
                        onPointerUp = { viewModel.sendPointerUp(it) },
                        onLeftClick = { viewModel.sendLeftClick() },
                        onRightClick = { viewModel.sendRightClick() },
                        onDoubleClick = { viewModel.sendDoubleClick() },
                        onLongPress = { viewModel.sendLongPress() },
                        onScroll = { dx, dy -> viewModel.sendScroll(dx, dy) }
                    )
                }

                LayoutMode.SPLIT -> {
                    if (isLandscape) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            KeyboardArea(
                                modifier = Modifier
                                    .weight(splitWeight)
                                    .fillMaxHeight(),
                                codingBarEnabled = state.settings.codingBarEnabled,
                                hapticsEnabled = state.settings.hapticFeedback,
                                onTextInput = { text, mask -> viewModel.sendTextInput(text, mask) },
                                onKeyPress = { code, mask -> viewModel.sendKeyPress(code, mask) },
                                onNavigation = { viewModel.sendNavigation(it) }
                            )

                            // Draggable resize divider for dynamic shifting
                            Box(
                                modifier = Modifier
                                    .width(10.dp)
                                    .fillMaxHeight()
                                    .pointerInput(totalWidthPx) {
                                        detectHorizontalDragGestures { change, dragAmount ->
                                            change.consume()
                                            val deltaRatio = dragAmount / totalWidthPx
                                            viewModel.updateSplitRatio(state.settings.splitRatio + deltaRatio)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height(44.dp)
                                        .clip(CircleShape)
                                        .background(ControllerPalette.chassisBorder())
                                )
                            }

                            TouchpadArea(
                                modifier = Modifier
                                    .weight(1f - splitWeight)
                                    .fillMaxHeight(),
                                sensitivity = state.settings.pointerSensitivity,
                                accelerationEnabled = state.settings.pointerAcceleration,
                                naturalScroll = state.settings.naturalScroll,
                                tapToClick = state.settings.tapToClick,
                                showMouseButtons = state.settings.showMouseButtons,
                                hapticsEnabled = state.settings.hapticFeedback,
                                isConnected = state.connectionState is ConnectionState.Connected,
                                onPointerMove = { dx, dy -> viewModel.sendPointerMove(dx, dy) },
                                onPointerDown = { viewModel.sendPointerDown(it) },
                                onPointerUp = { viewModel.sendPointerUp(it) },
                                onLeftClick = { viewModel.sendLeftClick() },
                                onRightClick = { viewModel.sendRightClick() },
                                onDoubleClick = { viewModel.sendDoubleClick() },
                                onLongPress = { viewModel.sendLongPress() },
                                onScroll = { dx, dy -> viewModel.sendScroll(dx, dy) }
                            )
                        }
                    } else {
                        // Portrait Split: Compact Touchpad Top, Tall Coding Keyboard Bottom
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TouchpadArea(
                                modifier = Modifier
                                    .weight(0.34f)
                                    .fillMaxWidth(),
                                sensitivity = state.settings.pointerSensitivity,
                                accelerationEnabled = state.settings.pointerAcceleration,
                                naturalScroll = state.settings.naturalScroll,
                                tapToClick = state.settings.tapToClick,
                                showMouseButtons = state.settings.showMouseButtons,
                                hapticsEnabled = state.settings.hapticFeedback,
                                isConnected = state.connectionState is ConnectionState.Connected,
                                onPointerMove = { dx, dy -> viewModel.sendPointerMove(dx, dy) },
                                onPointerDown = { viewModel.sendPointerDown(it) },
                                onPointerUp = { viewModel.sendPointerUp(it) },
                                onLeftClick = { viewModel.sendLeftClick() },
                                onRightClick = { viewModel.sendRightClick() },
                                onDoubleClick = { viewModel.sendDoubleClick() },
                                onLongPress = { viewModel.sendLongPress() },
                                onScroll = { dx, dy -> viewModel.sendScroll(dx, dy) }
                            )

                            KeyboardArea(
                                modifier = Modifier
                                    .weight(0.66f)
                                    .fillMaxWidth(),
                                codingBarEnabled = state.settings.codingBarEnabled,
                                hapticsEnabled = state.settings.hapticFeedback,
                                onTextInput = { text, mask -> viewModel.sendTextInput(text, mask) },
                                onKeyPress = { code, mask -> viewModel.sendKeyPress(code, mask) },
                                onNavigation = { viewModel.sendNavigation(it) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showConnectDialog) {
        ConnectTargetDialog(
            state = state,
            onDismiss = { showConnectDialog = false },
            onRescan = { viewModel.startDiscovery() },
            onConnectDiscovered = { viewModel.connectDiscoveredTarget(it) },
            onConnectSaved = { viewModel.connectSavedTarget(it) },
            onRemoveSaved = { viewModel.removeSavedTarget(it) },
            onManualConnect = { host, port -> viewModel.connectWithReachabilityCheck(host, port) },
            onSubmitPin = { viewModel.submitPairingPin(it) }
        )
    }

    if (showSettingsDialog) {
        ControllerSettingsDialog(
            state = state,
            onDismiss = { showSettingsDialog = false },
            onSensitivityChange = { viewModel.updateSensitivity(it) },
            onAccelerationChange = { viewModel.updateAcceleration(it) },
            onNaturalScrollChange = { viewModel.updateNaturalScroll(it) },
            onTapToClickChange = { viewModel.updateTapToClick(it) },
            onShowMouseButtonsChange = { viewModel.updateShowMouseButtons(it) },
            onHapticsChange = { viewModel.updateHapticFeedback(it) },
            onThemeModeChange = { viewModel.updateThemeMode(it) },
            onLayoutModeChange = { viewModel.setLayoutMode(it) },
            onCodingBarChange = { viewModel.updateCodingBarEnabled(it) },
            onSplitRatioPreset = { viewModel.updateSplitRatio(it) }
        )
    }
}

@Composable
private fun TopControlBar(
    state: ControllerUiState,
    onOpenConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onToggleCodingBar: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onToggleMouse: () -> Unit,
    onOpenSettings: () -> Unit,
    onNav: (NavigationType) -> Unit
) {
    val conn = state.connectionState
    val indicatorColor = when (conn) {
        is ConnectionState.Connected -> Color(0xFF10B981)
        is ConnectionState.Connecting,
        is ConnectionState.Reconnecting,
        is ConnectionState.AwaitingPin -> Color(0xFFF59E0B)
        is ConnectionState.Failed -> Color(0xFFEF4444)
        ConnectionState.Disconnected -> Color(0xFF64748B)
    }
    val statusLabel = when (conn) {
        is ConnectionState.Connected -> {
            val rtt = conn.rttMs?.let { " • ${it}ms" } ?: ""
            "${conn.targetDeviceName}$rtt"
        }
        is ConnectionState.Connecting -> "Connecting ${conn.host}…"
        is ConnectionState.Reconnecting -> "Reconnecting (#${conn.attempt})…"
        is ConnectionState.AwaitingPin -> "PIN Required"
        is ConnectionState.Failed -> "Disconnected"
        ConnectionState.Disconnected -> "Tap to Connect"
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ControllerPalette.chassisSurface())
            .border(1.dp, ControllerPalette.chassisBorder(), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp)
    ) {
        val compactBar = maxWidth < 560.dp
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Connection indicator + target device name
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenConnect)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(indicatorColor)
                )
                Text(
                    text = statusLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Right: Nav cluster, Coding bar toggle, Keyboard toggle, Mouse toggle, Settings, Connect/Disconnect
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!compactBar) {
                    CompactIconButton(onClick = { onNav(NavigationType.BACK) }, contentDescription = "Back") {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(16.dp))
                    }
                    CompactIconButton(onClick = { onNav(NavigationType.HOME) }, contentDescription = "Home") {
                        Icon(Icons.Rounded.Home, contentDescription = "Home", modifier = Modifier.size(16.dp))
                    }
                    CompactIconButton(onClick = { onNav(NavigationType.RECENT_APPS) }, contentDescription = "Recents") {
                        Icon(Icons.Rounded.Apps, contentDescription = "Recents", modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(2.dp))
                }

                // Coding Symbols Bar Toggle
                if (state.settings.keyboardEnabled) {
                    ModeToggleChip(
                        active = state.settings.codingBarEnabled,
                        icon = { Icon(Icons.Rounded.Code, contentDescription = "Code Symbols", modifier = Modifier.size(14.dp)) },
                        label = if (compactBar) null else "Code",
                        onClick = onToggleCodingBar
                    )
                }

                // Keyboard Toggle
                ModeToggleChip(
                    active = state.settings.keyboardEnabled,
                    icon = { Icon(Icons.Rounded.Keyboard, contentDescription = "Keyboard", modifier = Modifier.size(15.dp)) },
                    label = if (compactBar) null else "Key",
                    onClick = onToggleKeyboard
                )

                // Mouse / Touchpad Mode Toggle
                ModeToggleChip(
                    active = state.settings.mouseEnabled,
                    icon = { Icon(Icons.Rounded.Mouse, contentDescription = "Touchpad", modifier = Modifier.size(15.dp)) },
                    label = if (compactBar) null else "Pad",
                    onClick = onToggleMouse
                )

                // Settings Button
                CompactIconButton(onClick = onOpenSettings, contentDescription = "Settings") {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", modifier = Modifier.size(17.dp))
                }

                // Connect / Disconnect Button
                val isConnectedOrTrying = conn !is ConnectionState.Disconnected && conn !is ConnectionState.Failed
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isConnectedOrTrying) Color(0xFFEF4444).copy(alpha = 0.16f)
                            else ControllerPalette.accent().copy(alpha = 0.18f)
                        )
                        .border(
                            1.dp,
                            if (isConnectedOrTrying) Color(0xFFEF4444).copy(alpha = 0.6f)
                            else ControllerPalette.accent(),
                            RoundedCornerShape(8.dp)
                        )
                        .clickable {
                            if (isConnectedOrTrying) onDisconnect() else onOpenConnect()
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isConnectedOrTrying) Icons.Rounded.LinkOff else Icons.Rounded.Link,
                        contentDescription = if (isConnectedOrTrying) "Disconnect" else "Connect",
                        tint = if (isConnectedOrTrying) Color(0xFFF87171) else ControllerPalette.accent(),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeToggleChip(
    active: Boolean,
    icon: @Composable () -> Unit,
    label: String?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (active) ControllerPalette.accent().copy(alpha = 0.18f)
                else ControllerPalette.keySurface()
            )
            .border(
                1.dp,
                if (active) ControllerPalette.accent() else ControllerPalette.keyBorder(),
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (label != null) 8.dp else 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        icon()
        if (label != null) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) ControllerPalette.accent() else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CompactIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(ControllerPalette.keySurface())
            .border(1.dp, ControllerPalette.keyBorder(), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

