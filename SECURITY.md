# Security Policy

## Supported Versions

Only the latest release targeting Android 14+ (`minSdk 34`, `targetSdk 35`) receives security updates.

## Security & Privacy Architecture

- **Offline-Only**: ARK requests zero network permissions and never transmits key events, window names, or installed package lists off-device.
- **Encrypted Local Storage**: Mappings and preferences are stored via AndroidX `EncryptedSharedPreferences` (`AES256_SIV` / `AES256_GCM`) with `android:allowBackup="false"`.
- **Tapjacking & Screen Capture Protection**: Sensitive screens and dialogs apply `FLAG_SECURE` and `filterTouchesWhenObscured = true`.
- **Safe Key & Shizuku Guards**:
  - `KEYCODE_POWER`, `KEYCODE_HOME`, `KEYCODE_BACK`, and `KEYCODE_APP_SWITCH` are guarded during key recording to avoid accidental lockouts.
  - Optional Shizuku integration (`ArkShizukuUserService`) accepts zero dynamic parameters and executes only `KeyEvent.KEYCODE_ASSIST` (`219`).

## Reporting a Vulnerability

Please report security issues privately through GitHub Security Advisories on this repository before public disclosure.
