package com.floatx.gameturbo

import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

class ActDef(val key: String, val label: String, val icon: ImageVector)

object Acts {
    const val DEFAULT_RADIAL = "panel,browser,split,shot,rec_toggle,panic,peek,close_all"
    val all = listOf(
        ActDef("panel", "Panel", Icons.Rounded.GridView),
        ActDef("browser", "Browser", Icons.Rounded.Public),
        ActDef("split", "Bagi layar", Icons.Rounded.VerticalSplit),
        ActDef("shot", "Screenshot", Icons.Rounded.PhotoCamera),
        ActDef("rec_toggle", "Rekam", Icons.Rounded.Videocam),
        ActDef("clip_toggle", "Clip instan", Icons.Rounded.ContentCut),
        ActDef("clip_save", "Simpan clip", Icons.Rounded.Save),
        ActDef("panic", "Panik", Icons.Rounded.VisibilityOff),
        ActDef("peek", "Mode intip", Icons.Rounded.Visibility),
        ActDef("draw", "Kuas layar", Icons.Rounded.Brush),
        ActDef("night", "Layar malam", Icons.Rounded.NightsStay),
        ActDef("lock_touch", "Kunci sentuh", Icons.Rounded.TouchApp),
        ActDef("nav", "Navigasi", Icons.Rounded.Layers),
        ActDef("sidebar", "Sidebar", Icons.Rounded.MenuOpen),
        ActDef("hud_toggle", "Monitor", Icons.Rounded.Speed),
        ActDef("xh_toggle", "Crosshair", Icons.Rounded.GpsFixed),
        ActDef("clock_toggle", "Jam gaming", Icons.Rounded.Schedule),
        ActDef("widget_batt", "Widget baterai", Icons.Rounded.BatteryStd),
        ActDef("widget_ping", "Widget ping", Icons.Rounded.NetworkCheck),
        ActDef("qr", "Pindai QR", Icons.Rounded.QrCodeScanner),
        ActDef("image", "Gambar/peta", Icons.Rounded.Image),
        ActDef("ram", "Bersihkan RAM", Icons.Rounded.Memory),
        ActDef("dnd", "Jangan ganggu", Icons.Rounded.Bedtime),
        ActDef("game_toggle", "Mode bermain", Icons.Rounded.SportsEsports),
        ActDef("zone_edit", "Zona aman", Icons.Rounded.CropFree),
        ActDef("close_all", "Tutup semua", Icons.Rounded.Close),
        ActDef("none", "Tidak ada", Icons.Rounded.Block)
    )
    fun find(k: String) = all.firstOrNull { it.key == k }
}

// ============================================================ bubble dengan menu radial
class BubbleKit(private val h: Host) {
    var open by mutableStateOf(false)
    var tucked by mutableStateOf(false)
    private var view: View? = null
    private var lp: WindowManager.LayoutParams? = null
    private var closedXY = 0 to 0
    private var tuckRun: Runnable? = null
    private var slotsList: List<Float> = emptyList()
    private val rad = 88
    private val bDp: Int get() = intArrayOf(44, 54, 66)[h.prefs.gi("b_size", 1).coerceIn(0, 2)]
    private val bPx: Int get() = h.dp(bDp)
    private fun opacity() = h.prefs.gi("b_op", 100).coerceIn(30, 100) / 100f
    val shown get() = view != null

    fun show() {
        if (view != null) return
        val sc = h.screen()
        val l = h.params(bPx, bPx, sc.width() - bPx, sc.height() / 3)
        l.alpha = opacity()
        val v = h.compose { BubbleUI() }
        if (h.add(v, l)) { view = v; lp = l; scheduleTuck() }
    }

    fun remove() { tuckRun?.let { h.main.removeCallbacks(it) }; h.remove(view); view = null; lp = null; open = false; tucked = false }
    fun refresh() { remove(); show() }
    fun setVisible(b: Boolean) { view?.visibility = if (b) View.VISIBLE else View.GONE }

    private fun scheduleTuck() {
        tuckRun?.let { h.main.removeCallbacks(it) }
        if (!h.prefs.gb("b_hide", true) || open) return
        val r = Runnable { tuck() }
        tuckRun = r; h.main.postDelayed(r, 3000)
    }

