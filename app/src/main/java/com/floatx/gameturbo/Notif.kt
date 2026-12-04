package com.floatx.gameturbo

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.session.PlaybackState
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Mendengarkan notifikasi (untuk lencana mengintip, balas cepat, dan kontrol musik). Butuh akses notifikasi. */
class FlowNotifService : NotificationListenerService() {
    override fun onListenerConnected() { NotifHub.connected = true }
    override fun onListenerDisconnected() { NotifHub.connected = false }
    override fun onNotificationPosted(sbn: StatusBarNotification) { NotifHub.onPosted?.invoke(sbn) }
}

object NotifHub {
    @Volatile var connected = false
    var onPosted: ((StatusBarNotification) -> Unit)? = null

    fun hasAccess(ctx: Context) = androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun openAccessSettings(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun sendReply(ctx: Context, a: Notification.Action, text: String) {
        try {
            val ri = a.remoteInputs ?: return
            val i = Intent(); val b = Bundle()
            ri.forEach { b.putCharSequence(it.resultKey, text) }
            RemoteInput.addResultsToIntent(ri, i, b)
            a.actionIntent.send(ctx, 0, i)
        } catch (e: Throwable) { Toast.makeText(ctx, "Balasan gagal: ${e.message}", Toast.LENGTH_SHORT).show() }
    }
}

// ============================================================ musik mini lengkap
@Composable
fun MusicFull() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ctl by remember { mutableStateOf<MediaController?>(null) }
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var art by remember { mutableStateOf<ImageBitmap?>(null) }
    var playing by remember { mutableStateOf(false) }
    var pos by remember { mutableFloatStateOf(0f) }
    var dur by remember { mutableFloatStateOf(0f) }
    var seeking by remember { mutableStateOf(false) }
    val access = NotifHub.hasAccess(ctx)
    LaunchedEffect(access) {
        while (access) {
            try {
                val sm = ctx.getSystemService(MediaSessionManager::class.java)
                val list = sm.getActiveSessions(ComponentName(ctx, FlowNotifService::class.java))
                val c = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
                ctl = c
                val md = c?.metadata; val ps = c?.playbackState
                title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
                artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                art = (md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART))?.asImageBitmap()
                playing = ps?.state == PlaybackState.STATE_PLAYING
                dur = (md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).toFloat()
                if (!seeking && ps != null) {
                    pos = ps.position + if (playing) (SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed else 0f
                }
            } catch (_: Throwable) { }
            delay(1000)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!access) {
            Text("Beri akses notifikasi agar judul lagu, cover, dan geser posisi tampil.", color = C.Dim, fontSize = 12.sp)
            Chip("Beri akses notifikasi", true) { NotifHub.openAccessSettings(ctx) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniBtn("Sebelumnya", Modifier.weight(1f)) { scope.launch(Dispatchers.IO) { Tools.media(88) } }
                MiniBtn("Putar/Jeda", Modifier.weight(1f)) { scope.launch(Dispatchers.IO) { Tools.media(85) } }
                MiniBtn("Berikutnya", Modifier.weight(1f)) { scope.launch(Dispatchers.IO) { Tools.media(87) } }
            }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val a = art
            if (a != null) Image(a, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
            else Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x22FFFFFF)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.MusicNote, null, tint = C.Dim) }
            Column(Modifier.weight(1f)) {
                Text(title.ifEmpty { "Tidak ada musik" }, color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(artist, color = C.Dim, fontSize = 12.sp, maxLines = 1)
            }
        }
        if (dur > 0f) Slider(
            pos.coerceIn(0f, dur), { pos = it; seeking = true }, valueRange = 0f..dur,
            onValueChangeFinished = { ctl?.transportControls?.seekTo(pos.toLong()); seeking = false },
            colors = SliderDefaults.colors(thumbColor = C.Cyan, activeTrackColor = C.Blue)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniBtn("Sebelumnya", Modifier.weight(1f)) { ctl?.transportControls?.skipToPrevious() }
            MiniBtn(if (playing) "Jeda" else "Putar", Modifier.weight(1f)) { if (playing) ctl?.transportControls?.pause() else ctl?.transportControls?.play() }
            MiniBtn("Berikutnya", Modifier.weight(1f)) { ctl?.transportControls?.skipToNext() }
        }
    }
}

