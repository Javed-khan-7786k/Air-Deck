# AirDeck — Native Android Wireless Keyboard & Mouse Controller

[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026--35)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Language](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Transport](https://img.shields.io/badge/Transport-Local%20WebSocket%20%2B%20NSD%2FUDP-F59E0B)](#network--pairing)

**AirDeck** turns one Android phone (**Device A: Controller**) into a low-latency wireless keyboard and touchpad mouse for another Android phone or tablet (**Device B: Target**) over direct local Wi-Fi or mobile hotspot — **without cloud servers, root access, or screen mirroring**.

---

## Downloads (GitHub Releases)

Grab both APKs from the **[Releases](../../releases/latest)** page:

| App | Install On | Filename |
|---|---|---|
| **AirDeck Controller** | Phone you hold & type on (Device A) | `AirDeck-Controller-v1.0.0.apk` (`controller-debug.apk`) |
| **AirDeck Target** | Tablet / Phone being controlled (Device B) | `AirDeck-Target-v1.0.0.apk` (`target-debug.apk`) |

---

## Key Features

### Controller App (`:controller`)
- **Hardware-Inspired Dynamic Layout**:
  - **Split Mode**: QWERTY keyboard on the left + large touchpad on the right (with draggable resize divider in landscape; ergonomic stacked layout in portrait).
  - **Keyboard-Only Mode** & **Touchpad-Only Mode**: 1-tap toggle in the top control bar with zero wasted space.
- **Full Keyboard Engine**:
  - `Esc`, `1–0` (`!@#$%^&*()` + `F1–F12` via `Fn`), `Tab`, `Caps`, `Shift`, `Ctrl`, `Alt`, `Enter`, `Backspace` (hold-to-repeat), `Space`, and Arrow cluster (hold-to-repeat).
  - `Sym` layer with brackets/symbols, `Select All`, `Copy`, `Paste`, `Cut`, `Undo`, `Home`, `End`, `PgUp`, `PgDn`, and Android `Back`/`Home`/`Recents`.
- **Multi-Touch Touchpad**:
  - 1-finger cursor move (with configurable sensitivity & acceleration), tap = left click, double-tap = double click, tap-and-hold drag, long press, 2-finger pan = scroll, 2-finger tap = right-click action, plus optional physical-style Left / Right buttons.
- **Networking**:
  - Auto-discovery via **NSD/mDNS** (`_airdeck._tcp.`) + **UDP LAN/Hotspot broadcast** (`47777`) + **Manual IP:Port** with TCP reachability check.
  - 6-digit PIN pairing with SHA-256 challenge proof, persistent 256-bit session token, heartbeat RTT display, and exponential-backoff auto-reconnect.

### Target Companion App (`:target`)
- **Foreground WebSocket Server**: `connectedDevice` foreground service listening on port `47778`.
- **Customizable Pointer Overlay (`SYSTEM_ALERT_WINDOW`)**: Arrow, Dot, or Ring cursor; custom color, size (`16–52 dp`), speed multiplier, auto-hide timer, visibility toggle, and click ripple animation.
- **System Gestures & Navigation (`AccessibilityService`)**: Real `dispatchGesture` taps, double-taps, long presses, continuous `continueStroke` drags, directional swipes for scrolling, and `performGlobalAction` (`BACK`, `HOME`, `RECENT_APPS`).
- **Remote Text & Key Input (`InputMethodService` + `AccessibilityNodeInfo` fallback)**: Full typing, Enter, Tab, Escape, Arrows, and clipboard shortcuts via **AirDeck Remote Keyboard**, plus automatic `ACTION_SET_TEXT` fallback when IME is inactive.
- **Extensible Input Backend**: Built around `TargetInputBackend` so a future elevated Shizuku/ADB backend can be added cleanly without rewriting networking or UI.

---

## Project Structure

- `:protocol` — Shared Kotlin/JVM module: versioned JSON protocol (`v1`), `ProtocolValidator`, `CoordinateMapper`, `TouchpadMotionCalculator`, `DiscoveryCodec`, `PairingSecurity`, and JVM unit tests.
- `:controller` — Device A Android application (`com.airdeck.controller`).
- `:target` — Device B companion Android application (`com.airdeck.target`).
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Architecture diagram, data flow, and Android API constraints.
- [docs/TEST_REPORT.md](docs/TEST_REPORT.md) — Unit tests, localhost WebSocket integration test, and live Samsung Galaxy Tab A7 Lite (`SM-T225`) verification report.

### AI Tool Context Files
This repository includes ready-to-use context instructions for all major AI coding assistants:
- [AGENTS.md](AGENTS.md) (Universal / Codex / Antigravity)
- [CLAUDE.md](CLAUDE.md) (Claude Code)
- [GEMINI.md](GEMINI.md) (Gemini CLI / Antigravity)
- [.github/copilot-instructions.md](.github/copilot-instructions.md) (GitHub Copilot)
- [.cursor/rules/airdeck.mdc](.cursor/rules/airdeck.mdc) (Cursor IDE)

---

## Target Device Setup & Permissions (Device B)

1. Install and open **AirDeck Target**.
2. Grant the permissions from the on-screen checklist:
   - **Pointer Overlay (`SYSTEM_ALERT_WINDOW`)**: Tap *Grant* → enable *Allow display over other apps*.
   - **Accessibility Gesture Service**: Tap *Enable* → Installed apps → **AirDeck Remote Input Service** → Turn ON.
     - *Android 13–15 Sideload Note*: If the toggle shows *"Restricted setting"*, tap **OK**, open **App Info** (button inside AirDeck Target) → tap **⋮ (top right)** → **Allow restricted settings**, then return to Accessibility and turn it ON. (Installing via `adb install` avoids this restriction.)
   - **AirDeck Remote Keyboard (IME)** *(Recommended)*: Tap *Enable* → turn ON **AirDeck Remote Keyboard**, then tap *Switch* to select it as your active keyboard.
   - **Notifications** & **Unrestricted Battery** *(Recommended)*.
3. Tap **Start** to start the receiver and display your **6-digit Pairing PIN** and IP address(es).

---

## Network & Pairing

### Option 1: Same Wi-Fi Network
1. Connect both devices to the same Wi-Fi network and tap **Start** on Target.
2. Open **AirDeck Controller** → tap **Tap to Connect** → pick the discovered target → enter the 6-digit PIN.

### Option 2: Controller Mobile Hotspot
1. Enable **Mobile Hotspot** on the Controller phone and connect the Target device to it.
2. Start **AirDeck Target**, then tap **Scan** in **AirDeck Controller** (uses UDP discovery on port `47777` alongside NSD).

### Option 3: Manual IP & Port Fallback
1. In **AirDeck Controller** → Connect dialog → **Manual IP Connection**, enter the Target IPv4 address and port (`47778`), then tap **Verify & Connect**.

---

## Build & Test From Source

Prerequisites: JDK 17+, Android SDK (`compileSdk 35`, `minSdk 26`, `targetSdk 35`).

```powershell
.\gradlew.bat test assembleDebug --no-daemon
```

Install via ADB:
```powershell
adb -s <CONTROLLER_SERIAL> install -r controller/build/outputs/apk/debug/controller-debug.apk
adb -s <TARGET_SERIAL> install -r target/build/outputs/apk/debug/target-debug.apk
```

---

## Known Android Limitations

1. **Right-Click Mapping**: Standard unprivileged Android apps cannot inject `MotionEvent.BUTTON_SECONDARY` across apps. Two-finger tap / Right-click defaults to a `600 ms` Long Press (context menu) or configurable `Back` action.
2. **Overlay Restrictions**: Android hides `SYSTEM_ALERT_WINDOW` overlays over system permission prompts, lock screens, and `HIDE_OVERLAY_WINDOWS` apps.
3. **IME vs. Fallback Text**: `InputMethodService` (**AirDeck Remote Keyboard**) provides full text, Enter, Tab, Escape, Arrow, and shortcut support across browsers and custom views; when inactive, `AccessibilityNodeInfo.ACTION_SET_TEXT` provides fallback for standard `EditText` fields.
