package uz.lokmago.restaurant.alert

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.remote.dto.ReservationDto
import uz.lokmago.restaurant.data.repo.AppError
import uz.lokmago.restaurant.data.repo.ReservationRepository
import uz.lokmago.restaurant.di.AppScope
import uz.lokmago.restaurant.domain.ReservationRing

/**
 * JAVOB KUTAYOTGAN STOL BRONLARI — bitta egasi. Uch manba: push, soket (`reservation:new`) va muntazam o'qish (zaif internetda push
 * yo'qolsa ham bron topiladi). Signal ~1 daqiqa chaladi, keyin jim bildirishnoma qoladi va javob berilmaguncha qayta chaladi.
 */
@Singleton
class ReservationAlerts @Inject constructor(
    private val repo: ReservationRepository,
    private val notifier: ReservationNotifier,
    private val session: SessionStore,
    @AppScope private val scope: CoroutineScope,
) {
    private data class Ring(val count: Int, val at: Long)

    private val lock = Any()
    private val rings = HashMap<String, Ring>()
    private val handled = HashSet<String>()                       // shu telefonda hal qilingan: eskirgan javob qayta jiringlatmasin
    private val _pending = MutableStateFlow<List<ReservationDto>>(emptyList())
    val pending: StateFlow<List<ReservationDto>> = _pending.asStateFlow()
    private val _ringing = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Har safar signal chalinganda — «Keyinroq» bilan yopilgan oyna yana ochiladi. */
    val ringing: SharedFlow<String> = _ringing.asSharedFlow()

    fun onPush(id: String, title: String, body: String) {
        if (session.token == null) return
        val due = synchronized(lock) { id !in handled && rings[id].let { ReservationRing.duePush(it?.count ?: 0, it?.at ?: 0L, now()) } }
        if (due) ring(id, title, body)
        scope.launch { sync() }
    }

    fun onClosed(id: String) { forget(id); scope.launch { sync() } }

    /** @return false — o'qib bo'lmadi (internet/server); hozirgi ro'yxat saqlanadi. */
    suspend fun sync(): Boolean {
        if (session.token == null) return false
        val list = try { repo.list() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { return false }
        adopt(list)
        return true
    }

    /** Server ro'yxati — haqiqat manbai: yangilari jiringlaydi, hal bo'lganlarining signali o'chadi. */
    fun adopt(list: List<ReservationDto>) {
        if (session.token == null) return
        val fresh = list.filter { it.status == "pending" && synchronized(lock) { it.id !in handled } }.sortedBy { "${it.date} ${it.time}" }
        val ids = fresh.map { it.id }.toSet()
        val gone = synchronized(lock) { (rings.keys + _pending.value.map { it.id }).filter { it !in ids }.also { g -> g.forEach { rings.remove(it) } } }
        gone.forEach { notifier.cancelReservation(it) }
        _pending.value = fresh
        fresh.forEach { r ->
            val due = synchronized(lock) { rings[r.id].let { ReservationRing.dueLocal(it?.count ?: 0, it?.at ?: 0L, now()) } }
            if (due) ring(r.id, "🍽 Yangi stol broni", "${r.name.ifBlank { "Mijoz" }} · ${r.date} ${r.time} · ${r.guests} kishi")
        }
    }

    private fun ring(id: String, title: String, body: String) {
        val mine = synchronized(lock) { Ring((rings[id]?.count ?: 0) + 1, now()).also { rings[id] = it } }
        notifier.notifyNewReservation(id, title, body)
        _ringing.tryEmit(id)
        scope.launch {
            delay(ReservationNotifier.LOUD_MS)
            if (synchronized(lock) { rings[id] == mine }) notifier.notifyWaiting(id, title, body)      // ovoz tugadi, eslatma jim qoladi
        }
    }

    /** «Keyinroq»: ovoz o'chadi, bron kutaveradi — bir necha daqiqadan keyin yana chaladi. */
    fun snooze() { _pending.value.forEach { r -> notifier.notifyWaiting(r.id, "🍽 Stol broni javob kutmoqda", "${r.name} · ${r.date} ${r.time} · ${r.guests} kishi") } }

    suspend fun accept(id: String) = act(id) { repo.accept(id) }
    suspend fun reject(id: String, reason: String? = null) = act(id) { repo.reject(id, reason) }

    /** Faqat server tasdiqlagach yopiladi: internet yo'q bo'lsa bron ro'yxatda va signal navbatida qoladi. */
    private suspend fun act(id: String, block: suspend () -> Unit) {
        try { block() } catch (e: AppError.ReservationClosed) { done(id); throw e }
        done(id)
    }

    private fun done(id: String) { synchronized(lock) { handled.add(id) }; forget(id) }

    private fun forget(id: String) {
        synchronized(lock) { rings.remove(id) }
        notifier.cancelReservation(id)
        _pending.value = _pending.value.filter { it.id != id }
    }

    /** Chiqish (logout): boshqa akkauntga eski bronlar o'tmasin. */
    fun reset() {
        val ids = synchronized(lock) { (rings.keys + _pending.value.map { it.id }).toSet().also { rings.clear(); handled.clear() } }
        ids.forEach { notifier.cancelReservation(it) }
        notifier.cancelMorning()
        _pending.value = emptyList()
    }

    private fun now() = SystemClock.elapsedRealtime()
}
