# Development Guide

## Prerequisites
- JDK 17+ (tested with OpenJDK 21)
- Android SDK (`compileSdk = 37`, `minSdk = 29`)
- Android NDK `27.1.12297006` + Go `1.26+` (for building `cloudflared` in Extended edition)

## Common Commands
- Unit tests: `./gradlew test`
- Standard debug APK: `./gradlew assembleStandardDebug`
- Extended debug APK: `./gradlew assembleExtendedDebug`
- Rebuild `libcloudflared.so`: `./scripts/build-cloudflared-android.sh`

## Running on a Physical Device (Wireless ADB)

1. Connect to the device over Wireless Debugging (using `192.168.1.20:34879` as the target):
   ```bash
   ~/Library/Android/sdk/platform-tools/adb connect 192.168.1.20:34879
   ~/Library/Android/sdk/platform-tools/adb devices
   ```
   *(If this is the first time pairing from Android Developer Options -> Wireless Debugging, run `adb pair <ip>:<pairing-port>` first.)*

2. Build and install the Extended (or Standard) edition onto the device:
   ```bash
   # Extended edition (includes Cloudflared)
   ./gradlew installExtendedDebug
   ~/Library/Android/sdk/platform-tools/adb -s 192.168.1.20:34879 shell am start -n com.baguse.sshworkspace.extended/com.baguse.sshworkspace.MainActivity

   # Standard edition
   ./gradlew installStandardDebug
   ~/Library/Android/sdk/platform-tools/adb -s 192.168.1.20:34879 shell am start -n com.baguse.sshworkspace.standard/com.baguse.sshworkspace.MainActivity
   ```
   *(If an emulator is also attached, pass `ANDROID_SERIAL=192.168.1.20:34879` before `./gradlew installExtendedDebug` or install the built APK directly with `adb -s 192.168.1.20:34879 install -r app/build/outputs/apk/extended/debug/app-extended-debug.apk`.)*

