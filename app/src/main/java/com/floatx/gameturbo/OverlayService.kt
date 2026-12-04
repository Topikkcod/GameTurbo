package com.floatx.gameturbo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sqrt

class OverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lc = LifecycleRegistry(this)
    private val ssc = SavedStateRegistryController.create(this)
    private val vms = ViewModelStore()
    override val lifecycle: Lifecycle get() = lc
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = vms

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var host: Host
    private lateinit var engine: FloatEngine
    private lateinit var bubble: BubbleKit
    private lateinit var panel: PanelKit
    private lateinit var sidebar: SidebarKit
    private lateinit var badge: BadgeKit
    private lateinit var draw: DrawKit
    private lateinit var night: NightKit
    private lateinit var tlock: TouchLockKit
    private lateinit var nav: NavKit
    private lateinit var lockKit: LockKit
    private lateinit var zone: ZoneKit
    private lateinit var widgets: WidgetKit
    private lateinit var watcher: GameWatcher
    private lateinit var guard: Guard

    private val favState = mutableStateOf<List<AppItem>>(emptyList())
    private var allApps: List<AppItem>? = null
    private val extra = HashMap<String, View>()
    private val snap = mutableStateOf<Snap?>(null)
    private var hudView: View? = null
    private var hudJob: Job? = null
    private val unlockedUntil = HashMap<String, Long>()
    private var extraMin = 0
    private var sensors: SensorManager? = null

    private fun owners(v: ComposeView) = v.apply {
        setViewTreeLifecycleOwner(this@OverlayService)
        setViewTreeSavedStateRegistryOwner(this@OverlayService)
        setViewTreeViewModelStoreOwner(this@OverlayService)
    }

    private fun toast(s: String) = main.post { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() }

    override fun onCreate() {
        super.onCreate()
        ssc.performAttach(); ssc.performRestore(null)
        lc.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("gt", "FlowDeck", NotificationManager.IMPORTANCE_MIN))
        startForeground(1, buildNotif(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)

        wm = getSystemService(WindowManager::class.java)
        host = Host(this, wm, scope, main, { v -> owners(v) }, { t -> toast(t) })
        host.dispatch = { k -> main.post { dispatch(k, null) } }
        engine = FloatEngine(host); badge = BadgeKit(host)
        panel = PanelKit(host, engine) { favState.value }
        sidebar = SidebarKit(host) { favState.value }
        bubble = BubbleKit(host); draw = DrawKit(host); night = NightKit(host); tlock = TouchLockKit(host)
        nav = NavKit(host); lockKit = LockKit(host); zone = ZoneKit(host); widgets = WidgetKit(host)
        watcher = GameWatcher(host, badge) { k -> main.post { dispatch(k, null) } }
        guard = Guard(host, badge)

        lc.handleLifecycleEvent(Lifecycle.Event.ON_START); lc.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        if (host.prefs.gb("b_on", true)) bubble.show()
        if (host.prefs.gb("sb_on", false)) sidebar.show()
        NotifHub.onPosted = { handleNotif(it) }
        scope.launch { allApps = Apps.load(this@OverlayService); refreshFavs() }
        setupShake()
        scope.launch {
            var n = 0
            while (true) { delay(3000); try { tick(n++) } catch (_: Throwable) { } }
        }
    }

    private fun refreshFavs() {
        val all = allApps ?: return
        val f = host.prefs.favs
        favState.value = all.filter { it.pkg in f }
    }

    // ------------------------------------------------------------ notifikasi tetap di status bar
    private fun buildNotif(): Notification {
        fun pi(a: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, OverlayService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val ic = Icon.createWithResource(this, R.mipmap.ic_launcher)
        val b = Notification.Builder(this, "gt").setContentTitle("FlowDeck aktif")
            .setContentText(if (Rec.running) "Sedang merekam layar" else "Bubble berjalan")
            .setSmallIcon(R.mipmap.ic_launcher).setOngoing(true)
            .addAction(Notification.Action.Builder(ic, "Panik", pi("panic", 1)).build())
            .addAction(Notification.Action.Builder(ic, "Panel", pi("panel", 2)).build())
        if (Rec.running) b.addAction(Notification.Action.Builder(ic, "Berhenti rekam", pi("rec_stop", 3)).build())
        return b.build()
    }

    private fun updateNotif() { getSystemService(NotificationManager::class.java).notify(1, buildNotif()) }

    // ------------------------------------------------------------ aksi pusat
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        i?.action?.let { dispatch(it, i) }
        return START_STICKY
    }

    private fun openApp(pkg: String, label: String) { engine.openApp(pkg, label) }

    private fun dispatch(a: String, i: Intent?) {
        if (a.startsWith("open:")) {
            val p = a.removePrefix("open:").split("|")
            openApp(p[0], p.getOrElse(1) { p[0] }); return
        }
        when (a) {
            "open" -> openApp(i?.getStringExtra("pkg") ?: "", i?.getStringExtra("label") ?: "")
            "panel" -> panel.toggle()
            "browser" -> engine.openBrowser()
            "split" -> engine.split()
            "panic" -> engine.panic()
            "peek" -> engine.togglePeek()
            "peek_hold_down" -> engine.holdPeek(true)
            "peek_hold_up" -> engine.holdPeek(false)
            "close_all" -> engine.closeAll()
            "shot" -> screenshot()
            "rec_toggle" -> if (Rec.running) stopRec() else startRec()
            "rec_start" -> if (!Rec.running) startRec()
            "rec_stop" -> if (Rec.running) stopRec()
            "clip_toggle" -> { if (Clip.running) { Clip.stop(); toast("Clip instan mati") } else { Clip.start(host); toast("Clip instan aktif") } }
            "clip_save" -> Clip.save(host)
            "draw" -> draw.toggle()
            "night" -> night.toggle()
            "lock_touch" -> tlock.toggle()
            "nav" -> nav.toggle()
            "sidebar" -> { sidebar.toggle(); host.prefs.sb("sb_on", sidebar.on) }
            "widget_batt" -> widgets.toggle("batt")
            "widget_ping" -> widgets.toggle("ping")
            "hud_on" -> toggleHud(true)
            "hud_off" -> toggleHud(false)
            "hud_toggle" -> toggleHud(null)
            "xh_on" -> showXh(true)
            "xh_off" -> showXh(false)
            "xh_toggle" -> showXh(null)
            "clock_toggle" -> showClock(null)
            "qr" -> scanQr()
            "image" -> openSavedImage()
            "ram" -> scope.launch { Tools.cleanMemory(); toast("Memori dibersihkan") }
            "dnd" -> { val on = !host.prefs.gb("dnd_on", false); host.prefs.sb("dnd_on", on); scope.launch { Tools.dnd(on) }; toast(if (on) "Jangan Ganggu aktif" else "Jangan Ganggu mati") }
            "game_toggle" -> scope.launch { if (watcher.inGame) watcher.exit() else Sys.foregroundPkg()?.let { if (it != packageName) watcher.enter(it) } }
            "zone_edit" -> zone.start()
            "night_apply" -> night.set(host.prefs.gi("night_lv", 40), host.prefs.gi("night_dim", 20))
            "bubble_on" -> { host.prefs.sb("b_on", true); bubble.show() }
            "bubble_off" -> { host.prefs.sb("b_on", false); bubble.remove() }
            "reload" -> { bubble.refresh(); setupShake(); scope.launch { refreshFavs() } }
            "favs" -> refreshFavs()
            "layout_open" -> i?.getStringExtra("name")?.let { engine.openLayout(it) }
            "stop" -> stopSelf()
        }
    }

    // ------------------------------------------------------------ screenshot, rekam, QR, gambar
    private fun saveBitmap(b: Bitmap): Uri? {
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "FlowDeck_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/FlowDeck")
        }
        val u = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return null
        contentResolver.openOutputStream(u)?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return u
    }

    private fun screenshot() {
        if (!Shell.ready()) { toast("Shizuku belum aktif"); return }
        scope.launch {
            val b = Shot.capture()
            if (b == null) { toast("Screenshot gagal"); return@launch }
            saveBitmap(b)
            if (host.prefs.gb("shot_edit", true)) main.post { engine.openImage(b, "Screenshot") } else toast("Screenshot tersimpan di Pictures/FlowDeck")
        }
    }

    private fun startRec() {
        if (!Shell.ready()) { toast("Shizuku belum aktif"); return }
        Rec.start(host) { bubble.setVisible(true); updateNotif() }
        if (host.prefs.gb("rec_hide", false)) bubble.setVisible(false)
        updateNotif(); toast("Merekam. Berhenti lewat notifikasi atau bubble.")
    }

    private fun stopRec() {
        Rec.stop(); bubble.setVisible(true); updateNotif(); toast("Rekaman disimpan di Movies/FlowDeck")
    }

    private fun scanQr() {
        if (!Shell.ready()) { toast("Shizuku belum aktif"); return }
        scope.launch {
            val b = Shot.capture()
            val t = b?.let { Qr.decode(it) }
            if (t == null) { badge.show("Pindai QR", "Tidak ada QR terdeteksi di layar.", 4); return@launch }
            val acts = ArrayList<Pair<String, () -> Unit>>()
            acts.add("Salin" to {
                getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("qr", t)); toast("Disalin")
            })
            if (t.startsWith("http")) acts.add("Buka" to {
                engine.openBrowser(); main.postDelayed({ engine.wins.lastOrNull { it.kind == 1 }?.browser?.tabs?.firstOrNull()?.web?.loadUrl(t) }, 400)
            })
            badge.show("QR terdeteksi", t, 12, null, acts)
        }
    }

    private fun openSavedImage() {
        val s = host.prefs.gs("img_uri")
        if (s.isEmpty()) { toast("Pilih gambar dulu di FlowDeck, tab Setelan"); return }
        scope.launch {
            try {
                val b = contentResolver.openInputStream(Uri.parse(s))?.use { BitmapFactory.decodeStream(it) }
                if (b != null) main.post { engine.openImage(b, "Gambar") } else toast("Gambar tidak bisa dibuka")
            } catch (e: Throwable) { toast("Gambar gagal: ${e.message}") }
        }
    }

    // ------------------------------------------------------------ HUD, crosshair, jam
    private fun toggleExtra(key: String, on: Boolean?, gravity: Int, x: Int, y: Int, content: @androidx.compose.runtime.Composable () -> Unit) {
        val has = extra.containsKey(key)
        val want = on ?: !has
        extra.remove(key)?.let { host.remove(it) }
        if (want) {
            val l = host.params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, x, y, touchable = false, gravity = gravity)
            l.alpha = 0.8f
            val v = host.compose { content() }
            if (host.add(v, l)) extra[key] = v
        }
    }

    private fun showXh(on: Boolean?) {
        val p = host.prefs
        toggleExtra("xh", on, Gravity.CENTER, 0, 0) { CrosshairView(p.xhStyle, XhColors[p.xhColor % XhColors.size], p.xhSize) }
    }

    private fun showClock(on: Boolean?) = toggleExtra("clock", on, Gravity.TOP or Gravity.END, 16, 60) { GameClock() }

    private fun toggleHud(on: Boolean?) {
        val want = on ?: (hudView == null)
        if (want && hudView == null) {
            toggleExtra("hud", true, Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, 40) { Hud(snap.value) }
            hudView = extra["hud"]
            hudJob = scope.launch {
                Stats.start()
                var last = System.currentTimeMillis(); var n = 0
                while (hudView != null) {
                    delay(1000)
                    val now = System.currentTimeMillis()
                    val s = Stats.sample(this@OverlayService, (now - last) / 1000.0)
                    snap.value = s; last = now
                    if (Sessions.active && n++ % 3 == 0) Sessions.add(this@OverlayService, s.fps)
                }
            }
        } else if (!want) {
            extra.remove("hud")?.let { host.remove(it) }
            hudView = null; hudJob?.cancel()
        }
    }

    // ------------------------------------------------------------ notifikasi mengintip dan balas cepat
    private fun handleNotif(sbn: StatusBarNotification) {
        val p = host.prefs
        val mode = p.gi("peek_mode", 0)
        if (mode == 0 || (mode == 1 && !watcher.inGame)) return
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val label = SysTools.label(this, sbn.packageName)
        val icon = try { packageManager.getApplicationIcon(sbn.packageName).toBitmap(64, 64).asImageBitmap() } catch (e: Throwable) { null }
        val replyAct = n.actions?.firstOrNull { a -> a.remoteInputs?.isNotEmpty() == true }
        val reply: ((String) -> Unit)? = replyAct?.let { a -> { t: String -> NotifHub.sendReply(this, a, t) } }
        badge.show("$label: $title", text, 8, icon, listOf("Buka" to { openApp(sbn.packageName, label) }), reply)
    }

    // ------------------------------------------------------------ kocok untuk panik
    private val shake = object : SensorEventListener {
        var cnt = 0; var lastT = 0L; var lastFire = 0L
        override fun onSensorChanged(e: SensorEvent) {
            val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / 9.81f
            if (g < 2.6f) return
            val t = System.currentTimeMillis()
            cnt = if (t - lastT in 80..700) cnt + 1 else 1
            lastT = t
            if (cnt >= 3 && t - lastFire > 1500) { lastFire = t; cnt = 0; main.post { engine.panic() } }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) { }
    }

    private fun setupShake() {
        sensors?.unregisterListener(shake)
        if (!host.prefs.gb("shake_panic", false)) return
        sensors = getSystemService(SensorManager::class.java)
        sensors?.registerListener(shake, sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_UI)
    }

    // ------------------------------------------------------------ pemantau berkala
    private fun tick(n: Int) {
        val fg = if (Shell.ready()) Sys.foregroundPkg() else null
        watcher.tick(fg)
        guard.tick(watcher.inGame)
        checkLocks(fg)
        if (n % 7 == 0) guard.schedule { }
    }

    private fun checkLocks(fg: String?) {
        if (fg == null || lockKit.on || !Pin.isSet(host.prefs)) return
        val p = host.prefs; val now = System.currentTimeMillis()
        val locked = p.gs("lock_pkgs").split(",").filter { it.isNotEmpty() }
        if (fg in locked && (unlockedUntil[fg] ?: 0L) < now) {
            Shell.run("input keyevent 3")
            main.post { lockKit.show("App terkunci", SysTools.label(this, fg)) { unlockedUntil[fg] = System.currentTimeMillis() + 5 * 60_000 } }
            return
        }
        val lim = p.gi("limit_min", 0)
        if (lim > 0 && watcher.inGame && Sessions.todayMinutes(this) >= lim + extraMin) {
            Shell.run("input keyevent 3")
            main.post { lockKit.show("Waktu bermain habis", "Masukkan PIN untuk tambah 15 menit") { extraMin += 15 } }
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onDestroy() {
        if (watcher.inGame) watcher.exit()
        if (Rec.running) Rec.stop()
        if (Clip.running) Clip.stop()
        sensors?.unregisterListener(shake)
        NotifHub.onPosted = null
        engine.destroyAll(); bubble.remove(); panel.hide(); sidebar.hide(); draw.stop(); night.stop(); tlock.stop(); nav.stop(); widgets.stopAll(); lockKit.hide(); zone.stop()
        extra.values.forEach { host.remove(it) }; extra.clear()
        lc.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        vms.clear(); scope.cancel()
        super.onDestroy()
    }
}
