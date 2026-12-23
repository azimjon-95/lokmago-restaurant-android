package uz.lokmago.restaurant.data.local

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import uz.lokmago.restaurant.MainActivity

/**
 * Kirish tugaganda (login'dan 30 kun o'tdi yoki server chiqardi) telefonga oddiy yangi-SMS ovozi va tebranish bilan bildirishnoma:
 * restoran/kuryer ilova endi buyurtma olmayotganini ANIQ bilsin va qayta kirsin.
 */
object SessionEndNotifier {
    private const val CHANNEL = "session_end_v1"
    private const val ID_RESTAURANT = 7201
    private const val ID_COURIER = 7202

    fun show(ctx: Context, reason: String, courier: Boolean) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Kirish muddati", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Kirish tugaganda: ilovaga qayta kirish kerakligi haqida ogohlantirish"
                setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                enableVibration(true); vibrationPattern = longArrayOf(0, 350, 150, 350)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            })
            val open = PendingIntent.getActivity(ctx, 72, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(uz.lokmago.restaurant.R.drawable.ic_bell_ring)
                .setContentTitle(if (courier) "Kuryer kirishi tugadi" else "Kirish tugadi")
                .setContentText(reason)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true).setContentIntent(open).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build()
            if (NotificationManagerCompat.from(ctx).areNotificationsEnabled()) nm.notify(if (courier) ID_COURIER else ID_RESTAURANT, n)
        } catch (_: Throwable) { /* bildirishnoma xatosi kirish oqimini buzmasin */ }
    }
}

/** Kirish muddati tugaydigan paytga signal qo'yadi (ilova yopiq bo'lsa ham). Aniq-signal ruxsati kerak emas: bir necha daqiqa kechikishi mumkin. */
object SessionExpiryScheduler {
    private const val REQ = 7203

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(ctx, REQ, Intent(ctx, SessionExpiryReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(ctx: Context, atMs: Long?) {
        try {
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            if (atMs == null) { am.cancel(pending(ctx)); return }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(atMs, System.currentTimeMillis() + 5_000), pending(ctx))
        } catch (_: Throwable) { /* signal qo'yilmasa — ilova ochilganda/so'rovda baribir tekshiriladi */ }
    }
}

@AndroidEntryPoint
class SessionExpiryReceiver : BroadcastReceiver() {
    @Inject lateinit var session: SessionStore

    override fun onReceive(context: Context, intent: Intent) {
        session.enforceExpiry()
        session.scheduleExpiry()
    }
}
