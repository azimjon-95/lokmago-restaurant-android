package uz.lokmago.restaurant.data.remote

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test
import uz.lokmago.restaurant.courier.CDeviceReq
import uz.lokmago.restaurant.courier.CMeReq
import uz.lokmago.restaurant.courier.CBoardDto
import uz.lokmago.restaurant.courier.CAcceptRes
import uz.lokmago.restaurant.courier.COfferDto
import uz.lokmago.restaurant.courier.CActiveDto
import uz.lokmago.restaurant.courier.CStepReq
import uz.lokmago.restaurant.data.remote.dto.OrderDto
import uz.lokmago.restaurant.data.remote.dto.DeviceRegisterRequest
import uz.lokmago.restaurant.data.remote.dto.ReservationDto
import uz.lokmago.restaurant.data.remote.dto.ReservationStatusReq

/**
 * Regression: the server rejected EVERY Android push registration with 400 «Token yoki platforma noto'g'ri», because kotlinx dropped
 * `platform = "android"` (a default value) from the request. These tests use the app's real [ApiJson] and real request classes.
 */
class ApiJsonTest {
    private val token = "fcmTokenXXXXXXXXXXXXXXXXXXXX:C4DXdl"

    @Test fun `restaurant push registration always sends platform`() {
        val s = ApiJson.encodeToString(DeviceRegisterRequest(token, "android", "uuid-1", "1.0.0", true))
        assertTrue(s, s.contains("\"platform\":\"android\""))
        assertTrue(s, s.contains("\"token\":\"$token\""))
    }

    @Test fun `null optional fields are not sent - the server's optional() rejects null`() {
        val s = ApiJson.encodeToString(DeviceRegisterRequest(token))
        assertTrue(s, s.contains("\"platform\":\"android\""))
        assertFalse(s, s.contains("deviceId"))
        assertFalse(s, s.contains("null"))
    }

    @Test fun `courier push registration always sends platform`() {
        val s = ApiJson.encodeToString(CDeviceReq(token, "android", "1.0.0"))
        assertTrue(s, s.contains("\"platform\":\"android\""))
    }

    @Test fun `courier clearing all districts sends an empty list, not nothing`() {
        assertEquals("{\"workDistricts\":[]}", ApiJson.encodeToString(CMeReq(emptyList())))
    }

    @Test fun `unknown fields from a newer server are ignored`() {
        val r = ApiJson.decodeFromString<CMeReq>("{\"workDistricts\":[\"chust\"],\"somethingNew\":1}")
        assertEquals(listOf("chust"), r.workDistricts)
    }

    @Test fun `courier board from the server decodes - several orders, hidden customer, live ETA`() {
        val j = """{"orders":[{"id":"o1","orderId":"o1","orderCode":"31","stage":"to_restaurant","canPickup":true,"canDeliver":false,"customerHidden":true,
            "customerPhone":"","addressLabel":"Pop","lat":null,"lng":null,"etaMin":4,"distanceM":900,"atRestaurant":false,"legToCustomerMin":7,"earningSom":27000,"extraNew":1},
            {"id":"o2","orderId":"o2","stage":"to_customer","pickedUp":true,"canDeliver":true,"customerHidden":false,"customerPhone":"+998901112233","lat":40.88,"lng":71.12,"etaMin":3}],
            "maxActive":3,"totalEarningSom":54000,"totalCollectSom":266000,"location":{"lat":40.87,"lng":71.11,"ts":1}}"""
        val b = ApiJson.decodeFromString<CBoardDto>(j)
        assertEquals(2, b.orders.size); assertEquals(3, b.maxActive); assertEquals(54000L, b.totalEarningSom)
        assertTrue(b.orders[0].customerHidden); assertEquals(4, b.orders[0].etaMin); assertNull(b.orders[0].lat)
        assertFalse(b.orders[1].customerHidden); assertEquals("+998901112233", b.orders[1].customerPhone)
    }

    @Test fun `pickup and deliver send the order id - the server picks THAT order among several`() {
        assertEquals("{\"orderId\":\"abc\"}", ApiJson.encodeToString(CStepReq("abc")))
    }

    @Test fun `courier money with fractions decodes - offers and accept no longer fail as server error`() {
        val offers = ApiJson.decodeFromString<List<COfferDto>>("""[{"id":"o1","deliveryFee":11687.5,"earningSom":11687.5,"collectAmount":133437.25,"distanceM":412.6,"itemsCount":2},{"id":"o2","deliveryFee":null}]""")
        assertEquals(11688L, offers[0].deliveryFee); assertEquals(133437L, offers[0].collectAmount); assertEquals(413, offers[0].distanceM)
        assertEquals(0L, offers[1].deliveryFee)
        val acc = ApiJson.decodeFromString<CAcceptRes>("""{"ok":true,"active":{"id":"a1","deliveryFee":9999.99,"collectAmount":120000,"etaMin":null,"legToCustomerM":1530.4}}""")
        assertEquals(10000L, acc.active?.deliveryFee); assertEquals(1530, acc.active?.legToCustomerM); assertEquals(null, acc.active?.etaMin)
        val b = ApiJson.decodeFromString<CBoardDto>("""{"orders":[],"maxActive":2,"totalEarningSom":23375.5,"totalCollectSom":0.4}""")
        assertEquals(23376L, b.totalEarningSom)
    }

