# Termdock

A local-first, desktop-class SSH workspace for Android built with Kotlin, Jetpack Compose, and Clean Architecture.

## Editions
- **Standard (`id.my.baguse.termdock.standard`)**: Direct TCP, SOCKS5, HTTP CONNECT, SSH Jump Host (`ProxyJump`), password & private key auth, multi-tab recursive split-pane workspaces, OpenSSH config importer (with Termux SAF detection), dual-pane SFTP with conflict-safe remote editor, `-L`/`-R`/`-D` port forwarding, command snippets, command palette, broadcast input, multi-server command execution, host key verification, and Room persistence.
- **Extended (`id.my.baguse.termdock.extended`)**: Everything in Standard plus bundled `cloudflared` (`libcloudflared.so`, 16 KB ELF aligned) and Cloudflare Access browser authentication handoff.

## Quick Start
1. Build Cloudflared native binaries for Extended edition (requires Go + Android NDK):
   ```bash
   ./scripts/build-cloudflared-android.sh
   ```
2. Run unit tests and assemble both edition APKs:
   ```bash
   ./gradlew test assembleStandardDebug assembleExtendedDebug
   ```
