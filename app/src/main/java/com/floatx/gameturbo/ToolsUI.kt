package com.floatx.gameturbo

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun svc(ctx: Context, action: String) {
    ctx.startForegroundService(Intent(ctx, OverlayService::class.java).setAction(action))
}

@Composable
private fun Sec(title: String, haze: HazeState, content: @Composable ColumnScope.() -> Unit) {
    Glass(Modifier.fillMaxWidth(), haze) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = C.Text, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun Scroll(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun Chips(items: List<String>, sel: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, n -> Chip(n, sel == i) { onPick(i) } }
    }
}

@Composable
fun ToolsScreen(haze: HazeState, shizuku: Boolean) {
    var cat by remember { mutableIntStateOf(0) }
    val cats = listOf("Cepat", "Layar", "Jaringan", "App", "Info", "Laporan", "Jadwal")
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cats.forEachIndexed { i, n -> Chip(n, cat == i) { cat = i } }
        }
        Box(Modifier.weight(1f)) {
            when (cat) {
                0 -> QuickTools(haze, shizuku)
                1 -> ScreenTools(haze, shizuku)
                2 -> NetTools(haze, shizuku)
                3 -> AppTools(haze, shizuku)
                4 -> InfoTools(haze)
                5 -> ReportTools(haze)
                else -> PlanTools(haze)
            }
        }
    }
}

