package uz.lokmago.restaurant.courier

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import uz.lokmago.restaurant.data.local.SessionStore

/**
 * Kuryerga kelgan YANGI TAKLIFLAR navbati (push va so'rov birgalikda). Navbat bo'sh emas ekan — [CourierAlertService] jiringlaydi
 * va (ruxsat bo'lsa) telefon qo'ng'irog'iga o'xshash oyna chiqaradi. Qabul / rad etish / boshqa kuryer olishi — navbatdan chiqaradi.
 */
@Singleton
class CourierOfferAlerts @Inject constructor(@ApplicationContext private val ctx: Context, private val session: SessionStore) {
    private val lock = Any()
    private val dismissed = mutableSetOf<String>()
    private val _offers = MutableStateFlow<List<COfferDto>>(emptyList())
    val offers: StateFlow<List<COfferDto>> = _offers.asStateFlow()

    /** Push keldi. @return true — signal xizmati ishga tushdi (u jiringlaydi); false — tizim ruxsat bermadi: oddiy bildirishnomaga qaytiladi. */
    fun onPush(id: String, title: String, body: String): Boolean {
        if (session.courierToken == null) return false
        synchronized(lock) { _offers.value = OfferQueueLogic.withStub(_offers.value, id, title, body, dismissed) }
        return if (_offers.value.isEmpty()) true else CourierAlertService.start(ctx)
    }

    /** Server ro'yxati (har ~5 s): navbat shunga moslanadi, yangi taklif bo'lsa xizmat ishga tushadi. */
    fun sync(server: List<COfferDto>) {
        synchronized(lock) {
            dismissed.retainAll(OfferQueueLogic.pruneDismissed(dismissed, server))
            _offers.value = OfferQueueLogic.merge(server, dismissed)
        }
        if (_offers.value.isNotEmpty() && session.courierToken != null) CourierAlertService.start(ctx)
    }

    fun onClosed(id: String) = remove(id)
    fun remove(id: String) { synchronized(lock) { _offers.value = _offers.value.filter { it.id != id } } }
    /** «Rad etish»: shu telefonda boshqa jiringlamaydi (boshqa kuryerlarga ta'sir qilmaydi). */
    fun dismiss(id: String) { synchronized(lock) { dismissed += id; _offers.value = _offers.value.filter { it.id != id } } }
    fun clear() { synchronized(lock) { dismissed.clear(); _offers.value = emptyList() } }
}
