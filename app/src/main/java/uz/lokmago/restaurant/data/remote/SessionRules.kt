package uz.lokmago.restaurant.data.remote

/**
 * QACHON KIRISH TUGAYDI (restoran va kuryer uchun bir xil qoida). Bir marta kirgan qurilma login/parolni QAYTA so'ramaydi —
 * faqat server aniq aytganda chiqariladi: token yaroqsiz (akkaunt o'chirilgan, parol almashgan, muddat o'tgan) yoki akkaunt bloklangan.
 *
 * Avval HAR QANDAY 401 kirishni o'chirardi. Endi chiqarmaydi:
 *  • xavfsizlik qatlamining 401 javobi («ilovani yangilang», imzo) — tokenga aloqasi yo'q;
 *  • kirish so'rovining o'zi (noto'g'ri parol);
 *  • tokensiz so'rov.
 * Android'ga bog'liq emas — JVM'da sinaladi (SessionRulesTest).
 */
object SessionRules {
    /** 401, lekin sessiyaga aloqasi yo'q (server/xavfsizlik qatlami): foydalanuvchini chiqarmaymiz. */
    private val NOT_A_SESSION_END = setOf("CLIENT_PROOF_REQUIRED", "SIGNATURE_STALE", "SIGNATURE_INVALID")
    private val ACCOUNT_OFF = listOf("bloklangan", "faol emas", "o'chirilgan", "o‘chirilgan")

    /** Login'dan 30 kun o'tgach kirish tugaydi (restoran va kuryer). */
    const val EXPIRED_30D = "Kirish muddati tugadi (30 kun). Buyurtma olish uchun login va parolni qayta kiriting."

    /** JWT `exp` (millisekund) yoki null. Imzo tekshirilmaydi — faqat qachon tugashini bilish uchun. */
    fun tokenExpiryMs(token: String?): Long? {
        val part = token?.split('.')?.getOrNull(1) ?: return null
        val json = runCatching { String(java.util.Base64.getUrlDecoder().decode(part), Charsets.UTF_8) }.getOrNull() ?: return null
        val exp = Regex("\"exp\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        return exp * 1000
    }

    const val EXPIRED = "Sessiya tugadi yoki akkaunt topilmadi. Qayta kiring."
    const val BLOCKED = "Akkaunt bloklangan yoki o'chirilgan. Administrator bilan bog'laning."

    /** Kirish tugashi sababi (login ekranida ko'rsatiladi) yoki null — kirish SAQLANADI. */
    fun endReason(status: Int, code: String?, text: String?, hadToken: Boolean, isLoginCall: Boolean): String? {
        if (!hadToken || isLoginCall) return null
        val t = text?.lowercase().orEmpty()
        return when (status) {
            401 -> if (code in NOT_A_SESSION_END) null else EXPIRED
            403 -> if (ACCOUNT_OFF.any { it in t }) (text?.takeIf { it.isNotBlank() } ?: BLOCKED) else null
            else -> null
        }
    }

    enum class Verdict { VALID, INVALID, UNKNOWN }

    /**
     * Kirishni tugatishdan OLDIN qayta tekshirish natijasi (yengil «sessiyani yangilash» so'rovi). Faqat serverning O'Z JSON xatosi
     * (`error` maydoni bor 401/403) INVALID: proksi/captive portal/CDN sahifasi, 429, 5xx, tarmoq — UNKNOWN (kirish saqlanadi).
     * 2xx — token yaroqli, avvalgi 401 tasodifiy bo'lgan.
     */
    fun verdict(status: Int, body: String?): Verdict {
        if (status in 200..299) return Verdict.VALID
        if (status != 401 && status != 403) return Verdict.UNKNOWN
        val (code, text) = parseError(body)
        if (code in NOT_A_SESSION_END || text == null) return Verdict.UNKNOWN
        return Verdict.INVALID
    }

    /** Server xato tanasidan `code` va `error` (org.json'siz: JVM'da ham ishlaydi). */
    fun parseError(body: String?): Pair<String?, String?> {
        if (body.isNullOrBlank()) return null to null
        fun pick(key: String) = Regex("\"$key\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(body)?.groupValues?.get(1)?.let(::unescape)?.ifBlank { null }
        return pick("code") to pick("error")
    }

    private fun unescape(s: String): String {
        val sb = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n' -> sb.append('\n'); 't' -> sb.append('\t'); '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                    'u' -> if (s.length >= i + 6) { sb.append(s.substring(i + 2, i + 6).toIntOrNull(16)?.toChar() ?: '?'); i += 4 } else sb.append(n)
                    else -> sb.append(n)
                }
                i += 2
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }
}