// ---------------------------------------------------------------- Cepat
@Composable
private fun QuickTools(haze: HazeState, shizuku: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    Scroll {
        if (!shizuku) Text("Sebagian alat butuh Shizuku aktif (lihat tab Jendela).", color = C.Dim, fontSize = 12.sp)
        Acts.all.filter { it.key != "none" && it.key != "panel" }.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { a ->
                    Glass(Modifier.weight(1f).clickable { svc(ctx, a.key) }, haze) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(a.icon, null, tint = C.Cyan, modifier = Modifier.size(30.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(a.label, color = C.Text, fontSize = 12.sp)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Hemat daya ON", false) { scope.launch(Dispatchers.IO) { Tools.batterySaver(true); msg = "Hemat daya aktif" } }
            Chip("Hemat daya OFF", false) { scope.launch(Dispatchers.IO) { Tools.batterySaver(false); msg = "Hemat daya mati" } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Performa ON", false) { scope.launch(Dispatchers.IO) { msg = Tools.performance(true).ifBlank { "Mode performa aktif" } } }
            Chip("Performa OFF", false) { scope.launch(Dispatchers.IO) { msg = Tools.performance(false).ifBlank { "Mode performa mati" } } }
        }
        if (msg.isNotEmpty()) Text(msg, color = C.Cyan, fontSize = 12.sp)
    }
}

// ---------------------------------------------------------------- Layar
@Composable
private fun ScreenTools(haze: HazeState, shizuku: Boolean) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    var pending by remember { mutableIntStateOf(0) }
    var left by remember { mutableIntStateOf(0) }
    var night by remember { mutableFloatStateOf(prefs.gi("night_lv", 40).toFloat()) }
    var dim by remember { mutableFloatStateOf(prefs.gi("night_dim", 20).toFloat()) }
    LaunchedEffect(pending) {
        if (pending > 0) {
            left = 15
            while (left > 0 && pending > 0) { delay(1000); left-- }
            if (pending > 0) { withContext(Dispatchers.IO) { SysTools.resolution(100, 0, 0) }; pending = 0; msg = "Resolusi dikembalikan otomatis" }
        }
    }
    Scroll {
        Sec("Refresh rate", haze) {
            Chips(listOf("Otomatis", "60 Hz", "90 Hz", "120 Hz"), -1) { i ->
                scope.launch(Dispatchers.IO) { SysTools.refreshRate(intArrayOf(0, 60, 90, 120)[i]); msg = "Refresh rate diatur (Realme bisa menimpa)" }
            }
        }
        Sec("Resolusi layar", haze) {
            Chips(listOf("100%", "90%", "80%", "70%", "60%"), -1) { i ->
                val pct = intArrayOf(100, 90, 80, 70, 60)[i]
                scope.launch(Dispatchers.IO) {
                    val sc = ctx.resources.displayMetrics
                    SysTools.resolution(pct, minOf(sc.widthPixels, sc.heightPixels), maxOf(sc.widthPixels, sc.heightPixels))
                    pending = if (pct < 100) pct else 0
                    msg = if (pct < 100) "Resolusi $pct%. Konfirmasi dalam 15 detik." else "Resolusi normal"
                }
            }
            if (pending > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kembali otomatis dalam $left dtk", color = C.Red, fontSize = 12.sp)
                Chip("Pertahankan", true) { pending = 0; msg = "Resolusi dipertahankan" }
            }
        }
        Sec("Rotasi layar", haze) {
            Chips(listOf("Otomatis", "Landscape", "Portrait"), -1) { i -> scope.launch(Dispatchers.IO) { SysTools.rotation(i); msg = "Rotasi diatur" } }
        }
        Sec("Suara dan kecerahan", haze) { VolBrightMini() }
        Sec("Layar malam", haze) {
            Text("Kehangatan warna", color = C.Dim, fontSize = 12.sp)
            Slider(night, { night = it; prefs.si("night_lv", it.toInt()); svc(ctx, "night_apply") }, valueRange = 0f..100f, colors = SliderDefaults.colors(thumbColor = C.Cyan, activeTrackColor = C.Blue))
            Text("Peredup tambahan", color = C.Dim, fontSize = 12.sp)
            Slider(dim, { dim = it; prefs.si("night_dim", it.toInt()); svc(ctx, "night_apply") }, valueRange = 0f..80f, colors = SliderDefaults.colors(thumbColor = C.Cyan, activeTrackColor = C.Blue))
            Chip("Nyalakan/matikan layar malam", true) { svc(ctx, "night") }
        }
        if (!shizuku) Text("Refresh rate, resolusi, dan rotasi butuh Shizuku aktif.", color = C.Dim, fontSize = 12.sp)
        if (msg.isNotEmpty()) Text(msg, color = C.Cyan, fontSize = 12.sp)
    }
}

// ---------------------------------------------------------------- Jaringan
@Composable
private fun NetTools(haze: HazeState, shizuku: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    var test by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var saver by remember { mutableStateOf(false) }
    fun io(text: String, f: () -> Unit) { scope.launch(Dispatchers.IO) { f(); msg = text } }
    Scroll {
        Sec("Tombol cepat", haze) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Chip("WiFi ON", false) { io("WiFi dinyalakan") { SysTools.wifi(true) } }; Chip("WiFi OFF", false) { io("WiFi dimatikan") { SysTools.wifi(false) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Chip("Data ON", false) { io("Data seluler dinyalakan") { SysTools.mobileData(true) } }; Chip("Data OFF", false) { io("Data seluler dimatikan") { SysTools.mobileData(false) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Chip("Bluetooth ON", false) { io("Bluetooth dinyalakan") { SysTools.bluetooth(true) } }; Chip("Bluetooth OFF", false) { io("Bluetooth dimatikan") { SysTools.bluetooth(false) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Mode pesawat ON", false) { io("Mode pesawat dinyalakan") { SysTools.airplane(true) } }
                Chip("Mode pesawat OFF", false) { io("Mode pesawat dimatikan") { SysTools.airplane(false) } }
            }
            Chip("Reset sinyal (pesawat 3 detik)", true) { scope.launch(Dispatchers.IO) { SysTools.airplane(true); delay(3000); SysTools.airplane(false); msg = "Sinyal direset" } }
        }
        Sec("DNS pribadi (bisa mengurangi ping)", haze) {
            Chips(listOf("Otomatis", "Mati", "Google", "Cloudflare", "AdGuard"), -1) { i ->
                val v = listOf("auto", "off", "dns.google", "one.one.one.one", "dns.adguard.com")[i]
                io("DNS diatur: ${listOf("Otomatis", "Mati", "Google", "Cloudflare", "AdGuard")[i]}") { SysTools.dns(v) }
            }
        }
        Sec("Hemat data latar (Data Saver)", haze) {
            Chip(if (saver) "Hemat data: AKTIF" else "Hemat data: MATI", saver) { saver = !saver; io(if (saver) "App latar dibatasi" else "Batas dicabut") { SysTools.dataSaver(saver) } }
            Text("Mengurangi pemakaian internet app lain saat main, bisa membuat ping lebih stabil.", color = C.Dim, fontSize = 12.sp)
        }
        Sec("Tes kecepatan internet", haze) {
            Chip(if (busy) "Menguji..." else "Mulai tes", true) {
                if (!busy) { busy = true; test = "Menguji (±20 detik)..."; scope.launch(Dispatchers.IO) {
                    val r = Net.speedTest()
                    test = "Ping ${if (r.first < 0) "--" else "${r.first} ms"}  |  Unduh ${if (r.second < 0) "--" else "%.1f Mbps".format(r.second)}  |  Unggah ${if (r.third < 0) "--" else "%.1f Mbps".format(r.third)}"
                    busy = false
                } }
            }
            if (test.isNotEmpty()) Text(test, color = C.Cyan, fontSize = 13.sp)
        }
        if (!shizuku) Text("Sebagian tombol butuh Shizuku aktif.", color = C.Dim, fontSize = 12.sp)
        if (msg.isNotEmpty()) Text(msg, color = C.Cyan, fontSize = 12.sp)
    }
}

// ---------------------------------------------------------------- App
private class PkgRow(val pkg: String, val label: String, val system: Boolean, var enabled: Boolean)

@Composable
private fun AppTools(haze: HazeState, shizuku: Boolean) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    var ram by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var apps by remember { mutableStateOf<List<PkgRow>>(emptyList()) }
    var q by remember { mutableStateOf("") }
    var showSys by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<PkgRow?>(null) }
    var locks by remember { mutableStateOf(prefs.gs("lock_pkgs").split(",").filter { it.isNotEmpty() }.toSet()) }
    var pinTxt by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.Default) {
            val pm = ctx.packageManager
            pm.getInstalledApplications(0).map { PkgRow(it.packageName, pm.getApplicationLabel(it).toString(), (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0, it.enabled) }
                .filter { it.pkg != ctx.packageName }.sortedBy { it.label.lowercase() }
        }
    }
    Scroll {
        Sec("Pembersih cache", haze) {
            Chip("Bersihkan cache semua app", true) { scope.launch(Dispatchers.IO) { msg = "Membersihkan..."; SysTools.trimCaches(); msg = "Cache dibersihkan" } }
        }
        Sec("RAM per app", haze) {
            Chip("Muat daftar", true) { scope.launch(Dispatchers.IO) { ram = SysTools.ramList(); if (ram.isEmpty()) msg = "Daftar RAM tidak terbaca di HP ini" } }
            ram.forEach { (n, kb) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(n, color = C.Text, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("${kb / 1024} MB", color = C.Dim, fontSize = 12.sp)
                    Text("Hentikan", color = C.Red, fontSize = 12.sp, modifier = Modifier.clickable { scope.launch(Dispatchers.IO) { SysTools.stopApp(n.substringBefore(':')); msg = "$n dihentikan" } })
                }
            }
        }
        Sec("Kunci app dengan PIN", haze) {
            Text(if (Pin.isSet(prefs)) "PIN sudah diatur." else "Atur PIN dulu (4 sampai 8 angka).", color = C.Dim, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)).padding(8.dp)) {
                    if (pinTxt.isEmpty()) Text("PIN baru", color = C.Dim, fontSize = 13.sp)
                    BasicTextField(pinTxt, { if (it.all { c -> c.isDigit() } && it.length <= 8) pinTxt = it }, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 14.sp), cursorBrush = SolidColor(C.Cyan), modifier = Modifier.fillMaxWidth())
                }
                Chip("Simpan PIN", true) { if (pinTxt.length >= 4) { Pin.set(prefs, pinTxt); pinTxt = ""; msg = "PIN disimpan" } else msg = "Minimal 4 angka" }
            }
            Text("Pilih app yang dikunci lewat tombol Kunci di daftar bawah. Pengecekan jalan saat bubble FlowDeck aktif.", color = C.Dim, fontSize = 12.sp)
        }
        Sec("Manajer app", haze) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)).padding(8.dp)) {
                if (q.isEmpty()) Text("Cari app...", color = C.Dim, fontSize = 13.sp)
                BasicTextField(q, { q = it }, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 13.sp), cursorBrush = SolidColor(C.Cyan), modifier = Modifier.fillMaxWidth())
            }
            Chip(if (showSys) "App sistem: tampil" else "App sistem: sembunyi", showSys) { showSys = !showSys }
            apps.filter { (showSys || !it.system) && (q.isBlank() || it.label.contains(q, true) || it.pkg.contains(q, true)) }.take(40).forEach { a ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x14FFFFFF)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(a.label + if (a.system) "  (sistem)" else "", color = C.Text, fontSize = 13.sp, maxLines = 1)
                    Text(a.pkg, color = C.Dim, fontSize = 10.sp, maxLines = 1)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("Hentikan", false) { scope.launch(Dispatchers.IO) { SysTools.stopApp(a.pkg); msg = "${a.label} dihentikan" } }
                        Chip(if (a.enabled) "Bekukan" else "Aktifkan", false) {
                            scope.launch(Dispatchers.IO) { if (a.enabled) SysTools.freeze(a.pkg) else SysTools.unfreeze(a.pkg); a.enabled = !a.enabled; msg = if (a.enabled) "${a.label} aktif" else "${a.label} dibekukan"; apps = apps.toList() }
                        }
                        if (!a.system) Chip("Hapus", false) { confirm = a }
                        Chip(if (a.pkg in locks) "Terkunci" else "Kunci", a.pkg in locks) {
                            if (!Pin.isSet(prefs)) msg = "Atur PIN dulu" else { locks = if (a.pkg in locks) locks - a.pkg else locks + a.pkg; prefs.ss("lock_pkgs", locks.joinToString(",")) }
                        }
                    }
                }
            }
        }
        if (!shizuku) Text("Sebagian fitur butuh Shizuku aktif.", color = C.Dim, fontSize = 12.sp)
        if (msg.isNotEmpty()) Text(msg, color = C.Cyan, fontSize = 12.sp)
    }
    confirm?.let { a ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Hapus ${a.label}?") },
            text = { Text("App akan dihapus dari HP ini. Data app ikut hilang.") },
            confirmButton = { TextButton({ scope.launch(Dispatchers.IO) { SysTools.uninstall(a.pkg); msg = "${a.label} dihapus"; apps = apps.filter { it.pkg != a.pkg } }; confirm = null }) { Text("Hapus") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Batal") } }
        )
    }
}

