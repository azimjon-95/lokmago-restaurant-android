package uz.lokmago.restaurant.update

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import uz.lokmago.restaurant.BuildConfig
import uz.lokmago.restaurant.courier.CourierApi
import uz.lokmago.restaurant.courier.courierCall
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.remote.LokmaApi
import uz.lokmago.restaurant.data.remote.dto.AppUpdateInfo
import uz.lokmago.restaurant.data.repo.apiCall
import uz.lokmago.restaurant.domain.AppUpdateRules

/**
 * Admin panel «Ilova versiyalari»da e'lon qilingan yangi versiya (Google Play): ilova ochilganda/qaytganda tekshiriladi, o'rnatilgan build'dan
 * yangi bo'lsa oyna chiqadi («Nimalar yangi» + Play havolasi). Internet yo'q bo'lsa — jim, oldingi holat qoladi.
 */
@Singleton
class AppUpdateRepository @Inject constructor(private val api: LokmaApi, private val courierApi: CourierApi, private val session: SessionStore) {
    private val _notice = MutableStateFlow<AppUpdateInfo?>(null)
    val notice: StateFlow<AppUpdateInfo?> = _notice.asStateFlow()

    suspend fun refresh() {
        val info: AppUpdateInfo? = try {
            when {
                session.token != null -> apiCall { api.appUpdate() }.current
                session.courierToken != null -> courierCall { courierApi.appUpdate() }.current
                else -> null
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e }
        catch (_: Exception) { return }
        _notice.value = info?.takeIf { AppUpdateRules.shouldShow(BuildConfig.VERSION_CODE.toLong(), it.versionCode, it.mandatory, it.playUrl.isNotBlank(), session.dismissedUpdate) }
    }

    /** «Keyinroq»: shu versiya haqida qayta so'ramaydi (majburiy bo'lsa tugma ko'rsatilmaydi). */
    fun dismiss() {
        val n = _notice.value ?: return
        if (n.mandatory) return
        session.dismissedUpdate = n.versionCode
        _notice.value = null
    }
}
