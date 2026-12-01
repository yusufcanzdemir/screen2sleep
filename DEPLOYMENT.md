# Deployment

Screen2Sleep is deployed **on the device**, not on a server. Both models are trained in Python, exported as small JSON files, packed into the Android app and evaluated by a plain-Kotlin runtime on the phone. The deployed artifact is a **signed APK**, published as a GitHub Release. This file covers how to build, release, install and update it.

## 1. Pipeline

```
 Python (ml/)                         Android build (android/)                  Phone
 ────────────                         ────────────────────────                  ─────
 train Model A on LSApp   ─┐
                           ├─► params/model_a.json ─┐
 fit Model B on GLOBEM    ─┘   params/model_b.json ─┼─► copied into APK assets ─► :core runtime predicts
 (aggregates only)              parity/*.json ──────┘    at every build            on the phone, offline
                                    │
                                    └─► Kotlin parity tests must reproduce every case,
                                        or the build fails
```

| Step | Where | Command |
|---|---|---|
| Train + export Model A | repo root | `python -m ml.export.model_a` |
| Export Model B (credentialed machine only) | repo root | `python -m ml.export.model_b` |
| Python tests | repo root | `python -m pytest ml/tests` |
| Kotlin tests, incl. Python–Kotlin parity | `android/` | `./gradlew test` |
| Build the signed APK | `android/` | `./gradlew :app:assembleRelease` |
| Publish | GitHub | push a tag `v*` (Section 3) |

There is no runtime download: the models change only through a new app build, and the app has no `INTERNET` permission.

## 2. Build and sign

Requirements: JDK 17+ and the Android SDK (Android Studio installs both). Release builds are shrunk with R8.

Signing reads `android/keystore.properties`, which is never committed:

```properties
storeFile=release.jks
storePassword=…
keyAlias=screen2sleep
keyPassword=…
```

Without that file, `assembleRelease` still succeeds but the APK is unsigned (Android refuses to install it); `assembleDebug` always gives an installable debug APK.

Outputs:
- `android/app/build/outputs/apk/release/app-release.apk`: the APK to distribute
- `android/app/build/outputs/mapping/release/mapping.txt`: keep with each release to read crash stack traces

## 3. Continuous integration and release

[.github/workflows/android.yml](.github/workflows/android.yml) runs on GitHub Actions:

| Trigger | What happens |
|---|---|
| push to `main`, pull request | Python tests → Kotlin tests → debug and release APKs uploaded as the run's artifact `screen2sleep-apk` |
| tag `v*` (e.g. `v0.1.0`) | the same, then the signed APK is published as a GitHub Release `screen2sleep-v0.1.0.apk` |

For CI to sign, the repository needs four secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | `base64 -w0 release.jks` |
| `KEYSTORE_PASSWORD` | store password |
| `KEY_ALIAS` | `screen2sleep` |
| `KEY_PASSWORD` | key password |

Without the secrets CI still tests and builds, but makes no Release; a Release can then be created by hand (Releases → Draft a new release) with a locally signed APK attached.

To publish a release, use the app's `versionName` from `android/app/build.gradle.kts` as the tag:

```bash
git tag v0.1.0
git push origin v0.1.0
```

## 4. Install on a phone

1. On an Android 9+ phone, open the latest GitHub Release and download the APK.
2. Open it and allow "install unknown apps" for the browser or file manager when asked.
3. Follow the in-app onboarding: usage access (required), notifications, and optionally Health Connect for watch sleep.

From a computer with USB debugging on: `adb install screen2sleep-v0.1.0.apk`.

All later APKs must be signed with the same key, or Android will not install them over the existing app. Keep `release.jks` and `keystore.properties` backed up together.

## 5. Updating a model

1. Retrain and export: `python -m ml.export.model_a` (or `model_b`). This rewrites `params/*.json` and `parity/*.json`.
2. `./gradlew test`: the Kotlin runtime must still reproduce every parity case; the loaders reject a file with an unknown schema version, model type or missing coefficient.
3. Raise `versionCode` / `versionName` in `android/app/build.gradle.kts`, commit, and tag a new release. Installed apps update in place and keep each person's data and personal model state.
