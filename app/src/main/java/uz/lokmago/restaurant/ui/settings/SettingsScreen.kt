package uz.lokmago.restaurant.ui.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import uz.lokmago.restaurant.BuildConfig
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.alert.AlertReadiness
import uz.lokmago.restaurant.alert.ReadinessItem
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.data.local.SettingsStore
import uz.lokmago.restaurant.ui.components.*
import uz.lokmago.restaurant.ui.theme.Dt
import uz.lokmago.restaurant.ui.theme.Lg

private val VOLUME = listOf("Past", "O'rta", "Baland")
private val REFRESH = listOf(0, 5, 10, 30)

@HiltViewModel
class SettingsViewModel @Inject constructor(private val store: SettingsStore, private val sessionStore: SessionStore, private val readiness: AlertReadiness) : ViewModel() {
    val settings = store.state
    val session = sessionStore.session
    val persistentListener = sessionStore.persistentListener
    fun persistentListener(on: Boolean) = sessionStore.setPersistentListener(on)
    val checks = MutableStateFlow(readiness.check())
    fun refreshChecks() { checks.value = readiness.check() }
    fun sound(v: Boolean) = viewModelScope.launch { store.setSound(v) }
    fun vibration(v: Boolean) = viewModelScope.launch { store.setVibration(v) }
    fun notifications(v: Boolean) = viewModelScope.launch { store.setNotifications(v) }
    fun keepAwake(v: Boolean) = viewModelScope.launch { store.setKeepAwake(v) }
    fun cycleVolume(cur: Int) = viewModelScope.launch { store.setVolume((cur + 1) % VOLUME.size) }
    fun cycleRefresh(cur: Int) = viewModelScope.launch { store.setAutoRefresh(REFRESH[(REFRESH.indexOf(cur).coerceAtLeast(0) + 1) % REFRESH.size]) }
}

@Composable
fun SettingsScreen(onLogout: () -> Unit, onOpenReport: () -> Unit = {}, onOpenReviews: () -> Unit = {}, onOpenReservations: () -> Unit = {}, vm: SettingsViewModel = hiltViewModel()) {
    val cfg by vm.settings.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val checks by vm.checks.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var showPush by remember { mutableStateOf(false) }
    val persistent by vm.persistentListener.collectAsStateWithLifecycle()
    if (showPush) PushCheckDialog(onDismiss = { showPush = false })
    // The user flips switches in system settings and comes back: re-check on every resume.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refreshChecks() }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Dt.spaceScreen), verticalArrangement = Arrangement.spacedBy(Dt.spaceGap)) {
        Text("Sozlamalar", color = Lg.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 8.dp))

        Group("Biznes") {
            Row2(R.drawable.ic_calendar, "Stol bronlari", "Qabul qilish va rad etish") { onOpenReservations() }
            Row2(R.drawable.ic_report, "Hisobot", "Savdo va grafiklar") { onOpenReport() }
            Row2(R.drawable.ic_message, "Mijozlar izohlari", "Baho va fikrlar", last = true) { onOpenReviews() }
        }

        Group("Buyurtmalar") {
            Toggle(R.drawable.ic_volume, "Buyurtma ovozi", cfg.sound, vm::sound)
            Toggle(R.drawable.ic_vibrate, "Vibratsiya", cfg.vibration, vm::vibration)
            Toggle(R.drawable.ic_bell, "Bildirishnoma", cfg.notifications, vm::notifications)
            Toggle(R.drawable.ic_clock, "Ekran o'chmasin (kassa rejimi)", cfg.keepAwake, vm::keepAwake)
            Toggle(R.drawable.ic_refresh, "Fon ulanishi (doimiy bildirishnoma)", persistent, vm::persistentListener)
            Row2(R.drawable.ic_refresh, "Avto yangilash", if (cfg.autoRefreshSec == 0) "O'chiq" else "${cfg.autoRefreshSec} soniya") { vm.cycleRefresh(cfg.autoRefreshSec) }
            Row2(R.drawable.ic_volume, "Ovozni sozlash", VOLUME[cfg.volume.coerceIn(0, 2)], last = true) { vm.cycleVolume(cfg.volume) }
        }

        // Does a new order really wake THIS phone? One row, plain words; the screen itself walks through every step.
        val missing = checks.count { !it.ok }
        Group("Buyurtma signali") {
            Row2(if (missing == 0) R.drawable.ic_check_circle else R.drawable.ic_bell_ring, "Telefonni sozlash",
                if (missing == 0) "Tayyor ✓" else "$missing ta qadam qoldi — bosing", last = true) { showPush = true }
        }

        Group("Hisob") {
            Row2(R.drawable.ic_user, "Login", session?.login.orEmpty())
            Row2(R.drawable.ic_store, "Restoran nomi", session?.restaurantName.orEmpty())
            Row(Modifier.fillMaxWidth().clickableNoRipple(onLogout).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LgIcon(R.drawable.ic_logout, Lg.Red); Text("Chiqish", color = Lg.Red, fontWeight = FontWeight.SemiBold)
            }
        }
        Group("Ilova") {
            Row2(R.drawable.ic_download, "Versiya", "v${BuildConfig.VERSION_NAME}", chevron = false)
            Row2(R.drawable.ic_help, "Yordam / Support", "")
            Row2(R.drawable.ic_shield, "Maxfiylik siyosati", "")
            Row2(R.drawable.ic_document, "Foydalanish shartlari", "", last = true)
        }
    }
}

@Composable private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = Lg.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
    SectionCard(content = content)
}

@Composable private fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(Lg.Line))

@Composable private fun Toggle(icon: Int, label: String, value: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LgIcon(icon, Lg.TextSecondary); Text(label, color = Lg.Text, modifier = Modifier.weight(1f))
        Switch(value, onChange, colors = SwitchDefaults.colors(
            checkedTrackColor = Lg.Green, checkedThumbColor = Dt.onAccent, checkedBorderColor = Lg.Green,
            uncheckedTrackColor = Lg.CardHigh, uncheckedThumbColor = Lg.Muted, uncheckedBorderColor = Lg.Line))
    }

@Composable private fun Row2(icon: Int, label: String, value: String, chevron: Boolean = true, last: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickableNoRipple(onClick) else it }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LgIcon(icon, Lg.TextSecondary); Text(label, color = Lg.Text, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) Text(value, color = Lg.Muted, fontSize = 14.sp)
        if (chevron) LgIcon(R.drawable.ic_chevron_right, Lg.Muted, 16.dp)
    }
}

