# Changelog — Termdock

## 0.1.0 (Unreleased)
- Multi-module Gradle architecture (`id.my.baguse.termdock.standard` and `.extended` flavors).
- Direct TCP, Custom Stream, SOCKS5, HTTP CONNECT, and SSH Jump Host (`ProxyJump`) transports using SSHJ + full BouncyCastle/EdDSA.
- Extended edition `cloudflared` cross-compilation (`libcloudflared.so`, 16 KB ELF aligned) and `CloudflaredTransportProvider` with browser auth handoff.
- `libvterm` terminal rendering via `org.connectbot:termlib` with bounded scrollback search (`Ctrl+Shift+F`), customizable font size, dark/light themes, accessory bar, and hardware keyboard shortcuts.
- Multi-tab recursive split-pane workspace with drag-resizable dividers, tab rename/reorder, confirmed startup commands, and Room v3 persistence.
- Home dashboard with Workspaces, Server Groups, Favorites, Search, Edit Connection, and Multi-Server Command Execution.
- Dual-pane responsive SFTP browser, streaming transfer queue, path-traversal protection, and conflict-safe remote text editor.
- Local (`-L`), Remote (`-R`), and Dynamic (`-D` SOCKS5) port forwarding.
- Android Keystore `CredentialStore`, Ed25519/RSA-4096 key pair generator, OpenSSH config importer with Termux SAF detection, `BiometricPrompt` app lock, `SshConnectionService` foreground service, and in-app redacted connection logs.
