# Android SSH Workspace

A local-first, desktop-class SSH workspace for Android built with Kotlin, Jetpack Compose, and Clean Architecture.

## Editions
- **Standard (`standard`)**: Direct TCP SSH, password & private key auth, multi-tab recursive split-pane workspaces, OpenSSH config importer, host key verification, and Room persistence.
- **Extended (`extended`)**: Everything in Standard plus bundled `cloudflared` (`libcloudflared.so`) and Cloudflare Access browser authentication handoff.

## Quick Start
1. Build Cloudflared native binaries for Extended edition (requires Go + Android NDK):
   ```bash
   ./scripts/build-cloudflared-android.sh
   ```
2. Run unit tests and assemble both edition APKs:
   ```bash
   ./gradlew test assembleStandardDebug assembleExtendedDebug
   ```
