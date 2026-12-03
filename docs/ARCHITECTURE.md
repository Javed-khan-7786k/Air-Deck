# AirDeck — Native Android Wireless Keyboard & Mouse Architecture

## 1. Existing Workspace Inspection
- Initial repository state: **Empty directory** (`c:\Users\PARVEJ ALAM\Desktop\AAAApppppppppppp`).
- Selected stack: **Native Kotlin + Jetpack Compose (Material 3)**, **Gradle Kotlin DSL**, multi-module project:
  - `:protocol` — Pure Kotlin/JVM module containing the versioned WebSocket protocol, JSON serialization (`kotlinx.serialization`), coordinate normalization, pointer acceleration, pairing/session crypto helpers, and unit tests.
  - `:controller` — Device A Android application (`com.airdeck.controller`) providing the landscape-first dynamic Split / Keyboard-Only / Touchpad-Only UI, multi-touch gesture recognizer, QWERTY + function/modifier keyboard, LAN/Hotspot discovery, and WebSocket client.
  - `:target` — Device B Android companion application (`com.airdeck.target`) providing the Foreground WebSocket Receiver Service, NSD + UDP discovery responder, `SYSTEM_ALERT_WINDOW` pointer overlay, `AccessibilityService` gesture & global navigation executor, `InputMethodService` remote keyboard IME, and setup/customization UI.

---

## 2. System Architecture Diagram

```mermaid
flowchart LR
    subgraph DeviceA["Device A: Controller (:controller)"]
        UI["Dynamic Compose UI\n(Top Bar | QWERTY | Touchpad)"]
        Gesture["Touchpad & Key Engine\n(Multi-touch, Modifiers, Accel)"]
        Client["WebSocket Client\n(OkHttp + Heartbeat + Reconnect)"]
        DiscA["Discovery Client\n(NSD + UDP Broadcast + Manual IP)"]
        UI --> Gesture --> Client
        DiscA --> Client
    end

    subgraph Network["Local Wireless Network (Wi-Fi / Mobile Hotspot)"]
        WS["Direct WebSocket (TCP)\n+ Session Token + Heartbeat"]
        UDP["NSD (_airdeck._tcp.) & UDP Discovery (47777)"]
    end

    subgraph DeviceB["Device B: Target (:target)"]
        FGS["TargetReceiverService\n(ForegroundService + WS Server)"]
        Auth["Pairing & Session Manager\n(6-digit PIN + 256-bit Token)"]
        Router["InputEventDispatcher\n(TargetInputBackend)"]
        Overlay["PointerOverlayManager\n(WindowManager Overlay)"]
        A11y["RemoteInputAccessibilityService\n(dispatchGesture + GlobalAction + NodeInfo)"]
        IME["RemoteInputMethodService\n(InputConnection Text/Keys)"]
        Future["Future: Shizuku/ADB Backend\n(Swappable TargetInputBackend)"]

        FGS <--> Auth
        FGS --> Router
        Router --> Overlay
        Router --> A11y
        Router --> IME
        Router -. "extensible interface" .-> Future
    end

    Client <--> WS <--> FGS
    DiscA <--> UDP <--> FGS
```

---

## 3. End-to-End Data Flow (Touch/Key Input -> Target Action)

1. **Controller Capture (`:controller`)**:
   - **Touchpad**: Custom `pointerInput` detector tracks active pointer IDs, differentiates 1-finger movement, 1-finger tap (`LEFT_CLICK`), double-tap (`DOUBLE_CLICK`), double-tap-and-hold (`POINTER_DOWN` -> `POINTER_MOVE` -> `POINTER_UP`), long press (`LONG_PRESS`), 2-finger pan (`SCROLL`), and 2-finger tap (`RIGHT_CLICK`).
   - **Keyboard**: Key press triggers immediate `KEY_DOWN` / `TEXT_INPUT` / `KEY_UP` with active modifier mask (`SHIFT`, `CTRL`, `ALT`, `FN`).
2. **Normalization & Batching (`:protocol` + `:controller`)**:
   - Touchpad deltas `(dxPx, dyPx)` are scaled by user sensitivity, curved via pointer acceleration, and normalized against the touchpad dimensions and target aspect ratio into normalized deltas `(dx, dy)`.
   - `POINTER_MOVE` deltas accumulated within a 16ms frame window are coalesced so the WebSocket stays low-latency without flooding the socket.
3. **Transport & Validation (`:controller` -> `:target`)**:
   - Serialized as versioned `ProtocolEnvelope` JSON (`version = 1`, `sessionId`, `timestampMs`, `sequence`, `payload`) over persistent local WebSocket.
   - Target `TargetReceiverService` validates protocol version, active `sessionToken`, and payload bounds (`[0.0, 1.0]` clamping).
