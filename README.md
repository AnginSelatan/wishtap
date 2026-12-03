# Wishtap v2.0 — Keyboard Android (Kotlin)

Keyboard Android buatan sendiri, port dari prototipe HTML Wishtap.
Compile lewat GitHub Actions langsung dari browser, tanpa Android Studio.

## Fitur

- **Keyboard QWERTY** (Indonesia / English / العربية) + layout simbol (2 halaman) dan keypad angka polos 123 / 456 / 789 / 0
- **20 tema warna** + **Tema Dinamis** (mengikuti sistem: terang di siang hari, gelap di malam hari, 7 warna aksen, mode Otomatis / Terang / Gelap)
- **Sudut keyboard**: Rounded, Lebih Rounded, Lonjong/Pill, Lancip
- **Mode Angka** (pilih salah satu): Tidak ada, Baris Angka, atau Geser Bawah Huruf = Angka
- **Padding bawah** keyboard: 0 / S / M / L
- **Toolbar edit teks** di depan keyboard: Select All, Cut, Copy, Paste, dan kursor atas/bawah (geser kiri/kanan sudah ada lewat spasi)
- **Tombol mic** untuk Google Voice Typing (ikon globe pindah ke Pengaturan)
- **Auto-Text**: editor pintasan sendiri (tambah / edit / hapus), aktif dari keyboard; geser kiri di keyboard membuka editor, geser bawah membuka Clipboard
- **Clipboard**: riwayat salinan, buka dengan geser bawah di keyboard
- **Emoji**: tab kategori satu baris + kategori Histori (emoji terakhir dipakai)
- **Suara ketik, getar, prediksi/saran** — semua bisa dimatikan
- **Pengaturan** bisa dibuka dari aplikasi, dari ikon gear di keyboard, dan dari Pengaturan Android > Bahasa & input > Wishtap
- **Ekspor / Impor** semua pengaturan + Auto-Text sebagai file JSON (tanpa akun, tanpa server)
- Semua tersimpan lokal di HP — tanpa akun, tanpa server, tanpa iklan

## Isi proyek

```
Wishtap/
├── .github/workflows/build.yml   # <-- compile otomatis di GitHub
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml  # Service BIND_INPUT_METHOD, RECORD_AUDIO, VIBRATE
│       ├── java/com/james/wishtap/
│       │   ├── WishtapIME.kt        # InputMethodService + keyboard
│       │   ├── MainActivity.kt      # Panduan aktifkan keyboard + izin mikrofon
│       │   ├── SettingsActivity.kt  # Pengaturan (UI programmatic)
│       │   ├── AutoTextActivity.kt  # Editor Auto-Text (UI programmatic)
│       │   ├── Prefs.kt             # Penyimpanan pengaturan (SharedPreferences)
│       │   ├── ThemeManager.kt      # 20 tema + tema dinamis + sudut + padding
│       │   ├── AutoTextManager.kt   # Pintasan Auto-Text
│       │   ├── ClipStore.kt         # Riwayat clipboard
│       │   ├── EmojiData.kt         # Data emoji + kategori
│       │   └── InstantHelper.kt     # Teks instan
│       └── res/
│           ├── layout/activity_main.xml
│           ├── layout/keyboard_view.xml
│           ├── xml/method.xml   # subtype: id, en, ar + settingsActivity
│           ├── xml/qwerty.xml   # layout huruf
│           ├── xml/symbols.xml  # layout simbol 1
│           ├── xml/symbols2.xml # layout simbol 2
│           ├── xml/numpad.xml   # layout keypad angka
│           ├── xml/arabic.xml   # layout huruf Arab
│           ├── values/strings.xml
│           ├── values/themes.xml
│           └── drawable/key_background.xml
```

## Cara compile dari browser (tanpa Android Studio)

### 1. Buat repo di GitHub
1. Buka github.com > New repository
2. Nama: `wishtap` — pilih **Public** (lebih mudah, Actions gratis)
3. Jangan centang Add README, buat repo kosong
4. Create repository

### 2. Upload file ini
1. Di halaman repo, klik **uploading an existing file** (atau Add file > Upload files)
2. Seret SEMUA isi folder `wishtap-starter` ini — termasuk folder tersembunyi `.github`
   - Pastikan `.github/workflows/build.yml` ikut ter-upload. Kalau tidak terlihat di file manager, aktifkan "Show hidden files" dulu sebelum upload.
   - Alternatif: upload ZIP lalu ekstrak? GitHub web tidak bisa ekstrak ZIP, jadi upload file per folder.
3. Commit changes

### 3. Jalankan build
1. Buka tab **Actions** di repo
2. Klik workflow **Build APK** di sidebar kiri
3. Klik **Run workflow** > **Run workflow** (tombol hijau)
4. Tunggu 3–6 menit sampai status berubah hijau (centang hijau)

Kalau merah, klik job yang gagal, lihat log di langkah "Build Debug APK" — biasanya versi plugin / SDK.
Catatan: workflow ini tidak lagi memakai langkah "Set up Android SDK" — SDK sudah terpasang di runner GitHub, dan langkah itu gagal (sdkmanager exit code 1).

### 4. Download APK
1. Di halaman run yang sudah hijau, scroll ke bawah ke bagian **Artifacts**
2. Download `wishtap-debug-apk`
3. Ekstrak ZIP-nya, di dalamnya ada `app-debug.apk`
4. Kirim ke HP, izinkan "Install unknown apps", lalu install

### 5. Aktifkan keyboard di HP
1. Buka aplikasi **Wishtap**
2. Tap **1. Aktifkan Keyboard** > aktifkan Wishtap
3. Tap **2. Pilih Keyboard** > pilih Wishtap
4. Tap **4. Izinkan Mikrofon** kalau mau mengetik dengan suara (Google Voice Typing)
5. Buka WhatsApp / Notes / aplikasi apa saja, ketuk kolom teks — keyboard Wishtap muncul

> **APK harus dites di HP asli.** Emulator dan hasil build saja tidak cukup — coba ketik, ganti tema, coba Auto-Text, clipboard, emoji, dan mode angka di HP sungguhan sebelum dipakai harian.

## Cara edit lalu build ulang
Edit file di GitHub langsung (klik file > ikon pensil) atau upload ulang file yang diubah, lalu ulangi langkah 3.
Setiap push ke `main` juga otomatis menjalankan build.

## Catatan teknis
- `compileSdk 34`, `minSdk 24`, `targetSdk 34`, Kotlin 1.9.24, AGP 8.5.2, Gradle 8.7, JDK 17
- Tidak ada dependensi baru — hanya `androidx.appcompat` dan `androidx.core`
- Layout `symbols.xml`, `symbols2.xml`, `numpad.xml`, `arabic.xml` adalah layout referensi; WishtapIME membangun tombol secara programmatic, jadi tampilan akhir mengikuti kode IME
- Tidak ada iklan, tidak ada akun, tidak ada internet — semua lokal
