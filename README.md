<p align="center">
  <img src="docs/logo.svg" alt="DroidVentoy Logo" width="140" />
</p>

<h1 align="center">DroidVentoy</h1>

<p align="center">
  <strong>Ventoy Multiboot USB Creator &amp; Manager for Android (No Root via USB OTG)</strong><br/>
  A simple interface inspired by <b>Ventoy Desktop</b> with <b>GitHub Releases Auto-Update</b> support<br/>
  Made by <a href="https://zuperdinzzz.vercel.app"><b>zuperdinzzz</b></a>
</p>

---

## Overview

**DroidVentoy** is an Android app (no *root* required) for creating and managing a **Ventoy** multiboot USB drive directly from your phone via **USB On-The-Go (OTG)**. The app talks directly to the flash drive using the **USB Mass Storage (BOT/SCSI)** protocol, sets up **MBR/GPT** partitions, formats **exFAT**, copies large ISO files (**>4 GB**), and configures `ventoy.json` through **VentoyPlugson**.

Official website: [droidventoy.vercel.app](https://droidventoy.vercel.app/)

---

## Main Features

- **Install Ventoy (Ventoy2Disk Desktop style):**
  - Supports **GPT (UEFI + Legacy BIOS)** and **MBR (Legacy)** partition schemes.
  - **Secure Boot Support**, **4K Alignment**, **Partition Label**, and **Preserve Space (MB)** options.
  - A **confirmation dialog** before formatting the flash drive.
- **Update Ventoy (Non-Destructive):**
  - Updates the bootloader and the `VTOYEFI` partition without deleting ISO files already on the flash drive.
- **Clear Ventoy:**
  - Removes the Ventoy partitions and restores the flash drive to a single normal exFAT partition.
- **ISO Manager (`ISO` tab):**
  - Lists files on the `Ventoy` partition, copies `.iso` / `.wim` / `.img` / `.vhd(x)` files larger than **4 GB** directly from your phone, deletes files, and verifies ISO **SHA-256** checksums.
- **VentoyPlugson Mobile (`Plugson` tab):**
  - Visual `ventoy.json` settings without manual editing: **Windows 11 Bypass (TPM/RAM/Microsoft account)**, **TreeView Mode**, and **Menu Timeout**.
- **About & Auto-Update:**
  - Project info and links to the developer's GitHub & bio link ([zuperdinzzz.vercel.app](https://zuperdinzzz.vercel.app)) under the **ⓘ** icon, plus **automatic update checks & installation** straight from **GitHub Releases**.

---

## Installation

1. Open the **[latest DroidVentoy Releases page](https://github.com/zuperdinzzz/DroidVentoy/releases/latest)** from your Android phone's browser (Android **8.0+**).
2. Download the APK file (`DroidVentoy-debug.apk` or `DroidVentoy-release.apk`).
3. Tap the downloaded APK to install it (if an *"Unknown sources"* warning appears, allow installs for your browser/file manager).
4. **Auto-Update:** When a new version is released on GitHub, the app shows an **Update** banner on the home screen (or check manually via **ⓘ → Check for Updates Now**).

---

## How to Use

### 1. Connect the Flash Drive via USB OTG
1. Make sure your phone supports **USB OTG** (on some Xiaomi/OPPO/vivo phones, enable the *OTG Connection* option in Settings if needed).
2. Plug the flash drive into your phone with an OTG cable/adapter, then open **DroidVentoy**.
3. When the USB device permission pop-up appears, tap **OK / Allow**.

### 2. Install or Update Ventoy (`Ventoy` tab)
1. Make sure the flash drive's name and capacity are shown in the card at the top.
2. Choose the **GPT** partition scheme (recommended for modern UEFI + BIOS PCs/laptops) or **MBR** (for older PCs/laptops), and enable **Secure Boot Support** if needed.
3. *(Optional)* Tap **Advanced Options** to set *4K Alignment*, *Partition Label*, or *Preserve Space (MB)*.
4. Tap **Install** and confirm to format and install Ventoy on the flash drive.
5. If Ventoy is already installed and you only want to update it without deleting your ISOs, just tap **Update**.
6. To remove Ventoy and restore the flash drive to a normal format, tap **Clear Ventoy**.

### 3. Adding ISO Files (`ISO` tab)
1. Open the **ISO** tab and tap **Add ISO**.
2. Pick an `.iso` file (Windows, Linux, Rescue Disk, etc.) from your phone's internal storage — files larger than **4 GB**, such as a Windows 11 ISO, are supported directly.
3. Wait for the progress bar to reach 100%. You can also tap **Check SHA-256** to make sure the ISO file is not corrupted before copying.

### 4. Extra Boot Options (`Plugson` tab)
1. Open the **Plugson** tab.
2. Enable **Windows 11 Bypass** to skip the TPM/RAM/Microsoft account checks during Windows 11 installation, and set **TreeView Mode** and **Menu Timeout**.
3. Tap **Save to USB** to write the configuration to `ventoy.json`.

### 5. Booting on a PC / Laptop
1. Safely unplug the flash drive from your phone and plug it into the PC or laptop.
2. Turn on the PC/laptop and open the **Boot Menu** (`F12`, `F8`, `Esc`, or `Del`, depending on the device brand).
3. Select the **Ventoy** flash drive → pick the ISO file you want to run.

---

## Warning
- **Install** and **Clear Ventoy** format the flash drive and **erase all data** on it. Back up important data first.
- **Update** only updates the Ventoy bootloader and keeps all your ISO files.

---

## License

DroidVentoy is free and open-source software licensed under the [GNU General Public License v3.0](LICENSE).

---

## Developer
- GitHub: [zuperdinzzz/DroidVentoy](https://github.com/zuperdinzzz/DroidVentoy)
- Website: [https://droidventoy.vercel.app](https://droidventoy.vercel.app)
- Bio Link: [https://zuperdinzzz.vercel.app](https://zuperdinzzz.vercel.app)
