# Bluetooth Mic

A free, native Android live microphone monitor. Capture the phone microphone and play it through the phone speaker or a connected Bluetooth audio output.

## Features
- Live microphone monitoring (start/stop)
- Output device selection (available Android audio outputs)
- Mute and output volume
- Adjustable simple echo
- Dark premium interface with green accents

## Build
Open this project in Android Studio (JDK 17, Android SDK 35), let Gradle sync, then select **Build > Build APK(s)**. The debug APK is created at `app/build/outputs/apk/debug/app-debug.apk`.

A GitHub Actions workflow also builds the debug APK on every push and lets you download it from the workflow run's Artifacts section.

## Notes
Bluetooth audio latency depends on the speaker and Android device. For best results, connect the Bluetooth speaker before starting, then choose it in the app. Keep the phone volume low at first to avoid acoustic feedback. This initial version is a foreground-only MVP; keep the app open while using it.
