# Speech Recognition Error 13 (`LANGUAGE_PACK_ERROR`) & Model Download `BAL_BLOCK` Analysis

## 1. Symptoms

1. **Speech Recognition Failure:**
   ```text
   SodaLPDirGenerator: Returning no LP, as MDD has not downloaded this pack yet.
   SodaSpeechRecognizer: Failed to get language pack of required locale: error 13
   RecognitionServiceImpl: Speech recognition error type LANGUAGE_PACK_ERROR with error code 13
   ```
   Error code `13` maps to `SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE`.

2. **`SpeechRecognizer.triggerModelDownload()` Silently Failing:**
   `ModelDownloadListener` callbacks (`onScheduled`, `onProgress`, `onSuccess`, `onError`) are never invoked, and `logcat` shows:
   ```text
   E ActivityTaskManager: Background activity launch blocked! goo.gle/android-bal [
     callingPackage: com.google.android.tts; callingPackageTargetSdk: 36; callingUid: 10062;
     callingUidHasVisibleActivity: false; callingUidProcState: BOUND_FOREGROUND_SERVICE;
     intent: Intent { act=com.google.recognition.action.DOWNLOAD_LANGUAGE flg=0x10000000 xflg=0x4
       cmp=com.google.android.tts/com.google.android.libraries.speech.modelmanager.languagepack.legacy.DownloadActivity (has extras) };
     resultIfPiSenderAllowsBal: BAL_BLOCK
   ]
   I ActivityTaskManager: START u0 {act=com.google.recognition.action.DOWNLOAD_LANGUAGE ...} from uid 10062 (BAL_BLOCK) result code=102
   ```

---

## 2. Environment

- **Device Type:** Android TV / Google TV (`sdk=36`)
- **Default `RecognitionService`:** `com.google.android.tts/com.google.android.apps.speech.tts.googletts.service.GoogleTTSRecognitionService`
- **`com.google.android.tts` Version:** `googletts.google-speech-apk_20261026.00_p0-tv.1007071969` (`targetSdk=36`)
- **System APK Location:** `/product/app/GoogleTTS`
- **Note on `createOnDeviceSpeechRecognizer()`:** Not usable on this Android TV configuration (no separate Android System Intelligence on-device service configured); offline recognition is routed through `SpeechRecognizer.createSpeechRecognizer(context)` + `RecognizerIntent.EXTRA_PREFER_OFFLINE = true`.

---

## 3. Root Cause Analysis

### 3.1 Why `LANGUAGE_PACK_ERROR` (Code 13) Happens
Passing `RecognizerIntent.EXTRA_PREFER_OFFLINE = true` forces `GoogleTTSRecognitionService` (`com.google.android.tts`) to use its offline on-device engine (`SodaSpeechRecognizer`).

From `ModelManagerImpl` logs:
- The target locales (`ko-KR_v3061`, `en-US_v3072`, etc.) are **supported** for download (`supportedOnDeviceLanguages`).
- However, **zero** offline language packs are installed (`ModelManager has installed: []`, `pending download for: []`).
- Without an installed SODA language pack, `SodaSpeechRecognizer` immediately aborts with error `13` (`ERROR_LANGUAGE_UNAVAILABLE`).

### 3.2 Why `triggerModelDownload()` Is Blocked by `BAL_BLOCK`
There were two issues — an app lifecycle timing issue and an underlying ROM/platform privilege issue:

1. **App-side lifecycle timing (`onCreate()`):**
   Calling `triggerModelDownloads()` in `onCreate()` right after `requestPermissions(...)` ran while `GrantPermissionsActivity` covered `MainActivity` (`isVisible=false`).
