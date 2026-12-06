package com.floatx.gameturbo

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.IBinder
import android.os.SystemClock
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

// PUBLIC | OWN_CONTENT_ONLY | SUPPORTS_TOUCH | DESTROY_CONTENT_ON_REMOVAL
private const val VD_FLAGS = 1 or 8 or 64 or 256

class TabState(val id: Int, val web: WebView) {
    var title by mutableStateOf("Tab baru")
    var url by mutableStateOf("")
    var progress by mutableIntStateOf(0)
}

/** Browser mini dengan banyak tab (WebView), dipakai di atas game. */
class BrowserState(private val ctx: Context) {
    val tabs = androidx.compose.runtime.mutableStateListOf<TabState>()
    var current by mutableIntStateOf(0)
    var desktop by mutableStateOf(false)
    private var seq = 0

    init { add("https://www.google.com") }

    @SuppressLint("SetJavaScriptEnabled")
    fun add(url: String) {
        if (tabs.size >= 6) return
        val web = WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
        }
        val t = TabState(seq++, web)
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, u: String) { t.url = u; t.title = v.title ?: u }
            override fun doUpdateVisitedHistory(v: WebView, u: String, isReload: Boolean) { t.url = u }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) { t.progress = p }
            override fun onReceivedTitle(v: WebView, title: String?) { if (!title.isNullOrBlank()) t.title = title }
        }
        web.loadUrl(url)
        tabs.add(t); current = tabs.lastIndex
    }

    fun close(i: Int) {
        if (tabs.size <= 1 || i !in tabs.indices) return
        val t = tabs.removeAt(i); t.web.destroy()
        current = current.coerceAtMost(tabs.lastIndex)
    }

    fun applyDesktop() {
        tabs.forEach {
            it.web.settings.userAgentString = if (desktop) "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36" else null
            it.web.settings.useWideViewPort = desktop
            it.web.settings.loadWithOverviewMode = desktop
            it.web.reload()
        }
    }

    fun destroy() { tabs.forEach { it.web.destroy() }; tabs.clear() }
}

/** Satu jendela mengambang: kind 0 = app di layar virtual, 1 = browser bertab, 2 = gambar/peta/screenshot. */
class FloatWin(val id: Int, val kind: Int, val pkg: String, title0: String, val icon: ImageBitmap?) {
    var view: View? = null
    var lp: WindowManager.LayoutParams? = null
    var title by mutableStateOf(title0)
    var minimized by mutableStateOf(false)
    var minStyle by mutableIntStateOf(0)          // 0 bola, 1 tab di tepi
    var barVisible by mutableStateOf(true)
    var barTick by mutableIntStateOf(0)
    var menuOpen by mutableStateOf(false)
    var snap by mutableIntStateOf(0)
    var typing by mutableStateOf(false)
    var locked by mutableStateOf(false)
    var sizeIdx by mutableIntStateOf(1)
    var alphaIdx by mutableIntStateOf(0)
    var scaleIdx by mutableIntStateOf(1)
    var userAlpha by mutableFloatStateOf(1f)
    var curAlpha = 1f
    var lastTouch = SystemClock.uptimeMillis()
    val normal = Rect()
    val saved = Rect()
    var vd: VirtualDisplay? = null
    var surface: Surface? = null
    var st: SurfaceTexture? = null
    var vdW = 0
    var vdH = 0
    var dpi = 320
    var displayId = -1
    var downTime = 0L
    var browser: BrowserState? = null
    // gambar
    var image: Bitmap? = null
    var drawing by mutableStateOf(false)
    var inkColor by mutableIntStateOf(0xFFB3243A.toInt())
    val strokes = mutableStateListOf<InkStroke>()
    var imgScale by mutableFloatStateOf(1f)
    var imgOffX by mutableFloatStateOf(0f)
    var imgOffY by mutableFloatStateOf(0f)
    var viewW = 0
    var viewH = 0
}

