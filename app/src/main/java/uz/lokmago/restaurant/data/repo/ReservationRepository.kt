package uz.lokmago.restaurant.data.repo

import javax.inject.Inject
import javax.inject.Singleton
import uz.lokmago.restaurant.data.remote.LokmaApi
import uz.lokmago.restaurant.data.remote.dto.ReservationDto
import uz.lokmago.restaurant.data.remote.dto.ReservationStatusReq

/** Stol bronlari. Holat o'zgarishi faqat server tasdiqlagach ko'rinadi (xuddi buyurtmalardagidek). */
@Singleton
class ReservationRepository @Inject constructor(private val api: LokmaApi) {
    suspend fun list(): List<ReservationDto> = apiCall { api.reservations() }

    suspend fun accept(id: String) { weakNet { apiCall { api.reservationStatus(id, ReservationStatusReq("confirmed")) } } }
    suspend fun reject(id: String, reason: String? = null) { weakNet { apiCall { api.reservationStatus(id, ReservationStatusReq("rejected", reason?.trim()?.take(200)?.ifEmpty { null })) } } }

    suspend fun promos(): List<uz.lokmago.restaurant.data.remote.dto.PromoDto> = apiCall { api.promos() }

    /** Ertalabki eslatma: «Hammasi bor». */
    suspend fun morningAllOk() { apiCall { api.morningAllOk() } }
}
