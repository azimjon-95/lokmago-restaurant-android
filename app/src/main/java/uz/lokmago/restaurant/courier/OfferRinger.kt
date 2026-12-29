package uz.lokmago.restaurant.courier

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.alert.AlertAttention
import uz.lokmago.restaurant.alert.AlertController

/** [muteUntil] — elapsedRealtime (ms), 0 = jim emas. */
data class RingUi(val ringing: Boolean = false, val muteUntil: Long = 0)

/**
 * YANGI BUYURTMA SIGNALI (kuryer). Alohida xizmat EMAS: smena xizmati ([CourierLocationService]) jarayonni tirik ushlaydi, bu esa shu jarayonda
 * jiringlaydi — fonda ikkinchi xizmatni ishga tushirish (Android 12+ rad etadi, ilova yiqiladi) kerak emas.
 *  • navbatda taklif bor ekan: baland melodiya takrorlanadi (alarm kanali — ovozsiz rejimda ham), vibratsiya, ekran yonadi;
 *  • ovoz foydalanuvchiga qarab (AlertAttention): ilova / taklif oynasi ochiq — past; qabul qilmay chiqib ketsa — yana baland, 15 s da 100%;
 *  • telefon bloklangan / boshqa ilova ochiq: qo'ng'iroq oynasi ([CourierOfferActivity]) — «boshqa ilovalar ustida» ruxsati bo'lsa o'zi ochiladi,
 *    bo'lmasa to'liq ekran bildirishnomasi; 3 daqiqadan keyin jim (bildirishnoma qoladi).
 */
@Singleton
class OfferRinger @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val alert: AlertController,
    private val notifier: CourierNotifier,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var savedVolume: Int? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var gainJob: Job? = null
    private var gain = 1f
    private var ringStart = 0L
    private var ringing = false
    private val seen = mutableSetOf<String>()
    private var boost = false
    private val _ui = MutableStateFlow(RingUi())
    /** Oyna uchun: hozir jiringlayaptimi va qachongacha vaqtincha jim. */
    val ui: StateFlow<RingUi> = _ui.asStateFlow()

    /** «Ovozni 10 soniyaga o'chirish»: faqat OVOZ (tebranish qoladi). Tugagach ovoz to'liq kuchayadi — kuryer oynaga qarab tursa ham. */
    fun mute() { scope.launch {
        if (!ringing || _ui.value.muteUntil > SystemClock.elapsedRealtime()) return@launch
        boost = true; ringStart += RingLevel.MUTE_MS                       // jim turgan vaqt 3 daqiqalik chegaraga kirmaydi
        _ui.value = RingUi(true, SystemClock.elapsedRealtime() + RingLevel.MUTE_MS)
    } }

    /** Navbat o'zgardi (istalgan oqimdan). */
    fun update(list: List<COfferDto>) { scope.launch { render(list) } }

    private fun render(list: List<COfferDto>) {
        if (list.isEmpty()) { stopAll(); return }
        val fresh = list.any { it.id !in seen }
        seen += list.map { it.id }
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(CourierNotifier.RING_ID, notifier.ringNotification(list.first(), list.size)) }
        if (fresh) { ringStart = SystemClock.elapsedRealtime(); ringing = true; boost = false; _ui.value = RingUi(true); openModal() }
        if (!ringing) return                                    // 3 daqiqa jiringladi — yangi taklif kelguncha jim
        startSound(); startVibration(); wake()
        if (gainJob == null) gainJob = scope.launch {
            var last = SystemClock.elapsedRealtime()
            while (true) {
                delay(100)
                val now = SystemClock.elapsedRealtime()
                val level = when {
                    now < _ui.value.muteUntil -> AlertAttention.Target(0f, 300L)
                    boost -> AlertAttention.Target(AlertAttention.FULL, RingLevel.AFTER_MUTE_RAMP_MS)
                    else -> alert.attention.target()
                }
                gain = AlertAttention.step(gain, level.level * RingLevel.escalation(now - ringStart), now - last, level.rampMs); last = now
                player?.runCatching { setVolume(gain, gain) }
                if (ringing && RingLevel.ringExpired(now - ringStart)) { ringing = false; _ui.value = RingUi(); stopSound(); stopVibration() }
            }
        }
    }

    /** Qo'ng'iroq oynasi: ilova ko'rinib turgan bo'lsa ichidagi oyna yetadi. */
    private fun openModal() {
        if (alert.attention.isAppVisible() || CourierOfferActivity.showing) return
        if (!Settings.canDrawOverlays(ctx)) return                  // ruxsatsiz fondan oyna ochib bo'lmaydi — to'liq ekran bildirishnomasi ishlaydi
        runCatching { ctx.startActivity(Intent(ctx, CourierOfferActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }
    }

    @Suppress("DEPRECATION")
    private fun wake() {
        if (wakeLock?.isHeld == true) return
        wakeLock = runCatching {
            ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE, "lokmago:courier-ring").apply { acquire(20_000L) }
        }.getOrNull()
    }

    private fun startSound() {
        if (player?.isPlaying == true) return
        stopSound()
        runCatching {
            val am = ctx.getSystemService(AudioManager::class.java)
            if (savedVolume == null) savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        }
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)
                ctx.resources.openRawResourceFd(R.raw.courier_alert).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                isLooping = true
                gain = alert.attention.target().level * RingLevel.escalation(0); setVolume(gain, gain)
                prepare(); start()
            }
        }.getOrNull()
    }

    private fun stopSound() {
        player?.runCatching { stop(); release() }; player = null
        savedVolume?.let { v -> runCatching { ctx.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, v, 0) } }
        savedVolume = null
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        if (vibrator != null) return
        vibrator = ctx.getSystemService(Vibrator::class.java)?.also { runCatching { it.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 350, 700, 1200), 0), attrs) } }
    }

    private fun stopVibration() { vibrator?.cancel(); vibrator = null }

    private fun stopAll() {
        ringing = false; boost = false; _ui.value = RingUi(); gainJob?.cancel(); gainJob = null; seen.clear()
        stopSound(); stopVibration()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }; wakeLock = null
        runCatching { ctx.getSystemService(NotificationManager::class.java).cancel(CourierNotifier.RING_ID) }
    }
}
