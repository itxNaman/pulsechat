# Release build and APK

## Debug APK
```bash
./gradlew :app:assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

## Signing key (once)
```bash
keytool -genkeypair -v -keystore studora-release.jks -alias studora -keyalg RSA -keysize 2048 -validity 10000
```
Keep the keystore and passwords outside the repo (`*.jks` and `keystore.properties` are git-ignored; back them up).

Create `keystore.properties` at the project root:
```
storeFile=/absolute/path/studora-release.jks
storePassword=...
keyAlias=studora
keyPassword=...
```
Then add a `signingConfigs.release` block in `app/build.gradle.kts` that reads it and assign it to the
`release` build type. (Not wired by default so no unsigned secret handling is committed.)

## Release APK / AAB
```bash
./gradlew :app:assembleRelease   # app/build/outputs/apk/release/
./gradlew :app:bundleRelease     # app/build/outputs/bundle/release/app-release.aab  (upload this to Play)
```
Release builds use R8 minification and resource shrinking (`app/proguard-rules.pro`) and Play Integrity
for App Check. Register your **release** SHA-1/SHA-256 (and the Play App Signing certificate) in the Firebase
console, and enable Play Integrity in App Check before shipping.

## Checklist before publishing
- Real privacy policy and terms URLs (the sign-up checkbox refers to them).
- App Check enforcement on for Firestore, Storage and Functions.
- Firestore rules and indexes deployed; rules tests green.
- Crashlytics mapping file uploads automatically with the Gradle plugin; confirm in the console.
- Complete Play Console data-safety and (for minors' use) family/teen policy declarations.
- Replace the placeholders in `docs/PRIVACY_POLICY.md` and the in-app `LegalText` ([your support email here]); have the text reviewed by a lawyer (India DPDP Act and, if relevant, GDPR/COPPA: minors' data and verifiable parental consent).
- Run all manual checklists in `docs/TESTING.md` on two real devices (Android 8, 13 and 14 if possible) before release.
- Confirm the account-deletion flow end to end in the console (no `users/{uid}`, no Auth user, no Storage objects under `avatars/{uid}` and `chats/*`).
- Set Google Cloud billing budget alerts and review the `reports` collection regularly (there is no admin UI).
- Build the release with R8: `./gradlew :app:assembleRelease` (or `bundleRelease`); smoke-test sign-in, a session, chat, push and deletion on the minified build, since R8 was never run here.
- Accessibility pass: TalkBack on every screen, font scale 200%, contrast of muted text on the dark surface.
- Known open items are listed in `docs/STATUS.md` (no frequency limits on direct writes, no chat messages in export, no moderation UI).
