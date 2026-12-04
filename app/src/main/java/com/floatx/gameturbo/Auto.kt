package com.floatx.gameturbo

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ============================================================ jaringan
object Net {
    private var pRx = 0L
    private var pTx = 0L
    private var pAt = 0L

    fun ping(): Int = try {
        val t = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress("8.8.8.8", 53), 1000) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    } catch (e: Throwable) { -1 }

    /** Kecepatan unduh dan unggah saat ini (byte per detik). */
    fun rates(): Pair<Long, Long> {
        val rx = android.net.TrafficStats.getTotalRxBytes(); val tx = android.net.TrafficStats.getTotalTxBytes()
        val now = System.currentTimeMillis()
        val dt = (now - pAt).coerceAtLeast(1)
        val r = if (pAt == 0L) 0L to 0L else ((rx - pRx) * 1000 / dt) to ((tx - pTx) * 1000 / dt)
        pRx = rx; pTx = tx; pAt = now
        return r
    }

    fun fmt(b: Long): String = if (b >= 1_048_576) "%.1f MB/s".format(b / 1_048_576.0) else "%d KB/s".format(b / 1024)

    /** Tes kecepatan: ping, unduh (Mbps), unggah (Mbps). Hasil negatif = gagal. */
    fun speedTest(): Triple<Int, Double, Double> {
        val ping = ping()
        var down = -1.0; var up = -1.0
        try {
            val c = URL("https://speed.cloudflare.com/__down?bytes=25000000").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            val t0 = System.nanoTime(); var n = 0L
            c.inputStream.use { i -> val b = ByteArray(65536); while (System.nanoTime() - t0 < 8_000_000_000L) { val r = i.read(b); if (r < 0) break; n += r } }
            down = n * 8.0 / ((System.nanoTime() - t0) / 1e9) / 1e6
        } catch (_: Throwable) { }
        try {
            val c = URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8000; c.readTimeout = 10000
            c.setFixedLengthStreamingMode(4_000_000)
            val data = ByteArray(65536) { 1 }
            val t0 = System.nanoTime()
            c.outputStream.use { o -> var s = 0; while (s < 4_000_000) { val n = minOf(data.size, 4_000_000 - s); o.write(data, 0, n); s += n } }
            c.responseCode
            up = 4_000_000 * 8.0 / ((System.nanoTime() - t0) / 1e9) / 1e6
        } catch (_: Throwable) { }
        return Triple(ping, down, up)
    }
}

// ============================================================ perintah sistem (Shizuku)
object SysTools {
    fun refreshRate(hz: Int) {
        if (hz <= 0) Shell.run("settings delete system min_refresh_rate; settings delete system peak_refresh_rate; settings delete system user_refresh_rate")
        else Shell.run("settings put system min_refresh_rate $hz; settings put system peak_refresh_rate $hz; settings put system user_refresh_rate $hz")
    }

    fun resolution(pct: Int, w: Int, h: Int) {
        if (pct >= 100) Shell.run("wm size reset; wm density reset")
        else { val nw = (w * pct / 100) and 1.inv(); val nh = (h * pct / 100) and 1.inv(); Shell.run("wm size ${nw}x$nh") }
    }

    /** mode: 0 otomatis, 1 landscape, 2 portrait */
    fun rotation(mode: Int) {
        when (mode) {
            1 -> Shell.run("settings put system accelerometer_rotation 0; settings put system user_rotation 1")
            2 -> Shell.run("settings put system accelerometer_rotation 0; settings put system user_rotation 0")
            else -> Shell.run("settings put system accelerometer_rotation 1")
        }
    }

    fun brightness(pct: Int) { Shell.run("settings put system screen_brightness_mode 0; settings put system screen_brightness ${(pct * 255 / 100).coerceIn(1, 255)}") }
    fun dataSaver(on: Boolean) = Shell.run("cmd netpolicy set restrict-background " + if (on) "true" else "false")
    fun wifi(on: Boolean) = Shell.run("svc wifi " + if (on) "enable" else "disable")
    fun mobileData(on: Boolean) = Shell.run("svc data " + if (on) "enable" else "disable")
    fun bluetooth(on: Boolean) = Shell.run("svc bluetooth " + if (on) "enable" else "disable")
    fun airplane(on: Boolean) = Shell.run("cmd connectivity airplane-mode " + if (on) "enable" else "disable")

