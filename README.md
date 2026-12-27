<p align="center">
  <img src="docs/logo.svg" alt="DroidVentoy Logo" width="140" />
</p>

<h1 align="center">DroidVentoy</h1>

<p align="center">
  <strong>Ventoy Multiboot USB Creator &amp; Manager untuk Android (Tanpa Root via USB OTG)</strong><br/>
  Dibangun dengan <b>Kotlin + Jetpack Compose (Material 3)</b> dan <b>Rust Native Core (JNI)</b>
</p>

---

## Ringkasan

**DroidVentoy v1.0.0** membawa kemampuan **Ventoy Desktop (`Ventoy2Disk` + `VentoyPlugson`)** ke perangkat Android secara native melalui **USB On-The-Go (OTG)** tanpa akses *root*. Aplikasi berkomunikasi langsung dengan flashdisk memakai protokol **USB Mass Storage Bulk-Only Transport (BOT) / SCSI**, mengatur partisi MBR/GPT, memformat **exFAT** di *userspace* lewat Rust, serta menyalin file ISO berukuran besar (**>4 GB**) secara *streaming* hemat RAM.

---

## Fitur Utama (Setara Ventoy Desktop)

### 1. Install, Update & Clear Ventoy
- **Install Ventoy:**
  - Mendukung skema partisi **GPT (UEFI + Legacy BIOS)** maupun **MBR (Legacy)**.
  - Opsi **4K Alignment**, **Secure Boot Support**, **Label Partisi Kustom**, dan **Preserve Space (`-r` MB)** di akhir disk.
  - Menggunakan payload resmi Ventoy (`boot.img`, `core.img`, `ventoy.disk.img` / `VTOYEFI` 32 MB) serta memformat Partisi 1 ke **exFAT**.
  - Dilengkapi **dialog konfirmasi 2 langkah** sebelum memformat USB.
- **Update Ventoy (Non-Destruktif):**
  - Memperbarui sektor bootloader (`boot.img`, `core.img`) dan partisi `VTOYEFI` tanpa menghapus file ISO yang sudah ada di Partisi 1.
- **Clear Ventoy:**
  - Menghapus struktur multiboot Ventoy dan mengembalikan flashdisk ke satu partisi exFAT standar.

### 2. ISO & File Manager (Tanpa Root)
- Menampilkan daftar file di partisi `Ventoy` langsung dari USB OTG.
- Menyalin file `.iso`, `.wim`, `.img`, `.vhd(x)`, atau `.efi` dari penyimpanan HP ke USB dengan **progress bar real-time** dan mendukung ukuran **>4 GB** (seperti ISO Windows 11).
- Menghapus file langsung dari partisi exFAT USB.

### 3. VentoyPlugson Mobile (`ventoy.json`)
- Pengaturan visual tanpa menulis JSON manual:
  - **Bypass Windows 11** (`VTOY_WIN11_BYPASS_CHECK` & `VTOY_WIN11_BYPASS_NRO` untuk TPM/RAM/Akun Microsoft).
  - **Mode Tampilan** (`List` / `TreeView`).
  - **Timeout Menu Boot** (detik).
- Menyimpan konfigurasi `ventoy.json` langsung ke USB.

### 4. Utilitas & Keamanan
- **Cek SHA-256 ISO:** Verifikasi integritas file ISO sebelum disalin ke USB agar tidak korup saat *booting*.
- **UI/UX Material 3 Dark Mode:** Navigasi 4 tab ringkas (**Ventoy**, **ISO**, **Plugson**, **Alat**) dengan status koneksi USB OTG *real-time*.

---

## Arsitektur Teknis

~~~text
DroidVentoy/
├── .github/workflows/
│   └── build-droidventoy.yml      # CI/CD: ambil aset Ventoy, compile Rust .so, build APK
├── app/src/main/
│   ├── assets/ventoy/             # Payload resmi Ventoy (boot.img, core.img, ventoy.disk.img)
│   ├── java/dev/droidventoy/
│   │   ├── MainActivity.kt        # UI Jetpack Compose (Ventoy, ISO, Plugson, Alat)
│   │   ├── UsbBlockDevice.kt      # Transport USB OTG SCSI BOT (READ/WRITE/SYNC LBA)
│   │   └── VentoyNative.kt        # JNI Bridge ke Rust Core
│   └── res/                       # Adaptive Icon Logo DroidVentoy
├── rust-core/
│   ├── Cargo.toml
│   └── src/
│       ├── lib.rs                 # Engine MBR/GPT, Install, Update, Clear & JNI
│       └── exfat.rs               # Formatter exFAT & File Reader/Writer >4 GB
├── docs/logo.svg                  # Logo vektor DroidVentoy
└── scripts/fetch_ventoy_assets.sh # Pengunduh payload resmi dari rilis Ventoy
~~~

---

## Cara Build

### Otomatis via GitHub Actions (Disarankan)
1. *Push* ke branch `main` (atau buat tag `v1.0.0`).
2. Workflow `.github/workflows/build-droidventoy.yml` otomatis mengunduh payload resmi Ventoy (`1.1.19`), mengkompilasi `rust-core` via `cargo-ndk`, lalu menghasilkan APK Debug & Release di tab **Actions → Artifacts (`DroidVentoy-APKs`)** atau **Releases**.

### Build Lokal (Linux)
~~~bash
./scripts/fetch_ventoy_assets.sh 1.1.19
cd rust-core && cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../app/src/main/jniLibs build --release && cd ..
./gradlew assembleDebug
~~~

---

## Peringatan Penggunaan
- Fitur **Install Ventoy** dan **Clear Ventoy** akan memformat USB Flashdisk dan menghapus seluruh data di dalamnya.
- Fitur **Update (Aman)** hanya memperbarui bootloader dan partisi `VTOYEFI` tanpa menyentuh file ISO Anda.
