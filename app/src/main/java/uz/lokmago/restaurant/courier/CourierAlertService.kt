package uz.lokmago.restaurant.courier

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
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
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.alert.AlertAttention
import uz.lokmago.restaurant.alert.AlertController
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.repo.AppError

/**
 * YANGI BUYURTMA SIGNALI (kuryer). Navbatda taklif bor ekan — baland melodiya takrorlanadi (alarm kanali: ovozsiz rejimda ham eshitiladi),
 * vibratsiya, ekran yonadi. Telefon bloklangan / ilova yopiq / boshqa ilovada bo'lsa — qo'ng'iroqqa o'xshash oyna ([CourierOfferActivity]) chiqadi.
 * Ovoz foydalanuvchiga qarab boshqariladi (AlertAttention): ilovaga kirsa — past; qabul qilmay chiqib ketsa — yana baland (va tobora balandroq).
 * Qabul / rad etish / boshqa kuryer olishi bilan navbat bo'shaydi va xizmat o'zi to'xtaydi.
 */
@AndroidEntryPoint
class CourierAlertService : Service() {
    @Inject lateinit var alerts: CourierOfferAlerts
    @Inject lateinit var alert: AlertController
    @Inject lateinit var notifier: CourierNotifier
    @Inject lateinit var api: CourierApi
    @Inject lateinit var session: SessionStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watch: Job? = null
    private var gainJob: Job? = null
    private var pollJob: Job? = null
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var savedVolume: Int? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var gain = 1f
    private var ringStart = 0L
    private var ringing = false
    private var expired = false
    private val launchedFor = mutableSetOf<String>()
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val list = alerts.offers.value
        try {
            ServiceCompat.startForeground(this, CourierNotifier.RING_ID, notifier.ringNotification(list.firstOrNull(), list.size), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } catch (e: Exception) { stopSelf(); return START_NOT_STICKY }
        if (watch == null) watch = scope.launch { alerts.offers.collect { render(it) } }
        if (gainJob == null) gainJob = scope.launch {
            var last = SystemClock.elapsedRealtime()
            while (true) {
                delay(100)
                val now = SystemClock.elapsedRealtime()
                val level = alert.attention.target()
                val want = level.level * RingLevel.escalation(now - ringStart)
                gain = AlertAttention.step(gain, want, now - last, level.rampMs); last = now
                player?.runCatching { setVolume(gain, gain) }
                if (ringing && RingLevel.ringExpired(now - ringStart)) { stopSound(); stopVibration(); ringing = false; expired = true }   // 3 daqiqadan keyin jim (bildirishnoma qoladi)
            }
        }
        if (pollJob == null) pollJob = scope.launch {
            while (true) { pollServer(); delay(POLL_MS) }
        }
        return START_NOT_STICKY
    }

    /** Navbat serverga mos turishi: boshqa kuryer olgan / yopilgan taklif signali o'chadi (push kelmasa ham). */
    private suspend fun pollServer() {
        if (session.courierToken == null) { alerts.clear(); return }
        try {
            val board = runCatching { courierCall { api.activeAll() } }.getOrNull()
            val room = board == null || board.orders.size < board.maxActive
            alerts.sync(if (room) courierCall { api.offers() } else emptyList())
        } catch (e: AppError.Unauthorized) { alerts.clear() }
        catch (_: AppError) { /* tarmoq yo'q: navbat o'zgarmaydi */ }
    }

    private fun render(list: List<COfferDto>) {
        if (list.isEmpty()) {
            stopSound(); stopVibration(); ringing = false; expired = false; launchedFor.clear()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java).notify(CourierNotifier.RING_ID, notifier.ringNotification(list.first(), list.size))
        val fresh = list.any { it.id !in launchedFor }
        if (fresh) { ringStart = SystemClock.elapsedRealtime(); ringing = true; expired = false }
        else if (!ringing && !expired) { ringStart = SystemClock.elapsedRealtime(); ringing = true }
        startSound(); startVibration(); if (ringing) wake()
        if (fresh) { launchedFor += list.map { it.id }; openModal() }
    }

    /** Qo'ng'iroq oynasi: «boshqa ilovalar ustida ko'rsatish» ruxsati bo'lsa — HAR QANDAY holatda (bloklangan ham, boshqa ilovada ham). Ruxsat yo'q bo'lsa — to'liq ekran bildirishnomasi. */
    private fun openModal() {
        if (alert.attention.isAppVisible() || CourierOfferActivity.showing) return       // ilova ochiq: ichidagi oyna bor
        if (!Settings.canDrawOverlays(this)) return
        runCatching { startActivity(Intent(this, CourierOfferActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }
    }

    @Suppress("DEPRECATION")
    private fun wake() {
        if (wakeLock?.isHeld == true) return
        wakeLock = runCatching {
            getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE, "lokmago:courier-ring").apply { acquire(WAKE_MS) }
        }.getOrNull()
    }

    private fun startSound() {
        if (player?.isPlaying == true || !ringing || RingLevel.ringExpired(SystemClock.elapsedRealtime() - ringStart)) return
        stopSound()
        runCatching {                                   // alarm kanali ovozi eng baland (ovozsiz rejim ta'sir qilmaydi); keyin tiklanadi
            val am = getSystemService(AudioManager::class.java)
            if (savedVolume == null) savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        }
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setWakeMode(this@CourierAlertService, PowerManager.PARTIAL_WAKE_LOCK)
                resources.openRawResourceFd(R.raw.courier_alert).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                isLooping = true
                gain = alert.attention.target().level * RingLevel.escalation(0); setVolume(gain, gain)
                prepare(); start()
            }
        }.getOrNull()
    }

    private fun stopSound() {
        player?.runCatching { stop(); release() }; player = null
        savedVolume?.let { v -> runCatching { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, v, 0) } }
        savedVolume = null
    }

    private fun startVibration() {
        if (vibrator != null || !ringing) return
        vibrator = getSystemService(Vibrator::class.java)?.also { it.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 350, 700, 1200), 0), attrs) }
    }

    private fun stopVibration() { vibrator?.cancel(); vibrator = null }

    override fun onDestroy() {
        gainJob?.cancel(); pollJob?.cancel(); watch?.cancel(); stopSound(); stopVibration()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        scope.cancel(); super.onDestroy()
    }

    companion object {
        private const val POLL_MS = 5_000L
        private const val WAKE_MS = 20_000L
        /** @return false — tizim xizmatni ishga tushirishga ruxsat bermadi (Android 12+ fonda): oddiy bildirishnoma ishlatiladi. */
        fun start(ctx: Context): Boolean = try { ContextCompat.startForegroundService(ctx, Intent(ctx, CourierAlertService::class.java)); true } catch (e: Exception) { false }
    }
}