// ---------------------------------------------------------------- Info perangkat
@Composable
private fun InfoTools(haze: HazeState) {
    val ctx = LocalContext.current
    var bat by remember { mutableStateOf(Sys.battery(ctx)) }
    var cur by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            bat = Sys.battery(ctx)
            cur = ctx.getSystemService(android.os.BatteryManager::class.java).getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            delay(3000)
        }
    }
    val st = StatFs(Environment.getDataDirectory().path)
    val total = st.totalBytes / 1073741824.0; val free = st.availableBytes / 1073741824.0
    val disp = ctx.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(0)
    Scroll {
        Sec("Perangkat", haze) {
            listOf(
                "Model" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "Android" to "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                "Chipset" to (Build.SOC_MODEL.takeIf { Build.VERSION.SDK_INT >= 31 && it.isNotBlank() && it != "unknown" } ?: Build.HARDWARE),
                "Inti CPU" to "${Runtime.getRuntime().availableProcessors()}",
                "RAM" to Tools.ram(ctx).removePrefix("RAM "),
                "Penyimpanan" to "%.1f GB bebas dari %.1f GB".format(free, total),
                "Layar" to "${ctx.resources.displayMetrics.widthPixels}x${ctx.resources.displayMetrics.heightPixels}, ${"%.0f".format(disp.refreshRate)} Hz",
                "Kernel" to (System.getProperty("os.version") ?: "-")
            ).forEach { (k, v) -> Row { Text(k, color = C.Dim, fontSize = 12.sp, modifier = Modifier.width(100.dp)); Text(v, color = C.Text, fontSize = 12.sp) } }
        }
        Sec("Baterai", haze) {
            listOf(
                "Level" to "${bat.first}%", "Suhu" to "${"%.1f".format(bat.second)}°C", "Status" to if (bat.third) "Mengisi" else "Tidak mengisi",
                "Arus" to "${cur / 1000} mA", "Perkiraan" to Sessions.etaText(ctx).removePrefix("Sisa waktu main: ")
            ).forEach { (k, v) -> Row { Text(k, color = C.Dim, fontSize = 12.sp, modifier = Modifier.width(100.dp)); Text(v, color = C.Text, fontSize = 12.sp) } }
        }
    }
}

