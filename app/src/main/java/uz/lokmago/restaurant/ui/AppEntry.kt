package uz.lokmago.restaurant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.data.local.SessionStore
import uz.lokmago.restaurant.ui.components.LgIcon
import uz.lokmago.restaurant.ui.courier.CourierLoginScreen
import uz.lokmago.restaurant.ui.courier.CourierRoot
import uz.lokmago.restaurant.ui.theme.Lg

@HiltViewModel
class RoleViewModel @Inject constructor(private val session: SessionStore, private val updates: uz.lokmago.restaurant.update.AppUpdateRepository) : ViewModel() {
    val updateNotice = updates.notice
    fun dismissUpdate() = updates.dismiss()
    val role = session.role
    val courier = session.courier
    val lastCourierLogin: String get() = session.lastCourierLogin
    fun pick(role: String?) = session.setRole(role)

    // Phones that were already signed in as a restaurant skip the chooser (update must not log anyone out of their screen)
    init { if (session.role.value == null && session.session.value != null) session.setRole("restaurant") }
}

/**
 * BITTA ilova, IKKI tomon: birinchi ochilganda «Restoran boshqaruvi» yoki «Kuryer» tanlanadi — tanlangani bilan login/parol so'raladi va
 * o'sha bo'limga kiriladi (alohida akkauntlar, alohida tokenlar, alohida ekranlar). Tanlov eslab qolinadi; login ekranidan o'zgartirish mumkin.
 */
@Composable
fun AppEntry(restaurantContent: @Composable (onSwitchSide: () -> Unit) -> Unit, vm: RoleViewModel = hiltViewModel()) {
    val role by vm.role.collectAsStateWithLifecycle()
    val courier by vm.courier.collectAsStateWithLifecycle()
    val updateNotice by vm.updateNotice.collectAsStateWithLifecycle()
    // ADAPTIVE: on phones this changes nothing; on tablets / unfolded foldables / landscape the app is a centred column (max 640 dp), not a stretched one
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF000812)), contentAlignment = Alignment.TopCenter) {
    Box(Modifier.fillMaxHeight().widthIn(max = 640.dp).fillMaxWidth()) {
    when (role) {
        null -> RoleChooserScreen(onPick = vm::pick)
        "courier" -> if (courier == null) CourierLoginScreen(vm.lastCourierLogin, onSwitchSide = { vm.pick(null) }) else CourierRoot()
        else -> restaurantContent { vm.pick(null) }
    }
    updateNotice?.let { UpdateDialog(it, onLater = vm::dismissUpdate) }
    }
    }
}

@Composable
fun RoleChooserScreen(onPick: (String) -> Unit) {
    Column(Modifier.fillMaxSize().background(Lg.Bg).statusBarsPadding().navigationBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.logo_lgo), "LGO Business", Modifier.size(110.dp).clip(RoundedCornerShape(26.dp)))
        Spacer(Modifier.height(14.dp))
        Text("LGO Business", color = Lg.Text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("Qaysi tomon bilan ishlaysiz?", color = Lg.Muted, fontSize = 14.sp)
        Spacer(Modifier.height(32.dp))
        RoleCard(R.drawable.ic_store, "Restoran boshqaruvi", "Buyurtmalar, menyu, stop list, hisobot", Lg.Green) { onPick("restaurant") }
        Spacer(Modifier.height(14.dp))
        RoleCard(R.drawable.ic_delivery, "Kuryer", "Smena, yetkazish takliflari, tarix", Lg.Orange) { onPick("courier") }
    }
}

@Composable
private fun RoleCard(icon: Int, title: String, hint: String, accent: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Lg.Card).border(1.5.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(22.dp)).clickable(onClick = onClick).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { LgIcon(icon, accent, 30.dp) }
        Column(Modifier.weight(1f)) {
            Text(title, color = Lg.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(hint, color = Lg.Muted, fontSize = 13.sp)
        }
        LgIcon(R.drawable.ic_chevron_right, Lg.Muted, 22.dp)
    }
}

/** «Yangi versiya»: nimalar yangi + Google Play'ga o'tish. Majburiy bo'lsa «Keyinroq» yo'q va oyna yopilmaydi. */
@Composable
fun UpdateDialog(info: uz.lokmago.restaurant.data.remote.dto.AppUpdateInfo, onLater: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val url = uz.lokmago.restaurant.push.PushPayload.safePlayUrl(info.playUrl)
    val apk = uz.lokmago.restaurant.push.PushPayload.safeApkUrl(info.apkUrl)
    val later: (@Composable () -> Unit)? = if (info.mandatory) null else {
        { androidx.compose.material3.TextButton(onClick = onLater) { Text("Keyinroq", color = Lg.Muted) } }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (!info.mandatory) onLater() },
        containerColor = Lg.Card,
        title = { Text(if (info.mandatory) "Ilovani yangilash shart" else "Yangi versiya ${info.versionName}", color = Lg.Text, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (info.mandatory) Text("Davom etish uchun versiya ${info.versionName} ga yangilang.", color = Lg.Orange, fontSize = 14.sp)
                if (info.notes.isNotEmpty()) {
                    Text("Nimalar yangi:", color = Lg.Muted, fontSize = 13.sp)
                    info.notes.forEach { Text("• $it", color = Lg.Text, fontSize = 14.sp) }
                } else Text("Yangi imkoniyatlar va tuzatishlar.", color = Lg.Text, fontSize = 14.sp)
                if (apk != null) {
                    androidx.compose.material3.TextButton(onClick = { runCatching { ctx.startActivity(uz.lokmago.restaurant.update.AppUpdateNotifier.playIntent(apk)) } }) {
                        Text("APK yuklab olish (Google Play'siz)", color = Lg.Muted, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { if (url != null) runCatching { ctx.startActivity(uz.lokmago.restaurant.update.AppUpdateNotifier.playIntent(url)) } }) {
                Text(if (url != null) "Google Play" else "Yangilash", color = Lg.GreenText, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = later,
        properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = !info.mandatory, dismissOnClickOutside = !info.mandatory),
    )
}
