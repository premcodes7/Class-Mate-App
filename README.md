# ClassMate — Teacher & Classroom Management System

Offline-first Android app built with Kotlin, Jetpack Compose, Material 3, and Room.

## Requirements
- **JDK 17**
- **Android SDK 35** (minSdk 26 / Android 8.0+)
- **Gradle 8.11.1**

## Build & Test
Generate a Gradle wrapper with an installed Gradle 8.11.1 (or open in Android Studio):

```sh
gradle wrapper --gradle-version 8.11.1  # only if the wrapper is missing
./gradlew :app:assembleDebug
./gradlew :app:installDebug            # with a device or emulator connected
./gradlew :app:connectedDebugAndroidTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
Commit the generated Room schema under `app/schemas/` before making database changes.
