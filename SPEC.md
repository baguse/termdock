# Android SSH Workspace
## Product Requirements & Technical Architecture

**Document type:** Product Requirements Document (PRD) + Technical Design Document (TDD)  
**Status:** Initial Specification  
**Platform:** Android  
**Primary language:** Kotlin  
**UI framework:** Jetpack Compose  
**Architecture:** Modular, Clean Architecture, Multi-module Gradle  
**Distribution:** Standard + Extended editions  
**Product philosophy:** Local-first, privacy-focused, developer-oriented.

---

# 1. Product Overview

## 1.1 Vision

Build a powerful SSH management application for Android that provides a desktop-class terminal workspace experience.

The application should allow developers, system administrators, and infrastructure engineers to manage remote servers directly from Android devices without requiring a laptop.

This is not simply an SSH client with a connection manager.

It is a mobile-first remote infrastructure management workspace.

The application should combine the best ideas from:

- Termius: SSH connection management.
- iTerm2: Advanced terminal workspace and split panes.
- Tabby: Extensible terminal architecture.
- ConnectBot: Native Android SSH experience.
- Traditional SFTP clients: Remote file management.

The defining feature should be its workspace system.

Users should be able to connect to multiple servers, open multiple terminal sessions, organize them into tabs, split terminals into multiple panes, and save complete workspace layouts.

## 1.2 Core Product Principles

### Desktop-class functionality

Don't artificially limit functionality because the application runs on Android.

Support:
- Multiple SSH connections.
- Multiple terminal tabs.
- Horizontal and vertical split panes.
- Resizable panes.
- Keyboard shortcuts.
- External hardware keyboards.
- Multiple server environments.
- Persistent workspaces.

### Mobile-first experience

Do not simply port a desktop terminal interface to Android.

Optimize for:
- Touch interaction.
- Small screens.
- Landscape orientation.
- Android tablets.
- Foldable devices.
- External displays.
- Hardware keyboards.
- Adaptive layouts.

### Local-first

Basic SSH functionality must work without creating an account.

- Server configurations stored locally.
- SSH private keys stored securely.
- No mandatory cloud synchronization.
- No mandatory telemetry.
- No remote account dependency.
- No unnecessary external services.

### Extensible architecture

The application must support additional network transport providers without modifying the core SSH implementation.

Examples:
- Direct TCP.
- Cloudflared.
- SOCKS5.
- HTTP CONNECT.
- ProxyCommand.
- SSH jump hosts.
- Future VPN integrations.

### Security-first

SSH credentials and private keys are sensitive.

Security must be part of the architecture rather than something added later.

---

# 2. Target Audience

Primary users:

1. Software developers.
2. DevOps engineers.
3. System administrators.
4. Homelab enthusiasts.
5. Cloud infrastructure engineers.
6. Developers managing multiple VPS instances.

Typical use cases:

- Connecting to production servers.
- Managing Docker containers.
- Monitoring application logs.
- Restarting services.
- Managing Linux systems.
- Connecting to homelab infrastructure.
- Accessing servers behind Cloudflare Tunnel.
- Managing remote development machines.
- Transferring files through SFTP.

---

# 3. Product Editions

The application will have two Android distribution variants.

Both editions must share the same application core and feature implementation.

They must not become two independently maintained applications.

## 3.1 Standard Edition

The Standard edition is the lightweight distribution.

Includes:

- Direct SSH.
- SSH key management.
- Password authentication.
- Multiple connections.
- Terminal tabs.
- Split panes.
- Workspace management.
- Server groups.
- SSH configuration importer.
- SFTP.
- Port forwarding.
- Jump hosts.
- Custom terminal settings.
- External proxy integration where supported.

The Standard edition does not bundle Cloudflared or additional third-party networking binaries.

Users can provide supported external integrations where the Android environment permits them.

Important: Android does not provide a general-purpose system executable environment like desktop Linux. Do not assume users can install arbitrary executables system-wide.

## 3.2 Extended Edition

The Extended edition includes everything in Standard, plus bundled networking integrations.

Initial additional functionality:

- Cloudflared integration.
- Bundled Android-compatible Cloudflared executable.
- Cloudflare Access authentication.
- Browser-based authentication handoff.
- ProxyCommand integration through supported providers.

Future possibilities:

- Additional networking connectors.
- Tailscale integration.
- Other supported proxy integrations.
- Advanced infrastructure utilities.

## 3.3 Edition Comparison

| Feature | Standard | Extended |
|---|---|---|
| Direct SSH | Yes | Yes |
| SSH keys | Yes | Yes |
| Password authentication | Yes | Yes |
| Multiple tabs | Yes | Yes |
| Split panes | Yes | Yes |
| Workspace presets | Yes | Yes |
| SFTP | Yes | Yes |
| Port forwarding | Yes | Yes |
| SSH jump hosts | Yes | Yes |
| SSH config importer | Yes | Yes |
| Cloudflared bundled | No | Yes |
| Cloudflare Access | External integration where supported | Built-in integration |
| Custom ProxyCommand | Supported integrations only | Supported integrations + bundled providers |
| Tailscale | Future | Future |

## 3.4 Build Configuration

Use Gradle product flavors.

Suggested configuration:

```kotlin
android {
    flavorDimensions += "edition"

    productFlavors {
        create("standard") {
            dimension = "edition"
            applicationIdSuffix = ".standard"
            versionNameSuffix = "-standard"
        }

        create("extended") {
            dimension = "edition"
            applicationIdSuffix = ".extended"
            versionNameSuffix = "-extended"
        }
    }
}
```

Use build-time dependency registration to determine available connectors.

Do not scatter edition checks throughout application business logic.

Both editions should use the same interfaces and domain models.

Example:

```kotlin
interface ConnectorRegistry {
    fun availableConnectors(): List<NetworkConnector>
}
```

Standard and Extended provide different implementations through dependency injection.

Keep edition-specific implementations outside shared application modules.

---

# 4. Technology Stack

Use native Android development.

