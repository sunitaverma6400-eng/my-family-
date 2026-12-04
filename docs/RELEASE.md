# Signed release builds (M20)

The debug APK (every push) is signed with a **fixed debug key that is committed on purpose**, so each build installs over the last one. A real release uses a **different, private key that must never be in the repo**.

## Important before you ever install a release APK
Android refuses to update an app signed with a different key. Installing the release build over a debug install means **uninstalling the debug one first, which erases the app's data** (memory, rules, settings). So:
1. In the app: 📚 याददाश्त > एन्क्रिप्टेड बैकअप बनाइए and keep the file (and its password) outside the app.
2. Uninstall the debug app, install the release APK, restore the backup.
From then on, only release builds update release builds. Keep using the debug workflow for testing only on a second install if you want both.

## One-time setup
1. Make a key (on a PC, or in Termux: `pkg install openjdk-17`):
   `keytool -genkeypair -v -keystore release.jks -alias stark -keyalg RSA -keysize 4096 -validity 10000`
   Choose strong passwords. **Back up release.jks somewhere safe (not the repo). If you lose it you can never update the app.**
2. `base64 -w0 release.jks > release.b64` (Termux: `base64 -w0`), copy the one long line.
3. GitHub repo > Settings > Secrets and variables > Actions > New repository secret, four of them:
   `RELEASE_KEYSTORE_BASE64` (that line), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` (stark), `RELEASE_KEY_PASSWORD`.
4. Delete release.b64 from the phone/PC. Never paste these into chat or commit them.

## Build
Actions > "Build signed release APK" > Run workflow (or push a tag `v1.11.0`). The job refuses to run if a secret is missing, signs, then **checks the certificate is not the debug one**, and deletes the decoded key at the end. Download from the run's Artifacts (or the tag's Release).

## Rollback plan
Keep the previous release APK and the `pre-mXXa` git tags. A newer release cannot be downgraded in place: uninstall, install the older signed APK, restore the encrypted backup.

## What is NOT in this setup
No Play Store upload, no minification/obfuscation (R8 is off, as before), no automatic dependency or secret scanning beyond GitHub's own. Add those before any public release.