// ============================================================ pemutar video lengkap
@Composable
fun VideoPlus(prefs: Prefs) {
    val uri = prefs.video
    if (uri.isEmpty()) {
        Text("Belum ada video. Buka FlowDeck, tab Setelan, lalu Pilih Video.", color = C.Dim, fontSize = 12.sp)
        return
    }
    var vv by remember { mutableStateOf<VideoView?>(null) }
    var mp by remember { mutableStateOf<MediaPlayer?>(null) }
    var speed by remember { mutableFloatStateOf(1f) }
    var loop by remember { mutableStateOf(false) }
    var audioOnly by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AndroidView(
            factory = { c ->
                VideoView(c).apply {
                    setVideoURI(Uri.parse(uri))
                    setOnPreparedListener { m -> mp = m; m.isLooping = loop; start() }
                    vv = this
                }
            },
            onRelease = { it.stopPlayback() },
            modifier = Modifier.fillMaxWidth().height(if (audioOnly) 1.dp else 170.dp).clip(RoundedCornerShape(12.dp))
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            MiniBtn("-10s", Modifier.weight(1f)) { vv?.let { it.seekTo((it.currentPosition - 10000).coerceAtLeast(0)) } }
            MiniBtn("Putar/Jeda", Modifier.weight(1.4f)) { vv?.let { if (it.isPlaying) it.pause() else it.start() } }
            MiniBtn("+10s", Modifier.weight(1f)) { vv?.let { it.seekTo(it.currentPosition + 10000) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("${speed}x", false) {
                speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; 2f -> 0.5f; else -> 1f }
                try { mp?.playbackParams = PlaybackParams().setSpeed(speed) } catch (_: Throwable) { }
            }
            Chip(if (loop) "Ulang: ON" else "Ulang", loop) { loop = !loop; mp?.isLooping = loop }
            Chip(if (audioOnly) "Audio saja: ON" else "Audio saja", audioOnly) { audioOnly = !audioOnly }
        }
    }
}

// ============================================================ mini tools baru
@Composable
fun VolBrightMini() {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(AudioManager::class.java) }
    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat()
    var vol by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()) }
    var br by remember { mutableFloatStateOf(50f) }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Volume media", color = C.Dim, fontSize = 12.sp)
        Slider(vol, { vol = it; am.setStreamVolume(AudioManager.STREAM_MUSIC, it.toInt(), 0) }, valueRange = 0f..max, colors = SliderDefaults.colors(thumbColor = C.Cyan, activeTrackColor = C.Blue))
        Text("Kecerahan layar", color = C.Dim, fontSize = 12.sp)
        Slider(br, { br = it }, valueRange = 1f..100f,
            onValueChangeFinished = { scope.launch(Dispatchers.IO) { SysTools.brightness(br.toInt()) } },
            colors = SliderDefaults.colors(thumbColor = C.Cyan, activeTrackColor = C.Blue))
    }
}

@Composable
fun FlashMini() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        MiniBtn(if (on) "Matikan senter" else "Nyalakan senter", Modifier.weight(1f)) {
            try {
                val cm = ctx.getSystemService(android.hardware.camera2.CameraManager::class.java)
                val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                if (id != null) { on = !on; cm.setTorchMode(id, on) } else Toast.makeText(ctx, "HP tidak punya flash", Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) { Toast.makeText(ctx, "Senter gagal: ${e.message}", Toast.LENGTH_SHORT).show() }
        }
    }
}

