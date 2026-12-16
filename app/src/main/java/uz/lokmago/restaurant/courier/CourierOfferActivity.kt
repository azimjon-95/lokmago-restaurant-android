package uz.lokmago.restaurant.courier

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.MainActivity
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.repo.AppError
import uz.lokmago.restaurant.ui.courier.LocalShowCollect
import uz.lokmago.restaurant.ui.courier.LocalShowEarnings
import uz.lokmago.restaurant.ui.courier.OfferPanel
import uz.lokmago.restaurant.ui.theme.LokmaGoTheme

/**
 * TELEFON QO'NG'IROG'IGA O'XSHASH OYNA: yangi buyurtma kelganda telefon bloklangan bo'lsa ham, boshqa ilova ochiq bo'lsa ham ekran yonib,
 * shu oyna chiqadi. «Qabul qilish» — buyurtma darhol olinadi va kuryer ekrani ochiladi; «Rad etish» — shu telefonda boshqa jiringlamaydi.
 * Navbat bo'shasa (boshqa kuryer oldi) o'zi yopiladi. Mijoz ma'lumoti bu oynada YO'Q.
 */
@AndroidEntryPoint
class CourierOfferActivity : ComponentActivity() {
    @Inject lateinit var alerts: CourierOfferAlerts
    @Inject lateinit var api: CourierApi
    @Inject lateinit var session: SessionStore

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showing = true
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD)
        runCatching { getSystemService(KeyguardManager::class.java)?.requestDismissKeyguard(this, null) }
        setContent {
            LokmaGoTheme {
                val offers by alerts.offers.collectAsState()
                var busy by remember { mutableStateOf(false) }
                val head = offers.firstOrNull()
                LaunchedEffect(head == null) { if (head == null) finish() }          // boshqa kuryer oldi / hammasi hal bo'ldi
                if (head != null) {
                    CompositionLocalProvider(LocalShowEarnings provides !session.courierHideEarnings, LocalShowCollect provides !session.courierHideCollect) {
                        OfferPanel(head, busy, left = -1, waiting = offers.size - 1,
                            onAccept = {
                                if (!busy) { busy = true; lifecycleScope.launch { accept(head.id); busy = false } }
                            },
                            onReject = { alerts.dismiss(head.id) })
                    }
                }
            }
        }
    }

    private suspend fun accept(id: String) {
        try {
            courierCall { api.accept(id) }
            alerts.remove(id)
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish()
        } catch (e: AppError.Unauthorized) { alerts.clear(); finish() }
        catch (e: AppError) {                           // masalan: «boshqa kuryer oldi» — server o'z xabarini beradi
            Toast.makeText(this, e.message ?: "Buyurtmani olib bo'lmadi", Toast.LENGTH_LONG).show()
            if (e is AppError.Message) alerts.remove(id)
        }
    }

    override fun onDestroy() { showing = false; super.onDestroy() }

    companion object { @Volatile var showing = false }
}