| Component | Technology |
|---|---|
| Language | Kotlin |
| Minimum Android version | Android 10 (API 29), subject to dependency validation |
| Target SDK | Latest stable Android SDK supported by the build environment |
| UI | Jetpack Compose |
| Design | Material 3 with custom design system |
| Architecture | Clean Architecture |
| Dependency Injection | Koin |
| Database | Room |
| Async operations | Kotlin Coroutines |
| State management | StateFlow / SharedFlow |
| Serialization | Kotlinx Serialization |
| SSH implementation | Evaluate SSHJ and Apache MINA SSHD |
| Terminal engine | libvterm through JNI or another validated terminal engine |
| File transfer | SFTP implementation compatible with selected SSH library |
| Secure storage | Android Keystore |
| Preferences | DataStore |
| Background work | WorkManager where appropriate |
| Navigation | Navigation Compose |
| Testing | JUnit, MockK, Compose UI Testing |
| Build system | Gradle Kotlin DSL |
| Dependency management | Version Catalog |

## 4.1 SSH Library Evaluation

Do not select an SSH library solely because it supports Java.

Validate:

- Android compatibility.
- SSH protocol compatibility.
- Key formats.
- Ed25519 support.
- RSA support.
- ECDSA support.
- Authentication methods.
- Proxy transport support.
- SFTP support.
- Port forwarding.
- Connection lifecycle management.
- Maintenance status.
- License compatibility.

Investigate:

- SSHJ.
- Apache MINA SSHD.

The selected library must support a custom socket or stream-based transport.

This is essential for Cloudflared integration.

Create a proof of concept before committing the entire architecture to a library.

## 4.2 Terminal Engine Evaluation

Terminal emulation is different from SSH transport.

Do not implement a terminal emulator from scratch.

Evaluate libvterm and other maintained terminal engines.

Required capabilities:

- VT100 compatibility.
- xterm compatibility.
- ANSI escape sequences.
- Cursor movement.
- Cursor visibility.
- Alternate screen buffer.
- Scrollback.
- Terminal resizing.
- Unicode.
- 256-color support.
- True color support.
- Input handling.
- Special keyboard sequences.
- Bracketed paste.
- Mouse reporting where supported.

Keep terminal rendering independent of SSH networking.

---

# 5. Application Architecture

Use a modular architecture.

Suggested project structure:

```text
android-ssh-workspace/
│
├── app/
│   ├── src/
│   │   ├── main/
│   │   ├── standard/
│   │   └── extended/
│   │
│   └── build.gradle.kts
│
├── core/
│   ├── common/
│   ├── database/
│   ├── security/
│   ├── logging/
│   ├── design-system/
│   └── testing/
│
├── domain/
│   ├── connection/
│   ├── terminal/
│   ├── workspace/
│   ├── server/
│   ├── file-transfer/
│   └── networking/
│
├── data/
│   ├── connection/
│   ├── server/
│   ├── workspace/
│   ├── terminal/
│   └── settings/
│
├── feature/
│   ├── dashboard/
│   ├── connections/
│   ├── workspace/
│   ├── terminal/
│   ├── server-details/
│   ├── sftp/
│   ├── key-manager/
│   ├── snippets/
│   ├── tunnels/
│   └── settings/
│
├── transport/
│   ├── api/
│   ├── direct-tcp/
│   ├── proxy/
│   ├── socks5/
│   ├── http-connect/
│   └── ssh-jump/
│
├── integrations/
│   ├── cloudflared/
│   ├── external-process/
│   └── tailscale/
│
├── terminal-engine/
│   ├── api/
│   ├── native/
│   └── renderer/
│
├── ssh/
│   ├── api/
│   ├── implementation/
│   ├── authentication/
│   └── sftp/
│
└── build-logic/
```

Not every module needs to exist on day one.

Create modules when there is a clear architectural boundary.

Avoid premature abstraction.

---

# 6. Core Domain Models

Use stable identifiers and explicit domain models.

## 6.1 SSH Connection Profile

```kotlin
data class SshConnectionProfile(
    val id: String,
    val name: String,
    val hostname: String,
    val port: Int = 22,
    val username: String,
    val authentication: AuthenticationConfig,
    val transport: TransportConfig,
    val groupId: String?,
    val tags: List<String>,
    val terminalSettings: TerminalSettings?,
    val createdAt: Long,
    val updatedAt: Long
)
```

## 6.2 Authentication Configuration

Support:

```kotlin
sealed interface AuthenticationConfig {

    data class Password(
        val credentialId: String
    ) : AuthenticationConfig

    data class PrivateKey(
        val keyId: String,
        val passphraseCredentialId: String?
    ) : AuthenticationConfig

    data class Agent(
        val agentId: String
    ) : AuthenticationConfig
}
```

Also investigate Android Keystore-backed SSH key generation.

Do not assume every SSH library can use hardware-backed keys directly. Validate supported key algorithms and signing operations.

## 6.3 Transport Configuration

```kotlin
sealed interface TransportConfig {

    data object Direct : TransportConfig

    data class Cloudflared(
        val hostname: String,
        val connectorId: String?
    ) : TransportConfig

    data class Socks5(
        val proxyHost: String,
        val proxyPort: Int
    ) : TransportConfig

    data class HttpConnect(
        val proxyHost: String,
        val proxyPort: Int
    ) : TransportConfig

    data class JumpHost(
        val jumpProfileId: String
    ) : TransportConfig
}
```

Allow transport configurations to evolve without changing SSH authentication models.

## 6.4 Workspace

```kotlin
data class Workspace(
    val id: String,
    val name: String,
    val tabs: List<WorkspaceTab>,
    val createdAt: Long,
    val updatedAt: Long
)
```

## 6.5 Workspace Tab

```kotlin
data class WorkspaceTab(
    val id: String,
    val name: String,
    val rootPaneId: String
)
```

## 6.6 Pane Layout

Use a recursive tree structure.

```kotlin
sealed interface PaneNode {

    data class Terminal(
        val paneId: String,
        val sessionId: String
    ) : PaneNode

    data class Split(
        val splitId: String,
        val direction: SplitDirection,
        val ratio: Float,
        val first: PaneNode,
        val second: PaneNode
    ) : PaneNode
}

enum class SplitDirection {
    HORIZONTAL,
    VERTICAL
}
```

