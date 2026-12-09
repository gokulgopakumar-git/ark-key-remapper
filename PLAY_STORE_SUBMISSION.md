# Google Play Console Submission Checklist — ARK (`com.ark.keyremapper`)

Use this guide when uploading ARK (`app-release.aab` / `ark_app-release.aab`) to **Google Play Console**.

---

## 1. Release Artifacts Built

- **Android App Bundle (Play Store upload)**: `app/build/outputs/bundle/release/ark_app-release.aab`
- **Signed APK (Direct / GitHub release)**: `app/build/outputs/apk/release/ark_app-release.apk`
- **Target SDK**: `35` (Android 15), **Min SDK**: `34` (Android 14)

> **Important**: Keep your upload/release keystore (`.jks`) backed up securely offline. Never commit `keystore.properties` or `*.jks` files to version control.

---

## 2. Play Console Store Listing

- **App Name**: `ARK` (or `ARK Key Remapper`)
- **Category**: `Tools` or `Personalization`
- **Short Description (<= 80 chars)**:  
  `Remap any hardware, volume, camera, or Bluetooth button on Android 14+.`
- **Full Description Note**: Clearly state at the top/body that ARK uses Android's `AccessibilityService` API solely to detect physical button presses (`keyCode` / `scanCode`) and active foreground app names for user-configured app exclusions, operates 100% offline with zero data collection, and includes optional Shizuku integration for `KEYCODE_ASSIST`.

---

## 3. Data Safety Form Answers

Because ARK has **zero `INTERNET` permission** and **no third-party analytics/ad SDKs**:

- **Does your app collect or share any of the required user data types?** → **No**
- **Is all of the user data collected by your app encrypted in transit?** → *(Not applicable — no data transmitted)*
- **Do you provide a way for users to request that their data is deleted?** → *(No account or server data collected; uninstalling clears local `EncryptedSharedPreferences`)*

---

## 4. App Content Declarations (Critical for Approval)

### A. Accessibility API Declaration
- **In-app Prominent Disclosure**: Already implemented in `HomeBentoFragment.showAccessibilityDisclosureDialog()` (`Agree & Continue` / `Not Now`) before opening `Settings.ACTION_ACCESSIBILITY_SETTINGS`.
- **IsAccessibilityTool**: Select **No** (ARK is a hardware button remapping & productivity utility, not an assistive tool exclusively for disabilities — ensure your Play Console answers and store description reflect hardware shortcut remapping with prominent disclosure).
- **Justification Summary for Reviewers**:
  > *"ARK allows users to remap physical hardware buttons (Volume, Camera, OEM side keys, and Bluetooth remotes) into multi-press shortcuts (Single, Double, Triple, Long Press). Android requires `AccessibilityService` (`flagRequestFilterKeyEvents` and `onKeyEvent`) to intercept global hardware key events, and `flagRetrieveInteractiveWindows` solely to pause remapping when a user-excluded app (e.g., Camera) is in the foreground. ARK has no internet permission and collects, stores externally, or transmits zero personal or screen data."*
- **Demo Video (Required by Google Play Accessibility Review)**:  
  Record a short unlisted YouTube screen-recording (15–30 seconds) showing:
  1. Launching ARK → tapping the **Accessibility Service** card → the **Accessibility Service Disclosure** dialog appearing first.
  2. Tapping **Agree & Continue** → enabling ARK in Android Accessibility Settings.
  3. Recording a hardware button (e.g., Volume Up) → assigning an action (e.g., Toggle Flashlight) → pressing the button to demonstrate it working.

### B. `QUERY_ALL_PACKAGES` Declaration
- **Core Purpose**: *App discovery / launcher & automation exclusion management*
- **Justification**:
  > *"Used strictly on-device when the user chooses the 'Open Installed App' action or adds apps to per-key 'App Exceptions' (to pause key remapping inside chosen apps). App lists never leave the device."*

### C. Privacy Policy URL
- Host [PRIVACY_POLICY.md](PRIVACY_POLICY.md) on GitHub Pages (or raw GitHub / repo docs page) and paste that public HTTPS URL into **Play Console → App content → Privacy policy**.

---

## 5. Recommended Release Track Flow

1. Upload `ark_app-release.aab` to **Internal testing** or **Closed testing** first so you can install from Google Play on your own phone without Play Protect sideloading blocks.
2. Complete all **App content** forms (Privacy Policy, Data Safety, Ads = No, Accessibility API + YouTube demo video, `QUERY_ALL_PACKAGES`, Target audience = 13+ / General).
3. Promote to **Production** once review approves.
