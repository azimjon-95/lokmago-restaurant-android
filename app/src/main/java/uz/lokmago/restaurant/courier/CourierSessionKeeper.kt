package uz.lokmago.restaurant.courier

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import uz.lokmago.restaurant.data.local.SessionStore

/**
 * KIRISH QURILMADA QOLADI: kuryer tokeni ~kuniga bir marta yangilanadi (sliding 30 kun), shuning uchun ishlatib turgan kuryer
 * hech qachon qayta login/parol kiritmaydi. Akkaunt o'chirilgan/bloklangan/parol almashgan bo'lsa server yangilamaydi —
 * AuthInterceptor kirishni o'zi tugatadi va login ekrani sababini ko'rsatadi. Internet yo'q — jim, keyingi safar.
 */
@Singleton
class CourierSessionKeeper @Inject constructor(private val api: CourierApi, private val session: SessionStore) {
    suspend fun refreshIfStale(maxAgeMs: Long = DAY_MS) {
        val token = session.courierToken ?: return
        if (session.courierTokenAgeMs < maxAgeMs) return
        try { session.updateCourierToken(courierCall { api.refreshSession() }.token, ifToken = token) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* offline / server band — keyingi urinishda; eski token hali yaroqli */ }
    }

    companion object { const val DAY_MS = 24L * 60 * 60 * 1000 }
}
