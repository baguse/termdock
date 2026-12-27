# Architecture — Termdock

## Module Structure
- `:app` — Application entry point (`id.my.baguse.termdock`), Koin DI wiring, `SshConnectionService` foreground service, biometric lock, and `standard`/`extended` product flavors.
- `:core:common` — Dispatchers, structured `SshError` hierarchy, and redacted `ConnectionLogBuffer`.
- `:core:database` — Room database (`AppDatabase` v3 with `MIGRATION_1_2` and `MIGRATION_2_3`), entities, DAOs, and repository implementations.
- `:core:security` — Thread-safe `CredentialStore` backed by Android Keystore AES-256-GCM (`noBackupFilesDir`).
- `:core:design-system` — High-contrast Material 3 developer theme (`SshWorkspaceTheme`).
- `:domain:connection` — Server profiles, auth/transport configs, SSH key metadata, `ConnectorRegistry`, and `OpenSshConfigParser`.
- `:domain:workspace` — `Workspace`, `WorkspaceTab`, recursive `PaneNode` split tree, `PaneTreeOps`, and `CommandSnippet`.
- `:transport:api`, `:transport:direct-tcp`, `:transport:socks5`, `:transport:http-connect`, `:transport:ssh-jump` — `SshTransport` / `SshTransportProvider` byte-stream implementations.
- `:integrations:cloudflared` — Extended-only `CloudflaredTransportProvider` wrapping `libcloudflared.so` `stdin`/`stdout` and browser auth handoff.
- `:ssh:api` & `:ssh:implementation` — `SshSessionManager` and SSHJ + BouncyCastle/EdDSA client bridged over `SshTransportSocketFactory`, SFTP (`SshjSftpChannel`), `-L`/`-R`/`-D` port forwarding, and bounded command execution.
- `:terminal-engine:api` & `:terminal-engine:renderer` — `TerminalEmulator` abstraction backed by `org.connectbot:termlib` (`libvterm` JNI) and bounded ANSI-stripped scrollback search.
- `:feature:home` — Workspaces, Server Groups, Favorites, Search, and Multi-Server Command Execution.
- `:feature:workspace` — `WorkspaceSessionCoordinator` (UI-independent session ownership), `WorkspaceViewModel`, split-pane Compose UI, Command Palette, Snippets, Broadcast Input, Termux SAF importer, and Connection Logs.
- `:feature:sftp` — Responsive dual-pane SFTP browser, streaming transfer queue, and conflict-safe remote text editor.
- `:feature:settings` — DataStore preferences, Ed25519/RSA-4096 SSH key pair generator, and biometric app lock toggle.
