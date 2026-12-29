package uz.lokmago.restaurant.ui.courier

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.courier.*
import uz.lokmago.restaurant.data.local.CourierSession
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.repo.AppError
import uz.lokmago.restaurant.data.repo.weakNet

data class CourierUi(
    val loaded: Boolean = false, val onShift: Boolean = false, val shift: CShiftDto? = null,
    val offers: List<COfferDto> = emptyList(), val actives: List<CActiveDto> = emptyList(), val maxActive: Int = 3,
    val totalEarningSom: Long = 0, val totalCollectSom: Long = 0, val myLoc: CLoc? = null, val routes: Map<String, CRouteDto> = emptyMap(),
    val history: List<CHistoryDto> = emptyList(), val stats: CStats? = null, val days: List<CDay> = emptyList(), val periods: CPeriods? = null,
    val districts: List<CDistrictDto> = emptyList(), val workDistricts: List<String> = emptyList(), val wallet: CWallet? = null,
    val busy: Boolean = false, val message: String? = null,
    /** Admin kuryerga yetkazish haqini ko'rsatmaslikni belgilagan (kunlik/oylik): ilovada pul summalari yashiriladi. */
    val earningsHidden: Boolean = false,
    /** Admin mijozdan olinadigan jami summani ko'rsatmaslikni belgilagan. */
    val collectHidden: Boolean = false,
    /** Oxirgi «Qabul qilish» xatosi (taklif oynasida ko'rsatiladi). */
    val offerError: Pair<String, String>? = null,
    /** Oxirgi nosozlik matni (CrashLog) — Profil sahifasida, nusxa olish uchun. */
    val lastCrash: String? = null,
    /** Internet yo'q/zaif yoki server javob bermayapti: ekranda oxirgi ma'lum buyurtmalar (telefonda saqlangan) ko'rsatiladi. */
    val offline: Boolean = false,
) {
    /** Eski kod uchun: birinchi faol buyurtma. */
    val active: CActiveDto? get() = actives.firstOrNull()
    val hasRoom: Boolean get() = actives.size < maxActive
    /** Ro'yxatlar uchun takrorsiz: faol buyurtma takliflarda qayta chiqmaydi (LazyColumn kaliti takrorlansa ilova yiqiladi). */
    val activeList: List<CActiveDto> get() = actives.distinctBy { orderKey(it) }
    val freeOffers: List<COfferDto> get() { val taken = actives.map { orderKey(it) }.toSet(); return offers.distinctBy { it.id }.filter { it.id !in taken } }
}

