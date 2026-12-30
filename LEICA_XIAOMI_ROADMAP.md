# Roadmap Fitur Leica × Xiaomi untuk LeiWa

Daftar fitur khas **Leica × Xiaomi** (12S Ultra / 13 Ultra / 14 Ultra / 15 Ultra) yang realistis untuk diterapkan di Android Camera2 + Compose/OpenGL, beserta status progresnya.

> **Terakhir diperbarui:** 2026-12-30  
> **Versi saat ini:** v4.3.0 (19)

---

## Ringkasan Progres

- [x] Leica Authentic, Vibrant, Monochrom, Monochrom HC, Sepia, Teal & Brass, Bleach Bypass, Cine Classic, L-Log
- [x] Simulasi Lensa Leica (28 / 35 / 50 / 75 / 90mm) + karakter optik & glow Noctilux
- [x] Master Bokeh Signatures (35mm B&W, 50mm Swirl, 75mm Potret, 90mm Soft) + MiDaS TFLite Depth Bokeh
- [x] Filter Black Mist 1/4 & 1/2 (3-tier optical diffusion)
- [x] Filter Optik Monochrom (Kuning / Oranye / Merah) & Toning Darkroom (Netral / Warm Silver / Selenium)
- [x] 7 Gaya Leica Watermark + live preview di Pengaturan
- [x] Suara shutter mekanis dinamis mengikuti shutter speed (M3 / M6 / M11)
- [x] Sinkronisasi GPU Viewfinder Shader + 3D `.cube` LUT + Luminance-aware Grain
- [x] Dimmed outside-frame & parallax framelines + Perspective Control (Keystone)
- [x] Metadata EXIF lengkap + Look/Lens tags di `UserComment` / `ImageDescription`

---

## Backlog Fitur Leica × Xiaomi

### 1. Mode Fastshot (Street Photography)
- **Status:** `[ ] Belum dikerjakan`
- **Prioritas:** Tinggi
- **Deskripsi:** Mode *point-and-shoot* instan dengan preset jarak fokus terkunci (*hyperfocal*: `0.6m`, `1.2m`, `2m`, `5m`, `∞`), pilihan focal length cepat (`23 / 28 / 35 / 50 / 75mm`), dan shutter tanpa jeda AF.

### 2. Leica Photographic Styles (Tone / Tonality / Texture)
- **Status:** `[ ] Belum dikerjakan`
- **Prioritas:** Tinggi
- **Deskripsi:** 3 slider *custom tuning* di atas Look aktif:
  - **Tone** (kurva kecerahan / kontras)
  - **Tonality** (hangat ↔ dingin)
  - **Texture** (micro-contrast / ketajaman)
- Dapat disimpan per *recipe* dan diterapkan di viewfinder & hasil foto.

### 3. Filter Leica Classic Tambahan (Leica Blue, Leica Chrome, BW NAT)
- **Status:** `[ ] Belum dikerjakan`
- **Prioritas:** Tinggi
- **Deskripsi:** Menambahkan profil **Leica Blue** (nada biru-dingin ala slide Ektachrome), **Leica Chrome** (desaturasi hangat lembut), dan **BW NAT** (hitam putih kontras natural).

### 4. EV Touch Slider Vertikal di Tap-to-Focus
- **Status:** `[ ] Belum dikerjakan`
- **Prioritas:** Tinggi
- **Deskripsi:** Saat tap-to-focus, tampilkan slider EV vertikal (ikon matahari) di samping kotak fokus untuk koreksi eksposur cepat + indikator saran *Auto Night* saat cahaya rendah.

### 5. Custom Watermark Lengkap (GPS / Lokasi, Tanggal, Re-export)
- **Status:** `[ ] Belum dikerjakan`
- **Prioritas:** Sedang
- **Deskripsi:** Opsi toggle tanggal/jam, koordinat GPS / nama lokasi, badge teks custom di bingkai watermark, serta kemampuan menerapkan/mengubah watermark dari Galeri tanpa merusak file asli.

### 6. Cinema Mode — Focus Pulling & Guide 2.39:1
- **Status:** `[ ] Belum dikerjakan`
- **Prioritas:** Sedang
- **Deskripsi:** Garis panduan rasio **2.39:1 (Cinemascope)** di mode Video + **Rack Focus / Focus Pull** mulus antar 2 titik fokus.

### 7. Galeri 4-Up Comparison (Before/After)
- **Status:** `[ ] Belum dikerjakan`
- **Prioritas:** Sedang
- **Deskripsi:** Tampilan berdampingan 2–4 foto dengan zoom tersinkronisasi untuk membandingkan ketajaman atau pilihan Look.

### 8. Long-Exposure Stacking (Light Trail / Star Trail)
- **Status:** `[ ] Belum dikerjakan`
- **Prioritas:** Rendah
- **Deskripsi:** Pengembangan mode Malam menggunakan *lighten/max blend* dari beberapa frame berurutan untuk jejak lampu kota atau bintang.

### 9. Quick Launch Fastshot
- **Status:** `[ ] Belum dikerjakan`
- **Prioritas:** Rendah
- **Deskripsi:** Shortcut / Quick Tile untuk langsung membuka LeiWa di mode Fastshot Street.

---

## Catatan Batasan Hardware
Fitur berikut bergantung pada perangkat keras khusus Xiaomi × Leica dan tidak dapat direplikasi penuh lewat software:
- Stepless Variable Aperture fisik (`f/1.4–f/4.0`)
- Optik lensa Summilux fisik & coating kaca
- Sensor 1 inci LYT-900