    @Test fun `restaurant order with a LokmaGo courier gets a live ETA line`() {
        val o = ApiJson.decodeFromString<OrderDto>("""{"_id":"x1","status":"preparing","lokmaCourier":{"assigned":true,"name":"Ali","phone":"+998901","etaMin":6,"atRestaurant":false,"pickedUpAt":null}}""").toDomain()
        assertEquals("Ali ~6 daqiqada yetib keladi", o.courier?.label)
        val near = ApiJson.decodeFromString<OrderDto>("""{"_id":"x2","status":"ready","lokmaCourier":{"assigned":true,"name":"Ali","etaMin":0,"atRestaurant":true}}""").toDomain()
        assertEquals("Ali restoranda", near.courier?.label)
        val none = ApiJson.decodeFromString<OrderDto>("""{"_id":"x3","status":"ready","lokmaCourier":{"assigned":false}}""").toDomain()
        assertNull(none.courier)
    }

    @Test fun `self delivery order is flagged and a LokmaGo order has no deliver button for the restaurant`() {
        val self = ApiJson.decodeFromString<OrderDto>("""{"_id":"s1","status":"ready","fulfillment":"delivery","selfDelivery":true}""").toDomain()
        assertEquals(true, self.selfDelivery)
        assertEquals(false, self.lokmaDelivers)
        assertEquals("Yetkazishga berish", self.nextAction()?.label)   // restoran o'zi yetkazadi — tugma bor
        val lokma = ApiJson.decodeFromString<OrderDto>("""{"_id":"l1","status":"delivering","fulfillment":"delivery","lokmaCourier":{"assigned":true,"name":"Ali"}}""").toDomain()
        assertEquals(true, lokma.lokmaDelivers)
        assertNull(lokma.nextAction())                                 // kuryer o'zi "Topshirdim" bosadi
        val old = ApiJson.decodeFromString<OrderDto>("""{"_id":"o1","status":"ready","fulfillment":"delivery"}""").toDomain()
        assertEquals(false, old.selfDelivery)                          // eski server maydonni yubormaydi
    }

    @Test fun `courier earnings hidden flag is read and defaults to shown`() {
        assertEquals(true, ApiJson.decodeFromString<uz.lokmago.restaurant.courier.CBoardDto>("""{"orders":[],"earningsHidden":true}""").earningsHidden)
        assertEquals(false, ApiJson.decodeFromString<uz.lokmago.restaurant.courier.CBoardDto>("""{"orders":[]}""").earningsHidden)
    }

    @Test fun `cash LokmaGo order - restaurant sees cash from courier, courier sees cash for restaurant`() {
        // Restoran: kuryer taomni olganda beradi (kasr kelsa ham ro'yxat buzilmaydi)
        val r = ApiJson.decodeFromString<OrderDto>("""{"_id":"c1","status":"ready","fulfillment":"delivery","paymentMethod":"cash","lokmaCourier":{"assigned":true,"name":"Ali","cashFromCourierSom":100000.4}}""").toDomain()
        assertEquals(100000L, r.cashFromCourier)
        val card = ApiJson.decodeFromString<OrderDto>("""{"_id":"c2","status":"ready","fulfillment":"delivery","lokmaCourier":{"assigned":true,"cashFromCourierSom":null}}""").toDomain()
        assertNull(card.cashFromCourier)
        val old = ApiJson.decodeFromString<OrderDto>("""{"_id":"c3","status":"ready","fulfillment":"delivery","lokmaCourier":{"assigned":true}}""").toDomain()
        assertNull(old.cashFromCourier)                                // eski server — yozuv chiqmaydi
        // Kuryer: taklif va faol buyurtmada «Restoranga berasiz»
        val offer = ApiJson.decodeFromString<uz.lokmago.restaurant.courier.COfferDto>("""{"id":"o1","payRestaurantSom":100000,"collectAmount":120000}""")
        assertEquals(100000L, offer.payRestaurantSom)
        val active = ApiJson.decodeFromString<uz.lokmago.restaurant.courier.CActiveDto>("""{"id":"a1","pickedUp":true,"payRestaurantSom":100000.5,"restaurantPaid":true}""")
        assertEquals(100001L, active.payRestaurantSom)
        assertEquals(true, active.restaurantPaid)
        assertEquals(0L, ApiJson.decodeFromString<uz.lokmago.restaurant.courier.COfferDto>("""{"id":"o2"}""").payRestaurantSom)
        assertEquals("Restoranga berasiz: 100 000 so'm naqd (taom puli)", uz.lokmago.restaurant.ui.courier.restaurantCashLine(100000, given = false))
        assertEquals("Restoranga berildi: 100 000 so'm", uz.lokmago.restaurant.ui.courier.restaurantCashLine(100000, given = true))
        assertNull(uz.lokmago.restaurant.ui.courier.restaurantCashLine(0, given = false))
    }

