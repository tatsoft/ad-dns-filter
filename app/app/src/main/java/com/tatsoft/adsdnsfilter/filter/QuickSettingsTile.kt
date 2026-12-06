package com.tatsoft.adsdnsfilter.filter

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.tatsoft.adsdnsfilter.MainActivity
import com.tatsoft.adsdnsfilter.R

/** Quick Settings tile: tap to start/stop the DNS filter. */
class QuickSettingsTile : TileService() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onTileAdded() = render()
    override fun onStartListening() = render()

    override fun onClick() {
        if (FilterVpnService.isRunning) {
            startService(Intent(this, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_STOP))
            handler.postDelayed({ render() }, 300)
        } else {
            val consent = VpnService.prepare(this)
            if (consent != null) {
                try {
                    startActivityAndCollapse(consent)
                } catch (t: Throwable) {
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            } else {
                val started = runCatching {
                    ContextCompat.startForegroundService(
                        this,
                        Intent(this, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_START)
                    )
                }.isSuccess
                if (!started) {
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            handler.postDelayed({ render() }, 600)
        }
    }

    private fun render() {
        val active = FilterVpnService.isRunning
        val tile = getQsTile()
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (active) getString(R.string.tile_on) else getString(R.string.tile_off)
        tile.updateTile()
    }
}
