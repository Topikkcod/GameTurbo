package com.floatx.gameturbo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

// ============================================================ intro video (apa adanya, dengan suara asli)
@Composable
fun IntroVideo(onDone: () -> Unit, onFail: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                FrameLayout(c).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    val vv = VideoView(c)
                    addView(vv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))
                    vv.setVideoURI(Uri.parse("android.resource://${c.packageName}/${R.raw.intro}"))
                    vv.setOnCompletionListener { onDone() }
                    vv.setOnErrorListener { _, _, _ -> onFail(); true }
                    vv.setOnPreparedListener { it.isLooping = false; vv.start() }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        Box(Modifier.fillMaxSize().clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onDone() })
        Text("Ketuk untuk lewati", color = Color(0x88FFFFFF), fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp))
    }
}

// ============================================================ cek pembaruan dari GitHub
object Updater {
    class Info(val code: Int, val url: String, val name: String)

    fun versionName(ctx: Context): String = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    fun installedCode(ctx: Context) = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()

    fun latest(): Info? = try {
        val c = URL("https://api.github.com/repos/${BuildConfig.REPO}/releases/tags/latest-apk").openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json"); c.connectTimeout = 10000; c.readTimeout = 10000
        val o = JSONObject(c.inputStream.bufferedReader().readText())
        val code = Regex("versionCode=(\\d+)").find(o.optString("body"))?.groupValues?.get(1)?.toInt() ?: 0
        val assets = o.getJSONArray("assets")
        var url = ""
        for (i in 0 until assets.length()) { val a = assets.getJSONObject(i); if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url") }
        if (url.isEmpty()) null else Info(code, url, o.optString("name"))
    } catch (e: Throwable) { null }

    fun download(ctx: Context, url: String, onProgress: (Float) -> Unit): File? = try {
        val f = File(ctx.cacheDir, "update.apk")
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = true; c.connectTimeout = 15000; c.readTimeout = 30000
        val total = c.contentLengthLong
        c.inputStream.use { i -> f.outputStream().use { o -> val b = ByteArray(65536); var d = 0L
            while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); d += n; if (total > 0) onProgress(d.toFloat() / total) } } }
        f
    } catch (e: Throwable) { null }

    fun install(ctx: Context, f: File) {
        val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
fun UpdateSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("Versi terpasang ${Updater.versionName(ctx)}") }
    var info by remember { mutableStateOf<Updater.Info?>(null) }
    var prog by remember { mutableFloatStateOf(0f) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(msg, color = C.Dim, fontSize = 12.sp)
        Chip("Cek pembaruan", false) {
            msg = "Memeriksa..."
            scope.launch(Dispatchers.IO) {
                val i = Updater.latest()
                if (i == null) msg = "Tidak bisa memeriksa (periksa internet atau repo harus Public)"
                else if (i.code > Updater.installedCode(ctx)) { info = i; msg = "Ada versi baru: ${i.name}" }
                else msg = "Sudah versi terbaru"
            }
        }
        info?.let { i ->
            Chip(if (prog > 0f && prog < 1f) "Mengunduh ${(prog * 100).toInt()}%" else "Unduh dan pasang", true) {
                scope.launch(Dispatchers.IO) {
                    if (!ctx.packageManager.canRequestPackageInstalls()) {
                        withContext(Dispatchers.Main) { ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        msg = "Izinkan 'install dari sumber ini', lalu tekan lagi"; return@launch
                    }
                    val f = Updater.download(ctx, i.url) { prog = it }
                    if (f != null) withContext(Dispatchers.Main) { Updater.install(ctx, f) } else msg = "Unduhan gagal"
                }
            }
        }
    }
}

// ============================================================ pemandu setup Shizuku dan izin
private class Step(val title: String, val desc: String, val ok: Boolean, val label: String?, val action: () -> Unit)

@Composable
fun SetupScreen(haze: HazeState) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }
    @Suppress("UNUSED_VARIABLE") val t = tick
    fun open(i: Intent) { try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) { } }
    val installed = runCatching { ctx.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0) }.isSuccess
    val dev = Settings.Global.getInt(ctx.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
    val wifiDbg = Settings.Global.getInt(ctx.contentResolver, "adb_wifi_enabled", 0) == 1
    val running = try { Shizuku.pingBinder() } catch (e: Throwable) { false }
    val perm = Shell.ready()
    val overlay = Settings.canDrawOverlays(ctx)
    val notif = NotifHub.hasAccess(ctx)
    val batt = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    val steps = listOf(
        Step("1. Pasang Shizuku", "Unduh dari GitHub (bukan Play Store).", installed, "Unduh") { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases"))) },
        Step("2. Aktifkan Opsi pengembang", "Setelan, Tentang ponsel, ketuk Nomor build 7 kali.", dev, "Buka") { open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) },
        Step("3. Nyalakan Debugging nirkabel", "HP harus tersambung WiFi.", wifiDbg, "Buka") { open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) },
        Step("4. Jalankan Shizuku", "Di Shizuku: Pairing (masukkan kode lewat notifikasi), lalu Start.", running, "Buka Shizuku") { ctx.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { open(it) } },
        Step("5. Izinkan FlowDeck di Shizuku", "Pilih 'Izinkan selalu'.", perm, "Izinkan") { runCatching { Shizuku.requestPermission(100) } },
        Step("6. Tampil di atas app lain", "Untuk bubble dan jendela mengambang.", overlay, "Buka") { open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))) },
        Step("7. Akses notifikasi (opsional)", "Untuk lencana pesan, balas cepat, dan kontrol musik.", notif, "Buka") { NotifHub.openAccessSettings(ctx) },
        Step("8. Abaikan optimasi baterai (opsional)", "Supaya bubble tidak dimatikan sistem.", batt, "Izinkan") { open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))) }
    )
    val done = steps.take(6).count { it.ok }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Glass(Modifier.fillMaxWidth(), haze) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Pemandu setup", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("$done dari 6 langkah wajib selesai. Status diperbarui otomatis.", color = C.Dim, fontSize = 12.sp)
            }
        }
        Glass(Modifier.fillMaxWidth(), haze) {
            Column {
                steps.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (s.ok) Icons.Rounded.Check else Icons.Rounded.Close, null, tint = if (s.ok) C.Green else C.Red, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.title, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(s.desc, color = C.Dim, fontSize = 12.sp)
                        }
                        if (!s.ok && s.label != null) Box(Modifier.clip(RoundedCornerShape(12.dp)).background(C.Blue).clickable { s.action() }.padding(12.dp, 8.dp)) { Text(s.label, color = Color.White, fontSize = 12.sp) }
                    }
                }
            }
        }
        Glass(Modifier.fillMaxWidth(), haze) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Bubble", color = C.Text, fontWeight = FontWeight.SemiBold)
                BigButton("Mulai bubble mengambang") { if (!overlay) open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))) else svc(ctx, "bubble_on") }
                BigButton("Hentikan semuanya") { ctx.stopService(Intent(ctx, OverlayService::class.java)) }
                Text("Tips: di Shizuku 13.6 ke atas ada opsi mulai otomatis di WiFi tepercaya (Android 13 ke atas), jadi tidak perlu Start tiap restart.", color = C.Dim, fontSize = 12.sp)
            }
        }
    }
}
