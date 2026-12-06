package com.floatx.gameturbo

import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class InkStroke(val color: Int, val width: Float = 0f) { val pts = mutableStateListOf<Offset>() }

fun DrawScope.drawInk(s: InkStroke, w: Float) {
    if (s.pts.size < 2) return
    val p = Path(); p.moveTo(s.pts[0].x, s.pts[0].y)
    for (i in 1 until s.pts.size) p.lineTo(s.pts[i].x, s.pts[i].y)
    drawPath(p, Color(s.color), style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

// ---------------------------------------------------------------- Lencana (notifikasi mengintip, peringatan, hasil QR)
class BadgeItem(
    val id: Int, val title: String, val text: String, val icon: ImageBitmap?,
    val actions: List<Pair<String, () -> Unit>>, val reply: ((String) -> Unit)?
)

class BadgeKit(private val h: Host) {
    val items = mutableStateListOf<BadgeItem>()
    private var view: View? = null
    private var lp: WindowManager.LayoutParams? = null
    private var seq = 0

    fun show(
        title: String, text: String, seconds: Int = 6, icon: ImageBitmap? = null,
        actions: List<Pair<String, () -> Unit>> = emptyList(), reply: ((String) -> Unit)? = null
    ) {
        h.main.post {
            val it = BadgeItem(seq++, title, text, icon, actions, reply)
            items.add(it); if (items.size > 3) items.removeAt(0)
            ensure()
            h.scope.launch { delay(seconds * 1000L); h.main.post { remove(it) } }
        }
    }

    fun remove(it: BadgeItem) {
        items.remove(it)
        if (items.isEmpty()) { h.remove(view); view = null; lp = null }
    }

    private fun ensure() {
        if (view != null) return
        val l = h.params(h.dp(320), WindowManager.LayoutParams.WRAP_CONTENT, 0, h.dp(28), gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        val v = h.compose { BadgeUI(items, this) }
        if (h.add(v, l)) { view = v; lp = l }
    }

    fun setFocusable(on: Boolean) { val l = lp ?: return; h.setFocusable(view, l, on) }
}

@Composable
private fun BadgeUI(items: List<BadgeItem>, kit: BadgeKit) {
    Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { b ->
            Glass(Modifier.fillMaxWidth(), corner = 16.dp) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        b.icon?.let { Image(it, null, Modifier.size(28.dp).clip(RoundedCornerShape(7.dp))) }
                        Column(Modifier.weight(1f)) {
                            Text(b.title, color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(b.text, color = C.Dim, fontSize = 12.sp, maxLines = 3)
                        }
                        Icon(Icons.Rounded.Close, null, tint = C.Dim, modifier = Modifier.size(18.dp).clickable { kit.remove(b) })
                    }
                    if (b.actions.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        b.actions.forEach { (l, a) -> Chip(l, false) { a(); kit.remove(b) } }
                    }
                    b.reply?.let { r ->
                        var t by remember { mutableStateOf("") }
                        val kb = LocalSoftwareKeyboardController.current
                        val sc = rememberCoroutineScope()
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)).padding(8.dp)) {
                                BasicTextField(
                                    t, { t = it }, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 13.sp),
                                    cursorBrush = SolidColor(C.Cyan),
                                    modifier = Modifier.fillMaxWidth().onFocusChanged { st ->
                                        if (st.isFocused) { kit.setFocusable(true); sc.launch { delay(250); kb?.show() } } else kit.setFocusable(false)
                                    }
                                )
                            }
                            Chip("Balas", true) { if (t.isNotBlank()) { r(t); kit.remove(b) } }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Kuas layar
class DrawKit(private val h: Host) {
    var on by mutableStateOf(false)
    var pen by mutableStateOf(true)
    var color by mutableIntStateOf(0xFFB3243A.toInt())
    val strokes = mutableStateListOf<InkStroke>()
    private var cv: View? = null; private var cl: WindowManager.LayoutParams? = null
    private var bv: View? = null; private var bl: WindowManager.LayoutParams? = null

    fun toggle() = if (on) stop() else start()

    fun start() {
        if (on) return
        val c = h.params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, touchable = pen).also { it.alpha = 0.8f }
        val v = h.compose { DrawCanvas(this) }
        if (!h.add(v, c)) return
        cv = v; cl = c
        val b = h.params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, 0, h.dp(80), gravity = Gravity.TOP or Gravity.END)
        val bvv = h.compose { DrawBar(this) }
        if (h.add(bvv, b)) { bv = bvv; bl = b }
        on = true
    }

    fun stop() { h.remove(cv); h.remove(bv); cv = null; bv = null; strokes.clear(); on = false }

    fun penMode(v: Boolean) { pen = v; cl?.let { h.setTouchable(cv, it, v) } }
}

