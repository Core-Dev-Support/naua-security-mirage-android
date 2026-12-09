package com.naua_security_mirage.app.vpn

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi

/**
 * API-23-safe Quick Settings tile facade.
 *
 * Calling static/companion methods directly on a [TileService] subclass triggers
 * class verification of `android.service.quicksettings.TileService` (API 24+),
 * which throws `NoClassDefFoundError` on Android 6.0 (API 23). Keeping callers
 * pointed at this plain object ensures `TileService` is never loaded below API 24.
 */
object QuickTileCompat {

    private const val VPN_TILE_CLASS = "com.naua_security_mirage.app.vpn.MirageTileService"
    private const val NOTIFY_TILE_CLASS = "com.naua_security_mirage.app.vpn.MirageNotifyTileService"

    fun setVpnTileEnabled(context: Context, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        try {
            val component = ComponentName(context.packageName, VPN_TILE_CLASS)
            val newState = if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            context.packageManager.setComponentEnabledSetting(
                component,
                newState,
                PackageManager.DONT_KILL_APP
            )
        } catch (_: Throwable) {
        }
    }

    fun requestVpnTileUpdate(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Api24.requestListeningState(context, VPN_TILE_CLASS)
        }
    }

    fun requestNotifyTileUpdate(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Api24.requestListeningState(context, NOTIFY_TILE_CLASS)
        }
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private object Api24 {
        fun requestListeningState(context: Context, className: String) {
            try {
                TileService.requestListeningState(
                    context,
                    ComponentName(context.packageName, className)
                )
            } catch (_: Throwable) {
            }
        }
    }
}
