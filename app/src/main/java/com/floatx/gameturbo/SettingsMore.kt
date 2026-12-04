package com.floatx.gameturbo

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Composable
private fun Sec2(title: String, haze: HazeState, content: @Composable ColumnScope.() -> Unit) {
    Glass(Modifier.fillMaxWidth(), haze) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = C.Text, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun Pick(items: List<String>, sel: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, n -> Chip(n, sel == i) { onPick(i) } }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Chip(label + if (value) ": AKTIF" else ": MATI", value) { onChange(!value) }
}

@Composable
private fun ProfileEditor(pkg: String, name: String) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var f by remember { mutableStateOf(Profiles.load(prefs, pkg)) }
    var v by remember { mutableIntStateOf(0) }
    fun upd(block: Profile.() -> Unit) { f.block(); Profiles.save(prefs, pkg, f); v++ }
    @Suppress("UNUSED_VARIABLE") val t = v
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Profil: $name", color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("RAM", f.ram) { upd { ram = !ram } }
            Chip("Jangan ganggu", f.dnd) { upd { dnd = !dnd } }
            Chip("Performa", f.perf) { upd { perf = !perf } }
            Chip("Hemat data", f.data) { upd { data = !data } }
            Chip("Monitor", f.hud) { upd { hud = !hud } }
            Chip("Crosshair", f.xh) { upd { xh = !xh } }
            Chip("Rekam otomatis", f.rec) { upd { rec = !rec } }
        }
        Text("Rotasi", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("Biarkan", "Landscape", "Portrait"), f.rotate) { upd { rotate = it } }
        Text("Refresh rate", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("Biarkan", "60", "90", "120"), listOf(0, 60, 90, 120).indexOf(f.refresh)) { upd { refresh = listOf(0, 60, 90, 120)[it] } }
        Text("Resolusi", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("100%", "90%", "80%", "70%"), listOf(100, 90, 80, 70).indexOf(f.res)) { upd { res = listOf(100, 90, 80, 70)[it] } }
        Text("Kecerahan", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("Biarkan", "30%", "50%", "70%", "100%"), listOf(-1, 30, 50, 70, 100).indexOf(f.bright)) { upd { bright = listOf(-1, 30, 50, 70, 100)[it] } }
    }
}

