# Privacy Policy — ARK Key Remapper

**Effective Date:** 2026-12-09  
**Application ID:** `com.ark.keyremapper`

## 1. Overview

ARK Key Remapper ("ARK") is an offline-first utility for Android 14 and above that lets users remap physical hardware buttons and external Bluetooth/HID keys to custom shortcuts.

ARK declares **no network (`INTERNET`) permission**, includes **no analytics, crash-reporting, or advertising SDKs**, and **never transmits any user data off your device**.

## 2. AccessibilityService API Disclosure

ARK requests Android's `AccessibilityService` (`BIND_ACCESSIBILITY_SERVICE`) solely to:

1. **Intercept physical hardware button events (`onKeyEvent`)**: Match user-configured `keyCode` and `scanCode` triggers (single, double, triple, and long press) globally while letting all unmapped keys pass through untouched.
2. **Honor per-key App Exceptions**: Inspect the active foreground window's package name and window title strictly in memory on-device so remapped gestures pause automatically inside apps you choose to exclude (for example, Camera or Voice Recorder).

ARK **never** reads, logs, stores, or transmits passwords, messages, form inputs, screen text content, or soft-keyboard keystrokes.

## 3. Other Permissions Explained

- **Query Installed Apps (`QUERY_ALL_PACKAGES`)**: Used solely on-device to populate the "Open Installed App" action picker and the "App Exceptions" exclusion selector. App lists are never shared or uploaded.
- **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)**: Used to reliably launch user-chosen activities (Camera, Voice Assistant, installed apps) from hardware key events on Android 14/15.
- **Camera (`CAMERA`)**: Optional permission used for rear LED flashlight torch toggling via `CameraManager`. ARK never captures photos or video through this permission.
- **Do Not Disturb Access (`ACCESS_NOTIFICATION_POLICY`)**: Optional permission used only when cycling the ringer into Silent mode.
- **Vibrate (`VIBRATE`)**: Provides tactile haptic confirmation when a long-press gesture triggers.
- **Shizuku (Optional)**: Only used if you explicitly install Shizuku and grant ARK permission to dispatch `KeyEvent.KEYCODE_ASSIST` (`219`) to invoke your device's assistant overlay.

## 4. Data Storage & Security

- All key mappings, gesture preferences, and app exclusion lists are stored **locally on your device** using AndroidX `EncryptedSharedPreferences` (AES-256).
- `android:allowBackup` is set to `false` so configuration files are not uploaded to cloud backups.
- Uninstalling ARK permanently deletes all stored local preferences.

## 5. Contact

For privacy questions or support regarding this open-source project, contact the maintainer listed on the Google Play Console store listing or open an issue on the project's public repository.
