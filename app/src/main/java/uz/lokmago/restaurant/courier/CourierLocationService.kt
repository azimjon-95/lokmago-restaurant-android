package uz.lokmago.restaurant.courier

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.MainActivity
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.alert.AlertController
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.repo.AppError

/**
 * SMENA XIZMATI: «Ishni boshladim» dan «Ishni yakunladim» gacha TO'XTAMAYDI (kuryer o'zi yakunlamaguncha).
 *  • joylashuv har 5 soniyada serverga; ilova yopiq bo'lsa yangi takliflarni o'zi so'raydi va [OfferRinger] orqali jiringlaydi;
 *  • BIR MARTA ishga tushadi: qayta chaqiruvlar hech narsa qilmaydi (avval har 5 s da qayta «yoqilardi» — Android 14 fonda rad etib,
 *    xizmat o'zini to'xtatardi: «chiqib ketsam aktiv o'chadi» xatosi shu edi);
 *  • telefon qayta yonganda (BOOT) yoki push'dan ishga tushsa va joylashuv fonda berilmagan bo'lsa — «specialUse» turida ishlaydi
 *    (takliflar keladi); ilova ochilganda joylashuv turi qo'shiladi.
 * Server «smena yopiq» yoki «token yaroqsiz» desa — o'zi to'xtaydi.
 */
@AndroidEntryPoint
class CourierLocationService : Service() {
    @Inject lateinit var api: CourierApi
    @Inject lateinit var session: SessionStore
    @Inject lateinit var notifier: CourierNotifier
    @Inject lateinit var alerts: CourierOfferAlerts
    @Inject lateinit var alert: AlertController
    @Inject lateinit var keeper: CourierSessionKeeper