@Composable
fun StopwatchMini() {
    var run by remember { mutableStateOf(false) }
    var ms by remember { mutableLongStateOf(0L) }
    val laps = remember { mutableStateListOf<Long>() }
    LaunchedEffect(run) { var last = SystemClock.elapsedRealtime(); while (run) { delay(50); val n = SystemClock.elapsedRealtime(); ms += n - last; last = n } }
    fun fmt(v: Long) = "%02d:%02d.%02d".format(v / 60000, v / 1000 % 60, v / 10 % 100)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(fmt(ms), color = C.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniBtn(if (run) "Jeda" else "Mulai", Modifier.weight(1f)) { run = !run }
            MiniBtn("Lap", Modifier.weight(1f)) { if (run) laps.add(0, ms) }
            MiniBtn("Reset", Modifier.weight(1f)) { run = false; ms = 0; laps.clear() }
        }
        laps.take(4).forEachIndexed { i, l -> Text("Lap ${laps.size - i}: ${fmt(l)}", color = C.Dim, fontSize = 12.sp) }
    }
}

@Composable
fun TodoMini() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val items = remember {
        mutableStateListOf<Pair<String, Boolean>>().also { l ->
            try { val a = JSONArray(prefs.gs("todo", "[]")); for (i in 0 until a.length()) l.add(a.getJSONObject(i).getString("t") to a.getJSONObject(i).getBoolean("d")) } catch (_: Throwable) { }
        }
    }
    fun save() { prefs.ss("todo", JSONArray().also { a -> items.forEach { a.put(JSONObject().put("t", it.first).put("d", it.second)) } }.toString()) }
    var t by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)).padding(8.dp)) {
                if (t.isEmpty()) Text("Tugas baru...", color = C.Dim, fontSize = 13.sp)
                BasicTextField(t, { t = it }, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 13.sp), cursorBrush = SolidColor(C.Cyan), modifier = Modifier.fillMaxWidth())
            }
            Chip("Tambah", true) { if (t.isNotBlank()) { items.add(0, t.trim() to false); t = ""; save() } }
        }
        items.forEachIndexed { i, it ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(if (it.second) Icons.Rounded.Check else Icons.Rounded.Remove, null, tint = if (it.second) C.Green else C.Dim, modifier = Modifier.size(20.dp).clickable { items[i] = it.first to !it.second; save() })
                Text(it.first, color = if (it.second) C.Dim else C.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.Close, null, tint = C.Red, modifier = Modifier.size(18.dp).clickable { items.removeAt(i); save() })
            }
        }
    }
}

/** Teks cepat: ketuk untuk mengetik ke jendela app di atas, atau menyalin ke clipboard. */
@Composable
fun SnippetMini(typeToTop: (String) -> Boolean) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val items = remember {
        mutableStateListOf<String>().also { l -> try { val a = JSONArray(prefs.gs("snippets", "[]")); for (i in 0 until a.length()) l.add(a.getString(i)) } catch (_: Throwable) { } }
    }
    fun save() { prefs.ss("snippets", JSONArray(items.toList()).toString()) }
    var t by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0x33000000)).padding(8.dp)) {
                if (t.isEmpty()) Text("Teks baru...", color = C.Dim, fontSize = 13.sp)
                BasicTextField(t, { t = it }, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 13.sp), cursorBrush = SolidColor(C.Cyan), modifier = Modifier.fillMaxWidth())
            }
            Chip("Simpan", true) { if (t.isNotBlank()) { items.add(0, t.trim()); t = ""; save() } }
        }
        items.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0x22FFFFFF)).clickable {
                    if (!typeToTop(s)) {
                        val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("snippet", s))
                        Toast.makeText(ctx, "Disalin ke clipboard", Toast.LENGTH_SHORT).show()
                    }
                }.padding(8.dp)) { Text(s, color = C.Text, fontSize = 13.sp, maxLines = 2) }
                Icon(Icons.Rounded.Close, null, tint = C.Red, modifier = Modifier.size(18.dp).clickable { items.removeAt(i); save() })
            }
        }
    }
}
