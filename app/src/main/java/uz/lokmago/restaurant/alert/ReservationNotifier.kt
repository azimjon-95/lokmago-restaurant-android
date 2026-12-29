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
 *  • Bron: O'Z ohangi (reservation_alert) + tebranish, ~1 daqiqa takrorlanadi (FLAG_INSISTENT), keyin jim eslatma qoladi va javob
 *    berilmaguncha qayta chaladi (ReservationAlerts). «Qabul qilish» / «Rad etish» ilovani ochmasdan ishlaydi; bron yopilsa o'chadi.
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
        val alarmSound = Uri.parse("android.resource://${ctx.packageName}/raw/reservation_alert")     // buyurtma va kuryer ohangidan boshqa
        nm.deleteNotificationChannel("reservation_v1")                                                  // eski kanal: buyurtma ovozi bilan bir xil edi
        nm.createNotificationChannel(NotificationChannel(CH_WAITING, "Javob kutayotgan bronlar", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Signal tugagach qoladigan jim eslatma"; setSound(null, null); enableVibration(false)
        })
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
        nm.cancel(idFor(id))                                      // takror signal: yangilanish emas, yangidan chalinsin
        val n = base(CH_RESERVATION, id, title, body)
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL)
            .setTimeoutAfter(TIMEOUT_MS)                          // jarayon to'xtab qolsa ham cheksiz chalmasin (server qayta yuboradi)
            .setFullScreenIntent(open(MainActivity.TARGET_RESERVATIONS, id.hashCode()), true)
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT          // ovoz javob berilguncha takrorlanadi
        nm.notify(idFor(id), n)
    }

    /** Signal tugadi / «Keyinroq»: jim eslatma, tugmalari bilan. */
    fun notifyWaiting(id: String, title: String, body: String) {
        if (!notifier.canPost()) return
        ensureChannels()
        nm.notify(idFor(id), base(CH_WAITING, id, title, body).setSilent(true).setPriority(NotificationCompat.PRIORITY_LOW).build())
    }

    private fun base(channel: String, id: String, title: String, body: String) = NotificationCompat.Builder(ctx, channel)
        .setSmallIcon(R.drawable.ic_calendar).setColor(0xFF7C33F2.toInt()).setContentTitle(title).setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setOngoing(true).setAutoCancel(false)
        .setContentIntent(open(MainActivity.TARGET_RESERVATIONS, id.hashCode()))
        .addAction(0, "✅ Qabul qilish", action(ReservationActionReceiver.ACTION_ACCEPT, id))
        .addAction(0, "❌ Rad etish", action(ReservationActionReceiver.ACTION_REJECT, id))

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
        const val CH_RESERVATION = "reservation_v2"
        const val CH_WAITING = "reservation_wait_v1"
        /** Baland signal davomiyligi; keyin jim eslatma, 3 daqiqadan so'ng yana. */
        const val LOUD_MS = 60_000L
        const val CH_MORNING = "morning_v1"
        private const val MORNING_ID = 0x5300_0001
        private const val TIMEOUT_MS = 150_000L
    }
}
