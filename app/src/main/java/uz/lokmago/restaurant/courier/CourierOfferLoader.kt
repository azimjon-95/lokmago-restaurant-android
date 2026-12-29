package uz.lokmago.restaurant.courier

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Takliflar ro'yxatini serverdan o'qib navbatga beradi. Smena xizmati ham, qo'ng'iroq oynasi ham SHU orqali: avval oyna ochilishi bilan
 * xizmat «ilova ko'rinib turibdi» deb so'rashni to'xtatar, oynaning o'zi esa so'ramasdi — manzil o'rnida push matni qolib ketardi.
 */
@Singleton
class CourierOfferLoader @Inject constructor(private val api: CourierApi, private val alerts: CourierOfferAlerts) {
    private val gate = Mutex()

    /** Xatoni chaqiruvchiga otadi (AppError). */
    suspend fun refresh() = gate.withLock {
        // Oynada hali ma'lumotsiz taklif turibdi — bitta so'rov bilan darhol to'ldiramiz (zaif internetda har so'rov qimmat)
        if (alerts.offers.value.any { it.isStub }) { alerts.sync(courierCall { api.offers() }); return@withLock }
        val board = try { courierCall { api.activeAll() } } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: uz.lokmago.restaurant.data.repo.AppError.Unauthorized) { throw e } catch (_: Exception) { null }
        val room = board == null || board.orders.size < board.maxActive
        alerts.sync(if (room) courierCall { api.offers() } else emptyList())
    }
}
