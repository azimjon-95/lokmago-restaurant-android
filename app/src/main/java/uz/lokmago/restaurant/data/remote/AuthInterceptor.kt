package uz.lokmago.restaurant.data.remote

import okhttp3.Interceptor
import okhttp3.Response
import uz.lokmago.restaurant.data.local.SessionStore

/**
 * Foydalanuvchi JWT'sini qo'shadi (admin panel bilan bir xil token). Kirish FAQAT server aniq aytganda tugaydi
 * (qoida: [SessionRules] — token yaroqsiz/akkaunt o'chirilgan/bloklangan); xavfsizlik qatlamining «ilovani yangilang» 401 javobi,
 * kirish so'rovining o'zi va kechikkan eski so'rovlar kirishni o'chirmaydi.
 */
class AuthInterceptor(private val session: SessionStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = session.token
        val original = chain.request()
        val req = if (token != null && original.header("Authorization") == null)
            original.newBuilder().header("Authorization", "Bearer $token").build()
        else original
        val res = chain.proceed(req)
        if (token != null && (res.code == 401 || res.code == 403)) {
            val (code, text) = SessionRules.parseError(runCatching { res.peekBody(4096).string() }.getOrNull())
            val reason = SessionRules.endReason(res.code, code, text, hadToken = true, isLoginCall = req.url.encodedPath.endsWith("auth/login"))
            // ifToken: aynan shu so'rov yuborilgan token hali joriy bo'lsa — kechikkan eski so'rov yangi kirishni o'chirmasin
            if (reason != null && SessionVerifier.check(SessionVerifier.RESTAURANT_PATH, token) == SessionRules.Verdict.INVALID) {
                session.expire(ifToken = token, reason = reason)
            }
        }
        return res
    }
}
