package uz.lokmago.restaurant.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import uz.lokmago.restaurant.data.remote.SessionRules
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Session(val token: String, val restaurantName: String, val login: String)
data class CourierSession(val token: String, val name: String, val login: String)

/** JWT + identity live in EncryptedSharedPreferences (Android Keystore–backed). */
@Singleton
class SessionStore @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val prefs: SharedPreferences = openPrefs(ctx)

    /** Parol FAQAT shifrlangan xotirada saqlanadi (Keystore buzilib oddiy xotiraga o'tilgan bo'lsa — saqlanmaydi). */
    private val secure: Boolean = prefs.javaClass.simpleName.startsWith("Encrypted")
    /** Telefon login va parolni eslab qoladi: tugagan kirishdan keyin ekranda maydonlar o'zi to'ladi. Qo'lda «Chiqish» bosilsa parol o'chadi. */
    val savedPassword: String get() = prefs.getString("saved_pw", "") ?: ""
    fun savePassword(pw: String) { if (secure && pw.isNotEmpty()) prefs.edit().putString("saved_pw", pw).apply() }
    val courierSavedPassword: String get() = prefs.getString("c_saved_pw", "") ?: ""
    fun saveCourierPassword(pw: String) { if (secure && pw.isNotEmpty()) prefs.edit().putString("c_saved_pw", pw).apply() }

    /** «Keyinroq» bosilgan oxirgi yangilanish versiyasi (build) — shu versiya haqida qayta so'ramaydi. */
    var dismissedUpdate: Long
        get() = prefs.getLong("upd_dismissed", 0L)
        set(v) { prefs.edit().putLong("upd_dismissed", v).apply() }

    private val _session = MutableStateFlow(read())
    val session: StateFlow<Session?> = _session.asStateFlow()
    val token: String? get() = prefs.getString(K_TOKEN, null)

    /** The login name (never the password) survives logout/expiry so the login form can be pre-filled. */
    val lastLogin: String get() = prefs.getString(K_LAST_LOGIN, "") ?: ""

    /** Nima uchun chiqarildi («Akkaunt bloklangan...»): login ekranida ko'rsatiladi; yangi kirishda yoki yopilganda o'chadi. */
    private val _endReason = MutableStateFlow(prefs.getString(K_END_REASON, null) ?: diagNote(ctx, prefs.getString(K_TOKEN, null) != null))
    val endReason: StateFlow<String?> = _endReason.asStateFlow()
    fun clearEndReason() { prefs.edit().remove(K_END_REASON).apply(); _endReason.value = null }

    /**
     * The always-on connection service (a low-priority "Ulanish faol" notification that keeps the socket alive). FCM is the primary
     * background channel; this is the optional extra. Costs battery and needs a Play Console foreground-service declaration, so the user can
     * switch it off. Kept here (synchronous prefs) because BootReceiver must read it without waiting for DataStore.
     */
    private val _persistentListener = MutableStateFlow(prefs.getBoolean("persistent_listener", true))
    val persistentListener: StateFlow<Boolean> = _persistentListener.asStateFlow()
    fun setPersistentListener(on: Boolean) { prefs.edit().putBoolean("persistent_listener", on).apply(); _persistentListener.value = on }

    /** Admin-panel policy for the alarm (last known). Applied together with the user's own switches: either one off = off. */
    var serverSound: Boolean
        get() = prefs.getBoolean("server_sound", true)
        set(v) { prefs.edit().putBoolean("server_sound", v).apply() }
    var serverVibration: Boolean
        get() = prefs.getBoolean("server_vibration", true)
        set(v) { prefs.edit().putBoolean("server_vibration", v).apply() }

    // ---- Kuryer tomoni: restoran sessiyasidan ALOHIDA token (boshqa kalit bilan imzolangan, restoran API'siga kirmaydi) ----
    private val _courier = MutableStateFlow(readCourier())
    val courier: StateFlow<CourierSession?> = _courier.asStateFlow()
    val courierToken: String? get() = prefs.getString("c_token", null)
    fun saveCourier(s: CourierSession) {
        prefs.edit().putString("c_token", s.token).putString("c_name", s.name).putString("c_login", s.login).putString("c_last_login", s.login)
            .putLong("c_issued_at", System.currentTimeMillis()).remove(K_END_REASON).remove("c_cache").remove("c_cache_at").apply()
        _courier.value = s
        _endReason.value = null
        scheduleExpiry()
    }
    /** Kuryer tokeni qancha eski (yangilash uchun). Eski o'rnatishlarda yozuv yo'q → 0 = «eski», bir marta yangilanadi. */
    val courierTokenAgeMs: Long get() = System.currentTimeMillis() - prefs.getLong("c_issued_at", 0L)
    /** Sliding yangilash: bir xil kuryer, yangi muddat. Joriy token almashgan bo'lsa (boshqa kirish) — tegilmaydi. */
    fun updateCourierToken(newToken: String, ifToken: String) {
        val cur = _courier.value ?: return
        if (courierToken != ifToken) return
        prefs.edit().putString("c_token", newToken).putLong("c_issued_at", System.currentTimeMillis()).apply()
        _courier.value = cur.copy(token = newToken)
        scheduleExpiry()
    }
    /**
     * Kuryer kirishi tugadi. [ifToken] berilsa — faqat shu token hali joriy bo'lsa (kechikib kelgan eski so'rov yangi kirishni o'chirmasin).
     * [reason] login ekranida ko'rsatiladi.
     */
    fun expireCourier(ifToken: String? = null, reason: String? = null) {
        if (ifToken != null && courierToken != ifToken) return
        prefs.edit().remove("c_cache").remove("c_cache_at").remove("c_token").remove("c_name").remove("c_login").remove("c_shift_on").remove("c_issued_at").also { if (reason != null) it.putString(K_END_REASON, reason) else it.remove("c_saved_pw") }.apply()
        _courier.value = null
        if (reason != null) { _endReason.value = reason; SessionEndNotifier.show(ctx, reason, courier = true) }
        scheduleExpiry()
    }
    /**
     * OFLAYN: oxirgi ma'lum faol buyurtmalar (JSON). Internet uzilsa yoki ilova qayta ochilsa, kuryer hozirgi buyurtmasini (manzil, telefon,
     * summa) yo'qotmaydi. Shifrlangan xotirada; chiqishda o'chadi; [COURIER_CACHE_MAX_MS] dan eskisi ko'rsatilmaydi (eskirgan ma'lumot aldamasin).
     */
    fun saveCourierCache(json: String) { prefs.edit().putString("c_cache", json).putLong("c_cache_at", System.currentTimeMillis()).apply() }
    fun readCourierCache(): String? {
        val at = prefs.getLong("c_cache_at", 0L)
        return if (System.currentTimeMillis() - at in 0..COURIER_CACHE_MAX_MS) prefs.getString("c_cache", null) else null
    }
    /** Smena ochiq (serverning oxirgi ma'lum holati): telefon o'chib-yonsa yoki ilova yopilsa ham joylashuv xizmati o'zi qaytadi. */
    var courierShiftOn: Boolean
        get() = prefs.getBoolean("c_shift_on", false)
        set(v) { prefs.edit().putBoolean("c_shift_on", v).apply() }
    /** Admin haq / naqd summani yashirgan (oxirgi ma'lum): ilova ochilmagan paytdagi taklif oynasi ham shunga amal qiladi. */
    /** Ruxsatlar oynasi bir marta ko'rsatildi — boshqa hech qachon o'zi chiqmaydi (kuryer «qayta-qayta so'rayapti» deb shikoyat qilgan). */
    var courierPermFlowDone: Boolean
        get() = prefs.getBoolean("c_perm_done", false)
        set(v) { prefs.edit().putBoolean("c_perm_done", v).apply() }
    var courierHideEarnings: Boolean
        get() = prefs.getBoolean("c_hide_earn", false)
        set(v) { prefs.edit().putBoolean("c_hide_earn", v).apply() }
    var courierHideCollect: Boolean
        get() = prefs.getBoolean("c_hide_collect", false)
        set(v) { prefs.edit().putBoolean("c_hide_collect", v).apply() }
    val lastCourierLogin: String get() = prefs.getString("c_last_login", "") ?: ""
    private fun readCourier(): CourierSession? {
        val t = prefs.getString("c_token", null) ?: return null
        return CourierSession(t, prefs.getString("c_name", "") ?: "", prefs.getString("c_login", "") ?: "")
    }

    /** Bu telefon qaysi tomon uchun: "restaurant" | "courier" | null (birinchi ochilish → tanlash ekrani). Chiqishda saqlanadi. */
    private val _role = MutableStateFlow(prefs.getString("app_role", null))
    val role: StateFlow<String?> = _role.asStateFlow()
    fun setRole(r: String?) { prefs.edit().apply { if (r == null) remove("app_role") else putString("app_role", r) }.apply(); _role.value = r }

    /** Permission walk-through shown once per device (survives logout on purpose). */
    /** «Avtomatik ishga tushish» sahifasida LGO'ni yoqdim — Android buni tekshirish imkonini bermaydi, foydalanuvchi tasdiqlaydi. */
    var autostartConfirmed: Boolean
        get() = prefs.getBoolean("autostart_confirmed", false)
        set(v) { prefs.edit().putBoolean("autostart_confirmed", v).apply() }

    var permissionsOnboarded: Boolean
        get() = prefs.getBoolean("permissions_onboarded", false)
        set(v) { prefs.edit().putBoolean("permissions_onboarded", v).apply() }
    val tokenAgeMs: Long get() = System.currentTimeMillis() - prefs.getLong(K_ISSUED, 0L)

    /** Stable per-install id so the backend can de-duplicate FCM tokens per device. */
    val deviceId: String
        get() = prefs.getString(K_DEVICE, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(K_DEVICE, it).apply() }

    var fcmToken: String?
        get() = prefs.getString(K_FCM, null)
        set(v) = prefs.edit().putString(K_FCM, v).apply()

    fun save(s: Session) {
        prefs.edit().putString(K_TOKEN, s.token).putString(K_RNAME, s.restaurantName).putString(K_LOGIN, s.login)
            .putString(K_LAST_LOGIN, s.login).putLong(K_ISSUED, System.currentTimeMillis()).remove(K_END_REASON).apply()
        _session.value = s
        _endReason.value = null
        scheduleExpiry()
    }

    /** Sliding refresh: same restaurant, fresh expiry. */
    fun updateToken(token: String, ifToken: String? = null) {
        val cur = _session.value ?: return
        if (ifToken != null && this.token != ifToken) return          // shu orada boshqa kirish bo'lgan — tegilmaydi
        prefs.edit().putString(K_TOKEN, token).putLong(K_ISSUED, System.currentTimeMillis()).apply()
        _session.value = cur.copy(token = token)
        scheduleExpiry()
    }

    /**
     * Server kirishni aniq tugatdi (yoki chiqish): token o'chadi, ekran loginga qaytadi. [ifToken] berilsa — faqat shu token hali joriy bo'lsa
     * (kechikib kelgan eski so'rov yangi kirishni o'chirmasin). [reason] — login ekranida ko'rsatiladi.
     */
    fun expire(ifToken: String? = null, reason: String? = null) {
        if (ifToken != null && token != ifToken) return
        prefs.edit().remove(K_TOKEN).remove(K_RNAME).remove(K_LOGIN).remove(K_ISSUED).also { if (reason != null) it.putString(K_END_REASON, reason) else it.remove("saved_pw") }.apply() // K_LAST_LOGIN stays on purpose
        _session.value = null
        if (reason != null) { _endReason.value = reason; SessionEndNotifier.show(ctx, reason, courier = false) }
        scheduleExpiry()
    }

    private fun read(): Session? {
        val t = prefs.getString(K_TOKEN, null) ?: return null
        return Session(t, prefs.getString(K_RNAME, "") ?: "", prefs.getString(K_LOGIN, "") ?: "")
    }

    /** Login'dan 30 kun o'tgan (token `exp` o'tgan) kirishlarni tugatadi va ovozli bildirishnoma beradi. */
    fun enforceExpiry(now: Long = System.currentTimeMillis()) {
        token?.let { t -> SessionRules.tokenExpiryMs(t)?.let { if (it <= now) expire(ifToken = t, reason = SessionRules.EXPIRED_30D) } }
        courierToken?.let { t -> SessionRules.tokenExpiryMs(t)?.let { if (it <= now) expireCourier(ifToken = t, reason = SessionRules.EXPIRED_30D) } }
    }

    /** Eng yaqin tugash payti uchun signal (ilova yopiq bo'lsa ham ishlaydi); kirish yo'q bo'lsa signal bekor. */
    fun scheduleExpiry() {
        SessionExpiryScheduler.schedule(ctx, listOfNotNull(token?.let { SessionRules.tokenExpiryMs(it) }, courierToken?.let { SessionRules.tokenExpiryMs(it) }).minOrNull())
    }

    init { enforceExpiry(); scheduleExpiry() }

    private companion object {
        private const val FILE = "lokmago_session"

        private fun encrypted(ctx: Context): SharedPreferences = EncryptedSharedPreferences.create(
            ctx, FILE,
            MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )

        /**
         * Ba'zi telefonlarda (OS yangilanishi, ekran qulfi o'zgarishi, ishlab chiqaruvchi qobig'i) Android Keystore kaliti buziladi:
         * shifrlangan fayl ochilmaydi, ilova qulaydi yoki kirish yo'qoladi. Shunda: faylni tozalab qayta urinamiz; u ham bo'lmasa
         * ilova-ichki (boshqa ilovalar o'qiy olmaydigan, zaxiraga tushmaydigan) oddiy xotiraga o'tamiz: ilova ishlashda davom etadi.
         */
        private fun openPrefs(ctx: Context): SharedPreferences {
            val diag = ctx.getSharedPreferences(DIAG, Context.MODE_PRIVATE)
            // Oldin zaxira xotira tanlangan bo'lsa — shunda qolamiz: ikki xotira orasida «sakramaydi» (aks holda kirish yo'qolib qolardi).
            if (diag.getBoolean("fallback", false)) return ctx.getSharedPreferences("${FILE}_fallback", Context.MODE_PRIVATE)
            // Vaqtinchalik xato (telefon yangi yoqilgan/ochilmagan paytda Keystore tayyor emas) kirishni O'CHIRMASIN: avval qayta urinamiz.
            var err: Throwable? = null
            for (i in 0 until 3) {
                try { return encrypted(ctx) } catch (e: Throwable) { err = e; if (i < 2) runCatching { Thread.sleep(400) } }
            }
            // Doimiy xato: fayl buzilgan — tozalab qayta urinamiz (kirish yo'qoladi; sababi login ekranida aytiladi).
            runCatching { ctx.deleteSharedPreferences(FILE) }
            return try {
                encrypted(ctx).also { diag.edit().putString("note", "Telefon xavfsiz xotirasi (Keystore) buzilgan edi — tozalandi. Kod: ${err?.javaClass?.simpleName}").apply() }
            } catch (e2: Throwable) {
                diag.edit().putBoolean("fallback", true).putString("note", "Telefon xavfsiz xotirasi (Keystore) ishlamayapti — oddiy xotiraga o'tildi, parol eslab qolinmaydi. Kod: ${e2.javaClass.simpleName}").apply()
                ctx.getSharedPreferences("${FILE}_fallback", Context.MODE_PRIVATE)
            }
        }
        private const val DIAG = "lokmago_session_diag"

        /** Xotira tiklangani haqida bir martalik izoh (sir emas — faqat xato turi). Kirish bor bo'lsa ko'rsatilmaydi. */
        fun diagNote(ctx: Context, hasSession: Boolean): String? {
            val d = ctx.getSharedPreferences(DIAG, Context.MODE_PRIVATE)
            val n = d.getString("note", null) ?: return null
            if (!d.getBoolean("fallback", false)) d.edit().remove("note").apply()
            return if (hasSession) null else n
        }
        const val COURIER_CACHE_MAX_MS = 6L * 60 * 60 * 1000
        const val K_TOKEN = "token"; const val K_RNAME = "rname"; const val K_LOGIN = "login"
        const val K_DEVICE = "device"; const val K_FCM = "fcm"
        const val K_LAST_LOGIN = "last_login"; const val K_ISSUED = "issued_at"; const val K_END_REASON = "end_reason"
    }
}
