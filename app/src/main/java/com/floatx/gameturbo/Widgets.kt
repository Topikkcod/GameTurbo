package com.floatx.gameturbo

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews

/** Activity transparan: meneruskan aksi dari shortcut dan widget ke OverlayService. */
class ActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val act = intent.getStringExtra("act")
        if (act != null) {
            try { svc(this, act) } catch (_: Throwable) { }
        }
        finish()
    }
}

/** Tile Pengaturan Cepat: menyalakan atau mematikan mode bermain. */
class FlowTileService : TileService() {
    override fun onStartListening() {
        qsTile?.let { it.state = if (Prefs(this).gb("tile_on", false)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; it.updateTile() }
    }

    override fun onClick() {
        val p = Prefs(this)
        val on = !p.gb("tile_on", false)
        p.sb("tile_on", on)
        try { svc(this, if (on) "bubble_on" else "bubble_off") } catch (_: Throwable) { }
        try { svc(this, "game_toggle") } catch (_: Throwable) { }
        onStartListening()
    }
}

/** Widget layar utama: tombol Mode bermain, Panel, dan Panik. */
class FlowWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        fun pi(act: String, code: Int) = PendingIntent.getActivity(
            ctx, code, Intent(ctx, ActionActivity::class.java).putExtra("act", act), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        for (id in ids) {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_flowdeck)
            rv.setOnClickPendingIntent(R.id.w_game, pi("game_toggle", 1))
            rv.setOnClickPendingIntent(R.id.w_panel, pi("panel", 2))
            rv.setOnClickPendingIntent(R.id.w_panic, pi("panic", 3))
            mgr.updateAppWidget(id, rv)
        }
    }
}
