import Foundation

/// lakmago-server `/api/courier-app/*` (docs/COURIER-APP.md). Hamma maydon ixtiyoriy: kutilmagan javob ekranni yiqitmasin.
struct CLoginReq: Encodable { let login: String; let password: String }
struct CCourier: Decodable { let id: String?; let login: String?; let name: String?; let phone: String? }
struct CLoginRes: Decodable { let token: String; let courier: CCourier? }
struct CShift: Decodable { let id: String?; let startedAt: String?; let deliveries: Int?; let distanceM: Int? }
struct CShiftState: Decodable { let onShift: Bool?; let shift: CShift?; let activeAssignmentId: String? }
struct COffer: Decodable, Identifiable {
    let id: String; let orderCode: String?; let restaurantName: String?; let restaurantAddress: String?; let addressLabel: String?; let itemsSummary: String?
    let deliveryFee: Int64?; let isPaid: Bool?; let collectAmount: Int64?; let distanceM: Int?
    // LokmaGo qutisi: deliveryFee = KURYER haqi (eski server bu maydonlarni yubormaydi — hammasi ixtiyoriy)
    let kind: String?; let freeDelivery: Bool?
    // Naqd: «Taomni oldim»da restoranga beriladigan taom puli (server 2026-12-18). Double — kasr kelsa ham ro'yxat buzilmasin
    let payRestaurantSom: Double?
    var payRestaurant: Int64 { Int64((payRestaurantSom ?? 0).rounded()) }
}
struct CItem: Decodable { let name: String?; let quantity: Int? }
struct CActive: Decodable, Identifiable {
    let id: String; let orderCode: String?; let restaurantName: String?; let restaurantAddress: String?; let restaurantPhone: String?
    let customerName: String?; let customerPhone: String?; let addressLabel: String?; let addressNote: String?; let note: String?
    let restaurantLat: Double?; let restaurantLng: Double?; let lat: Double?; let lng: Double?
    let items: [CItem]?; let deliveryFee: Int64?; let isPaid: Bool?; let collectAmount: Int64?
    // Bosqichlar (LokmaGo qutisi): to_restaurant → «Taomni oldim» → to_customer → «Topshirdim». Havola oqimida canPickup yo'q (nil/false).
    let kind: String?; let stage: String?; let pickedUp: Bool?; let canPickup: Bool?; let canDeliver: Bool?; let freeDelivery: Bool?
    // Jonli (server courierEta): mijoz ma'lumoti «Taomni oldim»gacha yopiq (customerHidden); etaMin — keyingi to'xtashgacha ~daqiqa
    let orderId: String?; let earningSom: Int64?; let customerHidden: Bool?; let etaMin: Int?; let distanceM: Int?
    let atRestaurant: Bool?; let nearCustomer: Bool?; let legToCustomerMin: Int?
    // Naqd: restoranga beriladigan taom puli (taom olingach — berilgan)
    let payRestaurantSom: Double?
    var payRestaurant: Int64 { Int64((payRestaurantSom ?? 0).rounded()) }
    /// Bir nechta buyurtmada AYNAN shuni tanlash uchun (havola oqimida orderId yo'q → id).
    var key: String { (orderId?.isEmpty == false) ? orderId! : id }
    var earning: Int64 { (earningSom ?? 0) > 0 ? earningSom! : (deliveryFee ?? 0) }
}
struct CLoc: Decodable { let lat: Double; let lng: Double }
/// `GET courier-app/active/all`: 1…maxActive ta faol buyurtma + jami daromad/naqd + kuryerning o'rni.
struct CBoard: Decodable { let orders: [CActive]?; let maxActive: Int?; let totalEarningSom: Int64?; let totalCollectSom: Int64?; let location: CLoc?; let earningsHidden: Bool? }
/// `GET courier-app/active/:id/route`: keyingi to'xtashgacha yo'l chizig'i; points = [[lat,lng],…].
struct CRoute: Decodable { let ok: Bool?; let target: String?; let points: [[Double]]?; let distanceKm: Double?; let durationMin: Int? }
struct CStepReq: Encodable { let orderId: String }
struct CPickupRes: Decodable { let ok: Bool?; let already: Bool?; let active: CActive? }
struct CDistrict: Decodable, Identifiable { let id: String; let uz: String?; let group: String? }
struct CDistrictsRes: Decodable { let districts: [CDistrict]? }
struct CMeCourier: Decodable { let workDistricts: [String]? }
struct CMeRes: Decodable { let courier: CMeCourier?; let earningsHidden: Bool? }
struct CMeUpd: Decodable { let workDistricts: [String]? }
struct CMeReq: Encodable { let workDistricts: [String] }
struct CAcceptRes: Decodable { let active: CActive? }
struct CActiveRes: Decodable { let active: CActive? }
struct CHistory: Decodable, Identifiable { let id: String; let orderCode: String?; let restaurantName: String?; let addressLabel: String?; let deliveryFee: Int64?; let deliveredAt: String?; let minutes: Int? }
struct CPeriod: Decodable { let deliveries: Int?; let deliveryFees: Int64?; let shifts: Int?; let workedMinutes: Int?; let distanceKm: Double? }
struct CStats: Decodable { let today: CPeriod?; let week: CPeriod?; let month: CPeriod?; let earningsHidden: Bool? }
struct CSent: Decodable { let sent: Int? }
struct CLocationReq: Encodable { let lat: Double; let lng: Double; var accuracy: Double? = nil; var speed: Double? = nil; var heading: Double? = nil }
struct CDeviceReq: Encodable { let token: String; let platform: String; var environment: String? = nil; var appVersion: String? = nil }
struct CDeviceDel: Encodable { let token: String }