This allows arbitrary nested split layouts.

Validate pane ratios and provide safe defaults when restoring invalid or outdated layouts.

---

# 7. SSH Transport Architecture

This is one of the most important architectural decisions.

The SSH implementation must not depend on how the network connection is established.

## 7.1 Transport Abstraction

Create a generic transport interface.

```kotlin
interface SshTransportProvider {

    val id: String

    suspend fun connect(
        config: SshTransportConfig
    ): SshTransport
}
```

The transport abstraction:

```kotlin
interface SshTransport {

    val input: InputStream

    val output: OutputStream

    suspend fun close()
}
```

In production, also account for:

- Connection state.
- Cancellation.
- Connection timeout.
- Read timeout.
- Error propagation.
- Resource ownership.
- Thread safety.
- Lifecycle management.

A suspendable connection operation must not block the main thread.

## 7.2 Direct TCP

Implementation:

```text
SSH Client
    |
    v
Direct TCP Provider
    |
    v
Socket
    |
    v
Remote SSH Server
```

Requirements:

- Custom port.
- DNS resolution.
- IPv4 and IPv6 where supported.
- Connection timeout.
- Socket cleanup.
- Network failure handling.

## 7.3 ProxyCommand

Support OpenSSH-style ProxyCommand semantics through a provider abstraction.

Example:

```sshconfig
Host ssh-mac.baguse.my.id
    ProxyCommand cloudflared access ssh --hostname %h
```

Important:

Do not assume Android can execute arbitrary shell commands.

The implementation must distinguish between:

1. Built-in supported providers.
2. External executable providers.
3. Arbitrary user-defined shell commands.

The first two may be supported under controlled conditions.

Arbitrary shell command execution should not be implemented as unrestricted execution.

Never pass user input into a shell command string without safe argument handling.

Prefer structured argument lists over shell interpolation.

## 7.4 ProxyCommand Stream Semantics

A ProxyCommand acts as a byte-stream transport.

The proxy process:

- Reads SSH protocol data from stdin.
- Writes SSH protocol data to stdout.
- May write diagnostics to stderr.

The SSH client consumes the process stdin/stdout as its transport.

Do not mix diagnostic output with protocol output.

This is particularly important for Cloudflared.

---

# 8. Cloudflared Integration

## 8.1 Use Case

The user has a homelab server exposed through Cloudflare Tunnel.

Existing OpenSSH configuration:

```sshconfig
Host ssh-mac.baguse.my.id
    ProxyCommand cloudflared access ssh --hostname %h
```

Expected connection:

```text
Android Application
        |
        v
SSH Session Manager
        |
        v
Cloudflared Transport Provider
        |
        v
cloudflared executable
        |
        v
Cloudflare Access
        |
        v
Cloudflare Tunnel
        |
        v
Homelab SSH Server
```

## 8.2 Distribution

Cloudflared should be bundled only in Extended edition.

Use an Android-compatible executable.

Before implementation, validate:

- ARM64 support.
- ARM32 support if desired.
- x86_64 emulator support.
- Android Bionic compatibility.
- Minimum supported Android API.
- Required shared libraries.
- Binary size.
- License requirements.
- Upstream release and security update process.

Do not assume a standard Linux Cloudflared binary will run on Android.

Investigate upstream build capabilities and cross-compilation requirements.

## 8.3 Cloudflared Provider

Suggested interface:

```kotlin
interface CloudflaredProvider {

    suspend fun connect(
        hostname: String,
        options: CloudflaredOptions
    ): SshTransport

    suspend fun authenticate(): AuthenticationResult

    suspend fun disconnect()
}
```

The provider should own:

- Executable selection.
- Binary verification.
- Process lifecycle.
- Input/output streams.
- Authentication handoff.
- Error handling.
- Logging.
- Connection cleanup.

## 8.4 Browser Authentication

Cloudflare Access may require interactive browser authentication.

The application must handle this gracefully.

Expected flow:

1. User initiates SSH connection.
2. Cloudflared starts.
3. Cloudflared indicates that authentication is required.
4. Application identifies the authentication URL.
5. Application opens the system browser or Custom Tab.
6. User completes Cloudflare Access authentication.
7. Application resumes or retries the transport connection.
8. SSH connection becomes active.

Important implementation considerations:

- Authentication may happen before the byte-stream connection is ready.
- Browser callbacks and Cloudflared process output must be handled independently.
- Do not assume the process can always be resumed after authentication.
- Support restarting the process when required.
- Avoid launching multiple browser authentication flows unnecessarily.
- Never log authentication tokens or cookies.

Use Cloudflare's documented authentication behavior rather than reverse-engineering undocumented endpoints.

## 8.5 Cloudflared Lifecycle

Cloudflared must remain alive for the lifetime of the SSH transport.

Do not terminate it when the authentication screen closes.

Terminate it when:

- SSH connection closes.
- User disconnects.
- Transport initialization fails.
- Application explicitly releases the connection.
- The application is shutting down and no session owns the process.

Use a managed process abstraction.

## 8.6 Security

- Verify bundled binary integrity.
- Never download and execute unverified binaries.
- Restrict file permissions.
- Avoid exposing Cloudflare credentials.
- Avoid writing tokens into logs.
- Handle process termination.
- Protect against accidental process leaks.

## 8.7 Cloudflared Acceptance Criteria

- Extended edition contains a compatible Cloudflared binary.
- Standard edition does not bundle it.
- A Cloudflare Tunnel hostname can be configured.
- Browser authentication can be initiated.
- Authentication failures are reported clearly.
- SSH data is transported through stdin/stdout.
- Multiple independent Cloudflared sessions can coexist.
- Disconnecting a session terminates its associated process.
- SSH authentication remains independent of Cloudflare authentication.

---

# 9. SSH Config Importer

Support importing OpenSSH configuration.

Example:

```sshconfig
Host ssh-mac.baguse.my.id
    HostName ssh-mac.baguse.my.id
    User bagus
    Port 22
    IdentityFile ~/.ssh/id_ed25519
    ProxyCommand cloudflared access ssh --hostname %h
```

Support common directives:

