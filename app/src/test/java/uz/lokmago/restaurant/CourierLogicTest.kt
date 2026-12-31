package uz.lokmago.restaurant

import org.junit.Assert.*
import org.junit.Test
import uz.lokmago.restaurant.courier.CActiveDto
import uz.lokmago.restaurant.courier.CLoc
import uz.lokmago.restaurant.courier.COfferDto
import uz.lokmago.restaurant.courier.OfferQueueLogic
import uz.lokmago.restaurant.ui.courier.*

/** Kuryer ekrani mantig'i: bosqich banneri, telefon/Telegram, xarita proyeksiyasi va plitkalar. */
class CourierLogicTest {
    private fun order(status: String = "", pickedUp: Boolean = false, stage: String = "") = CActiveDto(id = "1", status = status, pickedUp = pickedUp, stage = stage)

    @Test fun `banner stages follow the restaurant status`() {
        assertEquals(CStage.COOKING, stageOf(order("accepted")))
        assertEquals(CStage.COOKING, stageOf(order("preparing")))
        assertEquals(CStage.READY, stageOf(order("ready")))
        assertEquals(CStage.TO_CUSTOMER, stageOf(order("delivering", pickedUp = true)))
        assertEquals(CStage.TO_CUSTOMER, stageOf(order(stage = "to_customer")))
        assertEquals(CStage.COOKING, stageOf(order()))          // eski server status yubormaydi
    }

    @Test fun `picked up wins over a stale ready status`() {
        assertEquals(CStage.TO_CUSTOMER, stageOf(order("ready", pickedUp = true)))
    }

    @Test fun `banner texts`() {
        assertEquals("Taom tayyorlanmoqda", stageTitle(CStage.COOKING, 5))
        assertTrue(stageTitle(CStage.READY, null).contains("tez taomni olib keling"))
        assertEquals("Mijozga yetkazing · ~7 daq", stageTitle(CStage.TO_CUSTOMER, 7))
        assertEquals("Mijozga yetkazing", stageTitle(CStage.TO_CUSTOMER, null))
        assertEquals("Mijozga yetkazing", stageTitle(CStage.TO_CUSTOMER, 0))
    }

    @Test fun `window label is short`() {
        assertEquals("#12 · Oqtepa", windowLabel(CActiveDto(id = "1", orderCode = "12", restaurantName = "Oqtepa")))
        assertEquals("#7 · Juda uzun resto…", windowLabel(CActiveDto(id = "1", orderCode = "7", restaurantName = "Juda uzun restoran nomi bor")))
        assertEquals("Buyurtma", windowLabel(CActiveDto(id = "1")))
    }

    @Test fun `phone numbers are normalised for Telegram`() {
        assertEquals("998901234567", phoneDigits("+998 90 123-45-67"))
        assertEquals("998901234567", phoneDigits("90 123 45 67"))
        assertEquals("998901234567", phoneDigits("0901234567"))
        assertEquals("", phoneDigits("  "))
        assertEquals(listOf("tg://resolve?phone=998901234567", "https://t.me/+998901234567"), telegramLinks("+998901234567"))
        assertTrue(telegramLinks("").isEmpty())
    }

    @Test fun `full address joins label and note`() {
        assertEquals("Chust, Navoiy 5\n2-podyezd, 4-qavat", fullAddress(CActiveDto(id = "1", addressLabel = "Chust, Navoiy 5", addressNote = " 2-podyezd, 4-qavat ")))
        assertEquals("Chust", fullAddress(CActiveDto(id = "1", addressLabel = "Chust")))
        assertEquals("", fullAddress(CActiveDto(id = "1")))
    }

    @Test fun `mercator world coordinates`() {
        assertTrue(Math.abs(worldX(0.0) - 0.5) < 1e-9)
        assertTrue(Math.abs(worldY(0.0) - 0.5) < 1e-9)
        assertTrue(worldY(41.0) < 0.5)                       // shimol — yuqorida
        assertTrue(worldX(71.0) > 0.5)                       // sharq — o'ngda
    }

    @Test fun `no points means no map`() {
        assertNull(fitView(emptyList(), 300.0, 200.0))
        assertNull(fitView(listOf(CLoc(41.0, 71.0)), 0.0, 200.0))
    }

    @Test fun `single point uses street zoom and is centred`() {
        val p = CLoc(41.0, 71.2)
        val v = fitView(listOf(p), 300.0, 200.0)!!
        assertEquals(16, v.z)
        assertTrue(Math.abs(v.xDp(p.lng) - 150.0) < 0.01)
        assertTrue(Math.abs(v.yDp(p.lat) - 100.0) < 0.01)
    }