@Composable
private fun DrawCanvas(k: DrawKit) {
    Canvas(
        Modifier.fillMaxSize().pointerInput(k.pen) {
            if (k.pen) detectDragGestures(
                onDragStart = { o -> val s = InkStroke(k.color); s.pts.add(o); k.strokes.add(s) },
                onDrag = { c, d -> c.consume(); k.strokes.lastOrNull()?.pts?.add(c.position) }
            )
        }
    ) { k.strokes.forEach { drawInk(it, 6.dp.toPx()) } }
}

@Composable
private fun DrawBar(k: DrawKit) {
    Glass(Modifier.width(44.dp), corner = 14.dp) {
        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0xFFB3243A.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFE04A.toInt(), 0xFF39FF88.toInt()).forEach { c ->
                Box(Modifier.size(26.dp).clip(CircleShape).background(Color(c)).clickable { k.color = c; k.penMode(true) })
            }
            Icon(if (k.pen) Icons.Rounded.Edit else Icons.Rounded.TouchApp, null, tint = C.Text, modifier = Modifier.size(24.dp).clickable { k.penMode(!k.pen) })
            Icon(Icons.Rounded.Delete, null, tint = C.Text, modifier = Modifier.size(24.dp).clickable { k.strokes.clear() })
            Icon(Icons.Rounded.Close, null, tint = C.Red, modifier = Modifier.size(24.dp).clickable { k.stop() })
        }
    }
}

// ---------------------------------------------------------------- Layar malam
class NightKit(private val h: Host) {
    var lv by mutableIntStateOf(40)
    var dim by mutableIntStateOf(20)
    private var v: View? = null
    val on get() = v != null

    fun toggle() = if (on) stop() else start()

    fun start() {
        if (on) return
        lv = h.prefs.gi("night_lv", 40); dim = h.prefs.gi("night_dim", 20)
        val l = h.params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, touchable = false).also { it.alpha = 0.8f }
        val view = h.compose {
            Box(Modifier.fillMaxSize().background(Color(255, 140, 40, (lv * 1.7f).toInt().coerceIn(0, 170))))
            Box(Modifier.fillMaxSize().background(Color(0, 0, 0, (dim * 2f).toInt().coerceIn(0, 200))))
        }
        if (h.add(view, l)) v = view
    }

    fun stop() { h.remove(v); v = null }
    fun set(l: Int, d: Int) { lv = l; dim = d; h.prefs.si("night_lv", l); h.prefs.si("night_dim", d) }
}

// ---------------------------------------------------------------- Kunci sentuh
class TouchLockKit(private val h: Host) {
    private var v: View? = null
    val on get() = v != null

    fun toggle() = if (on) stop() else start()

    fun start() {
        if (on) return
        val l = h.params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        l.alpha = 0.8f
        val view = h.compose {
            Box(
                Modifier.fillMaxSize().background(Color(0x55000000)).pointerInput(Unit) {
                    awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } }
                }
            ) {
                Column(Modifier.align(Alignment.TopEnd).padding(top = 48.dp, end = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).background(Color(0xAA141416)).pointerInput(Unit) { detectTapGestures(onLongPress = { stop() }) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Lock, null, tint = C.Cyan, modifier = Modifier.size(26.dp)) }
                    Text("Tahan untuk buka", color = C.Dim, fontSize = 10.sp)
                }
            }
        }
        if (h.add(view, l)) v = view
    }

    fun stop() { h.remove(v); v = null }
}

