# Vex — Screen Recorder

A native Android screen recorder with OBS-like display + audio capture, written in
Kotlin with Jetpack Compose (Material 3). Licensed under the Apache-2.0 License.

## Features

- **Display capture** via `MediaProjection` → `VirtualDisplay` feeding a hardware
  **H.264/AVC `MediaCodec`** encoder.
- **Audio capture** with a custom **PCM mixer**:
  - Microphone (`AudioRecord`).
  - Internal/app audio via `AudioPlaybackCapture` (non-root) with opt-in
    detection and warnings.
  - **Full system/call audio** (downlink + system output) via **ALSA** device
    nodes (`/dev/snd/pcmC*D*c`) through `su` on rooted devices, using runtime
    root detection and a Magisk/su fallback path.
- **MP4 output** via `MediaMuxer` (video + AAC audio), saved to `Movies/Vex`
  through `MediaStore` or a user-selected SAF folder.
- **Foreground `RecordingService`** with a persistent notification and
  **floating overlay window** (`TYPE_APPLICATION_OVERLAY`) providing start,
  pause, resume, stop, and a live timer.
- **Settings**: resolution, FPS, bitrate, mic toggle, audio source, orientation
  lock, floating overlay toggle, and output folder — persisted with **DataStore**.
- **Recording history** with **Room**, including play, share, and delete actions.
- Screen-off **wake-lock** handling while recording.

## Requirements

- Android 10 (API 29)+, targetSdk 34, compileSdk 34.
- Kotlin 2.0, Compose BOM, Material 3.
- Android SDK: `platforms;android-34`, `build-tools;34.0.0`, `platform-tools`.
- A rooted device (Magisk/KernelSU/classic `su`) is only required for the
  "System audio (root)" / ALSA capture sources.

## Building

```bash
./gradlew :app:assembleDebug
# or for a release build
./gradlew :app:assembleRelease
```

## Audio sources

| Source                | Requires | Notes                                             |
|-----------------------|----------|---------------------------------------------------|
| Microphone            | mic perm | `AudioRecord`                                     |
| Internal audio        | capture  | `AudioPlaybackCapture`; apps may opt out          |
| Mic + Internal        | both     | mixed through `PcmMixer`                          |
| System audio (root)   | `su`     | raw PCM from `/dev/snd/pcmC*D*c` (48 kHz stereo)  |
| Mic + System (root)   | `su`     | mic + ALSA mixed                                  |

The optional compiled helper in `tools/alsa_capture.c` can be pushed to
`/data/local/tmp/` and used when `cat` inside `su` cannot reach the device node:

```bash
# NDK:
aarch64-linux-android21-clang -O2 -static -o alsa_capture tools/alsa_capture.c
adb push alsa_capture /data/local/tmp/
adb shell su -c /data/local/tmp/alsa_capture /dev/snd/pcmC0D0c
```

## Project layout

```
app/src/main/java/io/vex/recorder/
├── ui/        Compose UI (Home, Settings, History), theme, navigation
├── record/    RecordingService, ScreenRecorder orchestrator, state
├── encode/    VideoEncoder (H.264), AudioEncoder (AAC), Mp4Muxer
├── audio/     MicSource, PlaybackCaptureSource, AlsaSource, PcmMixer
├── overlay/   FloatingOverlayService (TYPE_APPLICATION_OVERLAY controls)
├── data/      SettingsRepository (DataStore), Room history, output manager
└── root/      RootUtils (root detection, ALSA device discovery)
```

## License

[Apache License 2.0](LICENSE)
