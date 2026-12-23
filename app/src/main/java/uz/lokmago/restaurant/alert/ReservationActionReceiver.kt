package uz.lokmago.restaurant.alert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.data.repo.ReservationRepository
import uz.lokmago.restaurant.di.AppScope

/**
 * Bildirishnomadagi tugmalar (ilovani ochmasdan): bronni qabul/rad etish, ertalabki «Hammasi bor».
 * Bildirishnoma FAQAT server tasdiqlagach o'chadi; xato bo'lsa (internet yo'q) u turaveradi — xodim qayta urinishi mumkin.
 */
@AndroidEntryPoint
class ReservationActionReceiver : BroadcastReceiver() {
    @Inject lateinit var repo: ReservationRepository
    @Inject lateinit var notifier: ReservationNotifier
    @Inject @AppScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID).orEmpty()
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_ACCEPT -> if (OBJECT_ID.matches(id)) { repo.accept(id); notifier.cancelReservation(id) }
                    ACTION_REJECT -> if (OBJECT_ID.matches(id)) { repo.reject(id); notifier.cancelReservation(id) }
                    ACTION_MORNING_OK -> { repo.morningAllOk(); notifier.cancelMorning() }
                }
            } catch (_: Exception) {
                // tarmoq/server xatosi: bildirishnoma qoladi, foydalanuvchi ilovadan bajaradi
            } finally { pending.finish() }
        }
    }

    companion object {
        const val ACTION_ACCEPT = "uz.lokmago.restaurant.action.RESERVATION_ACCEPT"
        const val ACTION_REJECT = "uz.lokmago.restaurant.action.RESERVATION_REJECT"
        const val ACTION_MORNING_OK = "uz.lokmago.restaurant.action.MORNING_ALL_OK"
        const val EXTRA_ID = "reservationId"
        private val OBJECT_ID = Regex("^[0-9a-fA-F]{24}$")
    }
}