| Directive | Support |
|---|---|
| Host | Yes |
| HostName | Yes |
| User | Yes |
| Port | Yes |
| IdentityFile | Yes |
| IdentitiesOnly | Yes |
| PreferredAuthentications | Where supported |
| ServerAliveInterval | Yes |
| ServerAliveCountMax | Yes |
| ConnectTimeout | Yes |
| ProxyJump | Yes |
| ProxyCommand | Supported providers |
| ForwardAgent | Future |
| LocalForward | Yes |
| RemoteForward | Yes |
| DynamicForward | Yes |
| Include | Future |
| Match | Future |
| Host wildcard | Yes |

Important:

Do not pretend to support every OpenSSH directive.

The importer must identify unsupported directives and present warnings.

## 9.1 Import Strategy

1. Select SSH config file.
2. Parse configuration.
3. Resolve supported directives.
4. Identify unsupported directives.
5. Resolve referenced identity files.
6. Ask the user to import required private keys.
7. Map supported ProxyCommand configurations to available providers.
8. Preview imported connections.
9. Save profiles.

Use Android Storage Access Framework for file selection.

Do not assume the application can access `~/.ssh` directly.

## 9.2 ProxyCommand Mapping

Example:

```sshconfig
ProxyCommand cloudflared access ssh --hostname %h
```

Should be recognized as:

```text
Provider: Cloudflared
Hostname: %h
```

If the current edition does not support Cloudflared:

- Show that the provider is unavailable.
- Explain that the configuration can be imported but cannot currently connect.
- Do not silently replace the proxy with direct SSH.

---

# 10. Terminal Workspace

The terminal workspace is the primary product differentiator.

## 10.1 Tabs

Requirements:

- Multiple tabs.
- Tab switching.
- Tab creation.
- Tab closing.
- Tab renaming.
- Tab reordering.
- Independent terminal sessions.
- Visual connection status.
- Connection failure indicators.
- Session reconnection.
- Tab restoration.

Each tab can contain multiple panes.

## 10.2 Split Panes

Support:

- Horizontal split.
- Vertical split.
- Nested splits.
- Resizable panes.
- Pane focus.
- Pane closing.
- Pane swapping.
- Pane movement.
- Independent sessions.

Example:

```text
┌──────────────────────────────────────┐
│ Production │ Development │ +         │
├─────────────────────┬────────────────┤
│                     │                │
│ API Server          │ Database       │
│                     │                │
│                     ├────────────────┤
│                     │                │
│                     │ Worker         │
│                     │                │
├─────────────────────┴────────────────┤
│ ESC  CTRL  ALT  TAB  ↑  ↓  ←  →      │
└──────────────────────────────────────┘
```

## 10.3 Split Pane Behavior

When splitting a pane:

1. Preserve the existing session.
2. Create a new pane.
3. Allow the user to select an existing connection or create a new one.
4. Establish a new independent terminal session.
5. Focus the newly created pane.

Each pane owns its own SSH session and terminal state.

Never share one SSH channel between unrelated terminal panes.

## 10.4 Terminal Resizing

When a pane changes dimensions:

1. Calculate terminal columns and rows.
2. Notify the terminal engine.
3. Send SSH PTY resize request.
4. Allow the remote shell to reflow output.

Terminal size must be calculated using actual rendered dimensions and font metrics.

Do not use approximate fixed column counts.

## 10.5 Terminal Appearance

Provide:

- Dark theme.
- Light theme.
- Custom colors.
- Font size.
- Font family.
- Cursor style.
- Cursor blinking.
- Scrollback size.
- ANSI colors.
- 256-color palette.
- True color support.
- Line spacing.
- Font weight.

Suggested initial theme: dark, minimal, high-contrast.

---

# 11. Android Keyboard Experience

This is a critical feature.

Android software keyboards generally lack dedicated terminal keys.

Provide a customizable terminal accessory row.

Default keys:

```text
ESC | CTRL | ALT | TAB | / | - | _ | |
```

Additional navigation row:

```text
↑
← ↓ →
```

Requirements:

- ESC support.
- CTRL modifier.
- ALT modifier.
- TAB.
- Arrow keys.
- HOME.
- END.
- PAGE UP.
- PAGE DOWN.
- BACKSPACE.
- DELETE.
- CTRL+C.
- CTRL+D.
- CTRL+Z.
- CTRL+L.
- Configurable shortcuts.

## 11.1 Modifier Behavior

CTRL and ALT should support one-shot and sticky modes.

For example:

1. Tap CTRL.
2. Tap C.
3. Send Ctrl+C.
4. Automatically reset the modifier unless sticky mode is enabled.

Avoid implementing terminal shortcuts as arbitrary text insertion.

Send the correct terminal control sequences.

## 11.2 Hardware Keyboard

Support:

- Bluetooth keyboards.
- USB keyboards.
- External keyboard shortcuts.
- Tab navigation.
- Modifier keys.
- Function keys.
- Shortcut customization.

Example shortcuts:

| Shortcut | Action |
|---|---|
| Ctrl+Shift+T | New tab |
| Ctrl+Shift+W | Close tab |
| Ctrl+Tab | Next tab |
| Ctrl+Shift+Tab | Previous tab |
| Ctrl+Shift+D | Split pane |
| Ctrl+Shift+F | Search terminal |
| Ctrl+Shift+P | Command palette |

Provide an option to customize shortcuts.

---

# 12. Workspace Persistence

Users should not have to recreate their environment every time they open the application.

Persist:

- Workspaces.
- Tabs.
- Pane layouts.
- Connection references.
- Pane sizes.
- Tab names.
- Selected pane.
- Terminal appearance.
- Workspace settings.

Do not persist live SSH socket state.

Live SSH connections may be restored through reconnection.

## 12.1 Workspace Presets

Allow saving predefined layouts.

Example:

Production Monitoring:

```text
┌──────────────────┬──────────────────┐
│ API Logs         │ Nginx Logs       │
├──────────────────┼──────────────────┤
│ Docker Stats     │ System Monitor   │
└──────────────────┴──────────────────┘
```

A preset contains:

- Pane layout.
- Referenced server profiles.
- Terminal startup commands, if configured.
- Pane names.
- Preferred terminal settings.

