# MAREC Recorder (Android)

On-device capture app for the **mobile-agent** record-and-replay pipeline.

A headless `AccessibilityService` records every user interaction — tap,
long-press, text entry, scroll, and BACK/ENTER — using the exact node the OS
reports (resource-id, text, content-desc, class, bounds). Each interaction is
emitted as one JSON line to logcat (tag `MAREC`) and to a backup file, where a
PC-side collector turns it into a replayable step list.

## Build

CI builds the APK on every push to `main` and attaches it to a GitHub Release
(see `.github/workflows/build.yml`). Grab the latest APK from the
[Releases](../../releases) page, or download the `marec-recorder-apk` artifact
from the Actions run.

Locally (needs JDK 17 + Android SDK):

```bash
gradle wrapper --gradle-version 8.7   # first time only
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

## Install & enable

```bash
adb install -r marec-recorder-*.apk

# enable the accessibility service (no root required)
adb shell settings put secure enabled_accessibility_services \
    com.iappsecure.marec/com.iappsecure.marec.RecorderService
adb shell settings put secure accessibility_enabled 1
```

## Control over ADB

```bash
adb shell am broadcast -a com.iappsecure.marec.RECORD_START
adb shell am broadcast -a com.iappsecure.marec.RECORD_STOP
adb shell am broadcast -a com.iappsecure.marec.RECORD_MARK --es label "logged in"
```

Raw events stream to logcat:

```bash
adb logcat -s MAREC:I
```

A backup JSONL is written to
`/sdcard/Android/data/com.iappsecure.marec/files/recording.jsonl`.

> The PC-side collector (`recorder.py`, `mapping.py`) that consumes this stream
> lives in the parent `mobile-agent-recorder` project and is intentionally not
> part of this repo.
