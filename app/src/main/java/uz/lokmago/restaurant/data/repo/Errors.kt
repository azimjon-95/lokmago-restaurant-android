package uz.lokmago.restaurant.data.repo

import java.io.IOException
import retrofit2.HttpException

/** Foydalanuvchiga ko'rinadigan xatolar: nima bo'lganini va nima qilish kerakligini aytadi. */
sealed class AppError(message: String) : Exception(message) {
    class Offline : AppError("Internet yo'q. Ulanishni tekshiring — buyurtma holati o'zgarmadi.")
    class AlreadyHandled : AppError("Buyurtma allaqachon qabul qilingan")
    class NotFound : AppError("Buyurtma topilmadi")
    class Unauthorized : AppError("Login yoki parol noto'g'ri")
    class NotRestaurant : AppError("Bu ilova faqat restoran akkaunti uchun. Admin panelga kiradigan restoran login va parolini kiriting.")
    class TooEarly : AppError("Hali erta. Kuryer yetkazishi uchun biroz vaqt bering, keyin qayta urinib ko'ring.")
    class Cancelled : AppError("Buyurtma bekor qilingan")
    class ReservationClosed : AppError("Bu bron allaqachon hal qilingan yoki mijoz bekor qilgan")
    class Blocked : AppError("Juda ko'p urinish. Birozdan so'ng qayta urinib ko'ring.")
    class Busy : AppError("Server band. Birozdan so'ng qayta urinib ko'ring.")
    /** Serverning o'z (o'zbekcha) xabari — masalan "Akkaunt bloklangan. Administrator bilan bog'laning." */
    class Message(text: String) : AppError(text)
    class Server(code: Int) : AppError("Serverda xatolik ($code). Birozdan so'ng qayta urinib ko'ring.")
}

/** lakmago-server {error, code}; OkHttp xato tanasini faqat BIR MARTA o'qish mumkin. */
private fun HttpException.errorJson(): org.json.JSONObject? = runCatching {
    org.json.JSONObject(response()?.errorBody()?.string().orEmpty())
}.getOrNull()

suspend fun <T> apiCall(block: suspend () -> T): T = try {
    block()
} catch (e: HttpException) {
    val body = e.errorJson()
    val code = body?.optString("code")?.ifEmpty { null }
    val text = body?.optString("error")?.ifEmpty { null }
    val isLogin = e.response()?.raw()?.request?.url?.encodedPath?.endsWith("auth/login") == true
    throw when (e.code()) {
        401 -> AppError.Unauthorized()
        // 403: bloklangan akkaunt / rol mos emas — server matni aniqroq
        403 -> if (text != null) AppError.Message(text) else AppError.NotRestaurant()
        404 -> AppError.NotFound()
        409 -> when (code) {
            "CONFIRM_TOO_EARLY" -> AppError.TooEarly()
            "ORDER_CANCELLED" -> AppError.Cancelled()
            "RESERVATION_CLOSED" -> AppError.ReservationClosed()
            else -> AppError.AlreadyHandled()          // RACE_LOST: boshqa xodim/telefon ulgurdi
        }
        // WRONG_STATE: holat allaqachon o'zgargan (boshqa joyda bajarilgan) — "o'tib keting"
        400 -> if (code == "WRONG_STATE") AppError.AlreadyHandled() else if (text != null) AppError.Message(text) else AppError.Server(400)
        429 -> if (isLogin) AppError.Blocked() else AppError.Busy()
        else -> AppError.Server(e.code())
    }
} catch (e: IOException) {
    throw AppError.Offline()
} catch (e: kotlinx.serialization.SerializationException) {
    throw AppError.Server(502) // kutilmagan javob ekranni yiqitmasin, xabar ko'rsatsin
}

/**
 * Zaif internet: amal (qabul / rad / holat) tarmoq xatosida o'zi qayta uriniladi — xodim tugmani qayta-qayta bosmasin.
 * FAQAT server takrorni xavfsiz qabul qiladigan amallar uchun (bir xil holat ikkinchi marta — o'zgarishsiz). [onRetry] — takror bo'lganini bilish uchun.
 */
suspend fun <T> weakNet(onRetry: () -> Unit = {}, block: suspend () -> T): T {
    val start = System.nanoTime()
    var attempt = 0
    while (true) {
        try { return block() }
        catch (e: AppError.Offline) {
            if (!uz.lokmago.restaurant.domain.WeakNetwork.canRetryAction(attempt, (System.nanoTime() - start) / 1_000_000)) throw e
            kotlinx.coroutines.delay(uz.lokmago.restaurant.domain.WeakNetwork.ACTION_RETRY_MS[attempt]); attempt++; onRetry()
        }
    }
}