Require confirmation before automatically executing potentially destructive startup commands.

## 12.2 Restore Behavior

When reopening:

1. Load workspace configuration.
2. Restore tabs and pane layouts.
3. Mark sessions as disconnected.
4. Offer automatic or manual reconnection.
5. Restore focus and selection.

Do not silently execute arbitrary commands during restoration.

---

# 13. Server Management

## 13.1 Server Profiles

Each server should have:

- Name.
- Hostname.
- Port.
- Username.
- Authentication method.
- Transport provider.
- Tags.
- Group.
- Description.
- Connection timeout.
- Keep-alive settings.
- Terminal defaults.

## 13.2 Groups

Example:

```text
Servers
│
├── Production
│   ├── API Server
│   ├── Database
│   └── Worker
│
├── Development
│   ├── Mac Mini
│   ├── Ubuntu
│   └── Docker Host
│
└── Cloud
    ├── AWS
    └── DigitalOcean
```

Support:

- Create group.
- Rename group.
- Delete group.
- Move server.
- Search.
- Tags.
- Favorites.

## 13.3 Connection Health

Display:

- Connected.
- Connecting.
- Authentication required.
- Disconnected.
- Reconnecting.
- Failed.

Do not implement aggressive background polling.

Use actual connection state and explicit health checks where appropriate.

---

# 14. SFTP File Manager

SFTP is a major feature, but should be implemented after the core SSH workspace.

## 14.1 Features

- Browse remote directories.
- Upload files.
- Download files.
- Rename.
- Delete.
- Create directory.
- Change permissions.
- File details.
- Multi-file selection.
- Transfer queue.
- Transfer progress.
- Cancel transfer.
- Retry failed transfer.
- File preview.
- Remote file editor.

## 14.2 Dual-Pane Mode

Provide a file manager interface:

```text
┌──────────────────────────────────────┐
│ Local              Remote            │
├───────────────────┬──────────────────┤
│ Downloads         │ /home/bagus      │
│ Documents         │                  │
│ Projects          │ app/             │
│ Pictures          │ backups/         │
│                   │ logs/            │
├───────────────────┴──────────────────┤
│ Upload →              ← Download     │
└──────────────────────────────────────┘
```

## 14.3 File Editing

Allow editing remote text files.

Recommended workflow:

1. Download remote file to temporary storage.
2. Open local editor.
3. Save changes.
4. Upload changes.
5. Handle remote modification conflicts.

Never overwrite a file silently if the remote version has changed.

---

# 15. Port Forwarding and Tunnels

Support SSH forwarding.

## 15.1 Local Forwarding

Example:

```bash
ssh -L 8080:localhost:3000 user@server
```

Allow configuring:

- Local port.
- Destination hostname.
- Destination port.

## 15.2 Remote Forwarding

Example:

```bash
ssh -R 8080:localhost:3000 user@server
```

## 15.3 Dynamic Forwarding

Example:

```bash
ssh -D 1080 user@server
```

## 15.4 Tunnel Management

Provide:

- Active tunnels.
- Start/stop.
- Connection status.
- Port conflict detection.
- Tunnel descriptions.
- Tunnel reuse.

---

# 16. Productivity Features

These features can be introduced incrementally.

## 16.1 Command Snippets

Allow saving reusable commands.

Example:

```bash
docker ps
docker compose logs -f
docker compose restart
journalctl -u nginx -f
df -h
free -h
```

Features:

- Categories.
- Search.
- Variables.
- Favorite snippets.
- Per-server snippets.
- Confirmation for dangerous commands.

## 16.2 Command Palette

Provide a searchable command palette.

Examples:

- New tab.
- Split horizontally.
- Split vertically.
- Switch workspace.
- Connect server.
- Open SFTP.
- Start tunnel.
- Change theme.

## 16.3 Terminal Search

Support:

- Search current buffer.
- Next match.
- Previous match.
- Case-sensitive search.
- Copy matched output.

## 16.4 Broadcast Input

Allow sending the same input to multiple selected terminal sessions.

Important safety requirements:

- Explicit enable/disable state.
- Clearly indicate which terminals receive input.
- Confirmation before enabling.
- Visible warning when active.
- Never enable automatically.

Broadcast input can be dangerous in production environments.

## 16.5 Multi-server Command Execution

Allow executing a command across multiple servers.

Example:

```bash
docker compose pull
docker compose up -d
```

Display individual results:

```text
Production API       Success
Production Worker    Success
Staging API          Success
Staging Worker       Failed
```

Requirements:

- Independent execution status.
- Output per server.
- Timeout.
- Cancellation.
- Error handling.
- Execution history.

Do not automatically execute commands across all servers without explicit user selection.

---

# 17. UI/UX Design Direction

## 17.1 Design Philosophy

The interface should feel like a professional developer tool.

Avoid:
- Excessive gradients.
- Unnecessary glassmorphism.
- Oversized cards.
- Excessive rounded corners.
- Decorative illustrations.
- Unnecessary animations.
- Generic AI-generated dashboard aesthetics.

Prefer:
- Clean layouts.
- Information density.
- Strong typography.
- Consistent spacing.
- Clear visual hierarchy.
- Subtle borders.
- Functional animations.
- High-contrast terminal surfaces.

Use Material 3 as a foundation, but establish a custom design system.

## 17.2 Main Navigation

Suggested structure:

```text
Application
│
├── Home
│   ├── Recent connections
│   ├── Workspaces
│   └── Favorites
│
├── Servers
│   ├── All servers
│   ├── Groups
│   └── Tags
│
├── Workspace
│   ├── Tabs
│   ├── Terminal panes
│   └── Layout controls
│
├── Files
│   └── SFTP
│
└── Settings
    ├── Terminal
    ├── Keyboard
    ├── Security
    ├── Network connectors
    └── Appearance
```

## 17.3 Dashboard

The dashboard should provide:

- Recent connections.
- Favorite servers.
- Saved workspaces.
- Quick connection button.
- Connection status.
- Search.
- Server groups.

Avoid turning the dashboard into a generic analytics page.

## 17.4 Responsive Layout

Phone:

