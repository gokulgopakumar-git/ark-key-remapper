# ARK — Universal Android Key Remapper

**ARK** (`com.ark.keyremapper`) is a fast, privacy-first, open-source hardware and external button remapper built for **Android 14 and above** (`minSdk 34`).

## Features

- **Universal Hardware & External Key Capture**: Record Volume buttons, Camera shutters, Bluetooth headset/remote buttons, and OEM-specific side/AI keys (matching both standard Android `keyCode` values and `KEYCODE_UNKNOWN` hardware `scanCode` events).
- **Independent Per-Key Gesture State Machines**: Assign **Single Press**, **Double Press**, **Triple Press**, and **Long Press** (600 ms with haptic confirmation) independently per key without timer collisions.
- **7 Built-in Actions**:
  1. Toggle Flashlight
  2. Open Camera (lock-screen aware via secure camera intent when locked)
  3. Media Play / Pause
  4. Take Screenshot (`AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT`)
  5. Cycle Ring / Vibrate / Silent (with Do Not Disturb check for Silent mode)
  6. Voice Assistant (supports optional **Shizuku** integration for true `KEYCODE_ASSIST` floating overlay triggering, with standard Android `VOICE_ASSIST` / `ASSIST` / `VOICE_COMMAND` fallback)
  7. Open Installed App
- **Per-Key App & Window Exceptions**: Pause custom remapping cleanly when specific apps or window titles are in focus (including built-in smart exclusions when recording Nothing/CMF Essential Key `scanCode 250`).
- **Safety Guards**: Blocks `KEYCODE_POWER` and system navigation keys (`KEYCODE_HOME`, `KEYCODE_BACK`, `KEYCODE_APP_SWITCH`) during recording to avoid accidental lockouts.

## Device Setup (Android 14+)

> **Sideloading & Google Play Protect Notice**: Because ARK uses Android's `AccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`) to intercept hardware button presses, **Google Play Protect Enhanced Fraud Protection** (active in regions such as India, Singapore, Brazil, etc.) automatically blocks APK installs triggered directly from **Quick Share, browsers, messaging apps, or file managers**.  
> For GitHub / self-built APKs, install via **ADB** (`adb install -r ark_app-release.apk`) or a **Shizuku-powered installer** (e.g., *Install with Options*), or distribute via Google Play after completing Google's Accessibility declaration review.

1. **Enable Accessibility Service**: Open ARK → tap **Accessibility Service** → enable **ARK** under Downloaded / Installed Services.
   - *Sideloaded APKs on Android 14/15*: If Accessibility Settings appears grayed out, open **App Info → ⋮ → Allow restricted settings** first.
2. **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)**: Open the **⋮** User Guide & Setup sheet → grant **Display Over Other Apps** for reliable background activity launches.
3. **Battery Optimization**: Set ARK battery usage to **Unrestricted** (especially on Xiaomi HyperOS/MIUI, Samsung One UI, OnePlus/OPPO ColorOS, and Vivo FuntouchOS).
4. **Optional Shizuku Floating Assistant**: To trigger the system's floating assistant overlay (such as the Gemini floating overlay) on Android 14/15 instead of the standard `VOICE_ASSIST` screen, start **Shizuku** and grant ARK permission in the Setup sheet.

## Permissions Used

| Permission | Purpose |
| :--- | :--- |
| `BIND_ACCESSIBILITY_SERVICE` | Intercept mapped hardware/Bluetooth `KeyEvent`s and check active window exclusions. |
| `SYSTEM_ALERT_WINDOW` | Allows background activity launches from hardware key triggers on Android 14/15. |
| `QUERY_ALL_PACKAGES` | Lists launchable installed apps in the Action Picker and App Exceptions dialogs. |
| `CAMERA` | Toggles the rear LED torch reliably across OEMs. |
| `ACCESS_NOTIFICATION_POLICY` | Allows cycling ringer mode into Silent Mode. |
| `VIBRATE` | Provides tactile confirmation on long-press triggers. |
| Shizuku `API_V23` (Optional) | Dispatches `KeyEvent.KEYCODE_ASSIST` (`219`) when authorized by the user. |

All preferences and key mappings are stored locally on-device using `EncryptedSharedPreferences` (`allowBackup="false"`, zero network permissions, zero telemetry).

## Building From Source

### Requirements
- Android Studio / Android SDK Platform 35 (`compileSdk = 35`, `minSdk = 34`)
- JDK 17

### Build & Test Commands

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

For signed release builds, create a local `keystore.properties` (excluded by `.gitignore`) at the project root:

```properties
storeFile=../your-release-keystore.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

If `keystore.properties` is absent, release builds still assemble unsigned without exposing credentials.

## License, Security & Contributing

- Licensed under the [MIT License](LICENSE).
- See [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for full details on on-device permissions and zero-data-collection guarantees.
- See [PLAY_STORE_SUBMISSION.md](PLAY_STORE_SUBMISSION.md) for Google Play Console (`bundleRelease` `.aab`) submission steps.
- See [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md) for contribution and vulnerability-reporting guidelines.