4. **Target Execution (`:target`)**:
   - `TargetInputBackend` updates the authoritative normalized cursor `(normX, normY)` and translates to target screen pixels `(px, py) = (normX * screenWidthPx, normY * screenHeightPx)`.
   - `PointerOverlayManager` updates the `WindowManager` overlay coordinates on the main thread (`TYPE_APPLICATION_OVERLAY`, `FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE`).
   - `RemoteInputAccessibilityService` dispatches real `GestureDescription` strokes (`tap`, `doubleTap`, `longPress`, `continueStroke` drag, `scroll` swipe) or `performGlobalAction` (`BACK`, `HOME`, `RECENTS`).
   - Text/Key events route first to `RemoteInputMethodService` (`InputConnection.commitText`, `sendKeyEvent`, `performContextMenuAction`) if AirDeck IME is active, with automatic `AccessibilityNodeInfo` (`ACTION_SET_TEXT` / `ACTION_PASTE`) fallback when IME is inactive.
   - If an action cannot execute (e.g., Accessibility disabled or no editable field/IME), Target sends a structured `ERROR` / `CAPABILITIES` frame back so Controller shows honest status.

---

## 4. Android Permissions & API Limitations (Honest Assessment)

| Capability | Android API Used | Required User Action / Permission | Known OS Limitations |
|---|---|---|---|
| **Visible Pointer** | `WindowManager` (`TYPE_APPLICATION_OVERLAY`) | `SYSTEM_ALERT_WINDOW` ("Display over other apps") | Android blocks overlays over sensitive system UIs (permission dialogs, lock screen, apps using `HIDE_OVERLAY_WINDOWS`). |
| **Touch Clicks, Drag, Scroll** | `AccessibilityService.dispatchGesture` (API 24+, `continueStroke` API 26+) | User enables Accessibility Service in Settings | Cannot click inside secure/FLAG_SECURE system permission dialogs on some OEMs; gestures are touch-emulated strokes, not hardware mouse `MotionEvent`s. |
| **Right-Click** | Configurable: Long-press gesture (600ms) or `GLOBAL_ACTION_BACK` | Accessibility Service | Standard Android `AccessibilityService` cannot inject `MotionEvent.BUTTON_SECONDARY`. True hardware right-click requires ADB/Shizuku (`InputManager.injectInputEvent`). |
| **System Nav (Back/Home/Recents)** | `AccessibilityService.performGlobalAction` | Accessibility Service | Fully supported across Android 8–15+. |
| **Full Typing & Special Keys** | `InputMethodService` (`AirDeckIME`) + `AccessibilityNodeInfo` fallback | User enables & selects AirDeck IME (optional; fallback works in standard EditTexts) | Without AirDeck IME active, `AccessibilityNodeInfo.ACTION_SET_TEXT` does not work in WebViews, games, or custom Canvas views, and cannot send raw `Enter`/`Tab`/`Escape` keycodes. |
| **Background Connection** | `ForegroundService` (`connectedDevice`) | `POST_NOTIFICATIONS` (Android 13+), optional battery optimization exemption | Aggressive OEM battery savers (Realme/Samsung) may throttle background Wi-Fi if battery optimization is not set to Unrestricted. |
| **Hotspot Discovery** | `NsdManager` + UDP Broadcast (`47777`) | `INTERNET`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` | Some Android mobile hotspots isolate multicast/mDNS (`NsdManager`). UDP broadcast + manual IP:Port fallback guarantee connectivity. |

---

## 5. Phased Implementation Plan

- **Phase 1 — Foundation & Protocol (`:protocol`)**: Multi-module Gradle setup, versioned JSON protocol, coordinate normalizer, acceleration math, pairing/session crypto helpers, and comprehensive JVM unit tests.
- **Phase 2 — Target Companion (`:target`)**: WebSocket server in `ForegroundService`, NSD + UDP discovery, PIN pairing & session manager, `PointerOverlayManager`, `RemoteInputAccessibilityService`, `RemoteInputMethodService`, `TargetInputBackend` abstraction, and Jetpack Compose status/customization UI.
- **Phase 3 — Controller App (`:controller`)**: NSD + UDP + Manual IP discovery, WebSocket client with auto-reconnect & heartbeat, dynamic Split / Keyboard-Only / Touchpad-Only Compose UI matching reference sketch, multi-touch touchpad engine, QWERTY + modifiers + symbols + navigation keyboard, and settings.
- **Phase 4 — Testing, Verification & Deliverables**: Automated unit tests across `:protocol`, `:controller`, and `:target`, debug APK builds for both apps, and complete setup, pairing, limitations, and test report documentation.