- Single-pane terminal by default.
- Compact tab navigation.
- Split pane support where practical.
- Bottom navigation or contextual navigation.
- Terminal toolbar accessible by touch.

Tablet:

- Persistent navigation rail.
- Larger workspace.
- Visible tab bar.
- Multiple simultaneous panes.
- Drag-resizable split layouts.

Foldable:

- Adapt to current window size.
- Support posture changes.
- Preserve workspace state when resizing.

External display:

- Adapt workspace to available display dimensions.
- Support keyboard and pointer input.
- Avoid assuming the external display is touch-enabled.

---

# 18. Android Lifecycle and Connection Management

SSH connections are long-lived network operations.

Do not tie SSH session lifetime directly to a composable's lifecycle.

## 18.1 Session Ownership

Use a dedicated session manager.

```kotlin
interface SshSessionManager {

    suspend fun connect(
        profileId: String
    ): SshSession

    suspend fun disconnect(
        sessionId: String
    )

    fun observeSessions(): Flow<List<SshSessionState>>
}
```

The session manager owns active SSH sessions independently of UI screens.

## 18.2 Background Behavior

Android may suspend or terminate applications in the background.

Do not promise permanent SSH connectivity.

Investigate Android foreground service requirements for user-visible ongoing sessions.

If a foreground service is required:

- Display an appropriate notification.
- Respect Android background execution rules.
- Allow users to disconnect from the notification.
- Stop the service when no active session requires it.

Use WorkManager for suitable deferred work, not as a persistent SSH session manager.

## 18.3 Network Changes

Handle:

- Wi-Fi to mobile network transition.
- Network disconnection.
- DNS failures.
- Socket timeouts.
- Server disconnects.
- Android process recreation.

Provide clear session recovery behavior.

Do not assume an existing TCP connection can survive a network transition.

---

# 19. Security Requirements

Security is mandatory.

## 19.1 Credential Storage

Never store plaintext passwords or private keys in Room.

Use:

- Android Keystore.
- Authenticated encryption.
- Encrypted credential storage.
- Secure key derivation where needed.

Room should store references to encrypted credentials.

## 19.2 SSH Host Verification

Implement host key verification.

First connection:

1. Receive server host key.
2. Calculate fingerprint.
3. Display fingerprint to the user.
4. Ask for trust confirmation.
5. Save trusted host key.

Subsequent connections:

- Compare against saved host key.
- Reject unexpected changes.
- Clearly explain host key mismatch.
- Allow manual review and replacement.

Never silently accept changed host keys.

Support known_hosts import in a later iteration.

## 19.3 Private Key Management

Support common formats where the selected SSH implementation permits:

- OpenSSH private keys.
- Ed25519.
- RSA.
- ECDSA.

Features:

- Import private key.
- Generate key pair.
- Key passphrase.
- Export public key.
- Copy public key.
- Delete key.
- Assign key to server profiles.

Private key export should require explicit user action.

## 19.4 Application Protection

Consider:

- Biometric application lock.
- Screen privacy controls.
- Clipboard clearing options.
- Secure temporary file handling.
- Redacted logs.
- Credential deletion.
- Backup exclusion for secrets.
- Rooted-device security warnings where justified.

Do not overstate security guarantees based on Android Keystore alone.

---

# 20. Database Design

Use Room.

Suggested entities:

```text
ServerEntity
ServerGroupEntity
AuthenticationEntity
CredentialEntity
SshKeyEntity
WorkspaceEntity
WorkspaceTabEntity
WorkspacePaneEntity
TerminalSettingsEntity
CommandSnippetEntity
PortForwardEntity
KnownHostEntity
ConnectionHistoryEntity
```

Keep encrypted secrets outside ordinary database fields.

Suggested relationships:

```text
ServerGroup
    |
    └── Server
          |
          ├── Authentication Reference
          ├── Transport Configuration
          └── Terminal Settings

Workspace
    |
    └── Workspace Tabs
          |
          └── Pane Tree
                |
                └── Server Profile Reference
```

Use database migrations from the beginning.

Workspace layout serialization should be versioned.

---

# 21. Error Handling and Logging

Provide structured error categories.

Examples:

```kotlin
sealed interface SshError {

    data object DnsResolutionFailed : SshError

    data object ConnectionTimeout : SshError

    data object AuthenticationFailed : SshError

    data object HostKeyMismatch : SshError

    data object NetworkUnavailable : SshError

    data object ProxyConnectionFailed : SshError

    data object CloudflareAuthenticationRequired : SshError

    data object ConnectionLost : SshError
}
```

Do not expose raw internal stack traces to end users.

Use structured diagnostic logs.

Never log:

- Passwords.
- Private keys.
- SSH authentication tokens.
- Cloudflare Access tokens.
- Sensitive command output by default.

Provide an option to export redacted diagnostic information.

---

# 22. Performance Requirements

The application should remain responsive with multiple terminal sessions.

Initial targets:

- Main UI interactions should remain responsive.
- Terminal rendering must not block the main thread.
- SSH connections should run on background dispatchers.
- Each terminal session should have isolated state.
- Pane resizing should not recreate SSH sessions.
- Switching tabs should not reconnect servers.
- Large terminal output should not cause unbounded memory growth.
- Scrollback should have configurable limits.
- SFTP transfers should stream data rather than load entire files into memory.

Test:

- 2 simultaneous SSH sessions.
- 4 simultaneous SSH sessions.
- 8 simultaneous SSH sessions.
- Nested split layouts.
- Large terminal output.
- Long-running commands.
- Network disconnection.
- Application background/foreground transitions.

Do not promise a fixed maximum number of sessions without performance testing.

---

# 23. Testing Strategy

## 23.1 Unit Tests

Test:

- SSH configuration parsing.
- Transport selection.
- Authentication configuration.
- Workspace serialization.
- Pane tree manipulation.
- Split calculations.
- Connection state transitions.
- Credential references.
- Error mapping.

## 23.2 Integration Tests

Test:

- Direct SSH.
- SSH authentication.
- SSH key authentication.
- Custom transport.
- ProxyCommand stream handling.
- Cloudflared authentication.
- SFTP.
- Port forwarding.
- Host key verification.

