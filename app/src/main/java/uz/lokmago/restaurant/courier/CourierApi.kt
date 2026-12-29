package uz.lokmago.restaurant.courier

import kotlinx.serialization.Serializable
import retrofit2.http.*
import uz.lokmago.restaurant.data.remote.dto.OkDto

/** lakmago-server `/api/courier-app/…` (docs/COURIER-APP.md). Kuryer JWT'si restoran tokenidan ALOHIDA (boshqa kalit). */
@Serializable data class CLoginReq(val login: String, val password: String)
@Serializable data class CCourierDto(val id: String = "", val login: String = "", val name: String = "", val phone: String = "", val vehicle: String = "")
@Serializable data class CLoginRes(val token: String, val courier: CCourierDto = CCourierDto())
@Serializable data class CShiftDto(val id: String = "", val startedAt: String? = null, val deliveries: Num = 0, val distanceM: Num = 0)
@Serializable data class CShiftState(val onShift: Boolean = false, val shift: CShiftDto? = null, val activeAssignmentId: String? = null)
@Serializable data class COfferDto(
    val id: String, val orderCode: String = "", val createdAt: String? = null,
    val restaurantName: String = "", val restaurantAddress: String = "", val restaurantLat: Double? = null, val restaurantLng: Double? = null,
    val addressLabel: String = "", val itemsSummary: String = "", val deliveryFee: Som = 0, val isPaid: Boolean = false,
    val collectAmount: Som = 0, val paymentMethod: String = "", val distanceM: Num? = null,
    // LokmaGo qutisi: deliveryFee = KURYER haqi. Eski server maydonlarni yubormaydi — standart qiymatlar xavfsiz.
    val kind: String = "", val earningSom: Som = 0, val freeDelivery: Boolean = false, val itemsCount: Num = 0,
    // Naqd: «Taomni oldim»da restoranga beriladigan taom puli (server 2026-12-18). Eski server yubormaydi — 0
    val payRestaurantSom: Som = 0,
    // Yetkazish manzili va koordinatasi — qabul qilishdan OLDIN ham (server 2026-12-29); ism/telefon yo'q. Eski server yubormaydi — bo'sh
    val dropAddress: String = "", val dropLat: Double? = null, val dropLng: Double? = null,
    /** Faqat telefonda: push keldi, to'liq ma'lumot hali yuklanmagan (qachon kelgani, ms). 0 — server ma'lumoti. */
    @kotlinx.serialization.Transient val stubAt: Long = 0,
) {
    val isStub: Boolean get() = stubAt > 0
}
@Serializable data class CItem(val name: String = "", val quantity: Num = 0)
@Serializable data class CActiveDto(
    val id: String, val orderId: String = "", val orderCode: String = "",
    val restaurantName: String = "", val restaurantAddress: String = "", val restaurantPhone: String = "", val restaurantLat: Double? = null, val restaurantLng: Double? = null,
    val customerName: String = "", val customerPhone: String = "", val addressLabel: String = "", val addressNote: String = "", val lat: Double? = null, val lng: Double? = null,
    val items: List<CItem> = emptyList(), val itemsSummary: String = "", val note: String = "",
    val deliveryFee: Som = 0, val isPaid: Boolean = false, val collectAmount: Som = 0, val paymentMethod: String = "",
    // Bosqichlar (LokmaGo qutisi): to_restaurant → «Taomni oldim» → to_customer → «Topshirdim». Havola oqimida: darhol to_customer.
    val kind: String = "", val stage: String = "", val pickedUp: Boolean = false, val canPickup: Boolean = false, val canDeliver: Boolean = true,
    val earningSom: Som = 0, val freeDelivery: Boolean = false,
    // Naqd: restoranga beriladigan taom puli; restaurantPaid — «Taomni oldim» bosilgan, berildi
    val payRestaurantSom: Som = 0, val restaurantPaid: Boolean = false,
    // Jonli (server courierEta): mijoz ma'lumoti «Taomni oldim»gacha yopiq (customerHidden), etaMin — keyingi to'xtashgacha ~daqiqa
    val customerHidden: Boolean = false, val etaMin: Num? = null, val distanceM: Num? = null, val atRestaurant: Boolean = false, val nearCustomer: Boolean = false,
    val legToCustomerMin: Num? = null, val legToCustomerM: Num? = null,
    // Manzil + koordinata taom olinmaguncha ham keladi (ism, telefon, izoh — yo'q)
    val dropAddress: String = "", val dropLat: Double? = null, val dropLng: Double? = null,
    // Restoran holati (server: accepted | preparing | ready | delivering) — banner «Taom tayyorlanmoqda» → «Tayyor». Eski server yubormaydi — bo'sh
    val status: String = "", val readyAt: String? = null, val acceptedAt: String? = null,
)
@Serializable data class CLoc(val lat: Double = 0.0, val lng: Double = 0.0)
@Serializable data class CBoardDto(val orders: List<CActiveDto> = emptyList(), val maxActive: Num = 3, val totalEarningSom: Som = 0, val totalCollectSom: Som = 0, val location: CLoc? = null, val earningsHidden: Boolean = false, val collectHidden: Boolean = false)
@Serializable data class CRouteDto(val ok: Boolean = true, val target: String = "", val points: List<List<Double>> = emptyList(), val distanceKm: Double? = null, val durationMin: Num? = null)
@Serializable data class CStepReq(val orderId: String)
@Serializable data class CPickupRes(val ok: Boolean = true, val already: Boolean = false, val active: CActiveDto? = null)
@Serializable data class CDistrictDto(val id: String = "", val uz: String = "", val group: String = "")
@Serializable data class CDistrictsRes(val districts: List<CDistrictDto> = emptyList())
@Serializable data class CMeCourier(val workDistricts: List<String> = emptyList())
@Serializable data class CWallet(val balanceSom: Double = 0.0, val openCashSom: Double = 0.0, val debtLimitSom: Double = 0.0, val cashRoomSom: Double = 0.0)
@Serializable data class CMeRes(val courier: CMeCourier = CMeCourier(), val wallet: CWallet? = null, val earningsHidden: Boolean = false, val collectHidden: Boolean = false)
@Serializable data class CMeReq(val workDistricts: List<String> = emptyList())
@Serializable data class CAcceptRes(val ok: Boolean = true, val active: CActiveDto? = null)
@Serializable data class CActiveRes(val active: CActiveDto? = null)
@Serializable data class CHistoryDto(
    val id: String = "", val orderCode: String = "", val restaurantName: String = "", val addressLabel: String = "", val deliveryFee: Som = 0,
    val collectAmount: Som = 0, val isPaid: Boolean = false, val assignedAt: String? = null, val deliveredAt: String? = null, val minutes: Num? = null,
)
@Serializable data class CPeriod(val deliveries: Num = 0, val deliveryFees: Som = 0, val shifts: Num = 0, val workedMinutes: Num = 0, val distanceKm: Double = 0.0)
@Serializable data class CStats(val today: CPeriod = CPeriod(), val week: CPeriod = CPeriod(), val month: CPeriod = CPeriod(), val earningsHidden: Boolean = false, val collectHidden: Boolean = false)
/** Bir kun: nechta yetkazdi, YETKAZISH pullari (taom puli emas), naqd (kuryerda) / karta (LokmaGo'da). date = Toshkent kuni «2026-12-19». */
@Serializable data class CDay(val date: String = "", val deliveries: Num = 0, val deliveryFeeSom: Som = 0, val cashSom: Som = 0, val cardSom: Som = 0, val cashCount: Num = 0, val cardCount: Num = 0, val freeCount: Num = 0, val earnedSom: Som = 0)
/** Davr jami (bugun / 7 kun / 30 kun): naqd va karta alohida; taom puli kirmaydi. */
@Serializable data class CDayTotals(val deliveries: Num = 0, val deliveryFeeSom: Som = 0, val cashSom: Som = 0, val cardSom: Som = 0, val cashCount: Num = 0, val cardCount: Num = 0, val freeCount: Num = 0)
@Serializable data class CPeriods(val today: CDayTotals = CDayTotals(), val week: CDayTotals = CDayTotals(), val month: CDayTotals = CDayTotals())
@Serializable data class CDays(val days: List<CDay> = emptyList(), val periods: CPeriods = CPeriods())
@Serializable data class CLocationReq(val lat: Double, val lng: Double, val accuracy: Double? = null, val speed: Double? = null, val heading: Double? = null)
@Serializable data class CDeviceReq(val token: String, val platform: String = "android", val appVersion: String? = null, val appBuild: Int? = null)
@Serializable data class CDeviceDel(val token: String)
@Serializable data class CSent(val sent: Num = 0)
@Serializable data class CCrashReq(val report: String, val appVersion: String? = null, val fatal: Boolean = true)
@Serializable data class CRefreshRes(val token: String)
@Serializable data class COk(val ok: Boolean = true)