/** Kuryer tomonining BITTA ko'rinish-modeli: smena, takliflar (har 5 s yangilanadi), faol buyurtma, tarix, hisobot. */
@HiltViewModel
class CourierViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val api: CourierApi, private val session: SessionStore, private val registrar: CourierDeviceRegistrar,
    private val alerts: CourierOfferAlerts, private val keeper: CourierSessionKeeper, private val json: kotlinx.serialization.json.Json,
    private val ringer: OfferRinger, private val loader: CourierOfferLoader,
) : ViewModel() {
    // Smena holati server javobi kelguncha telefondagi oxirgi holatdan: avval ochilishda «Oflayn» ko'rinib, kuryer chalg'ib qolardi
    val ui = MutableStateFlow(CourierUi(onShift = session.courierShiftOn))
    /*
     * HIMOYA: korutinada kutilmagan xato ilovani YIQITMAYDI — sababi CrashLog'ga yoziladi, ekranda qisqa xabar. Avval faqat AppError
     * ushlanardi: boshqa har qanday xato («Qabul qilish»dan keyin) butun ilovani yopib yuborardi.
     */
    private val guard = CoroutineExceptionHandler { _, e ->
        uz.lokmago.restaurant.CrashLog.note(e, "CourierViewModel")
        ui.value = ui.value.copy(busy = false, message = "Kutilmagan xato (${e.javaClass.simpleName}). Qayta urinib ko'ring", lastCrash = uz.lokmago.restaurant.CrashLog.read(ctx))
    }
    val me = session.courier
    /** Nima uchun qayta kirish kerak (login ekranida). */
    val endReason = session.endReason
    /** Push orqali kelgan takliflar (server ro'yxati kelguncha ham oyna darhol chiqsin). */
    val queue = alerts.offers
    val ring = ringer.ui
    fun muteRing() = ringer.mute()
    val permFlowDone: Boolean get() = session.courierPermFlowDone
    fun markPermFlowDone() { session.courierPermFlowDone = true }
    private var poll: Job? = null

    init { restoreCache(); startPolling(); loadMe(); sendCrash(); fillStubs() }

    /** Push keldi, ma'lumot hali yo'q: 5 soniyalik navbatni kutmay darhol yuklaymiz (oynada manzil va xarita). */
    private fun fillStubs() = viewModelScope.launch(guard) {
        alerts.offers.collectLatest { list ->
            var left = 20
            while (left-- > 0 && list.any { it.isStub }) {
                try { loader.refresh() } catch (_: AppError) { /* internet zaif — qayta */ }
                delay(1_500)
            }
        }
    }

    /** Ilova (qayta) ochilganda internet bo'lmasa ham hozirgi buyurtmalar ko'rinadi; birinchi muvaffaqiyatli so'rovdan keyin jonli ma'lumot almashtiradi. */
    private fun restoreCache() {
        if (session.courierToken == null) return
        val b = runCatching { session.readCourierCache()?.let { json.decodeFromString(CBoardDto.serializer(), it) } }.getOrNull() ?: return
        if (b.orders.isEmpty()) return
        ui.value = ui.value.copy(actives = b.orders, maxActive = b.maxActive, totalEarningSom = b.totalEarningSom, totalCollectSom = b.totalCollectSom, myLoc = b.location)
    }
    private fun saveCache(b: CBoardDto) { runCatching { session.saveCourierCache(json.encodeToString(CBoardDto.serializer(), b)) } }

    /** Oldingi nosozlik bo'lsa — serverga (bir marta) va Profilga. */
    private fun sendCrash() = viewModelScope.launch(guard) {
        val text = uz.lokmago.restaurant.CrashLog.read(ctx) ?: return@launch
        ui.value = ui.value.copy(lastCrash = text)
        if (session.courierToken == null) return@launch
        val v = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
        runCatching { courierCall { api.crash(CCrashReq(text, v, fatal = text.startsWith("YIQILDI"))) } }
            .onSuccess { uz.lokmago.restaurant.CrashLog.clear(ctx) }
    }

    /** Ish tumanlari + hamyon + tumanlar ro'yxati (bir marta; kirish va o'zgartirishdan keyin). Xato bo'lsa jim — asosiy ish to'xtamaydi. */
    fun loadMe() = viewModelScope.launch(guard) {
        if (session.courierToken == null) return@launch
        runCatching { courierCall { api.me() } }.onSuccess { ui.value = ui.value.copy(workDistricts = it.courier.workDistricts, wallet = it.wallet, earningsHidden = it.earningsHidden, collectHidden = it.collectHidden); persistFlags() }
        if (ui.value.districts.isEmpty()) runCatching { courierCall { api.districts() } }.onSuccess { ui.value = ui.value.copy(districts = it.districts) }
    }
    fun saveDistricts(ids: List<String>) = act { val r = courierCall { api.updateMe(CMeReq(ids)) }; ui.value = ui.value.copy(workDistricts = r.workDistricts, message = "Ish tumanlari saqlandi ✓"); load() }

    /** Takliflar va faol buyurtma har 5 soniyada (push bilan birga: push — uyg'otadi, bu — ro'yxatni to'g'ri ushlaydi). */
    private fun startPolling() {
        poll?.cancel()
        poll = viewModelScope.launch(guard) { while (true) { if (session.courierToken != null) { keeper.refreshIfStale(); refresh() }; delay(5_000) } }
    }

    fun refresh() = viewModelScope.launch(guard) { load() }

    private suspend fun load() {
        try {
            val shift = courierCall { api.shift() }
            val board = loadBoard(shift)
            // Yangi taklif — joy bor ekan (1…3 ta buyurtma bir vaqtda). Eski server bitta chegara qo'yadi: offers() o'zi bo'sh qaytaradi.
            val offers = if (shift.onShift && board.orders.size < board.maxActive) courierCall { api.offers() } else emptyList()
            saveCache(board)
            ui.value = ui.value.copy(offline = false, loaded = true, onShift = shift.onShift, shift = shift.shift, actives = board.orders, maxActive = board.maxActive,
                totalEarningSom = board.totalEarningSom, totalCollectSom = board.totalCollectSom, myLoc = board.location, offers = offers,
                earningsHidden = board.earningsHidden || (ui.value.earningsHidden && board.orders.isEmpty()),
                collectHidden = board.collectHidden || (ui.value.collectHidden && board.orders.isEmpty()))
            persistFlags()
            alerts.sync(offers)                        // signal navbati serverga mos (ilova ochiq bo'lmasa xizmat o'zi so'raydi)
            session.courierShiftOn = shift.onShift     // telefon o'chib-yonsa ham smena xizmati qaytishi uchun
            refreshRoutes(board.orders)
            // the service follows the SERVER's truth (also after the app was killed / the phone restarted)
            if (shift.onShift) CourierLocationService.start(ctx) else CourierLocationService.stop(ctx)
        } catch (e: AppError) { if (e !is AppError.Unauthorized) ui.value = ui.value.copy(loaded = true, offline = e is AppError.Offline || e is AppError.Server || e is AppError.Busy) }
    }

    /** Yangi server: `active/all`. Eski server (404): bitta `active` ni 1 elementli taxtaga o'raymiz — ilova buzilmaydi. */
    private suspend fun loadBoard(shift: CShiftState): CBoardDto =
        try { courierCall { api.activeAll() } }
        catch (e: AppError) {
            if (e is AppError.Unauthorized) throw e
            val a = if (shift.activeAssignmentId != null) courierCall { api.active() }.active else null
            CBoardDto(orders = listOfNotNull(a), maxActive = 1, totalEarningSom = a?.earningSom?.takeIf { it > 0 } ?: a?.deliveryFee ?: 0L)
        }

    private var routeAt = 0L
    /** Yo'l chizig'i har ~20 s (har 5 s emas — server tashqi marshrut xizmatini siyrak chaqiradi); buyurtma tugasa chizig'i o'chadi. */
    private suspend fun refreshRoutes(orders: List<CActiveDto>) {
        val now = System.currentTimeMillis()
        val keep = ui.value.routes.filterKeys { id -> orders.any { it.id == id } }
        if (now - routeAt < 20_000 && keep.keys.containsAll(orders.map { it.id })) { ui.value = ui.value.copy(routes = keep); return }
        routeAt = now
        val fresh = keep.toMutableMap()
        for (o in orders) runCatching { courierCall { api.route(o.id) } }.onSuccess { if (it.ok) fresh[o.id] = it }
        ui.value = ui.value.copy(routes = fresh)
    }

    private fun act(block: suspend () -> Unit) = viewModelScope.launch(guard) {
        ui.value = ui.value.copy(busy = true, message = null)
        try { block() } catch (e: AppError) { ui.value = ui.value.copy(message = e.message) }
        ui.value = ui.value.copy(busy = false)
    }

    private fun persistFlags() { session.courierHideEarnings = ui.value.earningsHidden; session.courierHideCollect = ui.value.collectHidden }

    fun startShift() = act { courierCall { api.startShift() }; session.courierShiftOn = true; CourierLocationService.start(ctx); registrar.ensureRegistered(); load() }
    fun endShift() = act { courierCall { api.endShift() }; session.courierShiftOn = false; alerts.clear(); CourierLocationService.stop(ctx); load() }
    /** Qabul: muvaffaqiyatda [onOk] (Buyurtmalar sahifasiga o'tadi); xato — taklif oynasining o'zida ko'rsatiladi. */
    fun accept(id: String, onOk: () -> Unit) = viewModelScope.launch(guard) {
        if (ui.value.busy) return@launch
        ui.value = ui.value.copy(busy = true, offerError = null)
        try {
            weakNet { courierCall { api.accept(id) } }          // server takrorni xavfsiz qabul qiladi (o'sha kuryer — xato emas)
            alerts.remove(id); routeAt = 0
            ui.value = ui.value.copy(busy = false, offers = ui.value.offers.filter { it.id != id })
            onOk(); load()
        } catch (e: AppError) {
            ui.value = ui.value.copy(busy = false, offerError = id to (e.message ?: "Buyurtmani olib bo'lmadi"))
            load()                                                     // boshqa kuryer olgan bo'lsa — navbatdan o'zi chiqadi
        }
    }
    /** «Rad etish»: shu telefonda boshqa jiringlamaydi. */
    fun reject(id: String) { alerts.dismiss(id); ui.value = ui.value.copy(offerError = null) }
    /** «Taomni oldim» (aynan shu buyurtma) — mijoz ma'lumoti ochiladi; keyingi qadam «Topshirdim». */
    fun pickup(orderId: String) = act { weakNet { courierCall { api.pickup(CStepReq(orderId)) } }; routeAt = 0; ui.value = ui.value.copy(message = "Taom olindi ✓ — mijoz ma'lumoti ochildi"); load() }
    fun deliver(orderId: String) = act { courierCall { api.deliver(CStepReq(orderId)) }; routeAt = 0; ui.value = ui.value.copy(message = "Buyurtma topshirildi ✓"); load(); loadStats() }
    /** «Buyurtmadan voz kechish» — taom olinmagan bo'lsa; buyurtma boshqa kuryerga o'tadi. */
    fun release(orderId: String) = act { courierCall { api.release(CStepReq(orderId)) }; routeAt = 0; ui.value = ui.value.copy(message = "Buyurtma qutiga qaytarildi"); load() }
    fun loadHistory() = viewModelScope.launch(guard) { runCatching { courierCall { api.history(50) } }.onSuccess { ui.value = ui.value.copy(history = it) } }
    fun loadDays() = viewModelScope.launch(guard) { runCatching { courierCall { api.days(30) } }.onSuccess { ui.value = ui.value.copy(days = it.days.take(14), periods = it.periods) } }
    fun loadStats() = viewModelScope.launch(guard) { runCatching { courierCall { api.stats() } }.onSuccess { loadDays(); ui.value = ui.value.copy(stats = it, earningsHidden = it.earningsHidden, collectHidden = it.collectHidden); persistFlags() } }
    fun clearMessage() { ui.value = ui.value.copy(message = null) }

    val savedPassword: String get() = session.courierSavedPassword

    fun login(login: String, password: String, onDone: (String?) -> Unit) = viewModelScope.launch(guard) {
        if (login.isBlank() || password.isBlank()) { onDone("Login va parolni kiriting"); return@launch }
        try {
            val r = courierCall { api.login(CLoginReq(login.trim(), password)) }
            session.saveCourier(CourierSession(r.token, r.courier.name.ifBlank { "Kuryer" }, r.courier.login.ifBlank { login.trim() }))
            session.saveCourierPassword(password)       // telefon eslab qoladi (shifrlangan xotira); qo'lda «Chiqish» — o'chadi
            registrar.ensureRegistered()
            loadMe()
            onDone(null)
        } catch (e: AppError) { onDone(e.message) }
    }

    fun testPush() = act { val r = courierCall { api.testPush() }; ui.value = ui.value.copy(message = if (r.sent > 0) "Test yuborildi: bildirishnoma kelishi kerak" else "Telefon serverda ro'yxatda emas — ilovani qayta oching") }

    /** Chiqish: smena yopiq bo'lishi shart (UI buni tekshiradi). Push tokeni serverdan o'chiriladi (JWT hali bor paytda). */
    fun logout() = viewModelScope.launch(guard) {
        registrar.unregister()
        CourierLocationService.stop(ctx)
        alerts.clear()
        session.expireCourier()
        session.setRole(null)                                   // after logout the first screen is the Restoran / Kuryer choice
        ui.value = CourierUi()
    }

    /** Rolni almashtirish (Restoran ↔ Kuryer): tanlash ekraniga qaytadi; sessiyalar saqlanadi. */
    fun switchSide() = session.setRole(null)
}