## 23.3 UI Tests

Test:

- Create server.
- Edit server.
- Delete server.
- Open terminal.
- Create tab.
- Split pane.
- Resize pane.
- Close pane.
- Restore workspace.
- Switch theme.
- Keyboard interactions.

## 23.4 Real Device Testing

Test on:

- Android phone.
- Android tablet.
- Android emulator.
- Device with hardware keyboard.
- Different screen densities.
- Different Android versions.
- Devices with aggressive battery optimization.

Test Cloudflared on actual ARM64 Android hardware.

Emulator success does not guarantee real-device compatibility.

---

# 24. Development Roadmap

Build incrementally.

Do not implement all features simultaneously.

## Phase 0: Technical Validation

Before implementing the full application, create proof-of-concept projects.

Tasks:

1. Validate selected SSH library on Android.
2. Establish direct SSH connection.
3. Open interactive shell.
4. Validate PTY support.
5. Test terminal engine.
6. Validate stream-based custom transport.
7. Test SFTP.
8. Test Android-compatible Cloudflared execution.
9. Test browser authentication handoff.

Deliverable:

A technical feasibility report and minimal working prototypes.

Do not proceed with a major architectural commitment until the SSH transport and terminal engine have been validated.

## Phase 1: Core Application

Implement:

- Project structure.
- Dependency injection.
- Room database.
- Server management.
- Authentication configuration.
- Direct TCP transport.
- SSH connection lifecycle.
- Terminal rendering.
- Basic keyboard support.

Acceptance criteria:

- User can create a server.
- User can connect.
- User can authenticate.
- User can execute commands.
- User can disconnect.
- Host key verification works.

## Phase 2: Terminal Workspace

Implement:

- Tabs.
- Multiple SSH sessions.
- Split panes.
- Nested pane tree.
- Pane resizing.
- Pane focus.
- Terminal restoration.
- Workspace persistence.

Acceptance criteria:

- Multiple servers can be connected simultaneously.
- User can create multiple tabs.
- User can split a terminal horizontally and vertically.
- Pane resizing sends correct PTY resize requests.
- Switching tabs preserves sessions.
- Workspace layouts survive application restart.

## Phase 3: Android Productivity

Implement:

- Custom terminal keyboard.
- Hardware keyboard support.
- Keyboard shortcuts.
- Terminal search.
- Copy/paste.
- Terminal themes.
- Command snippets.
- Command palette.

Acceptance criteria:

- Common terminal control keys work correctly.
- Hardware keyboard can control the terminal.
- Terminal appearance can be customized.
- Commands can be reused through snippets.

## Phase 4: Standard Edition

Implement:

- Server groups.
- Favorites.
- SSH config importer.
- Jump hosts.
- Port forwarding.
- Standard edition packaging.

Acceptance criteria:

- Standard APK contains no bundled Cloudflared executable.
- Direct SSH works.
- Supported SSH configurations can be imported.
- Unsupported configuration directives are reported.

## Phase 5: Extended Edition

Implement:

- Cloudflared executable packaging.
- Cloudflared transport provider.
- Browser authentication handoff.
- Process management.
- Multiple concurrent Cloudflared connections.
- Extended edition packaging.

Acceptance criteria:

- Extended APK contains the supported executable.
- Cloudflare Access authentication works.
- Cloudflared stdin/stdout integrates with SSH.
- Each session manages its own process lifecycle.
- Authentication and transport failures are reported correctly.

## Phase 6: SFTP

Implement:

- Remote browser.
- Upload.
- Download.
- Transfer queue.
- Permissions.
- Remote file editing.
- Dual-pane mode.

## Phase 7: Advanced Networking

Implement:

- SOCKS5.
- HTTP CONNECT.
- Dynamic forwarding.
- Advanced ProxyCommand providers.
- Additional networking connectors.

## Phase 8: Advanced Workspace

Implement:

- Workspace presets.
- Multi-server command execution.
- Broadcast input.
- Session history.
- Advanced terminal productivity.

---

# 25. Initial MVP Scope

The first publicly usable version should focus on a small number of excellent features.

Mandatory:

1. Direct SSH connections.
2. SSH key authentication.
3. Password authentication.
4. Host key verification.
5. Multiple terminal tabs.
6. Horizontal split panes.
7. Vertical split panes.
8. Resizable panes.
9. Server management.
10. Custom terminal keyboard.
11. Hardware keyboard support.
12. Persistent workspace layouts.

Do not delay the MVP because SFTP, Cloudflared, or advanced automation is unfinished.

However, the transport abstraction must be designed and validated early.

Cloudflared should be the first advanced integration.

---

# 26. Important Engineering Decisions

These decisions should guide implementation.

## 26.1 One Codebase, Two Editions

Do not maintain separate application codebases.

Use shared modules and edition-specific dependencies.

## 26.2 Generic Transport Architecture

Do not couple the SSH engine to Cloudflared.

The SSH engine should consume a generic transport.

## 26.3 Terminal State Independence

Each terminal pane owns its own terminal state and SSH session.

Do not share terminal state between panes.

## 26.4 Workspace Layout as a Tree

Use a recursive split tree rather than hardcoded left/right pane arrangements.

This is required for nested layouts.

## 26.5 Session Manager Independent of UI

SSH sessions must not be owned by Compose screens.

The application must be able to navigate between screens without disconnecting active sessions.

## 26.6 Secure Storage

Never store secrets directly in the database.

## 26.7 No Mandatory Backend

The initial application should be completely usable offline apart from its actual network connections.

## 26.8 No Premature Cloud Synchronization

Synchronization can be introduced later as an optional service.

Do not make the architecture dependent on a backend.

---

# 27. Future Possibilities

These are not MVP requirements.

Keep the architecture open to:

### Network connectors

- Cloudflared.
- Tailscale.
- WireGuard.
- SOCKS5.
- HTTP CONNECT.
- Additional proxy protocols.

Tailscale and WireGuard may require VPN-level integration or interaction with their official Android applications. Do not assume they can be implemented as simple ProxyCommand providers.

### Infrastructure tools

