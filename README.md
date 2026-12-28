# LeiWa (`com.falasyam.leiwa`) — v4.2.0

Seluruh poin **2** (*Finishing Teknis & Sambungan End-to-End*) dan **3** (*High-Speed Slow-Mo, Panorama Stitcher, Preset Watermark Kustom, Temp Cleanup*) telah diterapkan lengkap (poin **1** *GitHub Actions Release & Unified Keystore* tetap ditunda sesuai permintaan).

## Pembaruan v4.2.0
### Poin 2 — Finishing Teknis & Sambungan End-to-End
1. **Shared EGL14 Encoder (`LeitzGlRenderer.kt`)**: `initSharedEglEncoderSurface()`, `swapEncoderFrame()`, dan `releaseSharedEglEncoderSurface()` untuk perekaman video *baked-in shader*.
2. **UI Centang Visual `Contact Sheet` (`GalleryScreen.kt`)**: Setiap item grid kini menampilkan lingkaran centang merah `✓` saat `multiSelectMode` aktif.
3. **AE/AF Lock Koordinat Layar (`Camera2Manager.lockAeAfAtPoint()`)**: Mengunci fokus & eksposur tepat di koordinat sentuhan (`CONTROL_AF_REGIONS` + `CONTROL_AE_REGIONS`).

### Poin 3 — Fitur Pengalaman Pengguna & Fotografi Lanjutan
1. **High-Speed / Slow-Motion Video (`supportsHighSpeedSlowMotion()`)**: Toggle di Pengaturan untuk memanfaatkan dukungan `120fps / 240fps` hardware HP.
2. **Panorama / Stitch Horizontal Sederhana (`PanoramaStitcher.kt`)**: Menggabungkan beberapa frame lanskap secara horizontal.
3. **Preset Watermark Kustom (`ColorGrading.addCustomLeicaWatermark()`)**: Pilihan warna bingkai (`Putih / Hitam / Krem Analog`), posisi (`Bawah / Atas`), dan font (`Klasik Serif / Modern Sans / Monospace`).
4. **Pembersih Cache & File Sementara (`TempCacheCleaner.kt`)**: Tombol 1-ketuk di Pengaturan untuk membersihkan cache, file temp, dan log crash lama.