/** Pengaturan tambahan untuk tab Setelan. */
@Composable
fun MoreSettings(haze: HazeState) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var v by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val t = v
    fun reload() { svc(ctx, "reload"); v++ }
    var msg by remember { mutableStateOf("") }
    var games by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var editPkg by remember { mutableStateOf("default") }
    LaunchedEffect(Unit) { games = withContext(Dispatchers.Default) { Apps.load(ctx).filter { it.game } } }

    val imgPick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }; prefs.ss("img_uri", uri.toString()); msg = "Gambar dipilih. Buka lewat aksi Gambar/peta." }
    }
    val exp = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            val o = JSONObject()
            prefs.all().forEach { (k, x) ->
                when (x) {
                    is String -> o.put(k, JSONObject().put("t", "s").put("v", x))
                    is Int -> o.put(k, JSONObject().put("t", "i").put("v", x))
                    is Boolean -> o.put(k, JSONObject().put("t", "b").put("v", x))
                    is Long -> o.put(k, JSONObject().put("t", "l").put("v", x))
                    is Float -> o.put(k, JSONObject().put("t", "f").put("v", x.toDouble()))
                    is Set<*> -> o.put(k, JSONObject().put("t", "ss").put("v", JSONArray(x.map { it.toString() })))
                }
            }
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(o.toString().toByteArray()) }
            msg = "Cadangan disimpan"
        }
    }
    val imp = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            try {
                val o = JSONObject(ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: "{}")
                val e = prefs.edit()
                o.keys().forEach { k ->
                    val x = o.getJSONObject(k)
                    when (x.getString("t")) {
                        "s" -> e.putString(k, x.getString("v")); "i" -> e.putInt(k, x.getInt("v")); "b" -> e.putBoolean(k, x.getBoolean("v"))
                        "l" -> e.putLong(k, x.getLong("v")); "f" -> e.putFloat(k, x.getDouble("v").toFloat())
                        "ss" -> { val a = x.getJSONArray("v"); e.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                    }
                }
                e.apply(); msg = "Cadangan dipulihkan. Buka ulang aplikasi."
            } catch (ex: Throwable) { msg = "Gagal memulihkan: ${ex.message}" }
        }
    }

    Sec2("Intro", haze) {
        Pick(listOf("Setiap buka", "Sekali saja", "Mati"), prefs.gi("intro_mode", 0)) { prefs.si("intro_mode", it); v++ }
        Text("Video intro diputar apa adanya dengan suara aslinya. Ketuk layar untuk melewati.", color = C.Dim, fontSize = 12.sp)
    }
    Sec2("Transparansi jendela", haze) {
        Toggle("Auto-transparan saat diam", prefs.gb("afade", true)) { prefs.sb("afade", it); v++ }
        Text("Tingkat transparan", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("20%", "35%", "50%"), listOf(20, 35, 50).indexOf(prefs.gi("afl", 35))) { prefs.si("afl", listOf(20, 35, 50)[it]); v++ }
        Text("Mulai memudar setelah", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("2 dtk", "4 dtk", "8 dtk"), listOf(2, 4, 8).indexOf(prefs.gi("aidle", 4))) { prefs.si("aidle", listOf(2, 4, 8)[it]); v++ }
        Toggle("Tahan bubble untuk mengintip", prefs.gb("b_holdpeek", false)) { prefs.sb("b_holdpeek", it); v++ }
        Toggle("Kocok HP untuk tombol panik", prefs.gb("shake_panic", false)) { prefs.sb("shake_panic", it); reload() }
        Chip("Atur zona aman (area kontrol game)", true) { svc(ctx, "zone_edit") }
    }
    Sec2("Bubble", haze) {
        Text("Tampilan", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("Mata", "Bola", "Huruf F"), prefs.gi("b_style", 0)) { prefs.si("b_style", it); reload() }
        Text("Ukuran", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("Kecil", "Sedang", "Besar"), prefs.gi("b_size", 1)) { prefs.si("b_size", it); reload() }
        Text("Kejelasan bubble", color = C.Dim, fontSize = 11.sp)
        var op by remember { mutableFloatStateOf(prefs.gi("b_op", 100).toFloat()) }
        Slider(op, { op = it }, valueRange = 30f..100f, onValueChangeFinished = { prefs.si("b_op", op.toInt()); reload() }, colors = SliderDefaults.colors(thumbColor = C.Cyan, activeTrackColor = C.Blue))
        Toggle("Menempel ke tepi layar", prefs.gb("b_snap", true)) { prefs.sb("b_snap", it); v++ }
        Toggle("Setengah bersembunyi saat diam", prefs.gb("b_hide", true)) { prefs.sb("b_hide", it); reload() }
        val gl = listOf("radial", "panel", "shot", "rec_toggle", "panic", "peek", "split", "browser", "close_all", "none")
        fun gname(k: String) = if (k == "radial") "Menu radial" else Acts.find(k)?.label ?: k
        Chip("Ketuk: ${gname(prefs.gs("g_tap", "radial"))}", false) { prefs.ss("g_tap", gl[(gl.indexOf(prefs.gs("g_tap", "radial")) + 1) % gl.size]); v++ }
        Chip("Ketuk 2x: ${gname(prefs.gs("g_dbl", "panic"))}", false) { prefs.ss("g_dbl", gl[(gl.indexOf(prefs.gs("g_dbl", "panic")) + 1) % gl.size]); v++ }
        Chip("Tahan: ${gname(prefs.gs("g_long", "shot"))}", false) { prefs.ss("g_long", gl[(gl.indexOf(prefs.gs("g_long", "shot")) + 1) % gl.size]); v++ }
        Text("Isi menu radial (maks 8, ketuk untuk pasang atau lepas)", color = C.Dim, fontSize = 11.sp)
        val cur = prefs.gs("radial", Acts.DEFAULT_RADIAL).split(",").filter { it.isNotEmpty() }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Acts.all.filter { it.key != "none" }.forEach { a ->
                Chip(a.label, a.key in cur) {
                    val n = if (a.key in cur) cur - a.key else if (cur.size < 8) cur + a.key else cur
                    prefs.ss("radial", n.joinToString(",")); v++
                }
            }
        }
        Chip("Terapkan perubahan bubble", true) { reload() }
        Toggle("Bubble menyala saat FlowDeck mulai", prefs.gb("b_on", true)) { prefs.sb("b_on", it); v++ }
    }
    Sec2("Sidebar pinggir layar", haze) {
        Pick(listOf("Kiri", "Kanan"), prefs.gi("sb_edge", 0)) { prefs.si("sb_edge", it); v++ }
        Chip("Nyalakan atau matikan sidebar", true) { svc(ctx, "sidebar") }
    }
    Sec2("Perekaman dan screenshot", haze) {
        Text("Kualitas rekam", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("Hemat 4 Mbps", "Sedang 8 Mbps", "Tinggi 12 Mbps"), prefs.gi("rec_q", 1)) { prefs.si("rec_q", it); v++ }
        Text("Ukuran rekam", color = C.Dim, fontSize = 11.sp)
        Pick(listOf("100%", "75%", "50%"), prefs.gi("rec_s", 0)) { prefs.si("rec_s", it); v++ }
        Toggle("Sembunyikan bubble saat merekam", prefs.gb("rec_hide", false)) { prefs.sb("rec_hide", it); v++ }
        Toggle("Buka screenshot di jendela editor", prefs.gb("shot_edit", true)) { prefs.sb("shot_edit", it); v++ }
        Text("Perekam layar FlowDeck merekam seluruh layar, termasuk bubble dan jendela. Tanpa suara game.", color = C.Dim, fontSize = 12.sp)
    }
    Sec2("Notifikasi mengintip", haze) {
        Pick(listOf("Mati", "Saat bermain", "Selalu"), prefs.gi("peek_mode", 0)) { prefs.si("peek_mode", it); v++ }
        Chip("Beri akses notifikasi", !NotifHub.hasAccess(ctx)) { NotifHub.openAccessSettings(ctx) }
        Text("Lencana kecil muncul di atas game, bisa dibalas langsung atau dibuka sebagai jendela.", color = C.Dim, fontSize = 12.sp)
    }
    Sec2("Auto Game Mode", haze) {
        Toggle("Auto Game Mode", prefs.gb("auto_game", false)) { prefs.sb("auto_game", it); v++ }
        Toggle("Semua game terdeteksi", prefs.gb("auto_all", true)) { prefs.sb("auto_all", it); v++ }
        Text("Profil dipasang otomatis saat game dibuka dan dicabut saat keluar. Pilih profil untuk diedit:", color = C.Dim, fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Bawaan", editPkg == "default") { editPkg = "default" }
            games.forEach { g -> Chip(g.label, editPkg == g.pkg) { editPkg = g.pkg } }
        }
        key(editPkg) { ProfileEditor(editPkg, if (editPkg == "default") "Bawaan (semua game)" else games.firstOrNull { it.pkg == editPkg }?.label ?: editPkg) }
        if (editPkg != "default") {
            val chosen = prefs.gs("auto_pkgs").split(",").filter { it.isNotEmpty() }
            Chip(if (editPkg in chosen) "Game ini: diikutkan" else "Ikutkan game ini", editPkg in chosen) {
                prefs.ss("auto_pkgs", (if (editPkg in chosen) chosen - editPkg else chosen + editPkg).joinToString(",")); v++
            }
        }
    }
    Sec2("Pelindung suhu dan baterai", haze) {
        Toggle("Peringatan HP panas", prefs.gb("guard_on", true)) { prefs.sb("guard_on", it); v++ }
        Pick(listOf("40°C", "42°C", "45°C"), listOf(40, 42, 45).indexOf(prefs.gi("guard_temp", 42))) { prefs.si("guard_temp", listOf(40, 42, 45)[it]); v++ }
        Toggle("Otomatis hemat daya saat panas", prefs.gb("guard_saver", false)) { prefs.sb("guard_saver", it); v++ }
        Toggle("Ingatkan cabut charger di 80%", prefs.gb("guard_full", false)) { prefs.sb("guard_full", it); v++ }
    }
    Sec2("Gambar mengambang", haze) {
        Chip("Pilih gambar atau peta", true) { imgPick.launch(arrayOf("image/*")) }
        Text("Buka lewat aksi Gambar/peta di bubble. Zoom dan geser dengan dua jari, coret dengan satu jari.", color = C.Dim, fontSize = 12.sp)
    }
    Sec2("Pembaruan", haze) { UpdateSection() }
    Sec2("Cadangkan dan pulihkan", haze) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Cadangkan", true) { exp.launch("flowdeck_backup.json") }
            Chip("Pulihkan", false) { imp.launch(arrayOf("application/json", "*/*")) }
        }
    }
    if (msg.isNotEmpty()) Text(msg, color = C.Cyan, fontSize = 12.sp)
}
