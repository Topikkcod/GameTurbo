# FlowDeck - catatan status (WIP, BELUM selesai, BELUM bisa dikompilasi)

Versi stabil terakhir yang sudah dikirim: 1.6.1 (zip GameTurbo.zip sebelumnya).

## Sudah ditulis (file baru/ditulis ulang)
Host.kt, Kits.kt, FloatEngine.kt, FloatUI.kt, Auto.kt, Notif.kt, Bubble.kt, OverlayService.kt,
ToolsUI.kt, Guide.kt, SettingsMore.kt, Widgets.kt + resource widget/shortcut/strings,
icon baru, intro.mp4 (res/raw), 24 wallpaper gelap baru (packs/), warna tema gelap, nama FlowDeck.

## Sisa pekerjaan integrasi
1. MainActivity.kt: hapus ToolsScreen lama (bentrok dengan ToolsUI.kt), ganti WindowScreen dengan SetupScreen,
   pasang IntroVideo (intro_mode 0/1/2, fallback ke IntroScreen), panggil MoreSettings di SettingsScreen.
2. Extras.kt: hapus bagian "Mesin jendela mengambang" (mesin Freeform lama sudah dihapus), teks versi pakai BuildConfig.
3. AndroidManifest.xml: izin baru, ActionActivity, FlowNotifService, FlowTileService, FlowWidget, FileProvider, shortcuts.
4. app/build.gradle.kts: dependency zxing core, buildConfigField REPO, signingConfig tetap (keystore), versi 1.7.0.
5. .github/workflows/build.yml: -Prepo, body release berisi versionCode.
6. Buat keystore tetap (keytool), cek silang nama fungsi, hitung kurung, zip, uji build.
