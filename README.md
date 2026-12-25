# DroidVentoy

<p align="center">
  <strong>Android USB Multiboot — Experimental Project</strong>
</p>

<p align="center">
  An experimental Android application inspired by Ventoy,
  exploring USB mass-storage inspection and future multiboot capabilities.
</p>

---

## Project Status

**Current version: 0.1.0 — Experimental Prototype**

DroidVentoy is an experimental Android project designed to explore the
possibility of managing multiboot USB storage directly from an Android
device without requiring root access.

The current implementation focuses on USB device discovery, read-only
SCSI communication, ISO file selection, and SHA-256 verification.

**Important:** DroidVentoy is NOT yet a working Ventoy installer.
It cannot currently create bootable multiboot USB drives.

---

## Features

### Implemented

- Android USB Host device discovery.
- USB device permission handling.
- USB Mass Storage Bulk-Only Transport (BOT).
- SCSI INQUIRY.
- SCSI TEST UNIT READY.
- SCSI READ CAPACITY (10).
- SCSI REQUEST SENSE on command failure.
- Command Block Wrapper (CBW) handling.
- Command Status Wrapper (CSW) validation.
- USB storage capacity inspection.
- ISO file selection using Android Storage Access Framework.
- SHA-256 ISO file hashing.
- Rust native core integration through JNI.
- Jetpack Compose user interface.

### Not Implemented

- Writing ISO files to USB drives.
- USB partition creation or modification.
- USB formatting or erasing.
- Ventoy bootloader installation.
- Ventoy-compatible partition layout.
- Bootable multiboot USB creation.
- Booting ISO files directly from Android.

USB storage inspection is currently read-only.

---

## Screenshots

### Home Screen

<p align="center">
  <img src="docs/screenshots/home.png"
       alt="DroidVentoy Home Screen"
       width="320">
</p>

<p align="center">
  <em>DroidVentoy running on Android.</em>
</p>

---

## Technology Stack

| Technology | Purpose |
|---|---|
| Kotlin | Android application logic |
| Jetpack Compose | User interface |
| Material 3 | UI components |
| Android USB Host API | USB device communication |
| USB Mass Storage BOT | USB storage transport |
| SCSI | Storage device commands |
| Rust | Native core |
| JNI | Kotlin and Rust integration |
| Gradle | Android build system |

---

## Project Architecture

DroidVentoy combines an Android application written in Kotlin with
a Rust native library.

### Android Layer

Responsible for:

- Application interface.
- USB device discovery.
- USB permission management.
- ISO document selection.
- SHA-256 calculation.
- USB mass-storage communication.

### Rust Layer

Provides the native core through JNI.

The current Rust implementation is a safe experimental scaffold
and does not perform USB disk installation or modification.

---

## Project Structure

```text
DroidVentoy/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       └── main/
│           ├── AndroidManifest.xml
│           ├── java/
│           │   └── dev/
│           │       └── droidventoy/
│           │           ├── MainActivity.kt
│           │           └── UsbMassStorageReader.kt
│           └── jniLibs/
│               ├── arm64-v8a/
│               ├── armeabi-v7a/
│               └── x86_64/
├── backup/
├── docs/
│   └── VENTOY_INTEGRATION.md
├── gradle/
│   └── wrapper/
├── rust-core/
│   ├── Cargo.toml
│   ├── Cargo.lock
│   └── src/
│       └── lib.rs
├── scripts/
│   └── build-android.sh
├── .gitignore
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
├── gradlew
├── gradlew.bat
└── README.md
```

---

## Requirements

Development environment:

- Linux, Windows, or macOS.
- JDK 17.
- Android SDK.
- Android NDK.
- Rust stable toolchain.
- cargo-ndk.
- Gradle wrapper 8.9.

Hardware testing:

- Android device with USB Host / OTG support.
- USB-C OTG adapter or compatible connection.
- USB flash drive or compatible USB storage device.

---

## Build Instructions

### 1. Clone Repository

```bash
git clone https://github.com/zuperdinzzz/DroidVentoy.git
cd DroidVentoy
```

### 2. Configure Java 17

On Linux:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"

java -version
```

### 3. Build Android APK

```bash
./gradlew --no-daemon \
  -Dorg.gradle.java.home="$JAVA_HOME" \
  assembleDebug
```

### 4. Locate APK

After a successful build:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### 5. Install Using ADB

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Tested Environment

The following environment has been used during development:

| Component | Environment |
|---|---|
| Operating System | Linux Mint |
| Android Device | Xiaomi 14T |
| Android Connection | USB-C OTG |
| USB Storage | SanDisk USB flash drive |
| Java | OpenJDK 17 |
| Gradle | 8.9 |
| Android Compile SDK | 35 |
| Rust | Android-compatible native targets |

Testing results do not guarantee compatibility with all Android devices
or USB storage controllers.

---

## Safety & Limitations

DroidVentoy is currently a read-only experimental prototype.

It does not currently install Ventoy or modify USB storage.

The project is not a replacement for the official Ventoy application
or installer.

Always back up important data before experimenting with USB storage.

Never assume that a USB device can safely be modified until future
write and installation features have been independently implemented
and tested.

---

## Roadmap

### Phase 1 — Android Foundation

- [x] Create Android application.
- [x] Integrate Kotlin and Jetpack Compose.
- [x] Integrate Rust through JNI.
- [x] Implement ISO file selection.
- [x] Implement SHA-256 verification.

### Phase 2 — USB Storage Inspection

- [x] USB device discovery.
- [x] USB permission handling.
- [x] SCSI INQUIRY.
- [x] TEST UNIT READY.
- [x] READ CAPACITY (10).
- [x] REQUEST SENSE handling.
- [ ] Improve USB controller compatibility.
- [ ] Expand storage diagnostics.
- [ ] Improve error recovery.

### Phase 3 — Ventoy Compatibility Research

- [ ] Study upstream Ventoy architecture.
- [ ] Review upstream licensing and integration requirements.
- [ ] Research Android USB storage access limitations.
- [ ] Design a safe installation architecture.

### Phase 4 — Future Multiboot Development

- [ ] Implement a reviewed storage-write architecture.
- [ ] Implement partition management.
- [ ] Investigate bootloader integration.
- [ ] Test on disposable USB drives.
- [ ] Validate UEFI and legacy BIOS compatibility.

Future roadmap items are research and development goals, not existing
capabilities.

---

## Contributing

Contributions, bug reports, suggestions, and hardware testing feedback
are welcome.

Before submitting changes:

1. Describe the issue or proposed improvement.
2. Include relevant device and Android information.
3. Provide build or test results where possible.
4. Avoid testing experimental disk-writing code on drives containing
   important data.

---

## Disclaimer

DroidVentoy is an independent experimental project inspired by the
concept of multiboot USB tools.

It is not affiliated with, endorsed by, or an official product of
the Ventoy project.

Ventoy and related names belong to their respective owners.

---

## License

No license has been declared for DroidVentoy yet.

Until a license is added, all rights are reserved by the copyright
holder. Do not assume that this project may be redistributed,
modified, or used under an open-source license.
