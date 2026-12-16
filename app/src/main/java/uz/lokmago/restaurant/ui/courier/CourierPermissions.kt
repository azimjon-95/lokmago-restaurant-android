package uz.lokmago.restaurant.ui.courier

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay

/**
 * KURYER RUXSATLARI. Kirgandan keyin hammasi KETMA-KET o'zi so'raladi (har safar bitta tizim oynasi) — kuryer qidirib yurmasligi uchun.
 * Maqsad: buyurtma telefon bloklangan, ilova yopiq yoki boshqa ilova ochiq bo'lsa ham BALAND ovoz va qo'ng'iroq oynasi bilan kelsin,
 * smena telefon uxlasa ham to'xtamasin, joylashuv doim yuborilsin.
 */
object CourierPerms {
    enum class Id { NOTIFICATIONS, LOCATION, BACKGROUND_LOCATION, OVERLAY, BATTERY, FULL_SCREEN }
    data class Item(val id: Id, val title: String, val hint: String, val ok: Boolean)

    private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun check(ctx: Context): List<Item> = buildList {
        add(Item(Id.NOTIFICATIONS, "Bildirishnomalar", "Yangi buyurtma xabari kelishi uchun", NotificationManagerCompat.from(ctx).areNotificationsEnabled()))
        add(Item(Id.LOCATION, "Joylashuv", "Buyurtmalar sizga yaqinligi bo'yicha beriladi", granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)))
        if (Build.VERSION.SDK_INT >= 29) add(Item(Id.BACKGROUND_LOCATION, "Joylashuv — «Doim ruxsat berish»", "Ilova yopiq yoki telefon bloklangan bo'lsa ham smena davom etishi uchun", granted(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION)))
        add(Item(Id.OVERLAY, "Boshqa ilovalar ustida ko'rsatish", "Buyurtma telefon qo'ng'irog'iga o'xshab oyna bo'lib chiqishi uchun", Settings.canDrawOverlays(ctx)))
        add(Item(Id.BATTERY, "Batareya cheklovisiz ishlash", "Telefon uxlaganda tizim ilovani o'chirib qo'ymasligi uchun", ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)))
        if (Build.VERSION.SDK_INT >= 34) add(Item(Id.FULL_SCREEN, "Bloklangan ekranda to'liq ekran", "Telefon qulflangan paytda ekran o'zi yonishi uchun", ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()))
    }

    /** Hozir yetishmayotganlar soni (Bosh sahifadagi ogohlantirish uchun). */
    fun missing(ctx: Context): Int = check(ctx).count { !it.ok }
}

@Composable
fun CourierPermissionGate(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf(CourierPerms.check(ctx)) }
    var tick by remember { mutableIntStateOf(0) }
    val asked = remember { mutableStateListOf<CourierPerms.Id>() }
    fun refresh() { items = CourierPerms.check(ctx); tick += 1 }

    val runtime = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }

    fun appSettings() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    fun open(i: Intent) { try { settings.launch(i) } catch (e: Exception) { runCatching { settings.launch(appSettings()) } } }
    fun request(id: CourierPerms.Id) {
        val pkg = Uri.parse("package:${ctx.packageName}")
        when (id) {
            CourierPerms.Id.NOTIFICATIONS ->
                if (Build.VERSION.SDK_INT >= 33 && id !in asked) runtime.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                else open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            CourierPerms.Id.LOCATION ->
                if (id !in asked) runtime.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) else open(appSettings())
            CourierPerms.Id.BACKGROUND_LOCATION ->
                if (Build.VERSION.SDK_INT >= 29 && id !in asked) runtime.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) else open(appSettings())
            CourierPerms.Id.OVERLAY -> open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg))
            CourierPerms.Id.BATTERY -> open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
            CourierPerms.Id.FULL_SCREEN -> if (Build.VERSION.SDK_INT >= 34) open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg))
        }
        if (id !in asked) asked.add(id)
    }

    // Avtomatik: har bir yetishmayotgan ruxsat bir marta, ketma-ket so'raladi (joylashuv bo'lmasa «doim» so'ralmaydi)
    LaunchedEffect(tick) {
        val next = items.firstOrNull { !it.ok && it.id !in asked && (it.id != CourierPerms.Id.BACKGROUND_LOCATION || items.first { x -> x.id == CourierPerms.Id.LOCATION }.ok) }
        if (next != null) { delay(500); request(next.id) }
        else if (items.all { it.ok }) { delay(600); onClose() }
    }

    Column(Modifier.fillMaxSize().background(Cr.Surface).statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text("Ilovani sozlaymiz", color = Cr.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(6.dp))
            Text("Buyurtma telefon bloklangan yoki ilova yopiq bo'lsa ham baland ovoz bilan kelishi uchun hamma ruxsatni bering. Har biriga «Ruxsat berish» / «Ha» ni bosing.", color = Cr.Muted, fontSize = 14.sp)
            Spacer(Modifier.height(18.dp))
            items.forEach { it0 ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(if (it0.ok) Cr.Green else Cr.OrangeSoft), contentAlignment = Alignment.Center) {
                        Text(if (it0.ok) "✓" else "!", color = if (it0.ok) Color.White else Cr.Orange, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(it0.title, color = Cr.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(it0.hint, color = Cr.Muted, fontSize = 12.sp)
                    }
                    if (!it0.ok) Text("Berish", color = Cr.Orange, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { request(it0.id) }.padding(8.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (items.all { it.ok }) CrButton("Tayyor — davom etish", onClick = onClose)
        else {
            CrButton("Hammasiga ruxsat berish") { items.firstOrNull { !it.ok }?.let { request(it.id) } }
            Text("Keyinroq", color = Cr.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally).clickable(onClick = onClose).padding(14.dp))
        }
    }
}
