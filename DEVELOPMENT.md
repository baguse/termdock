# Development Guide — Termdock

## Prerequisites
- JDK 17+ (tested with OpenJDK 21)
- Android SDK (`compileSdk = 37`, `minSdk = 29`)
- Android NDK `27.1.12297006` + Go `1.26+` (for building `cloudflared` in Extended edition)

## Common Commands
- Unit tests: `./gradlew test`
- Standard debug APK: `./gradlew assembleStandardDebug`
- Extended debug APK: `./gradlew assembleExtendedDebug`
- Compose UI tests (with device/emulator unlocked): `./gradlew connectedExtendedDebugAndroidTest`
- Rebuild 16 KB aligned `libcloudflared.so`: `./scripts/build-cloudflared-android.sh`

## Running on a Physical Device (Wireless ADB)

1. Connect to the device over Wireless Debugging (using `192.168.1.20:34879` as the target):
   ```bash
   ~/Library/Android/sdk/platform-tools/adb connect 192.168.1.20:34879
   ~/Library/Android/sdk/platform-tools/adb devices
   ```
   *(If this is the first time pairing from Android Developer Options -> Wireless Debugging, run `adb pair <ip>:<pairing-port>` first.)*

2. Build and install the Extended (or Standard) edition onto the device (keep the screen unlocked and ensure **Install via USB** is enabled in Developer Options):
   ```bash
   # Extended edition (includes Cloudflared)
   ANDROID_SERIAL=192.168.1.20:34879 ./gradlew installExtendedDebug
   ~/Library/Android/sdk/platform-tools/adb -s 192.168.1.20:34879 shell am start -n id.my.baguse.termdock.extended/com.baguse.sshworkspace.MainActivity

   # Standard edition
   ANDROID_SERIAL=192.168.1.20:34879 ./gradlew installStandardDebug
   ~/Library/Android/sdk/platform-tools/adb -s 192.168.1.20:34879 shell am start -n id.my.baguse.termdock.standard/com.baguse.sshworkspace.MainActivity
   ```