    /** mode: "off", "auto", atau nama host DNS. */
    fun dns(mode: String) {
        when (mode) {
            "off" -> Shell.run("settings put global private_dns_mode off")
            "auto" -> Shell.run("settings put global private_dns_mode opportunistic")
            else -> Shell.run("settings put global private_dns_mode hostname; settings put global private_dns_specifier $mode")
        }
    }

    fun trimCaches() = Shell.run("pm trim-caches 128G")
    fun stopApp(pkg: String) = Shell.run("am force-stop $pkg")
    fun freeze(pkg: String) = Shell.run("pm disable-user --user 0 $pkg")
    fun unfreeze(pkg: String) = Shell.run("pm enable $pkg")
    fun uninstall(pkg: String) = Shell.run("pm uninstall --user 0 $pkg")

    /** Daftar proses paling boros RAM: (nama proses, KB). */
    fun ramList(): List<Pair<String, Long>> {
        val out = Shell.run("dumpsys meminfo")
        val a = out.indexOf("Total PSS by process"); if (a < 0) return emptyList()
        val b = out.indexOf("Total PSS by OOM adjustment", a).let { if (it < 0) out.length else it }
        val re = Regex("^\\s*([\\d,.]+)K: ([\\w.:]+)")
        return out.substring(a, b).lines().mapNotNull { l ->
            val m = re.find(l) ?: return@mapNotNull null
            m.groupValues[2] to (m.groupValues[1].replace(",", "").replace(".", "").toLongOrNull() ?: 0L)
        }.take(20)
    }

    fun isGame(ctx: Context, pkg: String): Boolean = try {
        val ai = ctx.packageManager.getApplicationInfo(pkg, 0)
        @Suppress("DEPRECATION")
        (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0 || ai.category == ApplicationInfo.CATEGORY_GAME
    } catch (e: Throwable) { false }

    fun label(ctx: Context, pkg: String): String = try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (e: Throwable) { pkg }
}

// ============================================================ tangkap layar: screenshot, rekam, clip instan, QR
object Shot {
    fun capture(): Bitmap? { val b = Shell.bytes("screencap -p") ?: return null; return BitmapFactory.decodeByteArray(b, 0, b.size) }
}

object Qr {
    fun decode(bmp: Bitmap): String? = try {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        val reader = MultiFormatReader(); reader.setHints(mapOf(DecodeHintType.TRY_HARDER to true))
        reader.decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, px)))).text
    } catch (e: Throwable) { null }
}

object Rec {
    @Volatile var running = false
    private var job: Job? = null

    fun start(h: Host, onStop: () -> Unit) {
        if (running || Clip.running) { h.toast("Perekam sedang dipakai"); return }
        running = true
        job = h.scope.launch {
            val p = h.prefs
            val br = intArrayOf(4, 8, 12)[p.gi("rec_q", 1).coerceIn(0, 2)] * 1_000_000
            val pct = intArrayOf(100, 75, 50)[p.gi("rec_s", 0).coerceIn(0, 2)]
            val sc = h.screen()
            val size = if (pct < 100) "--size ${((sc.width() * pct / 100) and 1.inv())}x${((sc.height() * pct / 100) and 1.inv())}" else ""
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            Shell.run("mkdir -p /sdcard/Movies/FlowDeck")
            var part = 1
            while (running) {
                Shell.run("screenrecord --bit-rate $br $size --time-limit 180 /sdcard/Movies/FlowDeck/FlowDeck_${ts}_p$part.mp4")
                part++
            }
            h.main.post { onStop() }
        }
    }

    fun stop() { running = false; Shell.run("pkill -2 screenrecord") }
}

/** Clip instan: rekam bergulir per 15 detik, simpan 3 segmen terakhir saat diminta. */
object Clip {
    @Volatile var running = false
    private const val DIR = "/sdcard/Movies/.flowdeck_buf"

    fun start(h: Host) {
        if (running || Rec.running) { h.toast("Perekam sedang dipakai"); return }
        running = true
        h.scope.launch {
            Shell.run("mkdir -p $DIR")
            var n = 0
            while (running) { Shell.run("screenrecord --bit-rate 6000000 --time-limit 15 $DIR/b${n % 4}.mp4"); n++ }
        }
    }

