# CLAUDE.md

Read [AGENTS.md](AGENTS.md) and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) before modifying code in this repository.

## Quick Reference
- **Stack**: Kotlin 2.0.21, Jetpack Compose (Material 3), Gradle Kotlin DSL, OkHttp WebSocket (`:controller`), Java-WebSocket (`:target`), `kotlinx.serialization`.
- **Entry points**:
  - Protocol: `protocol/src/main/kotlin/com/airdeck/protocol/ProtocolModels.kt`
  - Controller UI & VM: `controller/src/main/kotlin/com/airdeck/controller/ui/ControllerScreen.kt`, `ControllerViewModel.kt`
  - Target Service & Backend: `target/src/main/kotlin/com/airdeck/target/service/TargetReceiverService.kt`, `target/src/main/kotlin/com/airdeck/target/input/TargetInputBackend.kt`
- **Verify changes**: Run `.\gradlew.bat test assembleDebug --no-daemon` and ensure `:protocol:test`, `:controller:testDebugUnitTest`, and `:target:testDebugUnitTest` pass.