// ---------------------------------------------------------------- Navigasi mengambang
class NavKit(private val h: Host) {
    private var v: View? = null
    private var lp: WindowManager.LayoutParams? = null
    val on get() = v != null

    fun toggle() = if (on) stop() else start()

    fun start() {
        if (on) return
        val l = h.params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, h.dp(40), h.screen().height() / 2)
        val view = h.compose {
            Glass(corner = 22.dp) {
                Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    NavBtn(Icons.Rounded.ArrowBack) { key(4) }
                    NavBtn(Icons.Rounded.Home) { key(3) }
                    NavBtn(Icons.Rounded.Layers) { key(187) }
                    Box(
                        Modifier.size(34.dp).pointerInput(Unit) {
                            detectDragGestures { c, d -> c.consume(); lp?.let { it.x += d.x.toInt(); it.y += d.y.toInt(); h.update(v, it) } }
                        },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.OpenInFull, null, tint = C.Dim, modifier = Modifier.size(16.dp)) }
                }
            }
        }
        if (h.add(view, l)) { v = view; lp = l }
    }

    private fun key(code: Int) { h.scope.launch { Shell.run("input keyevent $code") } }

    @Composable
    private fun NavBtn(icon: ImageVector, onClick: () -> Unit) {
        Box(Modifier.size(40.dp).clickable { onClick() }, contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = C.Text, modifier = Modifier.size(22.dp))
        }
    }

    fun stop() { h.remove(v); v = null; lp = null }
}

// ---------------------------------------------------------------- Kunci PIN (app terkunci dan batas waktu main)
class LockKit(private val h: Host) {
    private var v: View? = null
    val on get() = v != null

    fun show(title: String, subtitle: String, onOk: () -> Unit) {
        if (on) return
        val l = h.params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        val view = h.compose { PinUI(title, subtitle) { ok -> if (ok) { hide(); onOk() } } }
        if (h.add(view, l)) v = view
    }

    fun hide() { h.remove(v); v = null }

    @Composable
    private fun PinUI(title: String, subtitle: String, onResult: (Boolean) -> Unit) {
        var pin by remember { mutableStateOf("") }
        var err by remember { mutableStateOf(false) }
        Column(
            Modifier.fillMaxSize().background(Color(0xFF0B0B0C)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Rounded.Lock, null, tint = C.Cyan, modifier = Modifier.size(40.dp))
            Text(title, color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
            Text(subtitle, color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Text("•".repeat(pin.length).ifEmpty { " " }, color = if (err) C.Red else C.Text, fontSize = 30.sp, modifier = Modifier.padding(vertical = 14.dp))
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("C", "0", "OK")).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    row.forEach { k ->
                        Box(
                            Modifier.size(64.dp).clip(CircleShape).background(Color(0xFF1C1C1F)).clickable {
                                when (k) {
                                    "C" -> { pin = ""; err = false }
                                    "OK" -> { val ok = Pin.check(h.prefs, pin); err = !ok; if (ok) onResult(true) else pin = "" }
                                    else -> if (pin.length < 8) { pin += k; err = false }
                                }
                            },
                            contentAlignment = Alignment.Center
                        ) { Text(k, color = C.Text, fontSize = 20.sp) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Editor zona aman
class ZoneKit(private val h: Host) {
    private var v: View? = null
    val on get() = v != null

    fun start() {
        if (on) return
        val sc = h.screen()
        val zones = mutableStateListOf<Rect>().also { it.addAll(Zones.load(h)) }
        val l = h.params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT).also { it.alpha = 0.85f }
        val view = h.compose {
            var cur by remember { mutableStateOf<Rect?>(null) }
            Box(Modifier.fillMaxSize().background(Color(0x99000000))) {
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        var sx = 0f; var sy = 0f
                        detectDragGestures(
                            onDragStart = { o -> sx = o.x; sy = o.y; cur = Rect(o.x.toInt(), o.y.toInt(), o.x.toInt(), o.y.toInt()) },
                            onDrag = { c, _ -> cur = Rect(minOf(sx, c.position.x).toInt(), minOf(sy, c.position.y).toInt(), maxOf(sx, c.position.x).toInt(), maxOf(sy, c.position.y).toInt()) },
                            onDragEnd = { cur?.let { if (it.width() > 40 && it.height() > 40) zones.add(it) }; cur = null }
                        )
                    }
                ) {
                    (zones + listOfNotNull(cur)).forEach {
                        drawRect(Color(0x66B3243A), Offset(it.left.toFloat(), it.top.toFloat()), androidx.compose.ui.geometry.Size(it.width().toFloat(), it.height().toFloat()))
                        drawRect(Color(0xFFB3243A), Offset(it.left.toFloat(), it.top.toFloat()), androidx.compose.ui.geometry.Size(it.width().toFloat(), it.height().toFloat()), style = Stroke(3.dp.toPx()))
                    }
                }
                Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Zona aman", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Seret untuk menandai area kontrol game (joystick, tombol serang). Jendela tidak akan diletakkan di sana.", color = C.Dim, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                        Chip("Simpan", true) { Zones.save(h, zones); stop(); h.toast("Zona aman disimpan (${zones.size})") }
                        Chip("Hapus semua", false) { zones.clear() }
                        Chip("Batal", false) { stop() }
                    }
                }
            }
        }
        if (h.add(view, l)) v = view
    }

    fun stop() { h.remove(v); v = null }
}

// ---------------------------------------------------------------- Widget mengambang (baterai dan ping)
class WidgetKit(private val h: Host) {
    private val views = HashMap<String, Pair<View, WindowManager.LayoutParams>>()