class FloatEngine(private val h: Host) {
    val wins = mutableListOf<FloatWin>()
    val items = mutableStateOf<List<Triple<Int, String, Boolean>>>(emptyList())
    var hidden by mutableStateOf(false)
    var peek by mutableStateOf(false)
    private var tmpShown = false
    private var seq = 0
    private var svc: IUserService? = null
    private val sender = Executors.newSingleThreadExecutor()
    private var ticking = false
    private val ctx: Context get() = h.ctx
    private val dn: Float get() = h.dn

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) { svc = IUserService.Stub.asInterface(b) }
        override fun onServiceDisconnected(n: ComponentName) { svc = null }
    }

    private fun ensureSvc() {
        if (svc != null) return
        try {
            val ver = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()
            val args = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, UserService::class.java.name))
                .daemon(false).processNameSuffix("input").debuggable(false).version(ver)
            Shizuku.bindUserService(args, conn)
        } catch (e: Throwable) { h.toast("Layanan input gagal: ${e.message}") }
    }

    private fun publish() { items.value = wins.map { Triple(it.id, it.title, it.minimized) } }
    private fun update(w: FloatWin) { w.lp?.let { h.update(w.view, it) } }

    // ------------------------------------------------------------ membuka jendela
    fun openApp(pkg: String, label: String, rect: Rect? = null) {
        if (wins.size >= 3) { h.toast("Maksimal 3 jendela"); return }
        if (!Shell.ready()) { h.toast("Shizuku belum aktif"); return }
        ensureSvc()
        val icon = try { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() } catch (e: Throwable) { null }
        addWindow(FloatWin(--seq, 0, pkg, label, icon), rect)
    }

    fun openBrowser(rect: Rect? = null) {
        if (wins.size >= 3) { h.toast("Maksimal 3 jendela"); return }
        val w = FloatWin(--seq, 1, "", "Browser", null)
        w.browser = BrowserState(ctx)
        addWindow(w, rect)
    }

    fun openImage(bmp: Bitmap, title: String) {
        if (wins.size >= 3) { h.toast("Maksimal 3 jendela"); return }
        val w = FloatWin(--seq, 2, "", title, null)
        w.image = bmp
        addWindow(w, null)
    }

    private fun defaultRect(sc: Rect, land: Boolean, kind: Int): Rect {
        val ww = if (land) (sc.width() * 0.42f).toInt() else (sc.width() * 0.86f).toInt()
        val hh = if (land) (sc.height() * 0.88f).toInt() else (sc.height() * 0.55f).toInt()
        val off = (wins.size % 3) * h.dp(28)
        val x = (sc.width() - ww) / 2 + off; val y = (sc.height() - hh) / 3 + off
        return Rect(x, y, x + ww, y + hh)
    }

    private fun memKey(kind: Int, pkg: String): String {
        val sc = h.screen()
        return "rect_${if (kind == 0) pkg else "k$kind"}_${if (sc.width() > sc.height()) "L" else "P"}"
    }

    private fun rectFor(kind: Int, pkg: String): Rect? {
        val s = h.prefs.gs(memKey(kind, pkg))
        val a = s.split(",").mapNotNull { it.toIntOrNull() }
        if (a.size != 4) return null
        val sc = h.screen()
        val x = a[0] * sc.width() / 1000; val y = a[1] * sc.height() / 1000
        return Rect(x, y, x + a[2] * sc.width() / 1000, y + a[3] * sc.height() / 1000)
    }

    private fun saveRect(w: FloatWin) {
        val l = w.lp ?: return
        if (w.minimized || w.snap != 0) return
        val sc = h.screen()
        h.prefs.ss(memKey(w.kind, w.pkg), "${l.x * 1000 / sc.width()},${l.y * 1000 / sc.height()},${l.width * 1000 / sc.width()},${l.height * 1000 / sc.height()}")
    }

    private fun addWindow(w: FloatWin, override: Rect?) {
        val sc = h.screen(); val land = sc.width() > sc.height()
        val r0 = override ?: rectFor(w.kind, w.pkg) ?: defaultRect(sc, land, w.kind)
        val ww = r0.width().coerceIn(h.dp(180), sc.width()); val hh = r0.height().coerceIn(h.dp(220), sc.height())
        val x = r0.left.coerceIn(0, (sc.width() - ww).coerceAtLeast(0)); val y = r0.top.coerceIn(0, (sc.height() - hh).coerceAtLeast(0))
        val l = h.params(ww, hh, x, y)
        w.lp = l; w.dpi = ctx.resources.displayMetrics.densityDpi
        val v = h.compose { FloatWinUI(w, this) }
        w.view = v
        if (!h.add(v, l)) return
        wins.add(w); publish(); ensureTicker()
        if (hidden) applyHidden(false)
    }

    // ------------------------------------------------------------ layar virtual dan peluncuran app
    fun onSurface(w: FloatWin, st: SurfaceTexture, width: Int, height: Int) {
        if (w.vd != null) return
        val vw = width and 1.inv(); val vh = height and 1.inv()
        if (vw < 64 || vh < 64) return
        w.st = st; w.vdW = vw; w.vdH = vh
        st.setDefaultBufferSize(vw, vh)
        val surf = Surface(st); w.surface = surf
        try {
            val vd = ctx.getSystemService(DisplayManager::class.java)
                .createVirtualDisplay("FlowDeck-${-w.id}", vw, vh, w.dpi, surf, VD_FLAGS)
            w.vd = vd; w.displayId = vd.display.displayId
        } catch (e: Throwable) {
            h.toast("Layar virtual gagal: ${e.message}")
            h.main.post { close(w) }
            return
        }
        val comp = ctx.packageManager.getLaunchIntentForPackage(w.pkg)?.component?.flattenToShortString()
        if (comp == null) { h.toast("App tidak ditemukan"); h.main.post { close(w) }; return }
        h.scope.launch { launchInVd(w, comp) }
    }

    /**
     * Membuka app di layar virtual TANPA membawa pengguna keluar dari game:
     * - paksa app dianggap resizable (banyak app menolak layar sekunder dan jatuh ke layar utama),
     * - hentikan instance lama supaya tidak memakai task lama di layar utama,
     * - jalankan sebagai task baru di layar virtual,
     * - cek apakah app malah muncul di layar utama; kalau iya, hentikan dan kembalikan ke game,
     * - kembalikan game ke depan (dua kali, untuk jaga-jaga).
     */
    private suspend fun launchInVd(w: FloatWin, comp: String) {
        val pkg = w.pkg
        val game = Sys.foregroundPkg()
        Shell.run("settings put global force_resizable_activities 1")
        if (h.prefs.freshInstance) Shell.run("am force-stop $pkg")
        delay(300)
        val out = Shell.run("am start -n $comp --display ${w.displayId} -f 0x18000000")
        if (out.contains("Error") || out.contains("Exception")) h.toast(out.take(160))
        delay(900)
        if (placedOnDefault(pkg) == true) {
            Shell.run("am force-stop $pkg")
            h.toast("${w.title} menolak jendela overlay dan dibatalkan supaya Anda tetap di game.")
            h.main.post { close(w) }
        }
        restoreGame(game, pkg)
        delay(900)
        restoreGame(game, pkg)
    }

    /** True kalau task app ada di layar utama (display 0). Null kalau format dumpsys tidak bisa dibaca. */
    private fun placedOnDefault(pkg: String): Boolean? {
        val out = Shell.run("dumpsys activity activities")
        if (!out.contains("Display #")) return null
        var disp = -1
        for (line in out.lines()) {
            val m = Regex("Display #(\\d+)").find(line)
            if (m != null) { disp = m.groupValues[1].toInt(); continue }
            if (line.contains("Task{") && line.contains(":$pkg")) return disp == 0
        }
        return null
    }

    private fun restoreGame(game: String?, target: String) {
        if (game == null || game == target || game == ctx.packageName || game == "com.android.systemui") return
        val home = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        if (game == home) return
        val now = Sys.foregroundPkg()
        if (now == game) return
        val c = ctx.packageManager.getLaunchIntentForPackage(game)?.component?.flattenToShortString() ?: return
        Shell.run("am start -n $c")
    }

    // ------------------------------------------------------------ input
    fun touch(w: FloatWin, e: MotionEvent, vw: Int, vh: Int) {
        touched(w)
        val s = svc ?: return
        if (w.displayId < 0 || w.vdW == 0) return
        val act = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> 0
            MotionEvent.ACTION_UP -> 1
            MotionEvent.ACTION_MOVE -> 2
            MotionEvent.ACTION_CANCEL -> 3
            else -> return
        }
        val x = e.x * w.vdW / vw.coerceAtLeast(1)
        val y = e.y * w.vdH / vh.coerceAtLeast(1)
        if (act == 0) w.downTime = SystemClock.uptimeMillis()
        val dt = w.downTime; val et = SystemClock.uptimeMillis(); val d = w.displayId
        sender.execute { try { s.injectMotion(d, act, x, y, dt, et) } catch (_: Throwable) { } }
    }

    fun key(w: FloatWin, code: Int) {
        val s = svc ?: return
        val d = w.displayId; if (d < 0) return
        sender.execute { try { s.injectKey(d, code, 0); s.injectKey(d, code, 1) } catch (_: Throwable) { } }
    }

    fun type(w: FloatWin, text: String) {
        val s = svc ?: return
        val d = w.displayId; if (d < 0) return
        sender.execute { try { s.injectText(d, text) } catch (_: Throwable) { } }
    }

    /** Kirim teks ke jendela app paling atas (dipakai snippet). True kalau ada jendela tujuan. */
    fun typeToTop(text: String): Boolean {
        val w = wins.firstOrNull { it.kind == 0 && !it.minimized && it.displayId >= 0 } ?: return false
        type(w, text); return true
    }

    fun setFocusable(w: FloatWin, on: Boolean) { w.lp?.let { h.setFocusable(w.view, it, on) } }

    /** Dipanggil tiap ada sentuhan: jendela kembali jelas. */
    fun touched(w: FloatWin) {
        w.lastTouch = SystemClock.uptimeMillis()
        if (w.curAlpha < w.userAlpha - 0.02f && !hidden) {
            w.curAlpha = w.userAlpha
            w.lp?.let { it.alpha = if (peek) minOf(w.curAlpha, 0.8f) else w.curAlpha; update(w) }
        }
    }

    // ------------------------------------------------------------ posisi dan ukuran
    fun moveBy(w: FloatWin, dx: Int, dy: Int) {
        if (w.locked) return
        val l = w.lp ?: return
        val sc = h.screen()
        l.x = if (w.minimized && w.minStyle == 1) l.x else (l.x + dx).coerceIn(-(l.width - h.dp(80)), sc.width() - h.dp(80))
        l.y = (l.y + dy).coerceIn(0, sc.height() - h.dp(60))
        update(w); touched(w)
    }

    fun moveEnd(w: FloatWin) {
        if (w.minimized || w.locked) return
        avoidZones(w); saveRect(w)
    }

    private fun avoidZones(w: FloatWin) {
        val l = w.lp ?: return
        val z = Zones.load(h); if (z.isEmpty()) return
        val f = Zones.free(Rect(l.x, l.y, l.x + l.width, l.y + l.height), z, h.screen()) ?: return
        l.x = f.left; l.y = f.top; update(w)
    }

    fun resizeBy(w: FloatWin, dx: Int, dy: Int) {
        if (w.locked) return
        val l = w.lp ?: return
        val sc = h.screen()
        l.width = (l.width + dx).coerceIn(h.dp(180), sc.width())
        l.height = (l.height + dy).coerceIn(h.dp(220), sc.height())
        w.snap = 0
        update(w); touched(w)
    }

    fun resizeEnd(w: FloatWin) { resizeVd(w); avoidZones(w); saveRect(w) }

    private fun scaleFactor(w: FloatWin) = floatArrayOf(0.8f, 1f, 1.3f, 1.6f)[w.scaleIdx.coerceIn(0, 3)]

    private fun resizeVd(w: FloatWin) {
        val vd = w.vd ?: return
        val l = w.lp ?: return
        val nw = l.width and 1.inv(); val nh = l.height and 1.inv()
        if (nw < 64 || nh < 64) return
        try {
            w.st?.setDefaultBufferSize(nw, nh)
            vd.resize(nw, nh, (w.dpi * scaleFactor(w)).toInt())
            w.vdW = nw; w.vdH = nh
        } catch (_: Throwable) { }
    }

    fun snap(w: FloatWin, mode: Int) {
        if (w.locked) return
        val l = w.lp ?: return
        val sc = h.screen()
        if (w.snap == 0) w.normal.set(l.x, l.y, l.x + l.width, l.y + l.height)
        when (mode) {
            0 -> { l.x = w.normal.left; l.y = w.normal.top; l.width = w.normal.width(); l.height = w.normal.height() }
            1 -> { l.x = 0; l.y = 0; l.width = sc.width() / 2; l.height = sc.height() }
            2 -> { l.x = sc.width() / 2; l.y = 0; l.width = sc.width() / 2; l.height = sc.height() }
            else -> { l.x = 0; l.y = 0; l.width = sc.width(); l.height = sc.height() }
        }
        w.snap = mode
        update(w); resizeVd(w); touched(w)
    }

    fun cycleSnap(w: FloatWin) = snap(w, (w.snap + 1) % 4)

    /** Dua jendela sekaligus: yang pertama di kiri, yang kedua di kanan. */
    fun split() {
        val v = wins.filter { !it.minimized }
        if (v.size < 2) { h.toast("Buka minimal 2 jendela dulu"); return }
        snap(v[0], 1); snap(v[1], 2)
    }

    fun cyclePreset(w: FloatWin) {
        if (w.locked) return
        val l = w.lp ?: return
        val sc = h.screen()
        w.sizeIdx = (w.sizeIdx + 1) % 5
        val (nw, nh) = when (w.sizeIdx) {
            0 -> (sc.width() * 0.42f).toInt() to (sc.height() * 0.32f).toInt()
            1 -> (sc.width() * 0.58f).toInt() to (sc.height() * 0.5f).toInt()
            2 -> (sc.width() * 0.85f).toInt() to (sc.height() * 0.75f).toInt()
            3 -> { val ww = (sc.width() * 0.7f).toInt(); ww to ww * 9 / 16 }
            else -> { val hh = (sc.height() * 0.8f).toInt(); (hh * 9 / 19.5f).toInt() to hh }
        }
        val cx = l.x + l.width / 2; val cy = l.y + l.height / 2
        l.width = nw.coerceIn(h.dp(180), sc.width()); l.height = nh.coerceIn(h.dp(220), sc.height())
        l.x = (cx - l.width / 2).coerceIn(0, (sc.width() - l.width).coerceAtLeast(0))
        l.y = (cy - l.height / 2).coerceIn(0, (sc.height() - l.height).coerceAtLeast(0))
        w.snap = 0
        update(w); resizeVd(w); saveRect(w)
    }

    fun presetName(w: FloatWin) = listOf("Kecil", "Sedang", "Besar", "16:9", "HP")[w.sizeIdx.coerceIn(0, 4)]

    fun cycleAlpha(w: FloatWin) {
        w.alphaIdx = (w.alphaIdx + 1) % 4
        w.userAlpha = floatArrayOf(1f, 0.8f, 0.6f, 0.4f)[w.alphaIdx]
        w.curAlpha = w.userAlpha
        w.lp?.let { it.alpha = w.curAlpha; update(w) }
    }

    fun alphaPct(w: FloatWin) = (w.userAlpha * 100).toInt()

    fun cycleScale(w: FloatWin) {
        w.scaleIdx = (w.scaleIdx + 1) % 4
        resizeVd(w)
    }

    fun scalePct(w: FloatWin) = (scaleFactor(w) * 100).toInt()

    fun toggleLock(w: FloatWin) { w.locked = !w.locked; w.barTick++ }

    // ------------------------------------------------------------ bola, tab di tepi, panik, intip
    fun minimize(w: FloatWin, style: Int = 0) {
        if (w.locked) return
        val l = w.lp ?: return
        val sc = h.screen()
        w.saved.set(l.x, l.y, l.x + l.width, l.y + l.height)
        w.minimized = true; w.minStyle = style
        if (style == 0) { l.width = h.dp(56); l.height = h.dp(56) }
        else {
            l.width = h.dp(30); l.height = h.dp(110)
            l.x = if (l.x + w.saved.width() / 2 < sc.width() / 2) 0 else sc.width() - l.width
        }
        update(w); publish()
    }

    fun restore(w: FloatWin) {
        val l = w.lp ?: return
        val sc = h.screen()
        w.minimized = false
        l.width = w.saved.width(); l.height = w.saved.height()
        l.x = if (w.minStyle == 1) w.saved.left else l.x
        l.x = l.x.coerceIn(0, (sc.width() - l.width).coerceAtLeast(0))
        l.y = l.y.coerceIn(0, (sc.height() - l.height).coerceAtLeast(0))
        w.barTick++
        update(w); publish(); touched(w)
    }

    fun applyHidden(b: Boolean) {
        hidden = b
        fadeStep()
        if (b) h.toast("Jendela disembunyikan. Ketuk panik lagi untuk menampilkan.")
    }

    fun panic() = applyHidden(!hidden)

    fun togglePeek() { peek = !peek; fadeStep(); h.toast(if (peek) "Mode intip: jendela transparan dan tembus sentuh" else "Mode intip mati") }

    /** Intip cepat: tahan = tampilkan sementara, lepas = sembunyikan lagi. */
    fun holdPeek(down: Boolean) {
        if (down && hidden) { tmpShown = true; setHiddenQuiet(false) }
        else if (!down && tmpShown) { tmpShown = false; setHiddenQuiet(true) }
    }

    private fun setHiddenQuiet(b: Boolean) { hidden = b; fadeStep() }

    // ------------------------------------------------------------ transparansi otomatis
    private fun ensureTicker() {
        if (ticking) return
        ticking = true
        h.scope.launch {
            while (wins.isNotEmpty()) { delay(350); h.main.post { fadeStep() } }
            ticking = false
        }
    }

    private fun fadeStep() {
        val p = h.prefs
        val auto = p.gb("afade", true); val lvl = p.gi("afl", 35) / 100f; val idle = p.gi("aidle", 4) * 1000L
        val now = SystemClock.uptimeMillis()
        for (w in wins) {
            val l = w.lp ?: continue
            var target = w.userAlpha
            if (peek) target = minOf(target, 0.45f)
            if (auto && !w.typing && !w.minimized && !w.menuOpen && now - w.lastTouch > idle) target = minOf(target, lvl)
            if (hidden) target = 0f
            val passThrough = hidden || peek
            var changed = false
            val nt = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            val hasNt = (l.flags and nt) != 0
            if (passThrough != hasNt) { l.flags = if (passThrough) l.flags or nt else l.flags and nt.inv(); changed = true }
            val nxt = if (Math.abs(w.curAlpha - target) < 0.02f) target else w.curAlpha + (target - w.curAlpha) * 0.4f
            val effective = if (passThrough) minOf(nxt, 0.8f) else nxt
            if (nxt != w.curAlpha || effective != l.alpha) { w.curAlpha = nxt; l.alpha = effective; changed = true }
            if (changed) h.update(w.view, l)
        }
    }

    // ------------------------------------------------------------ layout tersimpan
    fun layoutNames(): List<String> = try { JSONObject(h.prefs.gs("layouts", "{}")).keys().asSequence().toList() } catch (e: Throwable) { emptyList() }

    fun saveLayout(name: String) {
        val sc = h.screen()
        val arr = JSONArray()
        for (w in wins) {
            val l = w.lp ?: continue
            if (w.kind == 2) continue
            val r = if (w.minimized) w.saved else Rect(l.x, l.y, l.x + l.width, l.y + l.height)
            arr.put(JSONObject().put("k", w.kind).put("pkg", w.pkg).put("label", w.title)
                .put("x", r.left * 1000 / sc.width()).put("y", r.top * 1000 / sc.height())
                .put("w", r.width() * 1000 / sc.width()).put("h", r.height() * 1000 / sc.height()))
        }
        if (arr.length() == 0) { h.toast("Belum ada jendela untuk disimpan"); return }
        val all = try { JSONObject(h.prefs.gs("layouts", "{}")) } catch (e: Throwable) { JSONObject() }
        all.put(name, arr); h.prefs.ss("layouts", all.toString())
        h.toast("Layout \"$name\" disimpan")
    }

    fun openLayout(name: String) {
        val sc = h.screen()
        val arr = try { JSONObject(h.prefs.gs("layouts", "{}")).getJSONArray(name) } catch (e: Throwable) { return }
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val x = o.getInt("x") * sc.width() / 1000; val y = o.getInt("y") * sc.height() / 1000
            val r = Rect(x, y, x + o.getInt("w") * sc.width() / 1000, y + o.getInt("h") * sc.height() / 1000)
            if (o.getInt("k") == 1) openBrowser(r) else openApp(o.getString("pkg"), o.getString("label"), r)
        }
    }

    fun deleteLayout(name: String) {
        val all = try { JSONObject(h.prefs.gs("layouts", "{}")) } catch (e: Throwable) { return }
        all.remove(name); h.prefs.ss("layouts", all.toString())
    }

    // ------------------------------------------------------------ jendela gambar
    private fun merged(w: FloatWin): Bitmap? {
        val src = w.image ?: return null
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = android.graphics.Canvas(out)
        val p = Paint().apply { isAntiAlias = true; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        for (st in w.strokes) {
            if (st.pts.size < 2) continue
            p.color = st.color; p.strokeWidth = st.width
            val path = android.graphics.Path()
            st.pts.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
            c.drawPath(path, p)
        }
        return out
    }

    private fun insertImage(bmp: Bitmap, name: String): android.net.Uri? {
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FlowDeck")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return null
        ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return uri
    }

    fun saveImage(w: FloatWin) {
        val b = merged(w) ?: return
        h.scope.launch { val u = insertImage(b, "FlowDeck_${System.currentTimeMillis()}"); h.toast(if (u != null) "Tersimpan di Pictures/FlowDeck" else "Gagal menyimpan") }
    }

    fun shareImage(w: FloatWin) {
        val b = merged(w) ?: return
        h.scope.launch {
            val u = insertImage(b, "FlowDeck_${System.currentTimeMillis()}") ?: return@launch
            val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            h.main.post { ctx.startActivity(Intent.createChooser(i, "Bagikan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    // ------------------------------------------------------------ menutup
    private fun releaseVd(w: FloatWin) {
        runCatching { w.vd?.release() }
        runCatching { w.surface?.release() }
        runCatching { w.st?.release() }
        w.vd = null; w.surface = null; w.st = null; w.displayId = -1
    }

    fun closeById(id: Int) { wins.firstOrNull { it.id == id }?.let { close(it, true) } }

    fun close(w: FloatWin, force: Boolean = false) {
        if (w.locked && !force) { h.toast("Jendela terkunci. Buka kunci dulu."); return }
        h.remove(w.view); w.view = null
        wins.remove(w)
        w.browser?.destroy()
        if (w.kind == 0) {
            val kill = h.prefs.killOnClose
            val pkg = w.pkg
            h.scope.launch {
                if (kill) Shell.run("am force-stop $pkg")
                h.main.post { releaseVd(w) }
            }
        }
        publish()
    }

    fun closeAll() { wins.toList().forEach { close(it, true) } }

    fun destroyAll() {
        wins.toList().forEach { w ->
            h.remove(w.view)
            w.browser?.destroy()
            releaseVd(w)
        }
        wins.clear(); publish()
        runCatching { svc?.destroy() }
        svc = null
    }
}
