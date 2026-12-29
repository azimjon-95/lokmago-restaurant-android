package uz.lokmago.restaurant.data.repo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uz.lokmago.restaurant.data.local.Session
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.remote.LokmaApi
import uz.lokmago.restaurant.data.remote.dto.*
import uz.lokmago.restaurant.domain.DayStats
import uz.lokmago.restaurant.domain.Fulfillment
import uz.lokmago.restaurant.domain.Order
import uz.lokmago.restaurant.domain.OrderStatus
import uz.lokmago.restaurant.domain.PeriodReport
import uz.lokmago.restaurant.domain.ReportPeriod
import uz.lokmago.restaurant.domain.Review

/** Restoran vaqti (server hisobotlari ham shu zonada). */
private val TASHKENT: ZoneId = ZoneId.of("Asia/Tashkent")

@Singleton
class OrderRepository @Inject constructor(private val api: LokmaApi) {
    suspend fun pending(): List<Order> = apiCall { api.orders("pending") }.map { it.toDomain() }
    suspend fun order(id: String): Order = apiCall { api.order(id) }.toDomain()
    suspend fun list(status: OrderStatus?): List<Order> =
        apiCall { api.orders(status?.api) }.map { it.toDomain() }.sortedByDescending { it.createdAtMillis }

    /**
     * Qabul qilish — admin panel bilan bir xil yo'l. `changed = false`: buyurtma allaqachon qabul qilingan
     * (boshqa telefon/panel ulgurgan) — foydalanuvchiga "allaqachon qabul qilingan" deyiladi.
     */
    suspend fun accept(id: String): Order {
        var retried = false
        val r = weakNet({ retried = true }) { apiCall { api.setStatus(id, StatusRequest(OrderStatus.ACCEPTED.api)) } }
        // Takrorda «allaqachon qabul qilingan» = birinchi so'rovimiz yetib borgan, faqat javobi yo'qolgan
        if (r.changed == false && !(retried && r.status == OrderStatus.ACCEPTED.api)) throw AppError.AlreadyHandled()
        return r.toDomain()
    }

    /** Rad etish (faqat qabul qilinmagan buyurtma): holat "cancelled" — mijoz va botlar o'sha mavjud yo'l bilan xabardor bo'ladi. */
    suspend fun reject(id: String): Order {
        var retried = false
        val r = weakNet({ retried = true }) { apiCall { api.setStatus(id, StatusRequest(OrderStatus.CANCELLED.api)) } }
        if (r.changed == false && !(retried && r.status == OrderStatus.CANCELLED.api)) throw AppError.AlreadyHandled()
        return r.toDomain()
    }

    /**
     * Keyingi holat. YETKAZIB BERISH buyurtmasini restoran oddiy holat bilan "Yetkazildi" qila olmaydi
     * (serverda faqat olib ketish uchun) — u `confirm-delivered` orqali yakunlanadi (Telegram botdagi
     * "Yakunlandi" bilan bir xil yo'l, server vaqt shartini tekshiradi).
     */
    suspend fun advance(order: Order, target: OrderStatus): Order =
        if (target == OrderStatus.DELIVERED && order.fulfillment == Fulfillment.DELIVERY) confirmDelivered(order.id)
        else weakNet { apiCall { api.setStatus(order.id, StatusRequest(target.api)) } }.toDomain()

    suspend fun confirmDelivered(id: String): Order = apiCall { api.confirmDelivered(id) }.toDomain()

    /**
     * Eslatmaga javob. [delivered]=true — yakunlash (confirm-delivered). false = "Jarayonda": serverda hech
     * narsa o'zgarmaydi, keyingi eslatma jadval bo'yicha keladi (Telegram'dagi "⏳ Jarayonda" bilan bir xil).
     */
    suspend fun reminderAck(id: String, delivered: Boolean): Order =
        if (delivered) confirmDelivered(id) else order(id)

    /**
     * Bugungi hisobot: server kunlik statistikasi (bugun va kecha — farq uchun) + soatlik tushum grafigi
     * (bugungi buyurtmalar tarixidan, yetkazilganlar bo'yicha).
     */
    /**
     * Mijoz izohlari: server alohida endpoint bermaydi, baho/izoh buyurtmaning o'zida (Order.rating/comment).
     * Oxirgi [days] kun tarixi sahifalab o'qiladi va faqat bahosi yoki izohi borlari qoldiriladi.
     */
    suspend fun reviews(days: Long = 120, maxPages: Int = 12): List<Review> {
        val to = LocalDate.now(TASHKENT)
        val from = to.minusDays(days)
        val out = mutableListOf<Review>()
        var cursor: String? = null
        var pages = 0
        do {
            val page = apiCall { api.history(from.toString(), to.toString(), 200, cursor) }
            page.items.mapNotNullTo(out) { it.toReview() }
            cursor = page.nextCursor
            pages++
        } while (page.hasMore && cursor != null && pages < maxPages)
        return out.sortedByDescending { it.atMillis }
    }

