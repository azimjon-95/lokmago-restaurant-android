package uz.lokmago.restaurant.push

import org.junit.Assert.*
import org.junit.Test

/** Server (services/mobilePush.js androidMessage) → app: what each data message means, and what is rejected. */
class PushPayloadTest {
    private val id = "6716f0a1b2c3d4e5f6a7b8c9"

    @Test fun `new order push is parsed with its text`() {
        val m = PushPayload.parse(mapOf("type" to "order_new", "orderId" to id, "title" to "🔔 Yangi buyurtma", "body" to "#125 • 128 000 so'm", "sendNo" to "2"))
        assertEquals(PushMessage.NewOrder(id, "🔔 Yangi buyurtma", "#125 • 128 000 so'm", attempt = 2), m)
    }

    @Test fun `missing title and body get a default, never null`() {
        val m = PushPayload.parse(mapOf("type" to "order_new", "orderId" to id)) as PushMessage.NewOrder
        assertEquals("🔔 Yangi buyurtma", m.title); assertEquals("", m.body)
    }

    @Test fun `attempt, sound and vibration come from the server, absent means on (older server)`() {
        val m = PushPayload.parse(mapOf("type" to "order_new", "orderId" to id, "attempt" to "3", "sound" to "0", "vibration" to "0")) as PushMessage.NewOrder
        assertEquals(3, m.attempt); assertFalse(m.sound); assertFalse(m.vibration)
        val old = PushPayload.parse(mapOf("type" to "order_new", "orderId" to id, "sendNo" to "2")) as PushMessage.NewOrder
        assertEquals(2, old.attempt); assertTrue(old.sound); assertTrue(old.vibration)
        assertEquals(1, (PushPayload.parse(mapOf("type" to "order_new", "orderId" to id)) as PushMessage.NewOrder).attempt)
        assertEquals(50, (PushPayload.parse(mapOf("type" to "order_new", "orderId" to id, "attempt" to "9999")) as PushMessage.NewOrder).attempt)
    }

    @Test fun `accepted and cancelled map to OrderChanged`() {
        assertEquals(PushMessage.OrderChanged(id, cancelled = false), PushPayload.parse(mapOf("type" to "order_updated", "orderId" to id)))
        assertEquals(PushMessage.OrderChanged(id, cancelled = true), PushPayload.parse(mapOf("type" to "order_cancelled", "orderId" to id)))
    }

    @Test fun `an orderId that is not a mongo id is dropped before it can reach an API path`() {
        for (bad in listOf("../admin", "123", "6716f0a1b2c3d4e5f6a7b8c", "6716f0a1b2c3d4e5f6a7b8c9/../x", "zzzzzzzzzzzzzzzzzzzzzzzz", "", " $id", "$id\n"))
            assertEquals("orderId='$bad'", PushMessage.Ignored, PushPayload.parse(mapOf("type" to "order_new", "orderId" to bad)))
    }

    @Test fun `missing orderId, missing type, empty map and unknown type are ignored`() {
        assertEquals(PushMessage.Ignored, PushPayload.parse(mapOf("type" to "order_new")))
        assertEquals(PushMessage.Ignored, PushPayload.parse(mapOf("orderId" to id)))
        assertEquals(PushMessage.Ignored, PushPayload.parse(emptyMap()))
        assertEquals(PushMessage.Ignored, PushPayload.parse(mapOf("type" to "something_from_a_newer_server", "orderId" to id)))
    }

    @Test fun `test push needs no orderId`() {
        assertEquals(PushMessage.Test("Push ishlayapti ✓", "Ilova yopiq bo'lsa ham yangi buyurtma shunday keladi"),
            PushPayload.parse(mapOf("type" to "test", "title" to "Push ishlayapti ✓", "body" to "Ilova yopiq bo'lsa ham yangi buyurtma shunday keladi")))
        assertEquals(PushMessage.Test(null, null), PushPayload.parse(mapOf("type" to "test")))
    }

    @Test fun `texts are trimmed and length-capped so a huge push cannot flood the notification`() {
        val m = PushPayload.parse(mapOf("type" to "order_new", "orderId" to id, "title" to "  " + "T".repeat(500) + "  ", "body" to "B".repeat(2000))) as PushMessage.NewOrder
        assertEquals(120, m.title.length); assertEquals(300, m.body.length); assertFalse(m.title.startsWith(" "))
    }

    @Test fun `reminder count is clamped to 1 to 20 and defaults to 1`() {
        fun count(v: String?) = (PushPayload.parse(buildMap { put("type", "order_delivery_reminder"); put("orderId", id); if (v != null) put("reminderCount", v) }) as PushMessage.DeliveryReminder).count
        assertEquals(1, count(null)); assertEquals(1, count("abc")); assertEquals(1, count("-5")); assertEquals(3, count("3")); assertEquals(20, count("9999"))
    }

