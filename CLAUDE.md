# MIDI Player

Android app (Kotlin, Jetpack Compose): practise piano with a USB/BLE MIDI keyboard,
Synthesia-style falling notes, and edit the notes in the app. Opens the `.mid` files
made by MIDITranscriptor (C:\Projects\MIDITranscriptor) and saves in the same format.

## Stack
- Kotlin, Jetpack Compose, Gradle (Kotlin DSL) with the wrapper (`gradlew.bat`).
- minSdk 26, compileSdk/targetSdk 36. Package id `com.fewz.midiplayer`: never change it after the
  first install (Android would treat it as a new app).
- MIDI devices: `android.media.midi` (USB + BLE). No MIDI library.
- `midi-core/`: pure Kotlin MIDI file reader/writer, no Android dependency.
- Machine-specific: JDK 21 and the Android SDK are those in `C:\Projects\clean-photo\.tools\`
  (`JAVA_HOME`, `sdk.dir` in `local.properties`, which is gitignored).

## Signing
- Debug APKs (local and CI) are signed with one fixed key, `signing/debug.keystore`
  (gitignored; password `android`, alias `androiddebugkey`), so a new APK installs over the old
  one and the song library on the phone is kept. A different key forces an uninstall.
- CI writes it from the GitHub secret `DEBUG_KEYSTORE_BASE64` (base64 of the file); the build
  fails if the secret is missing.
- Keep a backup of `signing/debug.keystore`: if it is lost, the next install needs an uninstall.
- There is no release key yet.

## Layout
- `app/` Android app (ui/, roll/, midi/, audio/, editor/, practice/, data/)
- `midi-core/` MIDI file format + song model
- `docs/plans/`, `docs/design/`

## Agent workflow
- Plans: `docs/plans/<slug>.md` · Design specs: `docs/design/<slug>.md`

| Area | Owner |
|---|---|
| `docs/design/`, colours/dimensions/theme (`app/src/main/java/**/ui/theme/`), `app/src/main/res/` drawables and icons | designer |
| everything else in `app/`, `midi-core/`, Gradle files, tests | engineer |

- The designer is needed for a new screen or a visual restyle; it delivers a written spec
  (layout, colours, sizes in dp, states, gestures) in `docs/design/`, matching the
  MIDITranscriptor look (dark, right hand green `#5fd39a`, left hand blue `#5eb8ff`).
- Checking a change (from the project folder):
  - `.\gradlew.bat :midi-core:test :app:testDebugUnitTest`
  - `.\gradlew.bat :app:lintDebug`
  - `.\gradlew.bat :app:assembleDebug` (APK: `app\build\outputs\apk\debug\app-debug.apk`)
- Agents cannot verify: a real keyboard over USB/BLE, latency, sound, how touch gestures feel,
  how it looks on the phone. The user tests these on the phone.
- Never without asking the user: changing minSdk/targetSdk, Kotlin/AGP/Compose major versions,
  or the package id; installing on the phone (`adb install`); release signing and keystores;
  deleting anything in `C:\Projects\clean-photo\.tools\`; commit and push.