    private fun tuck() {
        val l = lp ?: return
        if (open || tucked) return
        val sc = h.screen()
        val left = l.x + bPx / 2 < sc.width() / 2
        val tx = if (left) -bPx / 2 else sc.width() - bPx / 2
        h.animate(l.x, tx) { l.x = it; h.update(view, l) }
        l.alpha = minOf(opacity(), 0.6f); h.update(view, l); tucked = true
    }

    private fun untuck() {
        val l = lp ?: return
        if (!tucked) { scheduleTuck(); return }
        val sc = h.screen()
        val left = l.x + bPx / 2 < sc.width() / 2
        val tx = if (left) 0 else sc.width() - bPx
        h.animate(l.x, tx) { l.x = it; h.update(view, l) }
        l.alpha = opacity(); h.update(view, l); tucked = false; scheduleTuck()
    }

    private fun snapEdge() {
        val l = lp ?: return
        if (!h.prefs.gb("b_snap", true) || open) return
        val sc = h.screen()
        val tx = if (l.x + bPx / 2 < sc.width() / 2) 0 else sc.width() - bPx
        h.animate(l.x, tx) { l.x = it; h.update(view, l) }
    }

    private fun radialKeys(): List<String> =
        h.prefs.gs("radial", Acts.DEFAULT_RADIAL).split(",").filter { it.isNotEmpty() && Acts.find(it) != null }.take(8)

    private fun slots(n: Int, cx: Int, cy: Int, sc: android.graphics.Rect): List<Float> {
        val r = h.dp(rad).toFloat(); val item = h.dp(24).toFloat()
        val cand = (0 until 12).map { -90f + it * 30f }.filter { a ->
            val x = cx + r * cos(Math.toRadians(a.toDouble())); val y = cy + r * sin(Math.toRadians(a.toDouble()))
            x >= item && x <= sc.width() - item && y >= item && y <= sc.height() - item
        }
        if (cand.size <= n) return cand
        return List(n) { cand[it * (cand.size - 1) / (n - 1).coerceAtLeast(1)] }
    }

    fun toggleRadial() = if (open) closeRadial() else openRadial()

    private fun openRadial() {
        val l = lp ?: return
        tuckRun?.let { h.main.removeCallbacks(it) }
        if (tucked) { val sc0 = h.screen(); l.x = if (l.x + bPx / 2 < sc0.width() / 2) 0 else sc0.width() - bPx; tucked = false }
        closedXY = l.x to l.y
        val sc = h.screen(); val s = bPx + 2 * h.dp(rad)
        val cx = l.x + bPx / 2; val cy = l.y + bPx / 2
        slotsList = slots(radialKeys().size, cx, cy, sc)
        l.width = s; l.height = s; l.x = cx - s / 2; l.y = cy - s / 2; l.alpha = 1f
        h.update(view, l); open = true
    }

    fun closeRadial() {
        val l = lp ?: return
        l.width = bPx; l.height = bPx; l.x = closedXY.first; l.y = closedXY.second; l.alpha = opacity()
        h.update(view, l); open = false; scheduleTuck()
    }

    private fun gesture(pref: String, def: String) {
        val k = h.prefs.gs(pref, def)
        if (k == "radial") toggleRadial() else if (k != "none") h.dispatch(k)
    }

