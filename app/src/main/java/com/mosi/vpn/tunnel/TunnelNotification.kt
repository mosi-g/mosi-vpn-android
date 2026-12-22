package com.mosi.vpn.tunnel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.mosi.vpn.MainActivity
import com.mosi.vpn.R
import com.mosi.vpn.core.L

/** Foreground-service notification with a Disconnect action. */
class TunnelNotification(private val ctx: Context) {

    fun createChannel() {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, ctx.getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        )
    }

    fun build(text: String): Notification {
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            ctx, 1, Intent(ctx, TunnelService::class.java).setAction(TunnelService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(ctx, CHANNEL_ID)
            .setContentTitle("Mosi VPN")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_mosi)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(Notification.Action.Builder(R.drawable.ic_stat_mosi, L.notifDisconnect, stop).build())
            .build()
    }

    fun update(text: String) {
        ctx.getSystemService(NotificationManager::class.java).notify(ID, build(text))
    }

    companion object {
        const val ID = 1
        private const val CHANNEL_ID = "mosi_vpn"
    }
}