    @Test fun `all points fit inside the view with padding`() {
        val pts = listOf(CLoc(41.00, 71.20), CLoc(41.02, 71.26), CLoc(41.01, 71.22))
        val v = fitView(pts, 360.0, 260.0, padDp = 36.0)!!
        pts.forEach { p ->
            assertTrue("x ${v.xDp(p.lng)}", v.xDp(p.lng) >= 35.9 && v.xDp(p.lng) <= 360.0 - 35.9)
            assertTrue("y ${v.yDp(p.lat)}", v.yDp(p.lat) >= 35.9 && v.yDp(p.lat) <= 260.0 - 35.9)
        }
        // bir pog'ona kattaroq masshtab sig'maydi
        val finer = MapView(v.z + 1, 0.0, 0.0, 360.0, 260.0)
        val spanX = pts.maxOf { worldX(it.lng) } - pts.minOf { worldX(it.lng) }
        val spanY = pts.maxOf { worldY(it.lat) } - pts.minOf { worldY(it.lat) }
        assertTrue(spanX * finer.worldDp > 360.0 - 72.0 || spanY * finer.worldDp > 260.0 - 72.0)
    }

    @Test fun `tiles cover the whole view`() {
        val v = fitView(listOf(CLoc(41.0, 71.2), CLoc(41.01, 71.23)), 360.0, 260.0)!!
        val tiles = tilesFor(v)
        assertTrue(tiles.isNotEmpty())
        assertTrue(tiles.minOf { it.leftDp } <= 0.0 && tiles.maxOf { it.leftDp } + TILE_DP >= 360.0)
        assertTrue(tiles.minOf { it.topDp } <= 0.0 && tiles.maxOf { it.topDp } + TILE_DP >= 260.0)
        val n = 1 shl v.z
        assertTrue(tiles.all { it.x in 0 until n && it.y in 0 until n })
        assertEquals(tiles.size, tiles.map { it.x to it.y }.toSet().size)
    }

    @Test fun `tile x wraps around the date line and y never leaves the world`() {
        val v = MapView(2, -10.0, -10.0, 100.0, 100.0)   // dunyoning chap-yuqori chetida
        val tiles = tilesFor(v)
        assertTrue(tiles.all { it.y in 0..3 })
        assertTrue(tiles.all { it.x in 0..3 })
        assertTrue(tiles.any { it.x == 3 })               // x = -1 → 3 (aylanadi)
    }

    @Test fun `tile url`() {
        assertEquals("https://tile.openstreetmap.org/16/45000/24000.png", tileUrl(16, 45000, 24000))
    }

    @Test fun `coordinates are shown with five decimals and never garbage`() {
        assertEquals("40.87000, 71.11000", coordText(40.87, 71.11))
        assertEquals("-33.86880, 151.20930", coordText(-33.8688, 151.2093))
        assertEquals("", coordText(null, 71.1)); assertEquals("", coordText(40.8, null)); assertEquals("", coordText(Double.NaN, 1.0))
    }

    @Test fun `drop point title prefers the exact address, falls back to the district`() {
        assertEquals("Pop, Navbahor 5", dropTitle(" Pop, Navbahor 5 ", "Pop tumani"))
        assertEquals("Pop tumani", dropTitle("", "Pop tumani"))
        assertEquals("—", dropTitle("  ", "—"))
    }

    @Test fun `a pushed offer is a stub until the server fills it, and a stale answer does not close it`() {
        val stub = OfferQueueLogic.withStub(emptyList(), "a", "Yangi yetkazish", "TOTLI", emptySet(), 1_000)
        assertTrue(stub[0].isStub)
        assertEquals(stub, OfferQueueLogic.merge(emptyList(), emptySet(), stub, 3_000))                       // javob push'dan oldin so'ralgan
        assertTrue(OfferQueueLogic.merge(emptyList(), emptySet(), stub, 20_000).isEmpty())                    // boshqa kuryer oldi
        val full = COfferDto(id = "a", dropAddress = "Pop, Navbahor 5", dropLat = 40.88, dropLng = 71.12)
        assertEquals(listOf(full), OfferQueueLogic.merge(listOf(full), emptySet(), stub, 2_000))              // to'liq ma'lumot stub o'rniga
        assertFalse(full.isStub); assertTrue(OfferQueueLogic.merge(emptyList(), setOf("a"), stub, 2_000).isEmpty())
    }

    @Test fun `a courier in another country does not zoom the offer map out`() {
        val rest = CLoc(41.0011, 71.6726)
        assertEquals(CLoc(40.9975, 71.6690), nearbyMe(CLoc(40.9975, 71.6690), rest)); assertNull(nearbyMe(CLoc(37.42, -122.08), rest)); assertNull(nearbyMe(null, rest))
        assertTrue(distKm(rest, CLoc(41.0011, 71.6726)) < 0.001); assertTrue(distKm(CLoc(41.0, 71.0), CLoc(42.0, 71.0)) in 110.0..112.0)
    }
}
