# PulseChat Private Android OTA Update & Automated Release System

## 1. Inspected Project Identity (Preserved Unchanged)

| Property | Value |
| --- | --- |
| Application ID (`applicationId`) | `com.aistudio.pulsechat.kvyq` |
| Source Namespace (`namespace`) | `com.example` |
| Base `versionCode` / `versionName` | `1` / `"1.0"` (CI overrides via `-PappVersionCode` and `-PappVersionName`) |
| Firebase Project ID | `gen-lang-client-0555986509` (Project Number `147008028333`) |
| Firebase Android App ID | `1:147008028333:android:cf4e8156cbdb03a8339024` |
| Named Firestore Database | `ai-studio-android-connectr-e9a6dc18-6a5f-4f42-8961-409b604de1e3` |
| Firebase Storage Bucket | `gen-lang-client-0555986509.firebasestorage.app` |
| Gradle / AGP / Kotlin | Gradle `9.3.1` / AGP `9.1.1` / Kotlin `2.2.10` |
| Bootstrap Release Admin | `itx.naman@gmail.com` |

---

## 2. CRITICAL SIGNING KEY NOTICE (Read Before Publishing)

Android refuses to update an installed APK in-place unless the **new APK is signed with the exact same signing certificate** as the APK currently installed on your neighbors' phones.

### Case A — Updating Existing Phones Installed from AI Studio / Debug Builds
This repository uses `debug.keystore` (`debug.keystore.base64`, alias `androiddebugkey`, SHA-1 `2F:36:F9:CB:65:3C:EC:EB:05:79:06:1C:80:04:71:37:4E:16:30:20`, password `android`) for debug/preview builds. No private production `.jks` keystore file exists in the repository (`my-upload-key.jks` is gitignored and absent).

- If your neighbors' phones currently have the **`debug.keystore`-signed APK** installed and you want OTA updates to upgrade those phones **without uninstalling** (preserving chats & login):
  - Set `ANDROID_KEYSTORE_BASE64` to the contents of `debug.keystore.base64`
  - Set `KEYSTORE_PASSWORD` = `android`
  - Set `KEY_ALIAS` = `androiddebugkey`
  - Set `KEY_PASSWORD` = `android`
  *(Keep `debug.keystore` safe only as a bridge for existing debug installs, or rotate intentionally — see Case B.)*

### Case B — Moving to a Dedicated Private Production Release Keystore (Recommended Long-Term)
If you want a dedicated production release key (strong passphrase, long validity):
1. Generate your keystore **locally** (never commit it to Git):
   ```bash
   keytool -genkeypair -v \
     -keystore my-upload-key.jks \
     -alias upload \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Base64-encode it into GitHub Secrets:
   ```bash
   base64 -w 0 my-upload-key.jks
   ```
3. Note: Phones running an older debug-signed APK cannot upgrade in-place to a new key once; share the first `.jks`-signed APK manually once, and every future OTA update signed by that `.jks` will upgrade in-place cleanly forever.

> **Important:** The repository does **not** invent or substitute a replacement signing key silently. `ApkUpdateManager` also verifies at runtime on the device that the downloaded APK's SHA-256 signing certificate matches the installed app before opening the Android PackageInstaller.

---

## 3. One-Time Setup Steps

### Step A — GitHub Repository Secrets
In your GitHub repository → **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Required | Description |
| --- | --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Yes | Base64-encoded `.jks` / `.keystore` signing file |
| `KEYSTORE_PASSWORD` | Yes | Keystore password |
| `KEY_ALIAS` | Yes | Key alias inside keystore (e.g., `upload` or `androiddebugkey`) |
| `KEY_PASSWORD` | Yes | Key entry password |
| `FIREBASE_PROJECT_ID` | Optional | Defaults to `gen-lang-client-0555986509` |
| `GCP_WORKLOAD_IDENTITY_PROVIDER` | Preferred | Google Cloud WIF provider resource path (`projects/147008028333/locations/global/workloadIdentityPools/.../providers/...`) |
| `GCP_SERVICE_ACCOUNT` | Preferred | Service account email with `Storage Object Admin` + `Cloud Datastore User` roles |
| `FIREBASE_SERVICE_ACCOUNT` | Fallback | JSON key if not using Workload Identity Federation |

*(Recommendation: Prefer `GCP_WORKLOAD_IDENTITY_PROVIDER` + `GCP_SERVICE_ACCOUNT` so zero long-lived JSON keys exist in GitHub.)*

### Step B — Deploy Firebase Storage Rules, Firestore Rules & Cloud Functions
From your local terminal authenticated with Firebase CLI (`firebase login`):

```bash
# 1. Select your Firebase project
firebase use gen-lang-client-0555986509

# 2. Deploy Firestore & Storage security rules
firebase deploy --only firestore:rules,storage

# 3. Install & build Cloud Functions
npm --prefix functions install
npm --prefix functions run build

# 4. Optional: Set GitHub PAT only in Firebase Secret Manager (if you want one-click remote dispatch from Admin Release Control inside the app)
firebase functions:secrets:set GITHUB_DISPATCH_TOKEN

