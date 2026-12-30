# LeiWa Camera (`com.falasyam.leiwa`) — v4.3.0

Aplikasi kamera Android berbasis **Camera2 API** dan **Jetpack Compose** yang menghadirkan pengalaman memotret, karakter warna, dan simulasi optik khas **Leica M / Q / SL**.

## Fitur Utama

### Leica Looks & Sains Warna
- **9 Profil Warna**: *Leica Authentic*, *Leica Vibrant*, *Leitz Monochrom*, *Monochrom HC*, *Leitz Cine Classic*, *Bleach Bypass*, *Teal & Brass*, *Classic Sepia*, dan *L-Log (Flat Cine)*.
- **Kontrol Intensitas Look (0–100%)** dan **Filter Optik Monochrom** (*Netral / Kuning / Oranye / Merah*) yang tersinkron antara preview dan hasil foto.
- **3D Pop & Highlight Roll-off**: kurva shadow dalam, shoulder roll-off halus, dan micro-contrast mid-tone.
- **Filter Black Mist (`Off / 1/4 / 1/2`)**: efek difusi highlight lembut dan lifted shadows ala Tiffen / NiSi Black Mist, lengkap dengan live preview di viewfinder.
- **Efek Analog**: film grain (batched rendering cepat), vignette optik mengikuti bukaan lensa, vintage halation glow, micro chromatic aberration (`≤ f/1.45`), dan dukungan **Custom LUT (`.cube`)**.
- **Custom Recipes**: simpan, terapkan, rename/hapus (tekan lama), dan bagikan preset sebagai JSON.

### Master Lens System & Bokeh Potret
- **5 Signature Bokeh** ala Leica × Xiaomi: *Standar*, *35mm B&W*, *50mm Swirl* (tangential Helios/Petzval), *75mm Potret*, dan *90mm Soft* (soft-focus glow).
- **AI Subject Segmentation** (ML Kit) dengan mask smoothing 2-pass agar tepi rambut dan bahu rapi, serta radius blur proporsional terhadap bukaan (`f/0.95 – f/8.0`).
- **Live Portrait Bokeh Preview** langsung di viewfinder saat mode `POTRET`.

### Simulasi Kamera Klasik & Viewfinder
- **Framelines Dinamis + Dual Brightlines** beranimasi untuk `28 / 35 / 50 / 75 / 90mm`.
- **Rangefinder Split-Image Patch**, **Skala DoF / Hyperfocal Dinamis**, dan **Zone Focusing** (`1.2m / 2m / 3m / ∞`).
- **MechanicalDial** haptik untuk ISO & Shutter, **2× MF Focus Loupe**, **Mode Leica M-D** (screen-off preview), dan **suara shutter mekanis** (`M3 Cloth / M6 Classic / M11 Brass`) + animasi *shutter blackout*.
- **Alat Fotografi**: smooth curve histogram (RGB/Luminance), highlight blinkies (zebra), focus peaking, grid overlay, waterpass 2-sumbu + auto-straighten, tombol cepat `MACRO`, quick EV (`+1 / 0 / -1`), dan gestur swipe horizontal untuk ganti look.
- **Mode Lengkap**: `VIDEO` (pilihan resolusi/FPS langsung tanpa merekam + Audio Gain muxing + Slow-Mo + Slow Shutter), `FOTO`, `LEITZ LOOK`, `PRO`, `POTRET`, `MALAM` (3-frame MFNR noise reduction stack), dan `PANORAMA`.

### Watermark Leica, Pengaturan & Galeri
- **7 Gaya Watermark** dengan **live preview** di Pengaturan: *Putih Klasik*, *Hitam Matte*, *Pojok Minimalis*, *Leica Gallery*, *Red Line M*, *Krem Analog*, dan *Film Stamp* (ukuran teks responsif di semua orientasi).
- **Pengaturan M3 Expressive × Leica**: quick status strip, kartu grup berikon, switch & chip aksesibel, serta pembersih cache & log.
- **Galeri & Darkroom**: rating bintang (1–3) + filter *Favorit*, Contact Sheet, pairing **DNG RAW + JPEG** dengan timestamp sama, serta preservasi lengkap metadata EXIF (ISO, Aperture, Shutter, Focal Length, DateTime, Metering, WB, GPS).
- **Auto Crash Logger**: log crash tersimpan otomatis di `Documents/LeiWa/logs/` dan tetap bisa dibuka dari menu **Tentang**.

## Build & Signing

Repository ini dilengkapi workflow GitHub Actions (`.github/workflows/build-apk.yml`) yang menghasilkan **Signed Release APK** menggunakan keystore tetap dari GitHub Secrets:
- `KEYSTORE_BASE64`
- `KEY_ALIAS`
- `KEYSTORE_PASSWORD`
- `KEY_PASSWORD`

Dengan keystore yang sama, setiap pembaruan aplikasi dapat dipasang langsung tanpa perlu uninstall versi release sebelumnya.

## Pembaruan v4.3.0
- Redesign halaman **Pengaturan** dengan gaya **Material Design 3 Expressive × Leica** + quick status strip.
- Menambahkan 3 gaya watermark baru (**Red Line M**, **Krem Analog**, **Film Stamp**) lengkap dengan **live interactive preview**.
- Menambahkan **Black Mist Filter (`1/4` & `1/2`)**, **Master Lens Bokeh Signatures**, **live portrait bokeh preview**, **Mode Malam 3-frame MFNR stack**, **smooth curve histogram**, **swipe Look**, tombol **`MACRO`**, dan peningkatan akustik suara shutter mekanis.
- Menambahkan **BackHandler** di semua layar & preview fullscreen Galeri, perbaikan overlap EXIF strip/action bar Galeri, preservasi EXIF penuh di Kamera & Darkroom, serta perbaikan warna hijau mode Pro di Pixel 6a dan auto-detect lensa Main/Ultrawide.