    @Composable
    private fun BubbleUI() {
        val keys = remember(open) { radialKeys() }
        val style = h.prefs.gi("b_style", 0)
        Box(Modifier.fillMaxSize()) {
            if (open) {
                Box(Modifier.fillMaxSize().clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { closeRadial() })
                keys.forEachIndexed { i, k ->
                    val a = slotsList.getOrNull(i) ?: return@forEachIndexed
                    val def = Acts.find(k) ?: return@forEachIndexed
                    val dx = (rad * cos(Math.toRadians(a.toDouble()))).toFloat(); val dy = (rad * sin(Math.toRadians(a.toDouble()))).toFloat()
                    Box(
                        Modifier.align(Alignment.Center).offset(dx.dp, dy.dp).size(46.dp).clip(CircleShape)
                            .background(Color(0xF21C1C1F)).border(1.5.dp, C.Cyan, CircleShape)
                            .clickable { closeRadial(); h.dispatch(k) },
                        contentAlignment = Alignment.Center
                    ) { Icon(def.icon, def.label, tint = C.Text, modifier = Modifier.size(22.dp)) }
                }
            }
            Box(
                Modifier.align(Alignment.Center).size(bDp.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                untuck()
                                if (h.prefs.gb("b_holdpeek", false)) { h.dispatch("peek_hold_down"); tryAwaitRelease(); h.dispatch("peek_hold_up") }
                            },
                            onTap = { gesture("g_tap", "radial") },
                            onDoubleTap = { gesture("g_dbl", "panic") },
                            onLongPress = { gesture("g_long", "shot") }
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { untuck(); if (open) closeRadial() },
                            onDragEnd = { snapEdge(); scheduleTuck() },
                            onDrag = { c, d ->
                                c.consume()
                                lp?.let { l ->
                                    val sc = h.screen()
                                    l.x = (l.x + d.x.toInt()).coerceIn(-bPx / 2, sc.width() - bPx / 2)
                                    l.y = (l.y + d.y.toInt()).coerceIn(0, sc.height() - bPx)
                                    h.update(view, l)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                when (style) {
                    1 -> Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF1C1C1F)).border(2.dp, C.Cyan, CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(C.Cyan))
                    }
                    2 -> Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF1C1C1F)).border(2.dp, C.Cyan, CircleShape), contentAlignment = Alignment.Center) {
                        Text("F", color = C.Cyan, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    }
                    else -> Image(painterResource(R.drawable.logo), null, Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)))
                }
            }
        }
    }
}

// ============================================================ sidebar di pinggir layar
class SidebarKit(private val h: Host, private val favs: () -> List<AppItem>) {
    var open by mutableStateOf(false)
    private var view: View? = null
    private var lp: WindowManager.LayoutParams? = null
    val on get() = view != null

    fun toggle() = if (on) hide() else show()

