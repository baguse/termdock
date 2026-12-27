# Security Model — Termdock

- **Credential Isolation:** Passwords, private keys, and passphrases are never stored in Room. They are encrypted using Android Keystore AES-256-GCM (`KeystoreCredentialStore`) with synchronized `Mutex` access and atomic file writes inside `noBackupFilesDir` (`allowBackup="false"`).
- **Host Key Verification:** `RoomHostKeyVerifier` + `SshjHostKeyVerifierAdapter` require explicit user confirmation on first connection and reject mismatched host keys.
- **Process Execution:** `CloudflaredTransportProvider` invokes `libcloudflared.so` using structured `ProcessBuilder` argument lists (never shell interpolation), normalizes hostnames, sets app-private `HOME`/`TMPDIR`, and terminates child processes on disconnect.
- **SFTP Safety:** Local download filenames are validated against path traversal (`/` / `\` / `..`) and canonical target paths are verified within the destination directory. The in-app remote text editor caps file size at 1 MB and checks `stat` before saving to prevent silent overwrites.
- **Logging & App Lock:** `ConnectionLogBuffer` and `Cloudflared` `logcat` output pass through `ConnectionLogBuffer.redact` to scrub tokens, secrets, passwords, and private keys. Optional `BiometricPrompt` lock protects app launch.
