package uz.lokmago.restaurant.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import uz.lokmago.restaurant.R

/** «Yangi versiya» bildirishnomasi: oddiy SMS ovozi; bosilsa Google Play sahifasi ochiladi. */
object AppUpdateNotifier {
    private const val CHANNEL = "app_update_v1"
    private const val ID = 7301

    fun playIntent(url: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun show(ctx: Context, title: String, body: String, url: String) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Ilova yangilanishi", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Yangi versiya chiqqanda: nimalar yangi va yangilash havolasi"
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                enableVibration(true); vibrationPattern = longArrayOf(0, 300)
            })
            val open = PendingIntent.getActivity(ctx, 73, playIntent(url), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_bell_ring).setContentTitle(title).setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true).setContentIntent(open).build()
            if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) nm.notify(ID, n)
        } catch (_: Throwable) { /* bildirishnoma xatosi push oqimini buzmasin */ }
    }
}
