package uz.lokmago.restaurant.ui.courier

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import uz.lokmago.restaurant.courier.CLoc

/**
 * HAQIQIY XARITA (qo'shimcha kutubxonasiz): OpenStreetMap plitkalari Coil bilan yuklanadi, ustiga yo'l chizig'i va nuqtalar
 * Canvas bilan chiziladi. Ko'rinish nuqtalarga avtomatik moslanadi (siz · to'xtash joyi · yo'l).
 *
 * [toRestaurant] — hozirgi to'xtash joyi restoranmi (aks holda mijoz). 
 * [showAll] — uchala nuqta (siz, restoran, mijoz) bir ko'rinishda: taklifda va taom olinmaguncha.
 * Plitkalar ketma-ket yuklanmasa ham ilova buzilmaydi: kul rang fon va yo'l chizig'i baribir ko'rinadi.
 */
@Composable
fun CourierMap(me: CLoc?, rest: CLoc?, cust: CLoc?, line: List<CLoc>, toRestaurant: Boolean, modifier: Modifier = Modifier, height: Dp = 170.dp, showAll: Boolean = false) {
    val ctx = LocalContext.current
    val target = if (toRestaurant) rest else cust
    BoxWithConstraints(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(16.dp)).background(Color(0xFFE9ECEF))) {
        val view = fitView((if (showAll) listOfNotNull(me, rest, cust) else listOfNotNull(me, target)) + line, maxWidth.value.toDouble(), maxHeight.value.toDouble())
        if (view == null) {
            Text("Xarita: joylashuv aniqlanmoqda…", color = Cr.Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
        } else {
            val tiles = tilesFor(view)
            tiles.forEach { t ->
                key("${view.z}/${t.x}/${t.y}/${t.leftDp.toInt()}") {
                    val req = remember(view.z, t.x, t.y) {
                        ImageRequest.Builder(ctx).data(tileUrl(view.z, t.x, t.y))
                            .addHeader("User-Agent", "LokmaGo-Courier/1.0 (+https://lokma.uz)").crossfade(true).build()
                    }
                    Box(Modifier.offset(x = t.leftDp.dp, y = t.topDp.dp).size(TILE_DP.dp)) {
                        AsyncImage(model = req, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                fun pt(p: CLoc) = Offset(view.xDp(p.lng).dp.toPx(), view.yDp(p.lat).dp.toPx())
                if (line.size >= 2) {
                    val path = Path().apply { line.forEachIndexed { i, p -> val o = pt(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                    drawPath(path, Color.White, style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(path, Cr.Orange, style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else if (me != null && target != null) {
                    // marshrut hali kelmagan: to'g'ri chiziq (uzilgan)
                    drawLine(Cr.Orange, pt(me), pt(target), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                }
                // Oldindan rejalash: restoran → mijoz (to'g'ri, uzuq chiziq — aniq ko'cha yo'li emas)
                if (showAll && rest != null && cust != null) drawLine(Cr.Red.copy(alpha = 0.7f), pt(rest), pt(cust), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 8.dp.toPx())))
                fun dot(p: CLoc?, c: Color, r: Float) { if (p == null) return; val o = pt(p); drawCircle(Color.White, r + 3.dp.toPx(), o); drawCircle(c, r, o) }
                dot(rest, Cr.Green, 9.dp.toPx())
                dot(cust, Cr.Red, 9.dp.toPx())
                dot(me, Color(0xFF2563EB), 8.dp.toPx())
            }
            Text("© OpenStreetMap", color = Cr.Muted, fontSize = 9.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color.White.copy(alpha = 0.75f)).padding(horizontal = 4.dp))
        }
        Legend(me != null, rest != null, cust != null, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun Legend(me: Boolean, rest: Boolean, cust: Boolean, modifier: Modifier) {
    androidx.compose.foundation.layout.Row(
        modifier.padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.92f)).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
    ) {
        if (me) LegendDot(Color(0xFF2563EB), "Siz")
        if (rest) LegendDot(Cr.Green, "Restoran")
        if (cust) LegendDot(Cr.Red, "Mijoz")
    }
}

@Composable
private fun LegendDot(c: Color, t: String) = androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c))
    androidx.compose.foundation.layout.Spacer(Modifier.size(4.dp))
    Text(t, color = Cr.Text, fontSize = 10.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
}
