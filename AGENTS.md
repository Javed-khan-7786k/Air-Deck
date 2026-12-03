# AirDeck — AI Coding Assistant Guide

AirDeck is a native Kotlin + Jetpack Compose multi-module Android project that turns one Android phone (`:controller`, Device A) into a wireless keyboard and touchpad mouse for another Android phone/tablet (`:target`, Device B) over local Wi-Fi or mobile hotspot using direct WebSockets (no cloud server).

## Modules
- `:protocol` (`protocol/`) — Pure Kotlin/JVM module: versioned JSON WebSocket protocol (`PROTOCOL_VERSION = 1`), `ProtocolValidator`, normalized `[0.0, 1.0]` `CoordinateMapper`, `TouchpadMotionCalculator`, UDP discovery codec (`DISCOVERY_UDP_PORT = 47777`), and PIN/token security (`PairingSecurity`).
- `:controller` (`controller/`) — Device A Android app (`com.airdeck.controller`): landscape-first dynamic Compose UI (`SPLIT`, `KEYBOARD_ONLY`, `TOUCHPAD_ONLY`), QWERTY + `Sym` + `Fn` keyboard (`KeyboardArea.kt`), multi-touch touchpad (`TouchpadArea.kt`), NSD + UDP discovery (`ControllerDiscoveryManager`), and 60Hz coalesced OkHttp WebSocket client (`ControllerWebSocketClient`).
- `:target` (`target/`) — Device B Android companion app (`com.airdeck.target`): `connectedDevice` foreground service (`TargetReceiverService`), `Java-WebSocket` server (`TargetWebSocketServer`, port `47778`), NSD + UDP responder (`TargetDiscoveryBroadcaster`), `SYSTEM_ALERT_WINDOW` cursor (`PointerOverlayManager`), `AccessibilityService` (`RemoteInputAccessibilityService`), `InputMethodService` (`RemoteInputMethodService`), and extensible `TargetInputBackend` abstraction.

## Build & Test Commands
- Run all unit/integration tests and build both debug APKs:
  ```powershell
  .\gradlew.bat test assembleDebug --no-daemon
  ```
- Controller APK: `controller/build/outputs/apk/debug/controller-debug.apk`
- Target APK: `target/build/outputs/apk/debug/target-debug.apk`
- Note (Windows): Avoid running Gradle `Test` tasks with an unbalanced quote in `PATH`; sanitize `PATH` if the test executor fails to fork.

## Key Architectural Rules & Android Constraints
- **No fake controls**: All pointer moves, clicks, drags, scrolls, navigation (`BACK`/`HOME`/`RECENT_APPS`), and text inputs map to real Android APIs (`WindowManager` overlay, `AccessibilityService.dispatchGesture` / `performGlobalAction`, `InputMethodService.currentInputConnection` with `AccessibilityNodeInfo` fallback).
- **Right-click behavior**: Standard unprivileged Android `AccessibilityService` cannot inject `MotionEvent.BUTTON_SECONDARY`. `RIGHT_CLICK` maps to configurable `RightClickBehavior` (`LONG_PRESS_CONTEXT`, `BACK_NAVIGATION`, or `DISABLED`). True hardware mouse injection belongs in a future `TargetInputBackend` implementation (e.g., Shizuku/ADB).
- **Android 13–15 Sideloading**: Sideloaded APKs require *App Info → ⋮ → Allow restricted settings* (triggered after attempting to enable Accessibility once) or `adb install`.
- **Target Android SDK**: `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, JDK 17.
- See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [README.md](README.md), and [docs/TEST_REPORT.md](docs/TEST_REPORT.md) for full details.