    @Test fun `real accept response from the server decodes`() {
        val r = ApiJson.decodeFromString<uz.lokmago.restaurant.courier.CAcceptRes>("""{"ok":true,"active":{"id":"6b245a971c93f7354c53fb28","orderId":"6b245a971c93f7354c53fb28","kind":"pool","orderCode":"21","assignedAt":"2026-12-17T21:56:39.740Z","status":"ready","stage":"to_restaurant","pickedUp":false,"canPickup":true,"canDeliver":false,"restaurantName":"Osh markazi","restaurantAddress":"","restaurantPhone":"","restaurantLat":null,"restaurantLng":null,"customerHidden":true,"customerName":"","customerPhone":"","addressLabel":"Pop tumani","addressNote":"","lat":null,"lng":null,"items":[{"name":"Osh","quantity":2}],"itemsSummary":"2× Osh","note":"","deliveryFee":0,"earningSom":0,"freeDelivery":false,"isPaid":false,"collectAmount":133000,"paymentMethod":"cash","payRestaurantSom":103000,"restaurantPaid":false,"etaMin":null,"distanceM":null,"atRestaurant":false,"nearCustomer":false,"legToCustomerMin":null,"legToCustomerM":null,"readyAt":null,"acceptedAt":null},"earningsHidden":true}""")
        assertEquals(103000L, r.active?.payRestaurantSom)
    }

    @Test fun `reservation list from the server parses, unknown and missing fields are fine`() {
        val json = """[{"id":"6716f0a1b2c3d4e5f6a7b8c9","name":"Ali","phone":"+998901234567","date":"2026-12-25","time":"19:30","guests":6,
            "note":"","status":"pending","preOrder":[{"name":"Osh","quantity":2}],"trust":"ok","scheduledAt":"2026-12-25T14:30:00.000Z","extra":1},
            {"id":"6716f0a1b2c3d4e5f6a7b8ca","status":"confirmed"}]"""
        val list = ApiJson.decodeFromString<List<ReservationDto>>(json)
        assertEquals(2, list.size)
        assertEquals(6, list[0].guests); assertEquals("Osh", list[0].preOrder[0].name); assertEquals(2, list[0].preOrder[0].quantity)
        assertEquals("", list[1].name); assertEquals(0, list[1].guests); assertTrue(list[1].preOrder.isEmpty())
    }

    @Test fun `reservation status request omits a null reason`() {
        val s = ApiJson.encodeToString(ReservationStatusReq("rejected"))
        assertTrue(s, s.contains("\"status\":\"rejected\"")); assertFalse(s, s.contains("reason"))
        assertTrue(ApiJson.encodeToString(ReservationStatusReq("rejected", "Stol band")).contains("\"reason\":\"Stol band\""))
    }

    @Test fun `courier offer and active order carry the drop point before pickup, old servers still parse`() {
        val offer = ApiJson.decodeFromString<COfferDto>("""{"id":"a1","restaurantLat":40.87,"restaurantLng":71.11,"dropAddress":"Pop, Navbahor 5","dropLat":40.88,"dropLng":71.12}""")
        assertEquals(40.88, offer.dropLat); assertEquals("Pop, Navbahor 5", offer.dropAddress)
        val active = ApiJson.decodeFromString<CActiveDto>("""{"id":"a1","customerHidden":true,"dropAddress":"Pop, Navbahor 5","dropLat":40.88,"dropLng":71.12}""")
        assertTrue(active.customerHidden); assertEquals(71.12, active.dropLng)
        val old = ApiJson.decodeFromString<COfferDto>("""{"id":"a2"}""")
        assertNull(old.dropLat); assertEquals("", old.dropAddress)
    }

    @Test fun `LokmaGo gifts, free delivery and customer notes reach the order`() {
        val o = ApiJson.decodeFromString<OrderDto>("""{"_id":"a1","status":"pending","customerNote":" achchiqsiz ","items":[{"name":"Osh","quantity":2,"note":"kam yog'"}],
            "bonusItems":[{"ruleId":"r","itemName":"1 l Coca-Cola","quantity":1,"reimburse":12000}],"freeDelivery":{"amount":15000}}""").toDomain()
        assertEquals("1× 1 l Coca-Cola", o.giftText); assertEquals(12000L, o.gifts[0].reimburse); assertTrue(o.freeDelivery)
        assertEquals("achchiqsiz", o.customerNote); assertEquals("kam yog'", o.items[0].note)
        assertEquals(1, o.items.size)                                 // sovg'a taomlar soniga va summaga qo'shilmaydi
        val old = ApiJson.decodeFromString<OrderDto>("""{"_id":"a2"}""").toDomain()
        assertNull(old.giftText); assertFalse(old.freeDelivery); assertNull(old.customerNote)
    }
}
