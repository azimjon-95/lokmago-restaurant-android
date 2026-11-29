package uz.lokmago.restaurant.update

/**
 * Yangilanish taklifi — ilova Google Play'dan EMAS (restoran botidan / brauzerdan APK) o'rnatilgan telefonlar uchun.
 * Bunday telefonda Play In-App Updates ishlamaydi (Play bu o'rnatishni "o'ziniki" deb bilmaydi), shuning uchun
 * server (GET /api/app/version) eng yangi versiyani aytadi va ilova "Yangilash" taklif qiladi → APK brauzerda yuklanadi
 * va ESKI ilova USTIGA o'rnatiladi (bir xil imzo — ma'lumot va kirish saqlanadi).
 * Sof mantiq (Android importi yo'q) — tools/kotlin-check bilan SDK'siz tekshiriladi.
 */
data class SideloadOffer(val versionName: String, val versionCode: Int, val url: String, val notes: String = "")

object SideloadUpdate {
    const val PLAY_STORE = "com.android.vending"

    /** null — o'rnatuvchi noma'lum (adb, eski Android) — Play emas deb hisoblanadi. */
    fun fromPlay(installer: String?): Boolean = installer == PLAY_STORE

    /**
     * @param apkPath server bergan yo'l ("/api/app/lgo-business.apk") yoki to'liq https manzil
     * @param apiBase BuildConfig.API_URL ("https://apilokma.poppolizol.uz/")
     * @return taklif yoki null (Play'dan o'rnatilgan / versiya eski emas / manzil xavfsiz emas)
     */
    fun offer(
        installer: String?, currentCode: Int, latestCode: Int, latestName: String,
        apkPath: String, apiBase: String, notes: String = "",
    ): SideloadOffer? {
        if (fromPlay(installer)) return null
        if (latestCode <= currentCode || apkPath.isBlank()) return null
        val url = when {
            apkPath.startsWith("https://") -> apkPath
            apkPath.startsWith("/") && !apkPath.startsWith("//") -> apiBase.trimEnd('/') + apkPath   // serverning o'z yo'li
            else -> return null                                                                   // http:// yoki noma'lum shakl
        }
        if (!url.startsWith("https://")) return null          // faqat HTTPS (yo'lda almashtirib bo'lmasin)
        return SideloadOffer(latestName.ifBlank { latestCode.toString() }, latestCode, url, notes)
    }
}
