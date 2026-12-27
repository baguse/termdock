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
