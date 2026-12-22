package uz.lokmago.restaurant.data.remote

import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Server 401/403 dedi — kirishni darhol o'chirmaymiz: avval o'sha token bilan yengil «sessiyani yangilash» so'rovini yuboramiz
 * ([SessionRules.verdict]). Faqat server uni ham aniq rad etsa kirish tugaydi; tarmoq/proksi/5xx/429 bo'lsa — kirish SAQLANADI.
 * Alohida klient (interceptor'siz): aylanma chaqiruv bo'lmaydi. Interceptor oqimida (IO) bloklab ishlaydi — kamdan-kam chaqiriladi.
 */
object SessionVerifier {
    const val RESTAURANT_PATH = "panel/session/refresh"
    const val COURIER_PATH = "courier-app/session/refresh"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).build()
    }

    fun check(path: String, token: String): SessionRules.Verdict = try {
        val req = Request.Builder().url(Endpoints.apiBase + path)
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody("application/json".toMediaType())).build()
        client.newCall(req).execute().use { SessionRules.verdict(it.code, runCatching { it.body?.string() }.getOrNull()) }
    } catch (e: Exception) {
        SessionRules.Verdict.UNKNOWN
    }
}