    fun stop() { running = false; Shell.run("pkill -2 screenrecord") }

    fun save(h: Host) {
        if (!running) { h.toast("Nyalakan Clip instan dulu"); return }
        h.scope.launch {
            Shell.run("pkill -2 screenrecord")
            delay(1800)
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            Shell.run("mkdir -p /sdcard/Movies/FlowDeck; i=0; for f in \$(ls -t $DIR/b*.mp4 | sed -n '2,4p'); do i=\$((i+1)); cp \$f /sdcard/Movies/FlowDeck/Clip_${ts}_\$i.mp4; done")
            h.toast("Clip tersimpan di Movies/FlowDeck")
        }
    }
}

// ============================================================ laporan sesi
class SessionInfo(
    val pkg: String, val label: String, val start: Long, val durMin: Int, val avgFps: Int, val minFps: Int,
    val maxTemp: Int, val battDrop: Int, val fps: List<Int>, val temp: List<Int>, val batt: List<Int>
)

object Sessions {
    private class Cur(val pkg: String, val label: String, val start: Long, val startBatt: Int) {
        val fps = ArrayList<Int>(); val temp = ArrayList<Int>(); val batt = ArrayList<Int>()
    }
    private var cur: Cur? = null
    val active get() = cur != null
    val activePkg get() = cur?.pkg

    fun start(ctx: Context, pkg: String, label: String) {
        if (cur != null) end(ctx)
        cur = Cur(pkg, label, System.currentTimeMillis(), Sys.battery(ctx).first)
    }

    fun add(ctx: Context, fps: Int?) {
        val c = cur ?: return
        val b = Sys.battery(ctx)
        c.fps.add(fps ?: -1); c.temp.add(b.second.toInt()); c.batt.add(b.first)
    }

    private fun down(l: List<Int>, n: Int): List<Int> = if (l.size <= n) l else List(n) { l[it * (l.size - 1) / (n - 1)] }

    fun end(ctx: Context) {
        val c = cur ?: return
        cur = null
        val dur = ((System.currentTimeMillis() - c.start) / 60000).toInt()
        if (dur < 1) return
        val f = c.fps.filter { it >= 0 }
        val o = JSONObject().put("pkg", c.pkg).put("label", c.label).put("start", c.start).put("dur", dur)
            .put("avg", if (f.isEmpty()) -1 else f.average().toInt()).put("min", f.minOrNull() ?: -1)
            .put("tmax", c.temp.maxOrNull() ?: 0).put("bd", c.startBatt - (c.batt.lastOrNull() ?: c.startBatt))
            .put("fps", down(c.fps, 60).joinToString(",")).put("temp", down(c.temp, 60).joinToString(",")).put("batt", down(c.batt, 60).joinToString(","))
        val p = Prefs(ctx)
        val arr = try { JSONArray(p.gs("sessions", "[]")) } catch (e: Throwable) { JSONArray() }
        val out = JSONArray(); out.put(o)
        for (i in 0 until minOf(arr.length(), 29)) out.put(arr.get(i))
        p.ss("sessions", out.toString())
    }

    fun list(ctx: Context): List<SessionInfo> {
        val arr = try { JSONArray(Prefs(ctx).gs("sessions", "[]")) } catch (e: Throwable) { return emptyList() }
        fun ints(s: String) = s.split(",").mapNotNull { it.toIntOrNull() }
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            SessionInfo(o.getString("pkg"), o.getString("label"), o.getLong("start"), o.getInt("dur"), o.getInt("avg"), o.getInt("min"),
                o.getInt("tmax"), o.getInt("bd"), ints(o.optString("fps")), ints(o.optString("temp")), ints(o.optString("batt")))
        }
    }

    fun todayMinutes(ctx: Context): Int {
        val cal = Calendar.getInstance(); cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0)
        val t0 = cal.timeInMillis
        var m = list(ctx).filter { it.start >= t0 }.sumOf { it.durMin }
        cur?.let { m += ((System.currentTimeMillis() - it.start) / 60000).toInt() }
        return m
    }

    fun sessionMinutes(): Int = cur?.let { ((System.currentTimeMillis() - it.start) / 60000).toInt() } ?: 0

    /** Perkiraan sisa waktu main dari laju turunnya baterai di sesi aktif. */
    fun etaText(ctx: Context): String {
        val c = cur ?: return "Sisa waktu main: mulai sesi dulu"
        val min = ((System.currentTimeMillis() - c.start) / 60000).toInt()
        val now = Sys.battery(ctx).first
        val drop = c.startBatt - now
        if (min < 3 || drop <= 0) return "Sisa waktu main: menghitung..."
        val left = now * min / drop
        return "Sisa waktu main: sekitar ${left / 60} jam ${left % 60} mnt"
    }
}