    private class Cached<T>(val at: Long, val value: T)
    private val statsCache = HashMap<String, Cached<PanelStatsDto>>()
    private val hourlyCache = HashMap<String, Cached<List<Long>>>()
    private val cacheLock = Mutex()

    /**
     * Server so'rovlarini kamaytirish: tugagan kunlar (kecha, oldingi davr) 10 daqiqa keshda; bugunni o'z ichiga olgan davr
     * 4 soniya (Bosh sahifa + Hisobot bir vaqtda so'rasa — bitta so'rov). [force] — qo'lda yangilash: kesh o'tkazib yuboriladi.
     */
    private suspend fun stats(from: LocalDate, to: LocalDate, force: Boolean): PanelStatsDto {
        val key = "$from|$to"
        val ttl = if (to >= LocalDate.now(TASHKENT)) 4_000L else 10 * 60_000L
        val now = System.currentTimeMillis()
        if (!force || ttl > 4_000L) cacheLock.withLock { statsCache[key]?.takeIf { now - it.at < ttl }?.let { return it.value } }
        val d = apiCall { api.stats(from.toString(), to.toString()) }
        cacheLock.withLock { statsCache[key] = Cached(now, d); if (statsCache.size > 24) statsCache.keys.minByOrNull { statsCache[it]!!.at }?.let(statsCache::remove) }
        return d
    }

    /** Soatlik savdo grafigi (bir kunlik davr): kunning yetkazilgan buyurtmalari. Xato bo'lsa — grafik yo'q, hisobot o'zi ishlayveradi. */
    private suspend fun hourly(day: LocalDate, force: Boolean): List<Long>? {
        val key = day.toString()
        val ttl = if (day >= LocalDate.now(TASHKENT)) 20_000L else 10 * 60_000L
        val now = System.currentTimeMillis()
        if (!force) cacheLock.withLock { hourlyCache[key]?.takeIf { now - it.at < ttl }?.let { return it.value } }
        val out = MutableList(24) { 0L }
        try {
            var cursor: String? = null
            var pages = 0
            do {
                val page = apiCall { api.history(key, key, 200, cursor) }
                page.items.filter { it.status == "delivered" }.forEach { o ->
                    val at = o.createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return@forEach
                    out[at.atZone(TASHKENT).hour] += o.total.roundToLong()
                }
                cursor = page.nextCursor; pages++
            } while (page.hasMore && cursor != null && pages < 3)
        } catch (e: AppError) { return null }
        cacheLock.withLock { hourlyCache[key] = Cached(now, out) }
        return out
    }

    /** Davr hisoboti: joriy davr (kerak) + oldingi davr (taqqoslash uchun, jim) + soatlik grafik (bir kunlik davrda). */
    suspend fun report(period: ReportPeriod, force: Boolean = false, withHourly: Boolean = true): PeriodReport = coroutineScope {
        val today = LocalDate.now(TASHKENT)
        val (from, to) = period.range(today)
        val (pf, pt) = period.previous(today)
        val cur = async { stats(from, to, force) }
        val prev = async { runCatching { stats(pf, pt, force = false) }.getOrNull() }
        val hr = async { if (withHourly && period.singleDay) hourly(from, force) else null }
        val s = cur.await(); val p = prev.await()
        PeriodReport(
            period = period,
            created = s.created.count, waiting = s.created.byStatus["pending"] ?: 0, byStatus = s.created.byStatus,
            delivered = s.delivered.count, revenue = s.delivered.total.roundToLong(), foodTotal = s.delivered.foodTotal.roundToLong(),
            deliveryFee = s.delivered.deliveryFee.roundToLong(), payout = s.delivered.restaurantPayout.roundToLong(), legacyOrders = s.delivered.legacyOrders,
            cashCount = s.delivered.byPayment.cash.count, cashRevenue = s.delivered.byPayment.cash.total.roundToLong(),
            cardCount = s.delivered.byPayment.card.count, cardRevenue = s.delivered.byPayment.card.total.roundToLong(),
            deliveryCount = s.delivered.byFulfillment.delivery.count, deliveryRevenue = s.delivered.byFulfillment.delivery.total.roundToLong(),
            pickupCount = s.delivered.byFulfillment.pickup.count, pickupRevenue = s.delivered.byFulfillment.pickup.total.roundToLong(),
            cancelled = s.cancelled.count, truncated = s.truncated,
            prevCreated = p?.created?.count, prevRevenue = p?.delivered?.total?.roundToLong(),
            hourly = hr.await(),
        )
    }

