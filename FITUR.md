# FlowDeck 1.7.0 - daftar fitur dan status

Catatan: seluruh kode 1.7.0 belum pernah dikompilasi atau dites di HP. Tandai hasil tes di kolom Status.

## Tampilan dan identitas
- Nama FlowDeck, icon Mata dan F, tema gelap psikologis (hitam, abu, merah darah) + 14 tema lain
- Intro memakai video buatan pengguna apa adanya (res/raw/intro.mp4) dengan suara asli; ketuk untuk lewati; mode: setiap buka / sekali / mati; fallback ke intro animasi lama bila HEVC gagal
- 24 wallpaper gelap baru (paket data v3, diunduh saat pertama dibuka)

## Jendela mengambang (mesin overlay / layar virtual)
- Buka app TANPA membawa pengguna keluar dari game (force_resizable, task baru, hentikan instance lama, cek penempatan, kembalikan game 2x)
- Auto-transparan saat diam (tingkat dan jeda bisa diatur), transparansi manual
- Mode intip (transparan + tembus sentuh), intip cepat (tahan bubble), tombol panik (bubble, notifikasi, kocok HP)
- Zona aman (area kontrol game), kunci jendela, ingat ukuran per app, preset ukuran (Kecil/Sedang/Besar/16:9/HP), skala tampilan per jendela
- Snap kiri/kanan/penuh, bagi layar (dua jendela), bola kecil, tab di tepi, bar judul auto-sembunyi
- Layout tersimpan, browser bertab (6 tab, mode desktop), jendela gambar/peta/screenshot (zoom, coret, simpan, bagikan)
- Kotak ketik dan tombol Back untuk app di layar virtual

## Bubble, sidebar, panel
- Bubble: menu radial yang bisa diisi, gestur ketuk/2x/tahan, menempel tepi, setengah bersembunyi, ukuran/gaya/kejelasan
- Sidebar di pinggir layar (kiri/kanan), panel lengkap, widget layar utama, tile Pengaturan Cepat, shortcut

## Rekam dan tangkap
- Perekam layar tanpa batas 3 menit (segmen otomatis), kualitas dan ukuran, sembunyikan bubble saat rekam, tombol berhenti di notifikasi
- Clip instan (3 segmen terakhir), screenshot ke editor, pindai QR dari layar (ZXing)

## Game dan sistem
- Auto Game Mode + profil per game (RAM, DND, performa, hemat data, monitor, crosshair, rekam, rotasi, refresh rate, resolusi, kecerahan)
- Laporan sesi (grafik FPS, suhu, baterai), batas waktu main dengan PIN, kunci app dengan PIN
- Pelindung suhu/baterai, estimasi sisa waktu main, pengingat istirahat mata dan istirahat main
- Jadwal otomatis, pengingat event, to-do, teks cepat
- Layar: refresh rate, resolusi (dengan pengembali otomatis 15 dtk), rotasi, layar malam, volume/kecerahan
- Jaringan: WiFi/data/Bluetooth/pesawat, reset sinyal, DNS pribadi, hemat data latar, tes kecepatan, kecepatan realtime di monitor
- App: bersihkan cache, RAM per app, manajer app (hentikan/bekukan/hapus), info perangkat dan baterai
- Notifikasi mengintip + balas cepat, musik mini lengkap (judul, cover, seek), video mini lengkap, senter, stopwatch, kuas layar, kunci sentuh, navigasi mengambang
- Pemandu setup Shizuku, cek pembaruan dari GitHub, cadangkan dan pulihkan pengaturan

## Ditunda / tidak dibuat (dengan alasan)
- Penerjemah layar (OCR): butuh model ML besar dan unduhan bahasa
- Sidik jari untuk kunci app: butuh layar biometrik terpisah (PIN sudah ada)
- Toggle hotspot: perintah sistemnya berbeda tiap ROM
- Riwayat clipboard: Android 10+ memblokir baca clipboard di latar (diganti Teks cepat)
- Mengunci gestur navigasi sistem: tidak bisa dari luar sistem
- Mesin Freeform Android lama dihapus (sumber bug), diganti overlay layar virtual

## Penting
- APK ditandatangani keystore tetap (app/flowdeck.keystore) supaya update bisa dipasang menimpa dan izin Shizuku tidak hilang. Pemasangan pertama versi ini butuh uninstall versi lama sekali.