- Docker management over SSH.
- System resource monitoring.
- Process management.
- Service management.
- Log viewers.
- Database connection utilities.
- Kubernetes access.
- Remote development tools.

### Advanced terminal features

- Session recording.
- Session replay.
- Command execution history.
- AI-assisted command explanations.
- Command suggestions.
- Terminal output analysis.

AI features must remain optional and must not upload terminal contents without explicit user consent.

### Synchronization

Potential future features:

- Encrypted server profile synchronization.
- Workspace synchronization.
- SSH key synchronization with appropriate security restrictions.
- Team configuration sharing.

---

# 28. Definition of Done

A feature is not complete simply because its UI exists.

Every feature must include:

1. Working implementation.
2. Error handling.
3. Loading states.
4. Empty states where applicable.
5. Relevant unit tests.
6. Integration tests where appropriate.
7. Accessibility considerations.
8. Lifecycle handling.
9. Security review where sensitive data is involved.
10. Documentation.

Avoid placeholder functionality presented as completed features.

Do not create buttons that do nothing.

Do not silently ignore unsupported functionality.

---

# 29. Instructions for the AI Coding Agent

You are implementing a production-quality Android SSH workspace.

Follow these instructions throughout development.

## General Rules

1. Use Kotlin.
2. Use Jetpack Compose.
3. Follow the modular architecture.
4. Prefer simple solutions over unnecessary abstractions.
5. Do not duplicate business logic.
6. Keep the application core independent of distribution editions.
7. Keep SSH transport independent of terminal rendering.
8. Never block the main thread.
9. Handle Android lifecycle correctly.
10. Prioritize security.

## Development Workflow

Before implementing a feature:

1. Inspect the existing project.
2. Understand existing architecture.
3. Identify affected modules.
4. Review dependency compatibility.
5. Create an implementation plan.
6. Implement incrementally.
7. Add tests.
8. Run the build.
9. Report what changed.

Do not blindly generate the entire application in one pass.

## Dependency Management

Before adding a dependency:

- Verify that it is actively maintained.
- Verify Android compatibility.
- Verify its license.
- Check whether it introduces native dependencies.
- Check whether it supports the required functionality.
- Avoid unnecessary dependencies.

Pin dependency versions through the Gradle version catalog.

## UI/UX

- Use Jetpack Compose.
- Build reusable components.
- Use a consistent design system.
- Support phones and tablets.
- Support light and dark themes.
- Prioritize terminal usability.
- Avoid generic dashboard designs.
- Ensure touch targets are accessible.

## Architecture

- Keep domain models independent of Android UI.
- Use interfaces for external integrations.
- Keep transport implementations isolated.
- Keep credentials behind secure storage abstractions.
- Use repository patterns where they add value.
- Use dependency injection consistently.

## Testing

- Do not skip tests for security-sensitive functionality.
- Test connection lifecycle.
- Test concurrent terminal sessions.
- Test workspace restoration.
- Test transport failure scenarios.
- Validate on actual Android hardware.

## Documentation

Maintain:

- README.md.
- ARCHITECTURE.md.
- DEVELOPMENT.md.
- SECURITY.md.
- CHANGELOG.md.

Document architectural decisions when they materially affect future implementation.

---

# 30. First Tasks for the Coding Agent

Do not start by building the entire UI.

Start with these tasks.

### Task 1: Project Assessment

Inspect the repository.

Determine:
- Existing Android project structure.
- Gradle configuration.
- Kotlin version.
- Android SDK configuration.
- Existing dependencies.
- Existing architecture.
- Current build status.

If the repository is empty, initialize the project.

### Task 2: Technical Feasibility

Investigate and prototype:

- SSHJ on Android.
- Apache MINA SSHD on Android.
- Interactive PTY support.
- Custom socket/stream transport.
- libvterm integration.
- Cloudflared Android compatibility.

Produce a short comparison of the available approaches.

### Task 3: Architecture Foundation

Create:

- Core modules.
- Domain models.
- Transport interfaces.
- SSH session interfaces.
- Database foundation.
- Dependency injection.

Do not implement unnecessary future modules.

### Task 4: Direct SSH Proof of Concept

Create a minimal working flow:

```text
Application
    |
    v
Server Configuration
    |
    v
Direct TCP Transport
    |
    v
SSH Client
    |
    v
PTY Session
    |
    v
Terminal Renderer
```

The user must be able to connect to a real SSH server and execute commands.

### Task 5: Custom Transport Proof of Concept

Create a test transport that connects SSH to a pair of input/output streams rather than a direct TCP socket.

This validates the most important architectural requirement for Cloudflared.

### Task 6: Terminal Workspace Foundation

After direct SSH and custom transport are validated:

- Implement terminal state management.
- Implement tabs.
- Implement split-pane tree.
- Implement pane resizing.
- Implement workspace persistence.

### Task 7: Edition Setup

Create Standard and Extended product flavors.

Verify that the Standard edition does not contain Cloudflared artifacts.

### Task 8: Cloudflared Integration

Implement the Extended edition provider after validating Android executable compatibility and authentication behavior.

---

# 31. Final Product Direction

The application should become a serious remote administration workspace for Android.

The primary experience:

```text
┌────────────────────────────────────────┐
│ Workspace: Production                 │
├────────────────────────────────────────┤
│ API     │ Database    │ Worker     [+] │
├──────────────────────┬─────────────────┤
│                      │                 │
│ API SERVER           │ DATABASE        │
│                      │                 │
│ $ docker ps          │ $ pg_isready    │
│                      │                 │
│ CONTAINER ID ...     │ accepting       │
│                      │ connections     │
│                      │                 │
├──────────────────────┴─────────────────┤
│ ESC CTRL ALT TAB  ↑  ↓  ←  →           │
└────────────────────────────────────────┘
```

A user should be able to:

1. Open the application.
2. Select a workspace.
3. Connect to multiple servers.
4. Organize terminals using tabs and split panes.
5. Manage infrastructure.
6. Transfer files.
7. Access homelab servers through Cloudflare Tunnel.
8. Save their workspace and return later.

**The defining product feature is not SSH connectivity. It is the ability to manage an entire remote infrastructure environment from one Android workspace.**

Build that experience exceptionally well.