// ---------------------------------------------------------------- Laporan sesi
@Composable
private fun Chart(values: List<Int>, color: Color, label: String, unit: String) {
    val v = values.filter { it >= 0 }
    Column {
        Text("$label  (maks ${v.maxOrNull() ?: 0}$unit, min ${v.minOrNull() ?: 0}$unit)", color = C.Dim, fontSize = 11.sp)
        Canvas(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x14FFFFFF))) {
            if (v.size < 2) return@Canvas
            val mx = (v.maxOrNull() ?: 1).coerceAtLeast(1).toFloat(); val mn = (v.minOrNull() ?: 0).toFloat()
            val rng = (mx - mn).coerceAtLeast(1f)
            for (i in 1 until v.size) {
                drawLine(color, Offset((i - 1) * size.width / (v.size - 1), size.height * (1 - (v[i - 1] - mn) / rng)), Offset(i * size.width / (v.size - 1), size.height * (1 - (v[i] - mn) / rng)), 2.dp.toPx())
            }
        }
    }
}

@Composable
private fun ReportTools(haze: HazeState) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var list by remember { mutableStateOf(Sessions.list(ctx)) }
    var sel by remember { mutableIntStateOf(0) }
    var limit by remember { mutableIntStateOf(prefs.gi("limit_min", 0)) }
    Scroll {
        Sec("Waktu main hari ini", haze) {
            Text("${Sessions.todayMinutes(ctx)} menit", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Batas harian (butuh PIN, tombol buka lewat PIN)", color = C.Dim, fontSize = 12.sp)
            Chips(listOf("Mati", "60 mnt", "120 mnt", "180 mnt"), listOf(0, 60, 120, 180).indexOf(limit)) { i ->
                if (i > 0 && !Pin.isSet(prefs)) return@Chips
                limit = listOf(0, 60, 120, 180)[i]; prefs.si("limit_min", limit)
            }
            if (!Pin.isSet(prefs)) Text("Atur PIN dulu di Tools, bagian App.", color = C.Red, fontSize = 12.sp)
        }
        Sec("Riwayat sesi", haze) {
            if (list.isEmpty()) Text("Belum ada sesi. Nyalakan Auto Game Mode di Setelan, lalu main game minimal 1 menit.", color = C.Dim, fontSize = 12.sp)
            list.take(10).forEachIndexed { i, s ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (sel == i) Color(0x22FFFFFF) else Color(0x0DFFFFFF)).clickable { sel = i }.padding(10.dp)) {
                    Text("${s.label}  ·  ${s.durMin} mnt", color = C.Text, fontSize = 13.sp)
                    Text(SimpleDateFormat("d MMM HH:mm", Locale("id", "ID")).format(Date(s.start)) + "  ·  FPS rata-rata ${if (s.avgFps < 0) "--" else s.avgFps}  ·  suhu maks ${s.maxTemp}°C  ·  baterai -${s.battDrop}%", color = C.Dim, fontSize = 11.sp)
                }
            }
            list.getOrNull(sel)?.let { s ->
                Chart(s.fps, C.Green, "FPS", "")
                Chart(s.temp, C.Red, "Suhu", "°C")
                Chart(s.batt, C.Cyan, "Baterai", "%")
            }
            if (list.isNotEmpty()) Chip("Hapus riwayat", false) { prefs.ss("sessions", "[]"); list = emptyList() }
        }
    }
}

