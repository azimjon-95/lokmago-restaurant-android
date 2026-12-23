package uz.lokmago.restaurant

import org.junit.Assert.*
import org.junit.Test
import uz.lokmago.restaurant.data.remote.SessionRules
import uz.lokmago.restaurant.domain.*

class SessionAndDeliveryTest {
    private fun end(status: Int, code: String? = null, text: String? = null, token: Boolean = true, login: Boolean = false) =
        SessionRules.endReason(status, code, text, token, login)

    @Test fun `plain 401 with token ends the session`() = assertNotNull(end(401))
    @Test fun `security layer 401s do not log the user out`() {
        listOf("CLIENT_PROOF_REQUIRED", "SIGNATURE_STALE", "SIGNATURE_INVALID").forEach { assertNull(end(401, it)) }
    }
    @Test fun `wrong password on the login call is not a session end`() = assertNull(end(401, login = true))
    @Test fun `no token means nothing to end`() = assertNull(end(401, token = false))
    @Test fun `403 ends only for blocked or deleted accounts`() {
        assertEquals("Akkaunt bloklangan. Admin bilan bog'laning", end(403, text = "Akkaunt bloklangan. Admin bilan bog'laning"))
        assertNull(end(403, text = "Ruxsat yo'q"))
    }
    @Test fun `error body is parsed with code and escapes`() {
        val (code, text) = SessionRules.parseError("""{"code":"SESSION_EXPIRED","error":"Sessiya \"tugadi\""}""")
        assertEquals("SESSION_EXPIRED", code); assertEquals("Sessiya \"tugadi\"", text)
        assertEquals(Pair(null, null), SessionRules.parseError("not json"))
    }

    private fun jwt(payload: String) = "h." + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray()) + ".s"
    @Test fun `token expiry is read from the jwt exp claim`() {
        assertEquals(1_800_000_000_000L, SessionRules.tokenExpiryMs(jwt("""{"userId":"u","exp":1800000000,"iat":1}""")))
        assertEquals(1_800_000_000_000L, SessionRules.tokenExpiryMs(jwt("""{"exp": 1800000000}""")))
    }
    @Test fun `unreadable tokens have no expiry`() {
        assertNull(SessionRules.tokenExpiryMs(null)); assertNull(SessionRules.tokenExpiryMs("abc")); assertNull(SessionRules.tokenExpiryMs("a.%%%.c"))
        assertNull(SessionRules.tokenExpiryMs(jwt("""{"userId":"u"}""")))
    }

    private fun v(status: Int, body: String?) = SessionRules.verdict(status, body)
    @Test fun `confirm call 2xx means the session is still valid`() = assertEquals(SessionRules.Verdict.VALID, v(200, "{}"))
    @Test fun `confirm call rejected by our server with json error ends the session`() {
        assertEquals(SessionRules.Verdict.INVALID, v(401, """{"error":"Sessiya yaroqsiz","code":"SESSION_INVALID"}"""))
        assertEquals(SessionRules.Verdict.INVALID, v(403, """{"error":"Akkaunt bloklangan"}"""))
    }
    @Test fun `proxy pages, rate limits, server errors and security layer never end the session`() {
        assertEquals(SessionRules.Verdict.UNKNOWN, v(401, "<html>Unauthorized</html>"))
        assertEquals(SessionRules.Verdict.UNKNOWN, v(401, null))
        assertEquals(SessionRules.Verdict.UNKNOWN, v(429, """{"error":"Ko'p so'rov"}"""))
        assertEquals(SessionRules.Verdict.UNKNOWN, v(502, null))
        assertEquals(SessionRules.Verdict.UNKNOWN, v(401, """{"error":"x","code":"SIGNATURE_STALE"}"""))
    }

    private fun o(f: Fulfillment = Fulfillment.DELIVERY, lokma: Boolean = false, self: Boolean = false, c: CourierInfo? = null) = Order(
        id = "1", number = "1", status = OrderStatus.NEW, createdAtMillis = 0, fulfillment = f, payment = Payment.CARD,
        itemsCount = 1, subtotal = 1, deliveryFee = 0, total = 1, courier = c, lokmaDelivers = lokma, selfDelivery = self)

    @Test fun `pickup order has no delivery badge`() = assertNull(o(Fulfillment.PICKUP).deliveryWhoTitle())
    @Test fun `restaurant courier is named`() {
        assertEquals("Restoran kuryeri yetkazadi", o().deliveryWhoTitle()); assertEquals(DeliveryWho.RESTAURANT, o().deliveryWho())
    }
    @Test fun `threshold case says restaurant delivers and why`() {
        assertEquals("Restoran kuryeri yetkazadi", o(self = true, lokma = true).deliveryWhoTitle())
        assertTrue(o(self = true).deliveryWhoHint()!!.contains("chegara"))
    }
    @Test fun `lokma courier is named and search state is shown`() {
        assertEquals("LokmaGo kuryeri yetkazadi", o(lokma = true).deliveryWhoTitle())
        assertTrue(o(lokma = true).deliveryWhoHint()!!.contains("qidirilmoqda"))
    }
}
