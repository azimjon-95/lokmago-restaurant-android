package uz.lokmago.restaurant.alert

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import uz.lokmago.restaurant.MainActivity
import uz.lokmago.restaurant.R

/**
 * Stol bronlari va ertalabki «Eslatma» bildirishnomalari.
 *  • Bron: buyurtmadagi uzun ovoz (order_alert) + tebranish, ovoz o'zi takrorlanadi (FLAG_INSISTENT) — «Qabul qilish» / «Rad etish»
 *    tugmalari ilovani ochmasdan ishlaydi. Bron yopilsa (boshqa telefon / mijoz bekor qildi) bildirishnoma o'chadi.
 *  • Eslatma: yengil standart SMS ovozi, qisqa tebranish — «Hammasi bor» / «Stopga qo'yish».
 * Bildirishnomada mijoz telefon raqami yo'q (qulf ekranida ko'rinmasin) — to'liq ma'lumot ilova ichida.
 */
@Singleton
class ReservationNotifier @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val notifier: Notifier,
) {
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    private fun ensureChannels() {
        val alarmSound = Uri.parse("android.resource://${ctx.packageName}/raw/order_alert")
        nm.createNotificationChannel(NotificationChannel(CH_RESERVATION, "Stol bronlari", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Mijoz stol bron qilganda ovozli signal"
            setSound(alarmSound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 800)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
        nm.createNotificationChannel(NotificationChannel(CH_MORNING, "Ertalabki eslatma", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Ish kuni boshida qisqa eslatma (yengil ovoz)"
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 250)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
    }

    fun notifyNewReservation(id: String, title: String, body: String) {
        if (!notifier.canPost()) return
        ensureChannels()
        val n = NotificationCompat.Builder(ctx, CH_RESERVATION)
            .setSmallIcon(R.drawable.ic_bell_ring).setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true).setAutoCancel(false).setTimeoutAfter(TIMEOUT_MS)
            .setContentIntent(open(MainActivity.TARGET_RESERVATIONS, id.hashCode()))
            .addAction(0, "✅ Qabul qilish", action(ReservationActionReceiver.ACTION_ACCEPT, id))
            .addAction(0, "❌ Rad etish", action(ReservationActionReceiver.ACTION_REJECT, id))
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT          // ovoz javob berilguncha takrorlanadi
        nm.notify(idFor(id), n)
    }

    fun cancelReservation(id: String) = nm.cancel(idFor(id))

    fun notifyMorning(title: String, body: String, reminder: Boolean) {
        if (!notifier.canPost()) return
        ensureChannels()
        val n = NotificationCompat.Builder(ctx, CH_MORNING)
            .setSmallIcon(R.drawable.ic_bell).setContentTitle(title).setContentText(body.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true).setOnlyAlertOnce(reminder)       // takror: yangilanadi, qayta chalmaydi
            .setContentIntent(open(MainActivity.TARGET_HOME, MORNING_ID))
            .addAction(0, "✅ Hammasi bor", action(ReservationActionReceiver.ACTION_MORNING_OK, ""))
            .addAction(0, "🛑 Stopga qo'yish", open(MainActivity.TARGET_STOP, MORNING_ID + 1))
            .build()
        nm.notify(MORNING_ID, n)
    }

    fun cancelMorning() = nm.cancel(MORNING_ID)

    private fun open(target: String, req: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_TARGET, target)
        return PendingIntent.getActivity(ctx, req + target.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(action: String, id: String): PendingIntent {
        val i = Intent(ctx, ReservationActionReceiver::class.java).setAction(action).putExtra(ReservationActionReceiver.EXTRA_ID, id)
        return PendingIntent.getBroadcast(ctx, (id + action).hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun idFor(id: String) = 0x5200_0000 or (id.hashCode() and 0xFFFFF)

    companion object {
        const val CH_RESERVATION = "reservation_v1"
        const val CH_MORNING = "morning_v1"
        private const val MORNING_ID = 0x5300_0001
        private const val TIMEOUT_MS = 10 * 60_000L
    }
}
