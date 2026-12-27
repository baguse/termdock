# Architecture

## Module Structure
- `:app` — Application entry point, Koin wiring, and `standard`/`extended` product flavors.
- `:core:common` — Dispatchers and structured `SshError` hierarchy.
- `:core:database` — Room database (`AppDatabase` v2 with explicit migrations), entities, DAOs, and repository implementations.
- `:core:security` — `CredentialStore` backed by Android Keystore AES-256-GCM (`noBackupFilesDir`).
- `:core:design-system` — High-contrast Material 3 developer theme (`SshWorkspaceTheme`).
- `:domain:connection` — Server profiles, auth/transport configs, SSH key metadata, `ConnectorRegistry`, and `OpenSshConfigParser`.
- `:domain:workspace` — `Workspace`, `WorkspaceTab`, recursive `PaneNode` split tree, and `PaneTreeOps`.
- `:transport:api` & `:transport:direct-tcp` — `SshTransport` / `SshTransportProvider` byte-stream abstraction.
- `:integrations:cloudflared` — Extended-only `CloudflaredTransportProvider` wrapping `libcloudflared.so` `stdin`/`stdout`.
- `:ssh:api` & `:ssh:implementation` — `SshSessionManager` and SSHJ client bridged over `SshTransportSocketFactory`.
- `:terminal-engine:api` & `:terminal-engine:renderer` — `TerminalEmulator` abstraction backed by `org.connectbot:termlib` (`libvterm` JNI).
- `:feature:workspace` — `WorkspaceSessionCoordinator` (UI-independent session ownership), `WorkspaceViewModel`, and split-pane Compose UI.
