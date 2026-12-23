package uz.lokmago.restaurant.domain

/** Admin e'lon qilgan versiya vs o'rnatilgan build: oyna ko'rsatilsinmi? (sof mantiq, JVM'da sinaladi) */
object AppUpdateRules {
    /**
     *  • e'lon yo'q (latestBuild <= 0) / o'rnatilgan build yangi yoki teng / havola yo'q → ko'rsatilmaydi
     *  • majburiy → har doim ko'rsatiladi («Keyinroq» yo'q)
     *  • oddiy → «Keyinroq» bosilgan versiya qayta bezovta qilmaydi (keyingi versiyada yana chiqadi)
     */
    fun shouldShow(installedBuild: Long, latestBuild: Long, mandatory: Boolean, hasUrl: Boolean, dismissedBuild: Long): Boolean {
        if (latestBuild <= 0 || latestBuild <= installedBuild || !hasUrl) return false
        return mandatory || dismissedBuild < latestBuild
    }
}