// ---------------------------------------------------------------- Jadwal dan pengingat
@Composable
private fun PlanTools(haze: HazeState) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var hh by remember { mutableIntStateOf(22) }
    var mm by remember { mutableIntStateOf(0) }
    var act by remember { mutableIntStateOf(0) }
    var evText by remember { mutableStateOf("") }
    val acts = listOf("dnd_on" to "DND ON", "dnd_off" to "DND OFF", "perf_on" to "Performa ON", "perf_off" to "Performa OFF", "ram" to "Bersihkan RAM", "saver_on" to "Hemat ON", "saver_off" to "Hemat OFF")
    var sched by remember { mutableStateOf(prefs.gs("sched", "[]")) }
    var events by remember { mutableStateOf(prefs.gs("events", "[]")) }
    var eye by remember { mutableIntStateOf(prefs.gi("eye_min", 0)) }
    var brk by remember { mutableIntStateOf(prefs.gi("break_min", 0)) }
    fun arr(s: String) = try { JSONArray(s) } catch (e: Throwable) { JSONArray() }
    Scroll {
        Sec("Jadwal otomatis", haze) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("-", false) { hh = (hh + 23) % 24 }; Text("%02d".format(hh), color = C.Text, fontSize = 18.sp); Chip("+", false) { hh = (hh + 1) % 24 }
                Text(":", color = C.Text); Chip("-", false) { mm = (mm + 55) % 60 }; Text("%02d".format(mm), color = C.Text, fontSize = 18.sp); Chip("+", false) { mm = (mm + 5) % 60 }
            }
            Chips(acts.map { it.second }, act) { act = it }
            Chip("Tambah jadwal", true) {
                val a = arr(sched); a.put(JSONObject().put("h", hh).put("m", mm).put("d", 127).put("a", acts[act].first)); sched = a.toString(); prefs.ss("sched", sched)
            }
            val a = arr(sched)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("%02d:%02d  %s".format(o.getInt("h"), o.getInt("m"), acts.firstOrNull { it.first == o.getString("a") }?.second ?: o.getString("a")), color = C.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("Hapus", color = C.Red, fontSize = 12.sp, modifier = Modifier.clickable { val n = JSONArray(); for (j in 0 until a.length()) if (j != i) n.put(a.get(j)); sched = n.toString(); prefs.ss("sched", sched) })
                }
            }
            Text("Jadwal dijalankan selama bubble FlowDeck aktif.", color = C.Dim, fontSize = 12.sp)
        }
        Sec("Pengingat event game", haze) {
            Text("Pakai jam yang sama dengan di atas.", color = C.Dim, fontSize = 12.sp)
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)).padding(8.dp)) {
                if (evText.isEmpty()) Text("Contoh: Event harian dimulai", color = C.Dim, fontSize = 13.sp)
                BasicTextField(evText, { evText = it }, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 13.sp), cursorBrush = SolidColor(C.Cyan), modifier = Modifier.fillMaxWidth())
            }
            Chip("Tambah pengingat", true) {
                if (evText.isNotBlank()) { val a = arr(events); a.put(JSONObject().put("h", hh).put("m", mm).put("t", evText.trim())); events = a.toString(); prefs.ss("events", events); evText = "" }
            }
            val a = arr(events)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("%02d:%02d  %s".format(o.getInt("h"), o.getInt("m"), o.getString("t")), color = C.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("Hapus", color = C.Red, fontSize = 12.sp, modifier = Modifier.clickable { val n = JSONArray(); for (j in 0 until a.length()) if (j != i) n.put(a.get(j)); events = n.toString(); prefs.ss("events", events) })
                }
            }
        }
        Sec("Pengingat istirahat", haze) {
            Text("Istirahat mata (20-20-20)", color = C.Dim, fontSize = 12.sp)
            Chips(listOf("Mati", "20 mnt", "30 mnt", "60 mnt"), listOf(0, 20, 30, 60).indexOf(eye)) { eye = listOf(0, 20, 30, 60)[it]; prefs.si("eye_min", eye) }
            Text("Istirahat saat main game", color = C.Dim, fontSize = 12.sp)
            Chips(listOf("Mati", "30 mnt", "45 mnt", "60 mnt"), listOf(0, 30, 45, 60).indexOf(brk)) { brk = listOf(0, 30, 45, 60)[it]; prefs.si("break_min", brk) }
        }
        Sec("To-do", haze) { TodoMini() }
        Sec("Teks cepat", haze) { SnippetMini { false } }
    }
}
