# Security Model

- **Credential Isolation:** Passwords, private keys, and passphrases are never stored in Room. They are encrypted using Android Keystore AES-256-GCM (`KeystoreCredentialStore`) and written to `noBackupFilesDir` (`allowBackup="false"`).
- **Host Key Verification:** `RoomHostKeyVerifier` + `SshjHostKeyVerifierAdapter` require explicit user confirmation on first connection and reject mismatched host keys.
- **Process Execution:** `CloudflaredTransportProvider` invokes `libcloudflared.so` using structured `ProcessBuilder` argument lists (never shell interpolation) and terminates child processes on disconnect.
- **Logging:** Sensitive credentials, private keys, and Cloudflare Access tokens are never logged.