    /** Bosh sahifa kartalari uchun: bugungi hisobot, soatlik grafiksiz (qo'shimcha so'rov yo'q). */
    suspend fun today(): DayStats = report(ReportPeriod.TODAY, withHourly = false).toDayStats()

    /** Davrdagi bekor qilingan buyurtmalar (oxirgi 50 ta) — sabab bilan. */
    suspend fun cancelledOrders(period: ReportPeriod): List<Order> {
        val (from, to) = period.range(LocalDate.now(TASHKENT))
        return apiCall { api.history(from.toString(), to.toString(), 50, null, OrderStatus.CANCELLED.api) }.items.map { it.toDomain() }
    }}

@Singleton
class AuthRepository @Inject constructor(private val api: LokmaApi, private val session: SessionStore) {
    /**
     * Admin panelning restoran akkaunti bilan kirish. Admin/xodim akkaunti bu ilovaga kira olmaydi
     * (u restoranga bog'lanmagan). Restoran nomi /panel/me dan olinadi.
     */
    suspend fun login(login: String, password: String) {
        val r = apiCall { api.login(LoginRequest(login.trim(), password)) }
        if (r.user.role != "restaurant" || r.user.restaurantId.isNullOrBlank()) throw AppError.NotRestaurant()
        val name = runCatching { apiCall { api.me("Bearer ${r.token}") }.name }.getOrNull().orEmpty()
        // restaurantId saqlanmaydi: server uni har so'rovda tokendan oladi.
        session.save(Session(r.token, name.ifBlank { "Restoran" }, r.user.login.ifBlank { login.trim() }))
        session.savePassword(password)          // telefon eslab qoladi: kirish tugasa maydonlar o'zi to'ladi (shifrlangan xotira)
        // Panel login tokeni serverda QISQA bo'lishi mumkin (PANEL_ACCESS_TTL=15m): darhol yangilab, kirishdan 30 kunlik token olamiz.
        // Xato bo'lsa — e'tiborsiz (asosiy token saqlangan; keyingi ochilishda refreshIfStale urinadi).
        try { session.updateToken(apiCall { api.refresh() }.token, ifToken = r.token) }
        catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e }
        catch (_: Exception) { }
    }

    /** Oldingi nosozlik bo'lsa — serverga (bir marta). Yuborilsa fayl o'chadi; xato bo'lsa keyingi safar urinadi. */
    suspend fun sendCrashIfAny() {
        if (session.token == null) return
        val text = uz.lokmago.restaurant.CrashLog.readStored() ?: return
        try {
            api.crash(CrashReq(text, uz.lokmago.restaurant.BuildConfig.VERSION_NAME, text.startsWith("YIQILDI")))
            uz.lokmago.restaurant.CrashLog.clearStored()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e }
        catch (_: Exception) { }
    }

    val lastLogin: String get() = session.lastLogin
    val savedPassword: String get() = session.savedPassword
    /** Nima uchun qayta kirish kerak (akkaunt bloklangan/o'chirilgan va h.k.) — login ekranida ko'rsatiladi. */
    val endReason get() = session.endReason

    /**
     * Ishlatilayotgan ilova chiqib ketmasin: token bir kundan eski bo'lsa, yangisiga almashtiriladi.
     * Internet yo'q yoki server band — e'tiborsiz (eski token hali yaroqli); 401 sessiyani AuthInterceptor tugatadi.
     * Login va parol shifrlangan xotirada: kirish muddati tugasa login ekrani o'zi to'ladi (qo'lda «Chiqish» — parol o'chadi).
     */
    suspend fun refreshIfStale(maxAgeMs: Long = 15L * 60 * 1000) {
        val sent = session.token ?: return
        if (session.tokenAgeMs < maxAgeMs) return
        try { session.updateToken(apiCall { api.refresh() }.token, ifToken = sent) }
        catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e }
        catch (_: Exception) { /* keyingi safar */ }
    }
}