    @Test fun `courier offer and closed are parsed, validated, and carry no customer data`() {
        val m = PushPayload.parse(mapOf("type" to "courier_offer", "assignmentId" to id, "title" to "🛵 Yangi yetkazish", "body" to "Osh Markazi • 450 m • haq 12 000 so'm"))
        assertEquals(PushMessage.CourierOffer(id, "🛵 Yangi yetkazish", "Osh Markazi • 450 m • haq 12 000 so'm"), m)
        assertEquals(PushMessage.CourierOfferClosed(id), PushPayload.parse(mapOf("type" to "courier_offer_closed", "assignmentId" to id)))
        assertEquals("a bad assignmentId never reaches an API path", PushMessage.Ignored, PushPayload.parse(mapOf("type" to "courier_offer", "assignmentId" to "../x")))
        assertEquals(PushMessage.Ignored, PushPayload.parse(mapOf("type" to "courier_offer")))
        assertEquals("default title when the server sends none", "🛵 Yangi yetkazish", (PushPayload.parse(mapOf("type" to "courier_offer", "assignmentId" to id)) as PushMessage.CourierOffer).title)
    }

    @Test fun `courier ready notice is parsed and a bad order id is dropped not passed on`() {
        val m = PushPayload.parse(mapOf("type" to "courier_ready", "orderId" to id, "title" to "🍽 Taom tayyor", "body" to "№12 Osh markazi"))
        assertEquals(PushMessage.CourierNotice("courier_ready", id, "🍽 Taom tayyor", "№12 Osh markazi"), m)
        assertEquals("", (PushPayload.parse(mapOf("type" to "courier_ready", "orderId" to "../x", "title" to "t")) as PushMessage.CourierNotice).orderId)
        assertEquals("no title - nothing to show", PushMessage.Ignored, PushPayload.parse(mapOf("type" to "courier_ready", "orderId" to id)))
    }

    private val play = "https://play.google.com/store/apps/details?id=uz.lokmago.restaurant"
    @Test fun `app update push carries a safe play link`() {
        val m = PushPayload.parse(mapOf("type" to "app_update", "title" to "🆕 Yangi versiya 1.2.0", "body" to "Hisobot yangilandi", "url" to play, "versionCode" to "26122200", "mandatory" to "1"))
        assertEquals(PushMessage.AppUpdate("🆕 Yangi versiya 1.2.0", "Hisobot yangilandi", play, 26122200L, true), m)
        val soft = PushPayload.parse(mapOf("type" to "app_update", "url" to play)) as PushMessage.AppUpdate
        assertEquals(false, soft.mandatory); assertEquals(0L, soft.versionCode)
    }
    @Test fun `app update push with an unsafe link is ignored`() {
        listOf("http://play.google.com/store/apps/details?id=a.b", "https://evil.example/x", "https://play.google.com.evil.com/store/apps/details?id=a.b", "javascript:alert(1)", "", "intent://x#Intent;end")
            .forEach { assertEquals(it, PushMessage.Ignored, PushPayload.parse(mapOf("type" to "app_update", "url" to it))) }
        assertEquals(PushMessage.Ignored, PushPayload.parse(mapOf("type" to "app_update")))
        assertNotNull(PushPayload.safePlayUrl("market://details?id=uz.lokmago.restaurant"))
    }

    @Test fun apkUrlOnlyHttpsApk() {
        assertNotNull(PushPayload.safeApkUrl("https://files.example.uz/app/lgo-1.2.0.apk"))
        assertNotNull(PushPayload.safeApkUrl("https://files.example.uz/a.apk?v=2"))
        listOf("http://x.uz/a.apk", "https://x.uz/a.zip", "https://u:p@x.uz/a.apk", "https://x.uz@evil.com/a.apk", "javascript:alert(1)", "https://x.uz/a b.apk", "", null)
            .forEach { assertNull(PushPayload.safeApkUrl(it)) }
    }

    @Test fun reservationPush() {
        val m = PushPayload.parse(mapOf("type" to "reservation_new", "reservationId" to id, "title" to "🍽 Yangi stol broni", "body" to "Ali · 2026-12-25 19:30 · 6 kishi"))
        assertEquals(PushMessage.ReservationNew(id, "🍽 Yangi stol broni", "Ali · 2026-12-25 19:30 · 6 kishi"), m)
        assertEquals(PushMessage.ReservationClosed(id), PushPayload.parse(mapOf("type" to "reservation_closed", "reservationId" to id)))
        // id API yo'liga tushadi: 24-hex bo'lmasa tashlanadi
        assertEquals(PushMessage.Ignored, PushPayload.parse(mapOf("type" to "reservation_new", "reservationId" to "../x")))
        assertEquals(PushMessage.Ignored, PushPayload.parse(mapOf("type" to "reservation_closed")))
    }

    @Test fun morningCheckPush() {
        val body = "🍽 Birinchi.\n\n🛑 Ikkinchi."
        assertEquals(PushMessage.MorningCheck("🔔 Eslatma", body, false), PushPayload.parse(mapOf("type" to "morning_check", "title" to "🔔 Eslatma", "body" to body, "reminder" to "0")))
        assertTrue((PushPayload.parse(mapOf("type" to "morning_check", "body" to body, "reminder" to "1")) as PushMessage.MorningCheck).reminder)
        assertEquals(PushMessage.Ignored, PushPayload.parse(mapOf("type" to "morning_check", "body" to "  ")))
    }
}
