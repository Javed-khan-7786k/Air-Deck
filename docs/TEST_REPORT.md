# AirDeck Test & Build Verification Report

**Date**: 2026-12-03  
**Build Command**: `.\gradlew.bat test assembleDebug --no-daemon --console=plain` (with sanitized `PATH` to avoid a stray quote in the host user `PATH`)  
**Build Result**: `BUILD SUCCESSFUL`

---

## 1. Automated Unit & Integration Tests

| Module | Test Suite | Tests | Skipped | Failures | Errors | Scope Verified |
|---|---|---|---|---|---|---|
| `:protocol` | `com.airdeck.protocol.ProtocolTests` | 5 | 0 | 0 | 0 | Round-trip JSON serialization of all 14+ event types, `ProtocolValidator` bounds/type/version checks, heterogeneous screen resolution coordinate mapping (1340×800 & 2400×1080), touchpad acceleration & NaN safety, PIN/token security & UDP discovery codec |
| `:controller` | `com.airdeck.controller.ControllerUnitTests` (Debug & Release) | 3 | 0 | 0 | 0 | Dynamic layout mode shifting (`SPLIT`, `KEYBOARD_ONLY`, `TOUCHPAD_ONLY`), keyboard `Shift` XOR `CapsLock` & modifier masks, natural vs. traditional scroll direction |
| `:target` | `com.airdeck.target.TargetUnitTests` (Debug & Release) | 2 | 0 | 0 | 0 | `RemoteKeyCode` → Android `KeyEvent` mappings, normalized pointer → pixel conversion across tablet & phone dimensions |
| `:target` | `com.airdeck.target.TargetWebSocketIntegrationTest` (Debug & Release) | 1 | 0 | 0 | 0 | Live localhost WebSocket server handshake (`AUTH_CHALLENGE`), unauthenticated rejection (`UNAUTHORIZED`), wrong PIN rejection (`INVALID_PIN`), SHA-256 PIN proof pairing (`AUTH_SUCCESS`), `HEARTBEAT_PING` → `HEARTBEAT_PONG`, input dispatch (`POINTER_MOVE`, `TEXT_INPUT`, `HOME`), and `AUTH_REQUEST` reconnect with issued `sessionToken` |

---

## 2. Built APK Deliverables

- **Controller APK**: `controller/build/outputs/apk/debug/controller-debug.apk` (17,848,260 bytes)
- **Target APK**: `target/build/outputs/apk/debug/target-debug.apk` (17,566,402 bytes)

---

## 3. Physical Hardware Test Results (Samsung Galaxy Tab A7 Lite `SM-T225`, Android 14, ADB `R9ZT105X3EJ`)

Verified directly on the connected Target tablet (`800×1340`):
- **APK Installation**: `adb -s R9ZT105X3EJ install -r target/build/outputs/apk/debug/target-debug.apk` → `Success`.
- **Services & Permissions Verified Live**:
  - `RemoteInputAccessibilityService` bound & active (`Bound services: {AirDeck Remote Input Service}`, `Crashed services: {}`).
  - `RemoteInputMethodService` bound & selected (`mCurMethodId=com.airdeck.target/.input.RemoteInputMethodService`, `mBoundToMethod=true`).
  - `SYSTEM_ALERT_WINDOW` granted (`appop=SYSTEM_ALERT_WINDOW`), overlay window (`frame=[476,543,552,619]`) rendered and moved in response to `POINTER_MOVE`.
  - `TargetReceiverService` running in foreground (`Listening on Local Network`).
- **Live WebSocket End-to-End Verification (via `adb forward tcp:47778 tcp:47778`)**:
  - Received `AUTH_CHALLENGE` (`targetDeviceName: "SM-T225"`).
  - Paired via SHA-256 `PAIR_REQUEST` (`AUTH_SUCCESS` returned `screenWidthPx=800`, `screenHeightPx=1340`, and all capabilities `True` except `supportsTrueRightClick=False` as designed).
  - `HEARTBEAT_PING` → `HEARTBEAT_PONG` measured **19 ms** RTT.
  - `POINTER_MOVE` (`dx=0.12, dy=-0.08`) & `LEFT_CLICK` executed cleanly with zero crashes.

Remaining two-device physical checks once Realme 12 Pro (`:controller`) is also connected on the same Wi-Fi/Hotspot:
1. Controller NSD/UDP discovery & manual IP connection from Realme 12 Pro (Android 15) to SM-T225 (Android 14).
2. Live typing, scrolling, drag, Back/Home/Recents, and Wi-Fi reconnect from Controller UI.

