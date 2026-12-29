package uz.lokmago.restaurant.courier

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import uz.lokmago.restaurant.data.local.SessionStore

/**
 * Kuryerga kelgan YANGI TAKLIFLAR NAVBATI (push + so'rov). Bir vaqtda bir nechta kelsa — ketma-ket ko'rsatiladi (birinchisi oynada, qolgani «yana N ta»).
 * Navbat bo'sh emas ekan [OfferRinger] jiringlaydi. Qabul / rad etish / boshqa kuryer olishi — navbatdan chiqaradi.
 */
@Singleton
class CourierOfferAlerts @Inject constructor(private val session: SessionStore, private val ringer: OfferRinger) {
    private val lock = Any()
    private val dismissed = mutableSetOf<String>()
    private val _offers = MutableStateFlow<List<COfferDto>>(emptyList())
    val offers: StateFlow<List<COfferDto>> = _offers.asStateFlow()

    private fun set(list: List<COfferDto>) { _offers.value = list; ringer.update(list) }

    /** Push keldi (ma'lumot hali yuklanmagan): vaqtincha qator — serverdan to'liq ma'lumot kelgach almashadi. */
    fun onPush(id: String, title: String, body: String) {
        if (session.courierToken == null) return
        synchronized(lock) { set(OfferQueueLogic.withStub(_offers.value, id, title, body, dismissed, SystemClock.elapsedRealtime())) }
    }

    /** Server ro'yxati — haqiqat manbai (har ~5 s). */
    fun sync(server: List<COfferDto>) {
        synchronized(lock) {
            dismissed.retainAll(OfferQueueLogic.pruneDismissed(dismissed, server))
            val next = OfferQueueLogic.merge(server, dismissed, _offers.value, SystemClock.elapsedRealtime())
            if (next != _offers.value) set(next)
        }
    }

    fun onClosed(id: String) = remove(id)
    fun remove(id: String) { synchronized(lock) { set(_offers.value.filter { it.id != id }) } }
    /** «Rad etish»: shu telefonda boshqa jiringlamaydi (boshqa kuryerlarga ta'sir qilmaydi). */
    fun dismiss(id: String) { synchronized(lock) { dismissed += id; set(_offers.value.filter { it.id != id }) } }
    fun isDismissed(id: String) = synchronized(lock) { id in dismissed }
    fun clear() { synchronized(lock) { dismissed.clear(); set(emptyList()) } }
}