    fun toggle(key: String) {
        views.remove(key)?.let { h.remove(it.first); return }
        val l = h.params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, h.dp(16), h.dp(140 + views.size * 90))
        val v = h.compose { if (key == "batt") BattWidget(l) else PingWidget(l) }
        if (h.add(v, l)) views[key] = v to l
    }

    fun stopAll() { views.values.forEach { h.remove(it.first) }; views.clear() }

    private fun drag(l: WindowManager.LayoutParams, key: String) = Modifier.pointerInput(Unit) {
        detectDragGestures { c, d -> c.consume(); l.x += d.x.toInt(); l.y += d.y.toInt(); h.update(views[key]?.first, l) }
    }

    @Composable
    private fun BattWidget(l: WindowManager.LayoutParams) {
        var s by remember { mutableStateOf(Sys.battery(h.ctx)) }
        LaunchedEffect(Unit) { while (true) { s = Sys.battery(h.ctx); delay(5000) } }
        Glass(drag(l, "batt"), corner = 14.dp) {
            Column(Modifier.padding(10.dp)) {
                Text("Baterai ${s.first}%" + if (s.third) " (mengisi)" else "", color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("Suhu ${"%.1f".format(s.second)}°C", color = if (s.second >= 42) C.Red else C.Dim, fontSize = 12.sp)
                Text(Sessions.etaText(h.ctx), color = C.Dim, fontSize = 11.sp)
            }
        }
    }

    @Composable
    private fun PingWidget(l: WindowManager.LayoutParams) {
        val pts = remember { mutableStateListOf<Int>() }
        LaunchedEffect(Unit) {
            while (true) { val p = Net.ping(); pts.add(p); if (pts.size > 30) pts.removeAt(0); delay(2000) }
        }
        Glass(drag(l, "ping"), corner = 14.dp) {
            Column(Modifier.padding(10.dp)) {
                Text("Ping ${pts.lastOrNull()?.let { if (it < 0) "--" else "$it ms" } ?: "--"}", color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Canvas(Modifier.size(120.dp, 36.dp)) {
                    val mx = (pts.maxOrNull() ?: 100).coerceAtLeast(50).toFloat()
                    for (i in 1 until pts.size) {
                        val a = pts[i - 1].coerceAtLeast(0) / mx; val b = pts[i].coerceAtLeast(0) / mx
                        drawLine(C.Cyan, Offset((i - 1) * size.width / 29f, size.height * (1 - a)), Offset(i * size.width / 29f, size.height * (1 - b)), 2.dp.toPx())
                    }
                }
            }
        }
    }
}