# 5. Deploy Cloud Functions (onReleasePublished + triggerReleaseWorkflow)
firebase deploy --only functions
```

### Step C — Enable Firebase App Check (Play Integrity / reCAPTCHA)
1. In **Firebase Console → App Check**, register `com.aistudio.pulsechat.kvyq`.
2. For debug builds, `AppCheckInitializer` uses `DebugAppCheckProviderFactory` automatically.
3. For non-Play-Store release builds using reCAPTCHA Enterprise:
   - Add `<string name="recaptcha_site_key" translatable="false">YOUR_SITE_KEY</string>` inside `app/src/main/res/values/strings.xml` (or migrate to Play Integrity if distributed via Play App Signing).

### Step D — Configure Admin Coordinates inside PulseChat
1. Sign in as administrator (`itx.naman@gmail.com`).
2. Open **Settings → Admin Release Control**.
3. Enter your **GitHub Owner** and **Repo Name**, then tap **Save Repo Config**.

---

## 4. How to Publish a New Update

### Option 1 — Manual Release from GitHub Actions
1. Sync your updated Android code from Google AI Studio to GitHub.
2. Open **GitHub → Actions → Build & Publish Android Update → Run workflow** (or tap **OPEN RELEASE WORKFLOW** in **Settings → Admin Release Control**).
3. Enter:
   - **version_name** (e.g., `1.2.0`)
   - **release_notes** (what users see in the update dialog)
   - **update_type**: `optional` or `mandatory`
   - **minimum_supported_version_code** (default `1`)
4. GitHub Actions automatically runs tests, bumps `versionCode` strictly monotonically above Firestore's previous `versionCode`, builds & signs the APK, verifies signature/package/version, uploads `releases/app-v<version_name>.apk` to Firebase Storage, updates `app_config/latest_release` + `history/`, and Firebase Cloud Functions immediately sends an FCM notification to outdated phones.

### Option 2 — Git Tag Release
```bash
git tag v1.2.0
git push origin v1.2.0
```
GitHub Actions builds, signs, uploads, publishes to Firestore, notifies users, and creates a GitHub Release with the signed APK attached.

---

## 5. Rollback Procedure
If a release has a regression:
1. Open **Settings → Admin Release Control** on an admin device.
2. Scroll to **Release History & Rollback**.
3. Tap **Activate** next to a previous verified release. Firestore `app_config/latest_release` immediately switches back to that release.

---

## 6. Complete 16-Case Testing Checklist

1. **Same version installed (`installed == latest`)**: No prompt appears on launch; **Settings → Check for Updates** shows `"You are on the latest version"`.
2. **Optional update available (`latest > installed`, `mandatory = false`)**: Dialog opens with `"UPDATE AVAILABLE"`, **LATER** and **UPDATE NOW** buttons; **LATER** dismisses until a newer `versionCode` is published.
3. **Mandatory update available (`mandatory = true` or `installed < minimumSupportedVersionCode`)**: Back press / outside tap blocked; only **UPDATE NOW** is shown.
4. **Notification tap when app is closed / backgrounded**: Tapping `"New Update Available"` opens PulseChat directly to the OTA update dialog.
5. **Duplicate notification suppression**: Writing non-version fields or re-triggering `onReleasePublished` for an already-notified `versionCode` does not re-notify users.
6. **Download progress UI**: Shows live byte count, percentage, progress bar, and estimated size during Storage download.
7. **Cancelled / offline download recovery**: Interrupting network transitions cleanly to a retryable error state without crashing or corrupting cached APKs (`.part` file isolated).
8. **SHA-256 verification**: Corrupted or mismatched APK fails `ApkUpdateManager.verifyDownloadedApk` and deletes the file before installation.
9. **Package ID & monotonic version validation**: CI `aapt2` check and client `ApkUpdateManager` reject mismatched `applicationId` or non-increasing `versionCode`.
10. **Signing certificate verification**: APK signed with an incompatible certificate is rejected before Android's installer launches; matching certificate proceeds to install.
11. **`REQUEST_INSTALL_PACKAGES` permission flow**: On Android 8+, first-time install opens `ACTION_MANAGE_UNKNOWN_APP_SOURCES` with instructions; returning (`ON_RESUME`) automatically resumes verification and opens Android PackageInstaller.
12. **In-place upgrade preserves user data**: Chats, profile, auth session, and preferences remain intact after Android PackageInstaller finishes.
13. **Regular user security isolation**: Signed-in non-admin users cannot see **Admin Release Control**, cannot write `app_config/*`, and cannot list `app_installations`.
14. **Storage download protection**: Unauthenticated requests to `releases/*.apk` are rejected by `storage.rules`; authenticated users download cleanly via Firebase Storage SDK.
15. **Expired/invalid FCM token cleanup**: Stale tokens reported as `registration-token-not-registered` are automatically stripped from `app_installations`.
16. **Admin Release Control & Rollback**: Admin can inspect published version, device count, save GitHub repo config, dispatch workflow (when `GITHUB_DISPATCH_TOKEN` is set), and activate a previous version.

---

## 7. Troubleshooting

- **`"Update signing key does not match the currently installed app"`**: The phone has an APK signed by a different certificate (e.g., `debug.keystore` vs new `.jks`). Align `ANDROID_KEYSTORE_BASE64` with the original key, or do a one-time clean install when transitioning to a new production keystore.
- **No push notification arrives**: Verify Android 13+ notification permission (`POST_NOTIFICATIONS`) is granted in Settings, `functions/` are deployed (`firebase deploy --only functions`), and Cloud Functions logs show no FCM credential errors.
- **Download says unauthorized**: Ensure `storage.rules` is deployed (`firebase deploy --only storage`) and the user is signed in with Firebase Auth.
- **Install screen opens Settings instead of PackageInstaller**: Enable **"Allow from this source"** for PulseChat; returning to the app automatically launches the verified installer.