    fun show() {
        if (on) return
        val left = h.prefs.gi("sb_edge", 0) == 0
        val l = h.params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, 0, h.screen().height() / 3,
            gravity = android.view.Gravity.TOP or (if (left) android.view.Gravity.START else android.view.Gravity.END))
        val v = h.compose { SideUI(left) }
        if (h.add(v, l)) { view = v; lp = l }
    }

    fun hide() { h.remove(view); view = null; lp = null; open = false }

    @Composable
    private fun SideUI(left: Boolean) {
        LaunchedEffect(open) { if (open) { delay(6000); open = false } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!left && open) Panel()
            Box(
                Modifier.size(18.dp, 96.dp).clip(RoundedCornerShape(9.dp)).background(C.Blue.copy(alpha = 0.8f))
                    .pointerInput(Unit) { detectTapGestures { open = !open } }
                    .pointerInput(Unit) {
                        detectDragGestures { c, d ->
                            c.consume()
                            lp?.let { l -> l.y = (l.y + d.y.toInt()).coerceIn(0, h.screen().height() - h.dp(120)); h.update(view, l) }
                            if ((left && d.x > 6) || (!left && d.x < -6)) open = true
                        }
                    },
                contentAlignment = Alignment.Center
            ) { Icon(if (left == open) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
            if (left && open) Panel()
        }
    }

    @Composable
    private fun Panel() {
        Glass(Modifier.padding(horizontal = 4.dp), corner = 18.dp) {
            Column(Modifier.padding(8.dp).width(58.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                favs().take(6).forEach { a ->
                    Image(a.icon, a.label, Modifier.size(42.dp).clip(RoundedCornerShape(11.dp)).clickable { open = false; h.dispatch("open:${a.pkg}|${a.label}") })
                }
                listOf("panel" to Icons.Rounded.GridView, "shot" to Icons.Rounded.PhotoCamera, "rec_toggle" to Icons.Rounded.Videocam, "panic" to Icons.Rounded.VisibilityOff).forEach { (k, ic) ->
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0x22FFFFFF)).clickable { open = false; h.dispatch(k) }, contentAlignment = Alignment.Center) {
                        Icon(ic, null, tint = C.Text, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

// ============================================================ panel utama
class PanelKit(private val h: Host, private val eng: FloatEngine, private val favs: () -> List<AppItem>) {
    private var view: View? = null
    private var lp: WindowManager.LayoutParams? = null
    val on get() = view != null

    fun toggle() = if (on) hide() else show()

    fun show() {
        if (on) return
        val sc = h.screen()
        val w = minOf(h.dp(340), sc.width() - h.dp(16)); val hh = (sc.height() * 0.82f).toInt()
        val l = h.params(w, hh, (sc.width() - w) / 2, (sc.height() - hh) / 2)
        val v = h.compose { PanelUI() }
        if (h.add(v, l)) { view = v; lp = l }
    }

    fun hide() { h.remove(view); view = null; lp = null }
    private fun focus(on: Boolean) { lp?.let { h.setFocusable(view, it, on) } }

    @Composable
    private fun PanelUI() {
        var mini by remember { mutableStateOf<String?>(null) }
        val prefs = remember { Prefs(h.ctx) }
        val items = eng.items.value
        LaunchedEffect(mini) { focus(mini in listOf("notes", "todo", "snippet")) }
        Glass(Modifier.fillMaxSize(), corner = 20.dp) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("FlowDeck", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.Close, null, tint = C.Red, modifier = Modifier.size(22.dp).clickable { hide() })
                }
                Text("Aplikasi favorit", color = C.Dim, fontSize = 12.sp)
                val fl = favs()
                if (fl.isEmpty()) Text("Belum ada favorit. Tandai bintang di tab Aplikasi.", color = C.Dim, fontSize = 12.sp)
                fl.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { a ->
                            Column(Modifier.width(64.dp).clickable { h.dispatch("open:${a.pkg}|${a.label}") }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(a.icon, a.label, Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)))
                                Text(a.label, color = C.Text, fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                }
                Text("Aksi cepat", color = C.Dim, fontSize = 12.sp)
                Acts.all.filter { it.key != "panel" && it.key != "none" }.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { a -> Box(Modifier.weight(1f)) { Chip(a.label, false) { h.dispatch(a.key) } } }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Text("Jendela mini", color = C.Dim, fontSize = 12.sp)
                listOf(
                    listOf("notes" to "Catatan", "calc" to "Kalkulator", "clock" to "Jam"),
                    listOf("timer" to "Timer", "stopwatch" to "Stopwatch", "todo" to "To-do"),
                    listOf("music" to "Musik", "video" to "Video", "volbr" to "Suara & layar"),
                    listOf("flash" to "Senter", "snippet" to "Teks cepat")
                ).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (k, l) -> Box(Modifier.weight(1f)) { Chip(l, mini == k) { mini = if (mini == k) null else k } } }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                when (mini) {
                    "notes" -> NotesMini(prefs)
                    "calc" -> CalcMini()
                    "clock" -> ClockMini()
                    "timer" -> TimerMini()
                    "stopwatch" -> StopwatchMini()
                    "todo" -> TodoMini()
                    "music" -> MusicFull()
                    "video" -> VideoPlus(prefs)
                    "volbr" -> VolBrightMini()
                    "flash" -> FlashMini()
                    "snippet" -> SnippetMini { eng.typeToTop(it) }
                }
                if (items.isNotEmpty()) {
                    Text("Jendela aktif (${items.size})", color = C.Dim, fontSize = 12.sp)
                    items.forEach { (id, name, min) ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x22FFFFFF)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(name, color = C.Text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
                            if (min) Text("Buka", color = C.Cyan, fontSize = 12.sp, modifier = Modifier.clickable { eng.wins.firstOrNull { it.id == id }?.let { eng.restore(it) } })
                            Text("Tutup", color = C.Red, fontSize = 12.sp, modifier = Modifier.clickable { eng.closeById(id) })
                        }
                    }
                }
                Text("Layout tersimpan", color = C.Dim, fontSize = 12.sp)
                var names by remember { mutableStateOf(eng.layoutNames()) }
                Chip("Simpan susunan jendela sekarang", true) { eng.saveLayout("Layout ${names.size + 1}"); names = eng.layoutNames() }
                names.forEach { n ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x22FFFFFF)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(n, color = C.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("Buka", color = C.Cyan, fontSize = 12.sp, modifier = Modifier.clickable { eng.openLayout(n); hide() })
                        Text("Hapus", color = C.Red, fontSize = 12.sp, modifier = Modifier.clickable { eng.deleteLayout(n); names = eng.layoutNames() })
                    }
                }
            }
        }
    }
}
