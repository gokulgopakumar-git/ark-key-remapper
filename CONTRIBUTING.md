# Contributing to ARK Key Remapper

Contributions from the Android open-source community are welcome!

## Requirements

- Android Studio or Android SDK (`compileSdk = 35`, `minSdk = 34`)
- JDK 17

## Local Development

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

## Guidelines

1. **Android 14+ Compatibility**: Avoid OEM-locked APIs without standard fallbacks. Keep `minSdk = 34` behavior verified across stock AOSP and major OEM skins.
2. **Privacy First**: ARK must never request `INTERNET` permissions, analytics SDKs, or telemetry. Keep all user configuration encrypted on-device via `SecurePrefsManager`.
3. **Security Hygiene**: Never commit `keystore.properties`, `*.jks`, `*.keystore`, `local.properties`, or personal credentials.
4. **Testing**: Add or update JVM unit tests under `app/src/test/java/com/ark/keyremapper/` and verify `./gradlew testDebugUnitTest` passes before opening a pull request.
