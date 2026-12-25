cd ~/Projects/DroidVentoy

cat > README.md <<'EOF'
# DroidVentoy

**DroidVentoy** is an experimental Android application inspired by Ventoy.
The project explores USB mass-storage inspection and the foundations of
a future Android-based multiboot USB tool.

> **Status: Experimental prototype**
>
> The current version is read-only. It does not install Ventoy or create
> bootable multiboot USB drives.

## Features

- USB device discovery using Android USB Host API.
- USB device permission handling.
- Read-only SCSI communication over USB Bulk-Only Transport (BOT).
- SCSI INQUIRY.
- TEST UNIT READY.
- READ CAPACITY (10).
- REQUEST SENSE for SCSI command errors.
- ISO file selection through Android document picker.
- SHA-256 hashing for selected ISO files.
- Rust native core integrated through JNI.

## Technology

- Kotlin
- Jetpack Compose
- Material 3
- Android USB Host API
- Rust
- JNI
- Gradle

## Current Limitations

The following features are not implemented:

- Writing ISO files to USB drives.
- Disk partitioning or formatting.
- Erasing or modifying USB storage.
- Installing the Ventoy bootloader.
- Creating a bootable multiboot USB drive.
- Booting ISO files from Android.

The USB storage inspection functionality is designed to be read-only.

## Requirements

- Linux, macOS, or Windows development environment.
- JDK 17.
- Android SDK.
- Android NDK.
- Rust toolchain with Android targets.
- Android device with USB Host / OTG support for hardware testing.

## Build

Set Java 17:

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
