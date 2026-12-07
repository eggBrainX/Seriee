# Tema Pixel (pixel art, colorful, Night + Light)

Style baru `AppThemeStyle.Pixel`. Night/Light mengikuti `AppThemeMode` yang sudah ada.
Aksen bisa dipilih (8 warna, default Pink) dan ikut tersimpan di kode tema yang dibagikan (`pixel=`).

## Cara kerjanya
Pixel **menumpang jalur Neo-Brutalism** (palet diberi `isNeoBrutalist = true` + `isPixel = true`),
jadi semua layar otomatis dapat outline tebal, bayangan keras, dan efek tekan. Saat `PixelState.active`:
- `NeoBrutalistColors` mengembalikan warna pixel (NeoBrutalistTheme.kt)
- shim `RoundedCornerShape`/`CircleShape` (MetroTheme.kt) mengembalikan `PixelCornerShape` (sudut bertangga)
- bayangan Neo digambar dari outline bertangga yang sama, progress bar jadi blok (HP bar)
- font: Pixelify Sans (isi) + Press Start 2P (judul besar), `NeoLabelFamily` menggantikan monospace
- background: bintang (night) / awan (light) lewat `PixelSky`

## File
Baru: `ui/PixelTheme.kt`, `res/font/pixelify_sans.ttf`, `res/font/press_start_2p.ttf` (keduanya SIL OFL 1.1),
`test/.../PixelThemeTest.kt`.
Diubah: Models.kt, Theme.kt, NeoBrutalistTheme.kt, MetroTheme.kt, DesignSystem.kt, SerieeApp.kt,
ThemeMenu.kt, ThemePreset.kt, SerieeRepository.kt, SerieeViewModel.kt, SerieeApplication.kt,
strings EN + ID, dan semua `FontFamily.Monospace` di ui/ -> `NeoLabelFamily`.

## Belum diverifikasi (WAJIB dicek Muse)
Kode ditulis tanpa bisa build (tidak ada Android SDK di sini). Langkah:
1. `./gradlew :app:compileDebugKotlin` lalu `:app:testDebugUnitTest` (ada `PixelThemeTest`, `MetroThemeTest` harus tetap hijau).
2. Perbaiki error kompilasi kalau ada (kemungkinan: tipe kembalian shim sekarang `CornerBasedShape`).
3. Cek visual Night + Light di: Library, Progress, Calendar, Discover, Insights, Detail, form, Backup, Welcome.
4. Cek style lain (Classic, Neo, Metro) tidak berubah.

## Sisa pekerjaan (opsional)
- `drawRoundRect` di DesignSystem.kt (tab segmented), ShareTitle.kt, DetailDialog, InsightsScreen masih membulat di Pixel.
- Swatch Neo di ThemeMenu ikut berwarna pixel saat Pixel aktif.
- Widget hanya ikut warna, belum bentuk bergerigi. Mascot belum jadi sprite.
- Tambah entri changelog.
