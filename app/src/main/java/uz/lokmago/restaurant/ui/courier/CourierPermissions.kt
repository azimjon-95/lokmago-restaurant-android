package uz.lokmago.restaurant.ui.courier

import android.Manifest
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

/**
 * KURYER RUXSATLARI — iloji boricha KAM: 3 qadam, BIR MARTA.
 *  1) bitta tizim oynasi: bildirishnoma + joylashuv («Taxminiy» ham yetadi);
 *  2) «Boshqa ilovalar ustida» — buyurtma qo'ng'iroq kabi oyna bo'lib chiqishi uchun (Android buni faqat sozlamalarda beradi);
 *  3) «Batareya cheklovisiz» — bitta «Ruxsat berish» oynasi.
 * «Doim joylashuv» SO'RALMAYDI (kerak emas: smena xizmati ilova ochiq paytda boshlanadi; telefon qayta yonganda ham joylashuvsiz ishlab turadi).
 * Har qadam bir marta; berilmasa ham oyna yopiladi va boshqa o'zi chiqmaydi (oldin bitta berilmagan ruxsat tufayli har safar qayta chiqardi).
 */
object CourierPerms {
    enum class Id { BASIC, OVERLAY, BATTERY }
    data class Item(val id: Id, val title: String, val hint: String, val ok: Boolean)

    private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    fun notificationsOk(ctx: Context) = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    fun locationOk(ctx: Context) = granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION) || granted(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun check(ctx: Context): List<Item> = listOf(
        Item(Id.BASIC, "Bildirishnoma va joylashuv", "Buyurtma xabari kelishi va sizga yaqin buyurtmalar uchun", notificationsOk(ctx) && locationOk(ctx)),
        Item(Id.OVERLAY, "Boshqa ilovalar ustida ko'rsatish", "Buyurtma telefon qo'ng'irog'iga o'xshab oyna bo'lib chiqadi — telefon qulflangan bo'lsa ham", Settings.canDrawOverlays(ctx)),
        Item(Id.BATTERY, "Batareya cheklovisiz", "Telefon uxlaganda ilova o'chib qolmasin", ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)),
    )

    fun missing(ctx: Context): Int = check(ctx).count { !it.ok }

    fun basicPermissions(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()
}

@Composable
fun CourierPermissionGate(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf(CourierPerms.check(ctx)) }
    val asked = remember { mutableStateListOf<CourierPerms.Id>() }            // shu ochilishda so'ralganlar — har biri BIR MARTA
    var started by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    fun refresh() { items = CourierPerms.check(ctx); step += 1 }

    val runtime = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { items = CourierPerms.check(ctx) }

    fun appSettings() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    fun open(i: Intent) { try { settings.launch(i) } catch (_: Exception) { runCatching { settings.launch(appSettings()) } } }
    fun request(id: CourierPerms.Id, again: Boolean) {
        val pkg = Uri.parse("package:${ctx.packageName}")
        when (id) {
            // ikkinchi marta: tizim oynasi endi chiqmasligi mumkin («boshqa so'ramaslik») — ilova sozlamalari ochiladi
            CourierPerms.Id.BASIC -> if (again) open(appSettings()) else runtime.launch(CourierPerms.basicPermissions())
            CourierPerms.Id.OVERLAY -> open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg))
            CourierPerms.Id.BATTERY -> open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
        }
    }

    // «Ruxsat berish» bosilgach: yetishmaganlar ketma-ket, har biri bir marta; oxirida oyna o'zi yopiladi (berilmagan bo'lsa ham)
    LaunchedEffect(step, started) {
        if (!started) return@LaunchedEffect
        val next = items.firstOrNull { !it.ok && it.id !in asked }
        if (next != null) { asked += next.id; request(next.id, again = false) } else onClose()
    }

    Column(Modifier.fillMaxSize().background(Cr.Surface).statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text("Bir marta sozlaymiz", color = Cr.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(6.dp))
            Text("Buyurtma telefon qulflangan yoki ilova yopiq bo'lsa ham baland ovoz bilan kelishi uchun. Pastdagi tugmani bosing va chiqqan oynalarda «Ruxsat berish» ni tanlang.", color = Cr.Muted, fontSize = 14.sp)
            Spacer(Modifier.height(18.dp))
            items.forEach { it0 ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).clickable(enabled = !it0.ok) { request(it0.id, again = it0.id in asked) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(if (it0.ok) Cr.Green else Cr.OrangeSoft), contentAlignment = Alignment.Center) {
                        Text(if (it0.ok) "✓" else "!", color = if (it0.ok) Color.White else Cr.Orange, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(it0.title, color = Cr.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(it0.hint, color = Cr.Muted, fontSize = 12.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (items.all { it.ok }) CrButton("Tayyor", onClick = onClose)
        else {
            CrButton("Ruxsat berish") { asked.clear(); started = true; step += 1 }
            Text("Keyinroq", color = Cr.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally).clickable(onClick = onClose).padding(14.dp))
        }
    }
}