// ============================================================ profil per game dan Auto Game Mode
class Profile(
    var ram: Boolean = true, var dnd: Boolean = true, var perf: Boolean = true, var data: Boolean = false,
    var hud: Boolean = true, var xh: Boolean = false, var rec: Boolean = false,
    var rotate: Int = 0, var refresh: Int = 0, var res: Int = 100, var bright: Int = -1
)

object Profiles {
    fun load(p: Prefs, pkg: String): Profile {
        val s = p.gs("prof_$pkg").ifEmpty { p.gs("prof_default") }
        if (s.isEmpty()) return Profile()
        return try {
            val o = JSONObject(s)
            Profile(o.optBoolean("ram", true), o.optBoolean("dnd", true), o.optBoolean("perf", true), o.optBoolean("data", false),
                o.optBoolean("hud", true), o.optBoolean("xh", false), o.optBoolean("rec", false),
                o.optInt("rot", 0), o.optInt("ref", 0), o.optInt("res", 100), o.optInt("br", -1))
        } catch (e: Throwable) { Profile() }
    }

    fun save(p: Prefs, pkg: String, f: Profile) {
        p.ss("prof_$pkg", JSONObject().put("ram", f.ram).put("dnd", f.dnd).put("perf", f.perf).put("data", f.data).put("hud", f.hud)
            .put("xh", f.xh).put("rec", f.rec).put("rot", f.rotate).put("ref", f.refresh).put("res", f.res).put("br", f.bright).toString())
    }

    fun hasOwn(p: Prefs, pkg: String) = p.gs("prof_$pkg").isNotEmpty()
}

/** Memantau app di depan; menyalakan profil saat game dibuka dan mengembalikannya saat keluar. */
class GameWatcher(private val h: Host, private val badge: BadgeKit, private val act: (String) -> Unit) {
    var activePkg: String? = null
    private var applied: Profile? = null
    private var misses = 0
    val inGame get() = activePkg != null

    fun tick(fg: String?) {
        val p = h.prefs
        if (!p.gb("auto_game", false) || !Shell.ready()) { if (activePkg != null) exit(); return }
        if (fg == null) return
        if (fg == h.ctx.packageName || fg == "com.android.systemui") return
        val chosen = p.gs("auto_pkgs").split(",").filter { it.isNotEmpty() }
        val isG = fg in chosen || (p.gb("auto_all", true) && SysTools.isGame(h.ctx, fg))
        if (isG) {
            misses = 0
            if (activePkg != fg) { if (activePkg != null) exit(); enter(fg) }
        } else if (activePkg != null) {
            misses++
            if (misses >= 3) exit()
        }
    }

    fun enter(pkg: String) {
        val p = h.prefs
        val f = Profiles.load(p, pkg)
        applied = f; activePkg = pkg
        val sc = h.screen()
        if (f.ram) Tools.cleanMemory()
        if (f.dnd) Tools.dnd(true)
        if (f.perf) Tools.performance(true)
        if (f.data) SysTools.dataSaver(true)
        if (f.refresh > 0) SysTools.refreshRate(f.refresh)
        if (f.res < 100) SysTools.resolution(f.res, minOf(sc.width(), sc.height()), maxOf(sc.width(), sc.height()))
        if (f.rotate != 0) SysTools.rotation(f.rotate)
        if (f.bright >= 0) SysTools.brightness(f.bright)
        if (f.hud) act("hud_on")
        if (f.xh) act("xh_on")
        if (f.rec) act("rec_start")
        Sessions.start(h.ctx, pkg, SysTools.label(h.ctx, pkg))
        badge.show("Mode bermain aktif", SysTools.label(h.ctx, pkg), 4)
    }