interface CourierApi {
    @POST("courier-app/login") suspend fun login(@Body b: CLoginReq): CLoginRes
    /** Tumanlar ro'yxati (ochiq) va kuryerning ish tumanlari: buyurtmalar shu tumanlardan (yoki biriktirilgan restoranlardan) ko'rinadi. */
    @GET("districts") suspend fun districts(): CDistrictsRes
    @GET("courier-app/me") suspend fun me(): CMeRes
    @PATCH("courier-app/me") suspend fun updateMe(@Body b: CMeReq): CMeReq
    @GET("courier-app/shift") suspend fun shift(): CShiftState
    @POST("courier-app/shift/start") suspend fun startShift(): CShiftState
    @POST("courier-app/shift/end") suspend fun endShift(): CShiftState
    /** Har ~5 soniyada (smena ochiq bo'lganda). 204. */
    @POST("courier-app/location") suspend fun location(@Body b: CLocationReq)
    @GET("courier-app/offers") suspend fun offers(): List<COfferDto>
    @POST("courier-app/offers/{id}/accept") suspend fun accept(@Path("id") id: String): CAcceptRes
    @GET("courier-app/active") suspend fun active(): CActiveRes
    /** «Taomni oldim»: serverda kuryerning joylashuvi restoran bilan solishtiriladi (uzoq bo'lsa adminga belgilanadi). */
    @POST("courier-app/active/pickup") suspend fun pickup(@Body b: CStepReq): CPickupRes
    @POST("courier-app/active/deliver") suspend fun deliver(@Body b: CStepReq): OkDto
    /** Buyurtmadan voz kechish: faqat «Taomni oldim»gacha — buyurtma umumiy qutiga qaytadi. Eski serverda yo'q (404). */
    @POST("courier-app/active/release") suspend fun release(@Body b: CStepReq): OkDto
    /** 1…3 ta faol buyurtma + jonli ETA + jami daromad (yangi server). Eski serverda 404 — ilova `active()` ga qaytadi. */
    @GET("courier-app/active/all") suspend fun activeAll(): CBoardDto
    /** Keyingi to'xtashgacha yo'l chizig'i (xarita): olinmagan → restoran, olingan → mijoz. */
    @GET("courier-app/active/{id}/route") suspend fun route(@Path("id") id: String): CRouteDto
    @GET("courier-app/history") suspend fun history(@Query("limit") limit: Int = 30): List<CHistoryDto>
    @GET("courier-app/stats") suspend fun stats(): CStats
    @GET("courier-app/days") suspend fun days(@Query("days") days: Int = 30): CDays
    @POST("courier-app/devices") suspend fun registerDevice(@Body b: CDeviceReq)
    @HTTP(method = "DELETE", path = "courier-app/devices", hasBody = true) suspend fun unregisterDevice(@Body b: CDeviceDel)
    @POST("courier-app/devices/test") suspend fun testPush(): CSent
    /** Ilova nosozligi (CrashLog) — server pm2 logiga yozadi. */
    @POST("courier-app/session/refresh") suspend fun refreshSession(): CRefreshRes
    @GET("courier-app/app-update") suspend fun appUpdate(): uz.lokmago.restaurant.data.remote.dto.AppUpdateRes
    @POST("courier-app/crash") suspend fun crash(@Body b: CCrashReq): COk
}
