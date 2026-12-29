package uz.lokmago.restaurant.alert

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import uz.lokmago.restaurant.MainActivity
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.data.local.SettingsStore
import uz.lokmago.restaurant.domain.Order
import uz.lokmago.restaurant.domain.deliveryWhoTitle
import uz.lokmago.restaurant.util.som

@Singleton
class Notifier @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val settings: SettingsStore,
) {
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    fun ensureChannels() {
        // By NAME, not by numeric id: ids change between builds, so a channel created earlier would keep a dead URI.
        // Replacing res/raw/order_alert.* therefore needs no code change.
        val sound = Uri.parse("android.resource://${ctx.packageName}/raw/order_alert")
        nm.deleteNotificationChannel("orders_new_v1") // old channel pointed at a numeric resource id
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        nm.createNotificationChannel(NotificationChannel(CH_ORDERS, ctx.getString(R.string.channel_orders_name), NotificationManager.IMPORTANCE_HIGH).apply {
            description = ctx.getString(R.string.channel_orders_desc)
            setSound(sound, attrs)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 900)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(false)
        })
        nm.createNotificationChannel(NotificationChannel(CH_LISTEN, "Buyurtmalarni kuzatish", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Ilova yopiq yoki telefon bloklangan bo'lsa ham yangi buyurtmani darhol bildirish uchun doimiy ulanish"
            setSound(null, null); enableVibration(false); setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, ctx.getString(R.string.channel_alert_name), NotificationManager.IMPORTANCE_LOW).apply {
            description = ctx.getString(R.string.channel_alert_desc)
            setSound(null, null); enableVibration(false)
        })
    }

    fun canPost(): Boolean =
        settings.state.value.notifications &&
            (android.os.Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Per-order notification. Same id per order => duplicates (socket + FCM) collapse into one. */
    fun notifyNew(orderId: String, title: String, body: String, silent: Boolean) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(ctx, CH_ORDERS)
            .setSmallIcon(R.drawable.ic_bell_ring)
            .setContentTitle(title)
            .setContentText(body.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true).setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setSilent(silent)                       // the alarm service already rings; avoid double sound
            .setColor(0xFF00C97E.toInt())            // brand green accent
            .setLargeIcon(logo())
            .setTicker(title)
            .setContentIntent(openOrder(orderId))
            .setFullScreenIntent(openOrder(orderId, fromAlert = true), true)   // locked screen → the alert screen; unlocked in another app → heads-up banner
            // Phone-call-like banner: exactly two big choices — mute the music, or step into the app (accepting happens there, with the details in view)
            .setCategory(NotificationCompat.CATEGORY_ALARM)      // alarm category: heads-up, and allowed through Do-Not-Disturb when the user lets alarms through
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setSubText("LGO Business")
            .addAction(0, "🔇 Ovozni o'chirish", silenceAction())
            .addAction(0, "📲 Ilovaga kirish", openOrder(orderId))
            .build()
        nm.notify(idFor(orderId), n)
    }

    private var logoBitmap: android.graphics.Bitmap? = null
    private fun logo(): android.graphics.Bitmap? = logoBitmap ?: runCatching {
        android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_lgo, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 })
    }.getOrNull().also { logoBitmap = it }

    fun newOrderText(o: Order) = "#${o.number} — ${o.total.som()}\n${o.itemsCount} ta taom • ${o.payment.label}" + (o.giftText?.let { "\n🎁 Sovg'a: $it" } ?: "") + (o.deliveryWhoTitle()?.let { "\n$it" } ?: "")

    /** Delivery-completion reminder: normal (non-alarm) notification, tap opens the order,
     *  two direct actions mirror the Telegram reminder buttons in the TZ. */
    /** "Push tekshiruvi": oddiy bildirishnoma. Ilova yopiq paytda ko'rinsa — push zanjiri to'liq ishlayapti. */
    fun notifyTest(title: String, body: String) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(ctx, CH_ORDERS).setSmallIcon(R.drawable.ic_bell_ring).setContentTitle(title).setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(openOrder(null)).build()
        nm.notify(TEST_ID, n)
    }

    fun notifyReminder(orderId: String, title: String, body: String) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(ctx, CH_ORDERS)
            .setSmallIcon(R.drawable.ic_bell_ring)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openOrder(orderId))
            .addAction(0, "🟢 Yetkazildi", reminderAction(orderId, ReminderActionReceiver.ACTION_DELIVERED))
            .addAction(0, "🟡 Jarayonda", reminderAction(orderId, ReminderActionReceiver.ACTION_IN_PROGRESS))
            .build()
        nm.notify(idFor(orderId), n)
    }

    private fun reminderAction(orderId: String, action: String): PendingIntent {
        val i = Intent(ctx, ReminderActionReceiver::class.java).setAction(action)
            .putExtra(ReminderActionReceiver.EXTRA_ORDER_ID, orderId)
        return PendingIntent.getBroadcast(ctx, (orderId + action).hashCode(), i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun cancel(orderId: String) = nm.cancel(idFor(orderId))
    /**
     * Navbat bo'sh: faqat YANGI BUYURTMA bildirishnomalari o'chadi. Avval hammasi o'chardi — har sinxronlashda stol broni signali,
     * ertalabki eslatma va «Buyurtma yetkazildimi?» ham yo'qolib qolardi.
     */
    fun cancelAllOrders() = nm.activeNotifications
        .filter { it.notification.channelId == CH_ORDERS && it.notification.category == NotificationCompat.CATEGORY_ALARM }.forEach { nm.cancel(it.id) }
    /** Chiqish (logout): hammasi. */
    fun cancelEverything() = nm.activeNotifications.filter { it.id != SERVICE_ID }.forEach { nm.cancel(it.id) }

    /** Foreground-service notification: shows queue head + how many are waiting. */
    fun serviceNotification(head: Order?, waiting: Int, silenced: Boolean): Notification {
        val b = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_bell_ring)
            .setContentTitle(if (head != null) "Yangi buyurtma #${head.number}" else "Yangi buyurtma")
            .setContentText(head?.let { "${it.total.som()} • ${it.itemsCount} ta taom • ${it.payment.label}" } ?: "Ma'lumot yuklanmoqda…")
            .setSubText(if (waiting > 0) "Navbatda yana $waiting ta" else null)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(openOrder(head?.id, fromAlert = true))
        if (!silenced) b.addAction(0, "🔇 Ovozni o'chirish", silenceAction())
        b.addAction(0, "📲 Ilovaga kirish", openOrder(head?.id, fromAlert = true))
        return b.build()
    }

    private fun silenceAction(): PendingIntent = PendingIntent.getService(
        ctx, 1, Intent(ctx, OrderAlertService::class.java).setAction(OrderAlertService.ACTION_SILENCE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun openOrder(orderId: String?, fromAlert: Boolean = false): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_ORDER_ID, orderId)
            .putExtra(MainActivity.EXTRA_FROM_ALERT, fromAlert)
        return PendingIntent.getActivity(ctx, (orderId ?: "x").hashCode() + if (fromAlert) 7 else 0, i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Persistent "listening" notification: keeps the Socket.IO connection (and the process) alive while the phone is locked. */
    fun listenerNotification(): Notification = NotificationCompat.Builder(ctx, CH_LISTEN)
        .setSmallIcon(R.drawable.ic_bell)
        .setContentTitle("LokmaGo Restoran")
        .setContentText("Yangi buyurtmalar kuzatilmoqda")
        .setOngoing(true).setSilent(true).setShowWhen(false)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setContentIntent(openOrder(null))
        .build()

    private fun idFor(orderId: String) = orderId.hashCode().let { if (it == SERVICE_ID) it + 1 else it }

    companion object {
        const val CH_ORDERS = "orders_new_v2" // a channel's sound is frozen once created: bump this when the sound itself changes
        const val CH_ALERT = "alert_service_v1"
        const val CH_LISTEN = "listener_v1"
        const val SERVICE_ID = 4242
        const val LISTENER_ID = 4243
        const val TEST_ID = 4244
    }
}