2. **Underlying ROM / Platform Privilege Issue (`/product/app/GoogleTTS` + CVE-2023-21342):**
   Even when `MainActivity` is visible and focused, `triggerModelDownload()` still fails with `BAL_BLOCK`:
   - `SpeechRecognizer` binds to `com.google.android.tts` through `system_server`'s `RemoteSpeechRecognitionService`, which **does not** pass `BIND_ALLOW_BACKGROUND_ACTIVITY_STARTS` (removed in Android 14+ per **CVE-2023-21342**). Therefore, `com.google.android.tts` (`uid 10062`) does not inherit `MainActivity`'s foreground activity-launch privilege.
   - Inside `onTriggerModelDownload()`, `com.google.android.tts` attempts to start `legacy.DownloadActivity` (`com.google.recognition.action.DOWNLOAD_LANGUAGE`) from its background `Service` (`isPendingIntent: false`), expecting to hold `android.permission.START_ACTIVITIES_FROM_BACKGROUND`.
   - Inspecting `adb shell dumpsys package com.google.android.tts` reveals:
     - `codePath=/product/app/GoogleTTS` (installed in `/product/app/` rather than `/product/priv-app/`).
     - `android.permission.START_ACTIVITIES_FROM_BACKGROUND` is listed under `requested permissions:`, **but is absent from `install permissions:`** because non-`priv-app` packages cannot be granted privileged permissions.
   - Consequently, `ActivityTaskManager` blocks `uid 10062` with `BAL_BLOCK` (`result code=102`) every time, and `ModelDownloadListener` is never called.

### 3.3 Secondary Issues Observed in Logcat
- **`EXTRA_AUDIO_SOURCE` Type Mismatch:** Passing `MediaRecorder.AudioSource.MIC` (`Integer`) to `RecognizerIntent.EXTRA_AUDIO_SOURCE` caused `ClassCastException: java.lang.Integer cannot be cast to android.os.Parcelable` because API 33+ expects a `ParcelFileDescriptor`. Removing it uses the default microphone cleanly.
- **Duplicate `RecognitionSupportCallback` Invocations:** A single `checkRecognitionSupport()` call on `GoogleTTSRecognitionService` emits `onError(14)` followed by two `onSupportResult()` callbacks.
- **Session Teardown Overlap:** Immediately calling `startListening()` on the same frame after `onError(13)` can race with `GoogleTTSRecognitionService` closing the microphone (`onError(11)`), which is avoided with a short (`250ms`) delay and recreating the `SpeechRecognizer`.

---

## 4. Solutions & Workarounds

### 4.1 App-Level Fixes (Applied in `src/com/peyo/mictest/MainActivity.kt`)
1. **Deferred Model Check (`onWindowFocusChanged`):** Waits until `RECORD_AUDIO` is granted and `MainActivity` has window focus before calling `checkRecognitionSupport()`, deduplicating callback results.
2. **Foreground Fallback UI for `BAL_BLOCK`:** Calls `recognizer.triggerModelDownload(...)` first. If no `ModelDownloadListener` callback arrives within `1500ms` (indicating `com.google.android.tts` hit `BAL_BLOCK`), `MainActivity` directly starts Google Speech Services' exported language-pack manager activity (`AddLanguagesActivity` / `SettingsActivity`) from the foreground (`BAL_ALLOW_VISIBLE_WINDOW`), bypassing `BAL_BLOCK` so the user can install the offline pack on screen.
3. **Offline-First Recognition with Online Fallback:** Starts listening with `EXTRA_PREFER_OFFLINE = true`. If `ERROR_LANGUAGE_UNAVAILABLE` (`13`) is returned, waits `250ms`, recreates the `SpeechRecognizer`, and retries online (`preferOffline = false`).

### 4.2 Manual / ADB Installation on Android TV
Android TV's Leanback Settings (`com.android.tv.settings`) does not expose an "Offline speech recognition" menu entry, but `com.google.android.tts` exports its language pack manager without permission restrictions:

```bash
adb shell am start \
  -a com.google.android.libraries.speech.modelmanager.languagepack.settings.AddLanguagesActivity \
  -p com.google.android.tts
```
*(Or use `...languagepack.settings.SettingsActivity` to view/manage installed packs and auto-update network preferences.)*

### 4.3 Firmware / ROM Fix (For Platform Builders)
To allow `SpeechRecognizer.triggerModelDownload()` to launch `DownloadActivity` natively without hitting `BAL_BLOCK`:
1. Move `GoogleTTS` from `/product/app/GoogleTTS` to **`/product/priv-app/GoogleTTS`**.
2. Add a privapp permission allowlist entry (e.g. `/product/etc/permissions/privapp-permissions-google-product.xml`):
   ```xml
   <privapp-permissions package="com.google.android.tts">
       <permission name="android.permission.START_ACTIVITIES_FROM_BACKGROUND"/>
       <permission name="android.permission.UPDATE_APP_OPS_STATS"/>
   </privapp-permissions>
   ```
