package uz.lokmago.restaurant.courier

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.MainActivity
import uz.lokmago.restaurant.alert.AlertController
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.repo.AppError
import uz.lokmago.restaurant.ui.courier.LocalShowCollect
import uz.lokmago.restaurant.ui.courier.LocalShowEarnings
import uz.lokmago.restaurant.ui.courier.OfferPanel
import uz.lokmago.restaurant.ui.theme.LokmaGoTheme

/**
 * TELEFON QO'NG'IROG'IGA O'XSHASH OYNA: telefon bloklangan bo'lsa ham, boshqa ilova ochiq bo'lsa ham ekran yonib chiqadi.
 * Bir vaqtda bir nechta buyurtma kelsa — navbat bilan (birinchisi, «yana N ta kutmoqda»). «Qabul qilish» — darhol olinadi va kuryer ekrani ochiladi;
 * xato bo'lsa (boshqa kuryer oldi va h.k.) — oynaning o'zida yoziladi va keyingisiga o'tiladi. Mijoz ma'lumoti bu oynada YO'Q.
 */
@AndroidEntryPoint
class CourierOfferActivity : ComponentActivity() {
    @Inject lateinit var alerts: CourierOfferAlerts
    @Inject lateinit var api: CourierApi
    @Inject lateinit var session: SessionStore
    @Inject lateinit var alert: AlertController

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showing = true
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        setContent {
            LokmaGoTheme {
                val offers by alerts.offers.collectAsState()
                var busy by remember { mutableStateOf(false) }
                var error by remember { mutableStateOf<String?>(null) }
                val head = offers.firstOrNull()
                LaunchedEffect(head == null) { if (head == null) finish() }          // boshqa kuryer oldi / hammasi hal bo'ldi
                LaunchedEffect(head?.id) { error = null }
                if (head != null) {
                    CompositionLocalProvider(LocalShowEarnings provides !session.courierHideEarnings, LocalShowCollect provides !session.courierHideCollect) {
                        OfferPanel(head, busy, waiting = offers.size - 1, error = error,
                            onAccept = {
                                if (!busy) { busy = true; error = null; lifecycleScope.launch { error = accept(head.id); busy = false } }
                            },
                            onReject = { alerts.dismiss(head.id) })
                    }
                }
            }
        }
    }

    /** @return xato matni yoki null (muvaffaqiyat — kuryer ekraniga o'tadi). */
    private suspend fun accept(id: String): String? = try {
        uz.lokmago.restaurant.data.repo.weakNet { courierCall { api.accept(id) } }
        alerts.remove(id)
        // telefon qulfli bo'lsa — qulfni ochishni so'raymiz, keyin kuryer ekrani
        runCatching { getSystemService(KeyguardManager::class.java)?.requestDismissKeyguard(this, null) }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish(); null
    } catch (e: AppError.Unauthorized) { alerts.clear(); finish(); null }
    catch (e: AppError) { e.message ?: "Buyurtmani olib bo'lmadi" }
    catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (e: Exception) {   // kutilmagan xato oynani (va ilovani) yiqitmaydi — sababi CrashLog'da
        uz.lokmago.restaurant.CrashLog.note(e, "CourierOfferActivity.accept")
        "Kutilmagan xato (${e.javaClass.simpleName}). Qayta urinib ko'ring"
    }   // sababi oynada yoziladi; boshqa kuryer olgan bo'lsa keyingi so'rovda navbatdan o'zi chiqadi

    override fun onStart() { super.onStart(); alert.attention.screenStarted() }
    override fun onStop() { alert.attention.screenStopped(); super.onStop() }
    override fun onDestroy() { showing = false; super.onDestroy() }

    companion object { @Volatile var showing = false }
}
