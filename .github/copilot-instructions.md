# GitHub Copilot Instructions — AirDeck

Follow [AGENTS.md](../AGENTS.md) and [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md):
- Multi-module native Kotlin + Jetpack Compose Android app (`:protocol`, `:controller`, `:target`).
- `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, Java 17.
- Keep protocol changes synchronized in `:protocol` (`ProtocolModels.kt` + `ProtocolValidator.kt`) with unit tests in `ProtocolTests.kt`.
- Never bypass Android permissions or simulate unsupported hardware injection; report capability limits via `TargetCapabilities` and `TargetInputBackend`.
