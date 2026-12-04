package com.floatx.gameturbo

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Handler
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import kotlinx.coroutines.CoroutineScope

/** Pembantu bersama untuk semua jendela overlay. */
class Host(
    val ctx: Context,
    val wm: WindowManager,
    val scope: CoroutineScope,
    val main: Handler,
    private val owners: (ComposeView) -> ComposeView,
    val toast: (String) -> Unit
) {
    /** Diisi OverlayService: menjalankan aksi berdasarkan kunci (mis. "shot", "panic"). */
    var dispatch: (String) -> Unit = {}
    val dn: Float get() = ctx.resources.displayMetrics.density
    val prefs: Prefs get() = Prefs(ctx)

    fun screen(): Rect {
        val p = Point()
        ctx.getSystemService(DisplayManager::class.java).getDisplay(0).getRealSize(p)
        return Rect(0, 0, p.x, p.y)
    }

    fun dp(v: Int) = (v * dn).toInt()

    fun params(
        w: Int, h: Int, x: Int = 0, y: Int = 0, touchable: Boolean = true, focusable: Boolean = false,
        gravity: Int = Gravity.TOP or Gravity.START
    ): WindowManager.LayoutParams {
        var fl = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (!focusable) fl = fl or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (!touchable) fl = fl or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, fl, PixelFormat.TRANSLUCENT).also {
            it.gravity = gravity; it.x = x; it.y = y
            it.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }
    }

    fun compose(content: @Composable () -> Unit): ComposeView = owners(ComposeView(ctx)).apply { setContent { content() } }

    fun add(v: View, lp: WindowManager.LayoutParams): Boolean = try { wm.addView(v, lp); true } catch (e: Throwable) {
        toast("Gagal menampilkan jendela: ${e.message}"); false
    }

    fun remove(v: View?) { v?.let { runCatching { wm.removeView(it) } } }

    fun update(v: View?, lp: WindowManager.LayoutParams) { v?.let { runCatching { wm.updateViewLayout(it, lp) } } }

    fun setFocusable(v: View?, lp: WindowManager.LayoutParams, on: Boolean) {
        lp.flags = if (on) lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        update(v, lp)
    }

    fun setTouchable(v: View?, lp: WindowManager.LayoutParams, on: Boolean) {
        lp.flags = if (on) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        update(v, lp)
    }

    fun animate(from: Int, to: Int, ms: Long = 180, step: (Int) -> Unit) {
        val n = 8
        for (i in 1..n) main.postDelayed({ step(from + (to - from) * i / n) }, ms * i / n)
    }
}

/** Zona aman: area kontrol game yang tidak boleh ditutupi jendela. Disimpan per-mille dari ukuran layar. */
object Zones {
    private fun key(land: Boolean) = if (land) "zones_L" else "zones_P"

    fun load(h: Host): List<Rect> {
        val sc = h.screen(); val land = sc.width() > sc.height()
        val s = h.prefs.gs(key(land))
        if (s.isEmpty()) return emptyList()
        return s.split(";").mapNotNull { v ->
            val a = v.split(",").mapNotNull { it.toIntOrNull() }
            if (a.size == 4) Rect(a[0] * sc.width() / 1000, a[1] * sc.height() / 1000, a[2] * sc.width() / 1000, a[3] * sc.height() / 1000) else null
        }
    }

    fun save(h: Host, rects: List<Rect>) {
        val sc = h.screen(); val land = sc.width() > sc.height()
        h.prefs.ss(key(land), rects.joinToString(";") { "${it.left * 1000 / sc.width()},${it.top * 1000 / sc.height()},${it.right * 1000 / sc.width()},${it.bottom * 1000 / sc.height()}" })
    }

    /** Cari posisi terdekat untuk jendela r yang tidak menimpa zona mana pun. Null kalau sudah aman atau tak ada tempat. */
    fun free(r: Rect, zones: List<Rect>, sc: Rect): Rect? {
        if (zones.none { Rect.intersects(it, r) }) return null
        val w = r.width(); val hh = r.height()
        val cand = ArrayList<Pair<Int, Int>>()
        for (z in zones) {
            cand.add(z.left - w to r.top); cand.add(z.right to r.top)
            cand.add(r.left to z.top - hh); cand.add(r.left to z.bottom)
        }
        var best: Rect? = null; var bd = Long.MAX_VALUE
        for ((x0, y0) in cand) {
            val x = x0.coerceIn(0, (sc.width() - w).coerceAtLeast(0)); val y = y0.coerceIn(0, (sc.height() - hh).coerceAtLeast(0))
            val c = Rect(x, y, x + w, y + hh)
            if (zones.any { Rect.intersects(it, c) }) continue
            val d = Math.abs(x - r.left).toLong() + Math.abs(y - r.top)
            if (d < bd) { bd = d; best = c }
        }
        return best
    }
}

/** PIN sederhana (hash SHA-256) untuk kunci app dan batas waktu main. */
object Pin {
    private fun hash(p: String) = java.security.MessageDigest.getInstance("SHA-256").digest(("fd:$p").toByteArray()).joinToString("") { "%02x".format(it) }
    fun isSet(pr: Prefs) = pr.gs("pin_hash").isNotEmpty()
    fun set(pr: Prefs, pin: String) = pr.ss("pin_hash", hash(pin))
    fun check(pr: Prefs, pin: String) = pr.gs("pin_hash") == hash(pin)
}