    // Kutilmagan xato smena xizmatini (va butun ilovani) yiqitmaydi: sababi CrashLog'ga, sikl keyingi aylanishda davom etadi
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> uz.lokmago.restaurant.CrashLog.note(e, "CourierLocationService") })
    private var job: Job? = null
    private var lm: LocationManager? = null
    private var listening = false
    @Volatile private var last: Location? = null
    // NOT a lambda: on Android 8–10 LocationListener has 3 more ABSTRACT methods (default only since API 30) → a SAM lambda crashes with AbstractMethodError
    private val listener = object : LocationListener {
        override fun onLocationChanged(loc: Location) { if (better(loc, last)) last = loc }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("API < 29") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!running || !withLocation) {
            if (!goForeground()) { stopSelf(); return START_NOT_STICKY }
        }
        if (withLocation && !listening) listen()
        // Ikki mustaqil sikl: zaif internetda joylashuv so'rovi osilib qolsa ham yangi buyurtmalar so'ralaveradi
        if (job == null) job = scope.launch { launch { locationLoop() }; loop() }
        return START_STICKY
    }

    /** Avval joylashuv turi bilan; tizim rad etsa (fonda ishga tushdi) — joylashuvsiz, lekin smena va takliflar ishlaydi. */
    private fun goForeground(): Boolean {
        notifier.ensureChannels()
        val open = PendingIntent.getActivity(this, 8, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(this, CourierNotifier.CH_SHIFT).setSmallIcon(R.drawable.ic_delivery).setContentTitle("Siz ishdasiz — buyurtmalar kutilmoqda")
            .setContentText("Smenani o'zingiz yakunlamaguncha faol").setOngoing(true).setContentIntent(open).setPriority(NotificationCompat.PRIORITY_LOW).build()
        val special = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        if (hasLocation(this) && Build.VERSION.SDK_INT >= 29) {
            try {
                ServiceCompat.startForeground(this, CourierNotifier.SHIFT_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or special)
                running = true; withLocation = true; return true
            } catch (_: Exception) { /* fonda joylashuv turi taqiqlangan — pastda joylashuvsiz */ }
        }
        // joylashuvsiz tur (Android 14+: specialUse — fonda ham ruxsat); allaqachon ishlayotgan bo'lsa shu turda qoladi
        return try {
            ServiceCompat.startForeground(this, CourierNotifier.SHIFT_ID, n, if (Build.VERSION.SDK_INT >= 34) special else if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
            running = true; withLocation = Build.VERSION.SDK_INT < 34; true
        } catch (_: Exception) { running }
    }

    @SuppressLint("MissingPermission")
    private fun listen() {
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            // O'chiq provayderga ham obuna bo'lamiz: GPS smena boshlangandan KEYIN yoqilsa ham nuqtalar kela boshlaydi (avval kelmasdi)
            try { lm?.requestLocationUpdates(p, 2_000L, 0f, listener, Looper.getMainLooper()); listening = true }
            catch (_: Exception) { /* ruxsat yo'q / provayder o'chiq — smena baribir davom etadi */ }
        }
    }

    private suspend fun locationLoop() {
        while (scope.isActive) {
            val loc = last
            if (loc != null && System.currentTimeMillis() - loc.time < 30_000) {
                try {
                    courierCall { api.location(CLocationReq(loc.latitude, loc.longitude, if (loc.hasAccuracy()) loc.accuracy.toDouble() else null, if (loc.hasSpeed()) loc.speed.toDouble() else null, if (loc.hasBearing()) loc.bearing.toDouble() else null)) }
                    CourierLiveState.accuracyM.value = if (loc.hasAccuracy()) loc.accuracy.toInt() else null; CourierLiveState.connected.value = true
                } catch (e: AppError.Unauthorized) { finish(); return }
                catch (e: AppError.Message) { if (e.message?.contains("Ishni boshladim") == true) { finish(); return } }
                catch (_: AppError) { CourierLiveState.connected.value = false }
            }
            delay(5_000)
        }
    }

    private suspend fun loop() {
        while (scope.isActive) {
            runCatching { keeper.refreshIfStale() }                          // kirish eskirmasin (kuniga bir marta)
            try { if (!alert.attention.isAppVisible()) pollOffers() }      // ilova ochiq bo'lsa ekran o'zi so'raydi
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { uz.lokmago.restaurant.CrashLog.note(e, "pollOffers") }   // bitta xato smenani to'xtatmasin
            delay(5_000)
        }
    }

    /** Ilova yopiq bo'lsa ham yangi taklifni o'zimiz topamiz (push kechiksa ham). Smena yopilgan bo'lsa — to'xtaymiz. */
    private suspend fun pollOffers() {
        try {
            val shift = courierCall { api.shift() }
            if (!shift.onShift) { finish(); return }
            val board = runCatching { courierCall { api.activeAll() } }.getOrNull()
            val room = board == null || board.orders.size < board.maxActive
            alerts.sync(if (room) courierCall { api.offers() } else emptyList())
        } catch (e: AppError.Unauthorized) { finish() }
        catch (_: AppError) { /* offline: keyingi urinishda */ }
    }

    private fun finish() { session.courierShiftOn = false; alerts.clear(); stopSelf() }

    private fun better(n: Location, o: Location?): Boolean = o == null || n.time - o.time > 8_000 || (n.hasAccuracy() && (!o.hasAccuracy() || n.accuracy <= o.accuracy + 15))

    override fun onDestroy() {
        running = false; withLocation = false
        runCatching { lm?.removeUpdates(listener) }
        CourierLiveState.reset()
        scope.cancel(); super.onDestroy()
    }

    companion object {
        @Volatile var running = false
            private set
        @Volatile private var withLocation = false

        fun hasLocation(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Faqat kerak bo'lsa ishga tushiradi: ishlab turgan xizmatga qayta tegmaydi (faqat joylashuvsiz ishlayotgan bo'lsa — qo'shib qo'yadi). Hech qachon xato tashlamaydi. */
        fun start(ctx: Context) {
            if (running && (withLocation || !hasLocation(ctx))) return
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, CourierLocationService::class.java)) }
        }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, CourierLocationService::class.java)) }
    }
}
