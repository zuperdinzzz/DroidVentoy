<p align="center">
  <img src="docs/logo.svg" alt="DroidVentoy Logo" width="140" />
</p>

<h1 align="center">DroidVentoy</h1>

<p align="center">
  <strong>Ventoy Multiboot USB Creator &amp; Manager untuk Android (Tanpa Root via USB OTG)</strong><br/>
  Tampilan simpel ala <b>Ventoy Desktop</b> dengan dukungan <b>Auto-Update GitHub Releases</b><br/>
  Dibuat oleh <a href="https://zuperdinzzz-blue.vercel.app"><b>zuperdinzzz</b></a>
</p>

---

## Ringkasan

**DroidVentoy** adalah aplikasi Android (tanpa perlu *root*) untuk membuat dan mengelola USB Multiboot **Ventoy** langsung dari HP melalui **USB On-The-Go (OTG)**. Aplikasi berkomunikasi langsung dengan flashdisk memakai protokol **USB Mass Storage (BOT/SCSI)**, mengatur partisi **MBR/GPT**, memformat **exFAT**, menyalin file ISO berukuran besar (**>4 GB**), serta mengatur `ventoy.json` lewat **VentoyPlugson**.

---

## Fitur Utama

- **Install Ventoy (Ala Ventoy2Disk Desktop):**
  - Mendukung skema partisi **GPT (UEFI + Legacy BIOS)** dan **MBR (Legacy)**.
  - Opsi **Secure Boot Support**, **4K Alignment**, **Label Partisi**, dan **Preserve Space (MB)**.
  - Dilengkapi **dialog konfirmasi** sebelum memformat flashdisk.
- **Update Ventoy (Non-Destruktif):**
  - Memperbarui bootloader dan partisi `VTOYEFI` tanpa menghapus file ISO yang sudah ada di flashdisk.
- **Clear Ventoy:**
  - Menghapus partisi Ventoy dan mengembalikan flashdisk menjadi satu partisi exFAT normal.
- **ISO Manager (Tab `ISO`):**
  - Menampilkan daftar file di partisi `Ventoy`, menyalin file `.iso` / `.wim` / `.img` / `.vhd(x)` berukuran **>4 GB** langsung dari HP, menghapus file, serta memeriksa **SHA-256** ISO.
- **VentoyPlugson Mobile (Tab `Plugson`):**
  - Pengaturan visual `ventoy.json` tanpa edit manual: **Bypass Windows 11 (TPM/RAM/Akun MS)**, **Mode TreeView**, dan **Timeout Menu**.
- **About & Auto-Update:**
  - Informasi proyek, tautan GitHub & Link Bio pembuat ([zuperdinzzz-blue.vercel.app](https://zuperdinzzz-blue.vercel.app)) di ikon **ⓘ**, serta **cek & pasang pembaruan otomatis** langsung dari **GitHub Releases**.

---

## Cara Instal

1. Buka halaman **[Releases Terbaru DroidVentoy](https://github.com/zuperdinzzz/DroidVentoy/releases/latest)** dari browser HP Android Anda (Android **8.0+**).
2. Unduh file APK (`DroidVentoy-debug.apk` atau `DroidVentoy-release.apk`).
3. Ketuk file APK yang sudah diunduh untuk menginstal (jika muncul peringatan *"Sumber tidak dikenal"*, aktifkan izin instalasi untuk browser/file manager Anda).
4. **Update Otomatis:** Saat versi baru dirilis di GitHub, aplikasi akan memunculkan banner **Update** di halaman utama (atau cek manual melalui ikon **ⓘ → Cek Pembaruan Sekarang**).

---

## Cara Penggunaan

### 1. Hubungkan Flashdisk via USB OTG
1. Pastikan HP Anda mendukung **USB OTG** (pada beberapa HP Xiaomi/OPPO/vivo, aktifkan opsi *Koneksi OTG* di Setelan jika diperlukan).
2. Colokkan flashdisk ke HP menggunakan kabel/adapter OTG, lalu buka **DroidVentoy**.
3. Saat muncul pop-up izin akses perangkat USB, pilih **OK / Izinkan**.

### 2. Install atau Update Ventoy (Tab `Ventoy`)
1. Pastikan nama dan kapasitas flashdisk sudah terbaca di kartu bagian atas.
2. Pilih skema partisi **GPT** (disarankan untuk PC/Laptop modern UEFI + BIOS) atau **MBR** (untuk PC/Laptop lama), dan aktifkan **Secure Boot Support** bila diperlukan.
3. *(Opsional)* Ketuk **Opsi Lanjut** untuk mengatur *4K Alignment*, *Label Partisi*, atau *Preserve Space (MB)*.
4. Ketuk **Install** lalu konfirmasi untuk memformat dan memasang Ventoy ke flashdisk.
5. Jika flashdisk sudah terpasang Ventoy dan Anda hanya ingin memperbarui versinya tanpa menghapus ISO, cukup ketuk **Update**.
6. Jika ingin menghapus Ventoy dan mengembalikan flashdisk ke format normal, ketuk **Clear Ventoy**.

### 3. Mengisi File ISO (Tab `ISO`)
1. Buka tab **ISO** lalu ketuk **Tambah ISO**.
2. Pilih file `.iso` (Windows, Linux, Rescue Disk, dll.) dari penyimpanan internal HP — file berukuran **>4 GB** seperti ISO Windows 11 didukung langsung.
3. Tunggu hingga progress bar selesai 100%. Anda juga bisa mengetuk **Cek SHA-256** untuk memastikan file ISO tidak korup sebelum disalin.

### 4. Mengatur Opsi Boot Tambahan (Tab `Plugson`)
1. Buka tab **Plugson**.
2. Aktifkan **Bypass Windows 11** jika ingin melewati pengecekan TPM/RAM/Akun Microsoft saat instalasi Windows 11, atur **Mode TreeView**, serta **Timeout Menu**.
3. Ketuk **Simpan ke USB** untuk menulis konfigurasi ke `ventoy.json`.

### 5. Booting di PC / Laptop
1. Cabut flashdisk dengan aman dari HP lalu colokkan ke PC atau Laptop.
2. Nyalakan PC/Laptop dan masuk ke **Boot Menu** (`F12`, `F8`, `Esc`, atau `Del` tergantung merek perangkat).
3. Pilih flashdisk **Ventoy** → pilih file ISO yang ingin dijalankan.

---

## Peringatan Penggunaan
- **Install** dan **Clear Ventoy** akan memformat flashdisk dan **menghapus seluruh data** di dalamnya. Cadangkan data penting terlebih dahulu.
- **Update** hanya memperbarui bootloader Ventoy dan mempertahankan semua file ISO Anda.

---

## Developer
- GitHub: [zuperdinzzz/DroidVentoy](https://github.com/zuperdinzzz/DroidVentoy)
- Link Bio: [https://zuperdinzzz-blue.vercel.app](https://zuperdinzzz-blue.vercel.app)