    fun exit() {
        val f = applied ?: Profile()
        val pkg = activePkg
        activePkg = null; applied = null; misses = 0
        if (f.dnd) Tools.dnd(false)
        if (f.perf) Tools.performance(false)
        if (f.data) SysTools.dataSaver(false)
        if (f.refresh > 0) SysTools.refreshRate(0)
        if (f.res < 100) SysTools.resolution(100, 0, 0)
        if (f.rotate != 0) SysTools.rotation(0)
        if (f.hud) act("hud_off")
        if (f.xh) act("xh_off")
        if (f.rec) act("rec_stop")
        Sessions.end(h.ctx)
        if (pkg != null) badge.show("Mode bermain selesai", SysTools.label(h.ctx, pkg), 3)
    }
}

// ============================================================ pelindung, pengingat, jadwal
class Guard(private val h: Host, private val badge: BadgeKit) {
    private var lastTemp = 0L
    private var lastFull = 0L
    private var lastBreak = 0
    private var lastEye = System.currentTimeMillis()
    private val fired = HashSet<String>()

    fun tick(inGame: Boolean) {
        val p = h.prefs; val now = System.currentTimeMillis()
        val b = Sys.battery(h.ctx)
        val thr = p.gi("guard_temp", 42)
        if (p.gb("guard_on", true) && b.second >= thr && now - lastTemp > 5 * 60_000) {
            lastTemp = now
            if (p.gb("guard_saver", false)) Tools.batterySaver(true)
            badge.show("HP panas ${"%.1f".format(b.second)}°C", "Turunkan beban atau istirahat sebentar." + if (p.gb("guard_saver", false)) " Hemat daya dinyalakan." else "", 8)
        }
        if (p.gb("guard_full", false) && b.third && b.first >= 80 && now - lastFull > 30 * 60_000) {
            lastFull = now; badge.show("Baterai ${b.first}%", "Sudah 80%. Cabut charger untuk menjaga umur baterai.", 8)
        }
        if (inGame) {
            val every = p.gi("break_min", 0)
            val m = Sessions.sessionMinutes()
            if (every > 0 && m >= lastBreak + every && m > 0) { lastBreak = m; badge.show("Sudah main $m menit", "Waktunya istirahat sebentar.", 8) }
        } else lastBreak = 0
        val eye = p.gi("eye_min", 0)
        if (eye > 0 && now - lastEye > eye * 60_000L) { lastEye = now; badge.show("Istirahatkan mata", "Lihat objek jauh selama 20 detik (aturan 20-20-20).", 8) }
    }

    /** Jadwal otomatis dan pengingat event. Dipanggil tiap ~20 detik. */
    fun schedule(act: (String) -> Unit) {
        val cal = Calendar.getInstance()
        val hh = cal.get(Calendar.HOUR_OF_DAY); val mm = cal.get(Calendar.MINUTE)
        val day = 1 shl (cal.get(Calendar.DAY_OF_WEEK) - 1)
        val stamp = "${cal.get(Calendar.DAY_OF_YEAR)}-$hh:$mm"
        val p = h.prefs
        try {
            val arr = JSONArray(p.gs("sched", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.getInt("h") == hh && o.getInt("m") == mm && (o.optInt("d", 127) and day) != 0 && fired.add("s$i-$stamp")) {
                    when (o.getString("a")) {
                        "dnd_on" -> Tools.dnd(true); "dnd_off" -> Tools.dnd(false)
                        "perf_on" -> Tools.performance(true); "perf_off" -> Tools.performance(false)
                        "ram" -> Tools.cleanMemory(); "saver_on" -> Tools.batterySaver(true); "saver_off" -> Tools.batterySaver(false)
                    }
                    badge.show("Jadwal otomatis", o.getString("a"), 4)
                }
            }
            val ev = JSONArray(p.gs("events", "[]"))
            for (i in 0 until ev.length()) {
                val o = ev.getJSONObject(i)
                if (o.getInt("h") == hh && o.getInt("m") == mm && fired.add("e$i-$stamp")) badge.show("Pengingat", o.getString("t"), 10)
            }
        } catch (_: Throwable) { }
        if (fired.size > 200) fired.clear()
    }
}
