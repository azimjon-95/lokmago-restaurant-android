package uz.lokmago.restaurant.ui.reservations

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uz.lokmago.restaurant.R
import uz.lokmago.restaurant.data.remote.dto.ReservationDto
import uz.lokmago.restaurant.ui.components.LgIcon
import uz.lokmago.restaurant.ui.theme.Lg

/**
 * YANGI STOL BRONI oynasi: buyurtma signalidan ajralib tursin deb binafsha. Mijoz ma'lumoti to'liq (telefon — bosib qo'ng'iroq).
 * «Keyinroq» — ovoz o'chadi, bron kutaveradi; bir necha daqiqadan keyin signal ham, shu oyna ham yana chiqadi.
 */
@Composable
fun ReservationAlertScreen(items: List<ReservationDto>, busy: Boolean, error: String?, onAccept: (String) -> Unit, onReject: (String, String?) -> Unit, onLater: () -> Unit) {
    val head = items.firstOrNull() ?: return
    var rejecting by remember(head.id) { mutableStateOf(false) }
    if (rejecting) RejectDialog(head, onDismiss = { rejecting = false }, onConfirm = { reason -> rejecting = false; onReject(head.id, reason) })

    Column(
        Modifier.fillMaxSize().background(Lg.Bg).statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(24.dp))
            Box(Modifier.size(92.dp).clip(CircleShape).background(Lg.Purple.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) { LgIcon(R.drawable.ic_calendar, Lg.Purple, 48.dp) }
            Spacer(Modifier.height(16.dp))
            Text("YANGI STOL BRONI", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Lg.Purple).padding(horizontal = 18.dp, vertical = 8.dp))
            if (items.size > 1) Text("Yana ${items.size - 1} ta bron javob kutmoqda", color = Lg.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(20.dp))
            error?.let { Text(it, color = Lg.Red, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 12.dp)) }
            ReservationCard(head, busy = busy, anyBusy = busy, onAccept = { onAccept(head.id) }, onReject = { rejecting = true })
        }
        Text("Keyinroq — ovozni o'chirish", color = Lg.TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = !busy, onClick = onLater).padding(horizontal = 20.dp, vertical = 14.dp))
    }
}
