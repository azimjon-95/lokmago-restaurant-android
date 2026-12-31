import SwiftUI
import CoreLocation
import UIKit
import MapKit

/// BITTA ilova, IKKI tomon: birinchi ochilganda va HAR CHIQISHDAN KEYIN «Restoran boshqaruvi» yoki «Kuryer» tanlanadi; tanlangani bilan login/parol so'raladi.
/// Moslashuvchan: iPhone'da o'zgarishsiz; iPad / landshaft'da kontent markazdagi ustun (640 pt), cho'zilgan emas.
struct EntryView: View {
    @AppStorage("app-role") private var role = ""
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var courier: CourierModel

    private var courierSide: Bool { role == "courier" }

    var body: some View {
        ZStack {
            (courierSide ? Cr.surface : Dt.bg).ignoresSafeArea()
            Group {
                switch role {
                case "courier": if courier.isSignedIn { CourierRootView() } else { CourierLoginView { role = "" } }
                case "restaurant": RootView(switchSide: { role = "" })
                default: RoleChooserView { role = $0 }
                }
            }
            .frame(maxWidth: 640)
        }
        // Existing installs that were already signed in as a restaurant skip the chooser
        .onAppear { if role.isEmpty && model.isSignedIn { role = "restaurant" } }
        // Any touch = "the user is here": the order alarm stays a whisper (AlertAttention)
        .simultaneousGesture(DragGesture(minimumDistance: 0).onChanged { _ in AlertCenter.shared.touched() })
    }
}

struct RoleChooserView: View {
    let pick: (String) -> Void
    var body: some View {
        VStack(spacing: 14) {
            Spacer()
            Image("logo_lgo").resizable().scaledToFit().frame(width: 110, height: 110).clipShape(RoundedRectangle(cornerRadius: 26))
            Text("LGO Business").font(.system(size: 28, weight: .heavy))
            Text("Qaysi tomon bilan ishlaysiz?").font(.system(size: 14)).foregroundStyle(Dt.textMuted).padding(.bottom, 18)
            card("ic_store", "Restoran boshqaruvi", "Buyurtmalar, menyu, stop list, hisobot", Dt.green) { pick("restaurant") }
            card("ic_delivery", "Kuryer", "Smena, yetkazish takliflari, tarix", Dt.orange) { pick("courier") }
            Spacer()
        }
        .padding(24).frame(maxWidth: .infinity, maxHeight: .infinity).lgScreen().preferredColorScheme(.dark)
    }
    private func card(_ icon: String, _ title: String, _ hint: String, _ accent: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 16) {
                LgIcon(name: icon, color: accent, size: 30).frame(width: 56, height: 56).background(accent.opacity(0.16), in: RoundedRectangle(cornerRadius: 16))
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.system(size: 19, weight: .bold)).foregroundStyle(Dt.text)
                    Text(hint).font(.system(size: 13)).foregroundStyle(Dt.textMuted).multilineTextAlignment(.leading)
                }
                Spacer(minLength: 0)
                LgIcon(name: "ic_chevron_right", color: Dt.textMuted, size: 22)
            }
            .padding(20).background(Dt.card, in: RoundedRectangle(cornerRadius: 22))
            .overlay(RoundedRectangle(cornerRadius: 22).stroke(accent.opacity(0.6), lineWidth: 1.5))
        }.buttonStyle(.plain)
    }
}

// ───────────────────────── KURYER: yorug' to'q sariq dizayn ─────────────────────────
enum Cr {
    static let orange = Color(red: 1.0, green: 0.42, blue: 0.0), orangeDark = Color(red: 0.91, green: 0.36, blue: 0.0), orangeSoft = Color(red: 1.0, green: 0.945, blue: 0.90)
    static let surface = Color(red: 0.965, green: 0.965, blue: 0.973), line = Color(red: 0.91, green: 0.91, blue: 0.925)
    static let text = Color(red: 0.086, green: 0.094, blue: 0.114), muted = Color(red: 0.42, green: 0.447, blue: 0.5)
    static let green = Color(red: 0.086, green: 0.639, blue: 0.29), greenSoft = Color(red: 0.91, green: 0.969, blue: 0.933), red = Color(red: 0.898, green: 0.282, blue: 0.302)
    static let dark = Color(red: 0.078, green: 0.09, blue: 0.11)
}

struct CrCard<Content: View>: View {
    var bg: Color = .white
    var border = true
    @ViewBuilder var content: () -> Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0, content: content).padding(16).frame(maxWidth: .infinity, alignment: .leading)
            .background(bg, in: RoundedRectangle(cornerRadius: 20))
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(border ? Cr.line : .clear, lineWidth: 1))
    }
}

struct CrButton: View {
    let title: String
    var filled = true
    var danger = false
    var loading = false
    var enabled = true
    let action: () -> Void
    var body: some View {
        let tint = danger ? Cr.red : Cr.orange
        Button(action: action) {
            Group { if loading { ProgressView().tint(filled ? .white : tint) } else { Text(title).font(.system(size: 16, weight: .bold)) } }
                .foregroundStyle(filled ? Color.white : tint).frame(maxWidth: .infinity, minHeight: 54)
                .background(filled ? tint : .clear, in: RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(filled ? .clear : tint, lineWidth: 1.5))
                .opacity(enabled ? 1 : 0.4)
        }.buttonStyle(.plain).disabled(!enabled || loading)
    }
}

struct CrSegment: View {
    let options: [String]
    @Binding var selected: Int
    var body: some View {
        HStack(spacing: 0) {
            ForEach(options.indices, id: \.self) { i in
                Button { selected = i } label: {
                    Text(options[i]).font(.system(size: 14, weight: .semibold)).foregroundStyle(i == selected ? .white : Cr.muted)
                        .frame(maxWidth: .infinity).padding(.vertical, 10).background(i == selected ? Cr.orange : .clear, in: RoundedRectangle(cornerRadius: 11))
                }.buttonStyle(.plain)
            }
        }.padding(4).background(Color(red: 0.93, green: 0.93, blue: 0.945), in: RoundedRectangle(cornerRadius: 14))
    }
}

private func km(_ m: Int?) -> String { guard let m else { return "" }; return m < 950 ? "\(m / 10 * 10) m" : String(format: "%.1f km", Double(m) / 1000) }
private func minutes(_ n: Int) -> String { n >= 60 ? "\(n / 60) soat \(n % 60) daq" : "\(n) daq" }
private func initials(_ name: String) -> String { let r = name.split(separator: " ").prefix(2).compactMap { $0.first }.map { String($0).uppercased() }.joined(); return r.isEmpty ? "K" : r }

/// Kuryer kirishi: FAQAT login va parol (telefon raqamni SMS bilan tasdiqlash YO'Q). Akkauntni administrator yaratadi.
struct CourierLoginView: View {
    let switchSide: () -> Void
    @EnvironmentObject private var courier: CourierModel
    @State private var login = UserDefaults.standard.string(forKey: "courier-login") ?? ""
    @State private var password = ""
    @State private var showPass = false
    @State private var error: String?
    @State private var loading = false

    var body: some View {
        VStack(spacing: 12) {
            Spacer()
            Image("logo_lgo").resizable().scaledToFit().frame(width: 88, height: 88).clipShape(RoundedRectangle(cornerRadius: 22))
            Text("Kirish").font(.system(size: 28, weight: .heavy)).foregroundStyle(Cr.text)
            Text("Kuryer akkauntingiz login va parolini kiriting").font(.system(size: 14)).foregroundStyle(Cr.muted).multilineTextAlignment(.center).padding(.bottom, 14)
            field("Login") { TextField("", text: $login).textInputAutocapitalization(.never).autocorrectionDisabled() }
            field("Parol") {
                HStack(spacing: 8) {
                    Group { if showPass { TextField("", text: $password).textInputAutocapitalization(.never).autocorrectionDisabled() } else { SecureField("", text: $password) } }
                    Button { showPass.toggle() } label: { Image(systemName: showPass ? "eye.slash" : "eye").foregroundStyle(Cr.muted).frame(width: 36, height: 28).contentShape(Rectangle()) }
                        .buttonStyle(.plain).accessibilityLabel(showPass ? "Parolni yashirish" : "Parolni ko'rsatish")
                }
            }
            if let error { Text(error).font(.system(size: 13)).foregroundStyle(Cr.red) }
            CrButton(title: "Davom etish", loading: loading) { Task { loading = true; error = await courier.signIn(login: login, password: password); loading = false } }.padding(.top, 8)
            Button("Restoran boshqaruviga o'tish", action: switchSide).font(.system(size: 14, weight: .semibold)).foregroundStyle(Cr.orange).padding(16)
            Spacer()
        }
        .padding(24).frame(maxWidth: .infinity, maxHeight: .infinity).background(Color.white).preferredColorScheme(.light)
    }
    private func field<C: View>(_ label: String, @ViewBuilder _ content: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(label).font(.system(size: 11)).foregroundStyle(Cr.muted); content().font(.system(size: 16)).foregroundStyle(Cr.text)
        }
        .padding(.horizontal, 14).padding(.vertical, 8).frame(minHeight: 56).background(Color.white, in: RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Cr.line, lineWidth: 1))
    }
}

struct CourierRootView: View {
    @EnvironmentObject private var courier: CourierModel
    @State private var tab = 0
    @State private var skipped: Set<String> = []          // «Rad etish» — faqat shu telefonda ko'rsatmaslik

    private var offer: COffer? { (courier.onShift && courier.hasRoom && tab != 3) ? courier.offers.first { !skipped.contains($0.id) } : nil }

    var body: some View {
        Group {
            switch tab {
            case 0: HomeTab(openEarnings: { tab = 2 })
            case 1: OrdersTab()
            case 2: EarningsTab()
            default: ProfileTab()
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity).background(Cr.surface)
        .safeAreaInset(edge: .bottom, spacing: 0) { CourierTabBar(tab: $tab, badge: courier.offers.count + courier.actives.count) }
        .fullScreenCover(isPresented: Binding(get: { offer != nil }, set: { _ in })) {
            if let o = offer { OfferModalView(o: o, onAccept: { Task { await courier.accept(o.id) }; tab = 1 }, onReject: { skipped.insert(o.id) }, onExpire: { skipped.insert(o.id) }) }
        }
        .preferredColorScheme(.light)
        .task { courier.start(); await courier.loadStats() }
        .onChange(of: tab) { _, t in Task { if t == 1 { await courier.loadHistory() }; if t == 2 { await courier.loadStats(); await courier.loadHistory() } } }
    }
}

struct CourierTabBar: View {
    @Binding var tab: Int
    let badge: Int
    private let items: [(String, String)] = [("ic_home", "Bosh sahifa"), ("ic_orders", "Buyurtmalar"), ("ic_report", "Daromad"), ("ic_profile", "Profil")]
    var body: some View {
        HStack(spacing: 0) {
            ForEach(items.indices, id: \.self) { i in
                Button { if tab != i { UIImpactFeedbackGenerator(style: .light).impactOccurred() }; tab = i } label: {
                    VStack(spacing: 3) {
                        ZStack(alignment: .topTrailing) {
                            LgIcon(name: items[i].0, color: tab == i ? Cr.orange : Cr.muted, size: 26)
                            if i == 1 && badge > 0 { Text("\(badge)").font(.system(size: 10, weight: .bold)).foregroundStyle(.white).padding(.horizontal, 5).padding(.vertical, 1).background(Cr.red, in: Capsule()).offset(x: 10, y: -6) }
                        }
                        Text(items[i].1).font(.system(size: 11, weight: tab == i ? .bold : .regular)).foregroundStyle(tab == i ? Cr.orange : Cr.muted).lineLimit(1)
                    }.frame(maxWidth: .infinity)
                }.buttonStyle(.plain)
            }
        }
        .padding(.top, 8).padding(.bottom, 4).background(Color.white.shadow(color: .black.opacity(0.08), radius: 8, y: -2))
    }
}

/// Yangi buyurtma — telefon qo'ng'irog'iga o'xshash to'liq ekran: 30 soniyalik hisoblagich, «Rad etish» / «Qabul qilish».
struct OfferModalView: View {
    let o: COffer
    let onAccept: () -> Void, onReject: () -> Void, onExpire: () -> Void
    @EnvironmentObject private var courier: CourierModel
    @State private var left = 30
    var body: some View {
        VStack(spacing: 18) {
            Text("Yangi buyurtma!").font(.system(size: 22, weight: .heavy)).foregroundStyle(.white).padding(.top, 20)
            ZStack {
                Circle().stroke(Color.white.opacity(0.2), lineWidth: 8)
                Circle().trim(from: 0, to: CGFloat(left) / 30).stroke(Cr.orange, style: StrokeStyle(lineWidth: 8, lineCap: .round)).rotationEffect(.degrees(-90))
                Text("\(left)s").font(.system(size: 24, weight: .heavy)).foregroundStyle(.white)
            }.frame(width: 96, height: 96)
            VStack(alignment: .leading, spacing: 10) {
                Text(o.restaurantName ?? "Restoran").font(.system(size: 18, weight: .heavy)).foregroundStyle(Cr.text)
                stop(Cr.green, "Olish", (o.restaurantAddress ?? "").isEmpty ? (o.restaurantName ?? "") : (o.restaurantAddress ?? ""), km(o.distanceM))
                stop(Cr.orange, "Yetkazish", (o.addressLabel ?? "").isEmpty ? "Mijoz manzili qabul qilgandan keyin ko'rinadi" : (o.addressLabel ?? ""), "")
                if let s = o.itemsSummary, !s.isEmpty { Text(s).font(.system(size: 13)).foregroundStyle(Cr.muted) }
                VStack(alignment: .leading, spacing: 2) {
                    if courier.showEarnings {
                        Text("Sizning daromadingiz").font(.system(size: 12)).foregroundStyle(Cr.muted)
                        Text(som(o.deliveryFee ?? 0)).font(.system(size: 24, weight: .heavy)).foregroundStyle(Cr.orange)
                        if o.freeDelivery == true { Text("Mijozga yetkazish tekin (LokmaGo to'laydi)").font(.system(size: 12)).foregroundStyle(Cr.muted) }
                    }
                    if let line = restaurantCashLine(o.payRestaurant, given: false) { Text(line).font(.system(size: 14, weight: .bold)).foregroundStyle(Cr.green) }
                    Text(collectLine(o.isPaid, o.collectAmount, paidText: "To'langan — mijozdan pul olinmaydi")).font(.system(size: 13)).foregroundStyle(Cr.text)
                }.frame(maxWidth: .infinity, alignment: .leading).padding(14).background(Cr.orangeSoft, in: RoundedRectangle(cornerRadius: 14))
            }.padding(18).background(Color.white, in: RoundedRectangle(cornerRadius: 24))
            Spacer()
            HStack(spacing: 12) {
                Button(action: onReject) { Text("Rad etish").font(.system(size: 16, weight: .bold)).foregroundStyle(.white).frame(maxWidth: .infinity, minHeight: 56).background(Color.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 16)) }.buttonStyle(.plain)
                CrButton(title: "Qabul qilish", loading: courier.busy, action: onAccept).frame(maxWidth: .infinity).layoutPriority(1)
            }
        }
        .padding(20).frame(maxWidth: .infinity, maxHeight: .infinity).background(Cr.dark.ignoresSafeArea()).preferredColorScheme(.dark)
        .task(id: o.id) { left = 30; while left > 0 { try? await Task.sleep(nanoseconds: 1_000_000_000); if Task.isCancelled { return }; left -= 1 }; onExpire() }
    }
    private func stop(_ c: Color, _ title: String, _ address: String, _ trailing: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Circle().fill(c).frame(width: 12, height: 12).padding(.top, 5)
            VStack(alignment: .leading, spacing: 1) { Text(title).font(.system(size: 15, weight: .bold)).foregroundStyle(Cr.text); Text(address).font(.system(size: 13)).foregroundStyle(Cr.muted) }
            Spacer(minLength: 0)
            if !trailing.isEmpty { Text(trailing).font(.system(size: 13, weight: .semibold)).foregroundStyle(Cr.text) }
        }
    }
}

struct HomeTab: View {
    let openEarnings: () -> Void
    @EnvironmentObject private var courier: CourierModel
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Assalomu alaykum,").font(.system(size: 13)).foregroundStyle(Cr.muted)
                        Text((courier.name.isEmpty ? "Kuryer" : courier.name) + "!").font(.system(size: 24, weight: .heavy)).foregroundStyle(Cr.text).lineLimit(1)
                    }
                    Spacer()
                    Text(initials(courier.name)).font(.system(size: 16, weight: .heavy)).foregroundStyle(Cr.orange).frame(width: 44, height: 44).background(Cr.orangeSoft, in: Circle())
                }
                if let m = courier.message { Text(m).font(.system(size: 13, weight: .semibold)).foregroundStyle(Cr.orangeDark).frame(maxWidth: .infinity, alignment: .leading).padding(12).background(Cr.orangeSoft, in: RoundedRectangle(cornerRadius: 12)) }
                // Onlayn / Oflayn = smena (har kuni «Ishni boshladim / yakunladim»)
                HStack(spacing: 12) {
                    Circle().fill(courier.onShift ? Cr.green : Cr.muted).frame(width: 12, height: 12)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(courier.onShift ? "Onlayn" : "Oflayn").font(.system(size: 17, weight: .heavy)).foregroundStyle(Cr.text)
                        Text(courier.onShift ? "Buyurtmalar qabul qilinmoqda" : "Smena yopiq. Yoqing — buyurtma olasiz").font(.system(size: 12)).foregroundStyle(Cr.muted)
                    }
                    Spacer()
                    Toggle("", isOn: Binding(get: { courier.onShift }, set: { on in Task { if on { await courier.beginShift() } else if courier.actives.isEmpty { await courier.endShift() } } }))
                        .labelsHidden().tint(Cr.green).disabled(courier.busy || (courier.onShift && !courier.actives.isEmpty))
                }
                .padding(16).background(courier.onShift ? Cr.greenSoft : Color.white, in: RoundedRectangle(cornerRadius: 20))
                .overlay(RoundedRectangle(cornerRadius: 20).stroke(courier.onShift ? Cr.green.opacity(0.4) : Cr.line, lineWidth: 1))
                if courier.onShift && !courier.actives.isEmpty { Text("Smenani yakunlash uchun avval buyurtmalarni topshiring").font(.system(size: 12)).foregroundStyle(Cr.muted) }
                if courier.locationDenied { Text("Joylashuv ruxsatisiz smena ishlamaydi: buyurtma sizga yaqinlik bo'yicha beriladi. Sozlamalar → LGO Business → Joylashuv → «Ilova ishlatilganda».").font(.system(size: 12)).foregroundStyle(Cr.red) }

                DistrictsCard()
                Button(action: openEarnings) {
                    CrCard {
                        Text(courier.showEarnings ? "Bugungi daromad" : "Bugungi ish").font(.system(size: 13)).foregroundStyle(Cr.muted)
                        Text(courier.showEarnings ? som(courier.stats?.today?.deliveryFees ?? 0) : "\(courier.stats?.today?.deliveries ?? 0) ta yetkazish").font(.system(size: 26, weight: .heavy)).foregroundStyle(Cr.text)
                        Text("\(courier.stats?.today?.deliveries ?? 0) ta yetkazish • \(km(Int((courier.stats?.today?.distanceKm ?? 0) * 1000)))").font(.system(size: 12)).foregroundStyle(Cr.muted)
                    }
                }.buttonStyle(.plain)
                CrCard {
                    let q = courier.gpsAccuracy
                    Text(!courier.onShift ? "GPS: smena yopiq" : (q == nil ? "GPS aniqligi: aniqlanmoqda…" : "GPS aniqligi: ±\(q!) m")).font(.system(size: 14, weight: .semibold)).foregroundStyle(Cr.text)
                    Text(!courier.onShift || q == nil ? "Joylashuv smena davomida har 5 soniyada yuboriladi" : (q! <= 15 ? "Joylashuv aniq" : (q! <= 50 ? "Joylashuv yaxshi" : "Joylashuv past aniqlikda — ochiq joyga chiqing")))
                        .font(.system(size: 12)).foregroundStyle(q != nil && q! > 50 ? Cr.red : Cr.green)
                    HStack(spacing: 8) {
                        Circle().fill(!courier.onShift ? Cr.muted : (courier.linkOK == false ? Cr.red : Cr.green)).frame(width: 8, height: 8)
                        Text("Ulanish: " + (!courier.onShift ? "—" : (courier.linkOK == false ? "Uzilgan (qayta uriniladi)" : "Barqaror"))).font(.system(size: 12)).foregroundStyle(Cr.muted)
                    }.padding(.top, 8)
                }
                if !courier.actives.isEmpty {
                    BoardSummary()
                    ForEach(courier.actives) { a in TaskCard(a: a) }
                }
                if courier.onShift && courier.hasRoom {
                    Text(courier.actives.isEmpty ? "Yaqin atrofdagi buyurtmalar" : "Yana buyurtma olish mumkin (\(courier.maxActive - courier.actives.count) ta joy)").font(.system(size: 16, weight: .bold)).foregroundStyle(Cr.text)
                    if courier.offers.isEmpty { empty("Hozircha buyurtma yo'q", "Restoran qabul qilgan buyurtma shu yerda chiqadi — bildirishnoma va ovoz bilan xabar beramiz") }
                    ForEach(courier.offers) { o in OfferCard(o: o) }
                } else if !courier.onShift { empty("Ish boshlang", "«Onlayn»ni yoqing — yaqin atrofdagi buyurtmalar shu yerda chiqadi") }
            }.padding(16).padding(.bottom, 12)
        }
        .refreshable { await courier.refresh() }
    }
}

private func empty(_ title: String, _ hint: String) -> some View {
    VStack(spacing: 8) { LgIcon(name: "ic_delivery", color: Cr.muted, size: 40); Text(title).font(.system(size: 16, weight: .bold)).foregroundStyle(Cr.text)
        Text(hint).font(.system(size: 13)).foregroundStyle(Cr.muted).multilineTextAlignment(.center) }.frame(maxWidth: .infinity).padding(.vertical, 36)
}

struct OfferCard: View {
    let o: COffer
    @EnvironmentObject private var courier: CourierModel
    var body: some View {
        CrCard {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(o.restaurantName ?? "Restoran").font(.system(size: 17, weight: .bold)).foregroundStyle(Cr.text)
                    if let a = o.restaurantAddress, !a.isEmpty { Text(a).font(.system(size: 12)).foregroundStyle(Cr.muted) }
                }
                Spacer(); if let d = o.distanceM { Text(km(d)).font(.system(size: 15, weight: .heavy)).foregroundStyle(Cr.orange) }
            }
            if let l = o.addressLabel, !l.isEmpty { Text("Yetkazish: \(l)").font(.system(size: 13)).foregroundStyle(Cr.text).padding(.top, 8) }
            if let s = o.itemsSummary, !s.isEmpty { Text(s).font(.system(size: 12)).foregroundStyle(Cr.muted) }
            if courier.showEarnings { Text("Daromad: \(som(o.deliveryFee ?? 0))" + (o.freeDelivery == true ? " • mijozga tekin" : "")).font(.system(size: 15, weight: .heavy)).foregroundStyle(Cr.orange).padding(.top, 8) }
            Text(collectLine(o.isPaid, o.collectAmount, paidText: "To'langan")).font(.system(size: 12)).foregroundStyle(Cr.muted)
            CrButton(title: "Qabul qilish", loading: courier.busy) { Task { await courier.accept(o.id) } }.padding(.top, 12)
        }
    }
}

struct OrdersTab: View {
    @EnvironmentObject private var courier: CourierModel
    @State private var seg = 0
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Buyurtmalar").font(.system(size: 24, weight: .heavy)).foregroundStyle(Cr.text)
                CrSegment(options: ["Faol (\(courier.actives.count))", "Tarix"], selected: $seg)
                if seg == 0 {
                    if courier.actives.isEmpty { empty("Faol buyurtma yo'q", "Qabul qilgan buyurtmangiz shu yerda ko'rinadi") }
                    ForEach(courier.actives) { a in TaskCard(a: a) }
                } else {
                    if courier.history.isEmpty { empty("Hali yetkazish yo'q", "Topshirgan buyurtmalaringiz shu yerda ko'rinadi") }
                    ForEach(courier.history) { h in
                        CrCard {
                            HStack { Text("#" + (h.orderCode ?? "") + " • " + (h.restaurantName ?? "")).font(.system(size: 15, weight: .bold)).foregroundStyle(Cr.text); Spacer(); if courier.showEarnings { Text(som(h.deliveryFee ?? 0)).font(.system(size: 14, weight: .heavy)).foregroundStyle(Cr.orange) } }
                            Text([h.addressLabel, h.minutes.map { "\($0) daq" }, h.deliveredAt.map { String($0.prefix(16)).replacingOccurrences(of: "T", with: " ") }].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " • ")).font(.system(size: 12)).foregroundStyle(Cr.muted)
                        }
                    }
                }
            }.padding(16).padding(.bottom, 12)
        }
        .refreshable { await courier.loadHistory() }
    }
}

struct EarningsTab: View {
    @EnvironmentObject private var courier: CourierModel
    @State private var seg = 0
    private var period: CPeriod? { seg == 0 ? courier.stats?.today : (seg == 1 ? courier.stats?.week : courier.stats?.month) }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Daromad").font(.system(size: 24, weight: .heavy)).foregroundStyle(Cr.text)
                CrSegment(options: ["Bugun", "Hafta", "Oy"], selected: $seg)
                if courier.showEarnings {
                    CrCard(bg: Cr.orangeSoft, border: false) {
                        Text(["Bugungi daromad", "7 kunlik daromad", "30 kunlik daromad"][seg]).font(.system(size: 13)).foregroundStyle(Cr.muted)
                        Text(som(period?.deliveryFees ?? 0)).font(.system(size: 30, weight: .heavy)).foregroundStyle(Cr.orange)
                    }
                }
                let n = period?.deliveries ?? 0
                HStack(spacing: 10) {
                    tile("Bajarilgan", "\(n) ta"); if courier.showEarnings { tile("O'rtacha", n > 0 ? som((period?.deliveryFees ?? 0) / Int64(n)) : "—") }; tile("Yo'l", "\(period?.distanceKm ?? 0) km")
                }
                Text("Ish vaqti: \(minutes(period?.workedMinutes ?? 0)) • \(period?.shifts ?? 0) smena").font(.system(size: 12)).foregroundStyle(Cr.muted)
                Text("To'lovlar tarixi").font(.system(size: 16, weight: .bold)).foregroundStyle(Cr.text).padding(.top, 4)
                if courier.history.isEmpty { Text("Hali yetkazish yo'q").font(.system(size: 13)).foregroundStyle(Cr.muted) }
                ForEach(courier.history.prefix(20)) { h in
                    HStack {
                        VStack(alignment: .leading, spacing: 1) { Text(String((h.deliveredAt ?? "").prefix(16)).replacingOccurrences(of: "T", with: " ")).font(.system(size: 13, weight: .semibold)).foregroundStyle(Cr.text); Text("#" + (h.orderCode ?? "")).font(.system(size: 11)).foregroundStyle(Cr.muted) }
                        Spacer(); if courier.showEarnings { Text(som(h.deliveryFee ?? 0)).font(.system(size: 14, weight: .heavy)).foregroundStyle(Cr.text) }
                    }.padding(14).background(Color.white, in: RoundedRectangle(cornerRadius: 14)).overlay(RoundedRectangle(cornerRadius: 14).stroke(Cr.line, lineWidth: 1))
                }
            }.padding(16).padding(.bottom, 12)
        }
        .refreshable { await courier.loadStats(); await courier.loadHistory() }
    }
    private func tile(_ title: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) { Text(title).font(.system(size: 11)).foregroundStyle(Cr.muted); Text(value).font(.system(size: 15, weight: .heavy)).foregroundStyle(Cr.text).lineLimit(1) }
            .padding(12).frame(maxWidth: .infinity, alignment: .leading).background(Color.white, in: RoundedRectangle(cornerRadius: 16)).overlay(RoundedRectangle(cornerRadius: 16).stroke(Cr.line, lineWidth: 1))
    }
}

struct ProfileTab: View {
    @EnvironmentObject private var courier: CourierModel
    @AppStorage("app-role") private var role = ""
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Profil").font(.system(size: 24, weight: .heavy)).foregroundStyle(Cr.text)
                CrCard {
                    HStack(spacing: 14) {
                        Text(initials(courier.name)).font(.system(size: 20, weight: .heavy)).foregroundStyle(Cr.orange).frame(width: 56, height: 56).background(Cr.orangeSoft, in: Circle())
                        VStack(alignment: .leading, spacing: 2) { Text(courier.name).font(.system(size: 18, weight: .heavy)).foregroundStyle(Cr.text); Text("Kuryer • " + courier.login).font(.system(size: 13)).foregroundStyle(Cr.muted) }
                    }
                }
                if let m = courier.message { Text(m).font(.system(size: 13)).foregroundStyle(Cr.orangeDark) }
                CrButton(title: "Push tekshiruvi (test xabar)", filled: false, loading: courier.busy) { Task { await courier.testPush() } }
                Text("Test bosgach ilovani yoping va telefonni bloklang — «Push ishlayapti ✓» kelishi kerak.").font(.system(size: 11)).foregroundStyle(Cr.muted)
                CrButton(title: courier.onShift ? "Chiqishdan oldin ishni yakunlang" : "Restoran / Kuryer tanlash", filled: false, enabled: !courier.onShift) { role = "" }
                CrButton(title: "Chiqish", filled: false, danger: true, enabled: !courier.onShift) { Task { await courier.signOut() } }
            }.padding(16).padding(.bottom, 12)
        }
    }
}

/// «Ish tumanlari»: kuryer qaysi tumanlarda ishlashini o'zi tanlaydi (masalan bugun Chust tumanida). Tanlanmasa buyurtma ko'rinmaydi.
private struct DistrictsCard: View {
    @EnvironmentObject private var courier: CourierModel
    @State private var open = false
    @State private var pick: Set<String> = []
    private var summary: String {
        courier.workDistricts.isEmpty ? "Tanlanmagan — buyurtma ko'rmaysiz"
            : courier.districts.filter { courier.workDistricts.contains($0.id) }.map { ($0.uz ?? $0.id).replacingOccurrences(of: " tumani", with: "") }.joined(separator: ", ")
    }
    var body: some View {
        if !courier.districts.isEmpty {
            CrCard {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Ish tumanlari").font(.system(size: 12)).foregroundStyle(Cr.muted)
                        Text(summary).font(.system(size: 14, weight: .semibold)).foregroundStyle(courier.workDistricts.isEmpty ? Cr.red : Cr.text)
                    }
                    Spacer()
                    Button { pick = Set(courier.workDistricts); open = true } label: { Text("O'zgartirish").font(.system(size: 13, weight: .bold)).foregroundStyle(Cr.orange) }.buttonStyle(.plain)
                }
            }
            .sheet(isPresented: $open) {
                VStack(spacing: 0) {
                    HStack {
                        Button("Bekor") { open = false }.foregroundStyle(Cr.muted)
                        Spacer()
                        Text("Ish tumanlari").font(.system(size: 17, weight: .bold)).foregroundStyle(Cr.text)
                        Spacer()
                        Button("Saqlash") { let ids = courier.districts.map(\.id).filter { pick.contains($0) }; open = false; Task { await courier.saveDistricts(ids) } }
                            .font(.system(size: 16, weight: .bold)).foregroundStyle(Cr.orange)
                    }.padding(16)
                    List(courier.districts) { d in
                        Button { if pick.contains(d.id) { pick.remove(d.id) } else { pick.insert(d.id) } } label: {
                            HStack { Text(d.uz ?? d.id).foregroundStyle(Cr.text); Spacer(); if pick.contains(d.id) { Image(systemName: "checkmark").foregroundStyle(Cr.orange) } }
                        }
                    }
                }.preferredColorScheme(.light)
            }
        }
    }
}


// MARK: - Vazifa kartalari (1…3 buyurtma bir vaqtda): ETA · mini-xarita (MapKit, kalit kerak emas) · navigator · mijoz ma'lumoti «Taomni oldim»dan keyin

private func openNav(_ lat: Double?, _ lng: Double?, _ label: String, yandex: Bool = false) {
    guard let lat, let lng else { return }
    let apple = URL(string: "http://maps.apple.com/?daddr=\(lat),\(lng)&dirflg=d&q=\(label.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "")")
    if yandex, let y = URL(string: "yandexnavi://build_route_on_map?lat_to=\(lat)&lon_to=\(lng)") {
        UIApplication.shared.open(y) { ok in if !ok, let apple { UIApplication.shared.open(apple) } }
    } else if let apple { UIApplication.shared.open(apple) }
}
private func dial(_ phone: String?) { if let p = phone?.filter({ $0.isNumber || $0 == "+" }), !p.isEmpty, let url = URL(string: "tel:\(p)") { UIApplication.shared.open(url) } }
private func distText(_ m: Int) -> String { m < 950 ? "\(m / 10 * 10) m" : String(format: "%.1f km", Double(m) / 1000) }

/// Yuqori panel: nechta buyurtma, jami daromad, naqd.
struct BoardSummary: View {
    @EnvironmentObject private var courier: CourierModel
    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text("Qo'lingizda").font(.system(size: 12)).foregroundStyle(Color.white.opacity(0.7))
                Text("\(courier.actives.count) / \(courier.maxActive) buyurtma").font(.system(size: 20, weight: .heavy)).foregroundStyle(.white)
                if courier.totalCollect > 0 { Text("Mijozlardan olinadi: \(som(courier.totalCollect))").font(.system(size: 12)).foregroundStyle(Color(red: 1, green: 0.7, blue: 0.48)) }
            }
            Spacer()
            if courier.showEarnings {
                VStack(alignment: .trailing, spacing: 2) {
                    Text("Daromadingiz").font(.system(size: 12)).foregroundStyle(Color.white.opacity(0.7))
                    Text(som(courier.totalEarning)).font(.system(size: 20, weight: .heavy)).foregroundStyle(Cr.orange)
                }
            }
        }.padding(16).background(Cr.dark, in: RoundedRectangle(cornerRadius: 20))
    }
}

struct TaskCard: View {
    let a: CActive
    @State private var confirmRelease = false
    @EnvironmentObject private var courier: CourierModel
    private var toRest: Bool { a.canPickup == true }
    private func chip(_ t: String, _ c: Color) -> some View { Text(t).font(.system(size: 11, weight: .heavy)).foregroundStyle(c).padding(.horizontal, 8).padding(.vertical, 3).background(c.opacity(0.12), in: RoundedRectangle(cornerRadius: 8)) }
    private func pill(_ title: String, _ icon: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) { LgIcon(name: icon, color: Cr.orange, size: 18); Text(title).font(.system(size: 13, weight: .semibold)).foregroundStyle(Cr.orange) }
                .padding(.horizontal, 12).padding(.vertical, 8).background(Cr.orangeSoft, in: RoundedRectangle(cornerRadius: 12))
        }.buttonStyle(.plain)
    }
    private func stop(_ tag: String, _ c: Color, _ title: String, _ sub: String, current: Bool, done: Bool) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Text(done ? "✓" : "").font(.system(size: 11, weight: .bold)).foregroundStyle(.white).frame(width: 18, height: 18).background(done ? Cr.green : (current ? c : Cr.line), in: Circle()).padding(.top, 3)
            VStack(alignment: .leading, spacing: 1) {
                Text(tag.uppercased()).font(.system(size: 10, weight: .heavy)).tracking(1).foregroundStyle(current ? c : Cr.muted)
                Text(title).font(.system(size: 15, weight: .bold)).foregroundStyle(Cr.text)
                if !sub.isEmpty { Text(sub).font(.system(size: 13)).foregroundStyle(Cr.muted) }
            }
            Spacer(minLength: 0)
        }
    }
    private var etaLine: String {
        if toRest { return a.atRestaurant == true ? "Restoran yonida" : (a.etaMin.map { "~\($0) daq" } ?? "Restoran: …") }
        return a.nearCustomer == true ? "Mijoz yonida" : (a.etaMin.map { "~\($0) daq" } ?? (courier.routes[a.key]?.durationMin.map { "~\($0) daq" } ?? "Mijoz: …"))
    }
    var body: some View {
        CrCard {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("#" + (a.orderCode ?? "") + "  " + (a.restaurantName ?? "")).font(.system(size: 16, weight: .heavy)).foregroundStyle(Cr.text).lineLimit(1)
                    HStack(spacing: 8) {
                        chip(toRest ? "Restoranga" : "Mijozga", toRest ? Cr.orange : Cr.green)
                        Text(etaLine).font(.system(size: 15, weight: .heavy)).foregroundStyle(Cr.text)
                        if let d = a.distanceM { Text("• " + distText(d)).font(.system(size: 13)).foregroundStyle(Cr.muted) }
                    }
                }
                Spacer()
                if courier.showEarnings {
                    VStack(alignment: .trailing, spacing: 0) {
                        Text(som(a.earning)).font(.system(size: 20, weight: .heavy)).foregroundStyle(Cr.orange)
                        Text("sizning haq").font(.system(size: 11)).foregroundStyle(Cr.muted)
                    }
                }
            }
            MiniMapView(a: a, route: courier.routes[a.key], me: courier.myLoc).padding(.top, 12)
            HStack(spacing: 8) {
                let tLat = toRest ? a.restaurantLat : a.lat, tLng = toRest ? a.restaurantLng : a.lng
                let label = toRest ? (a.restaurantName ?? "Restoran") : ((a.customerName ?? "").isEmpty ? "Mijoz" : a.customerName!)
                if tLat != nil && tLng != nil {
                    pill("Navigator", "ic_map") { openNav(tLat, tLng, label) }
                    pill("Yandex", "ic_map") { openNav(tLat, tLng, label, yandex: true) }
                }
                if let p = toRest ? a.restaurantPhone : a.customerPhone, !p.isEmpty { pill("Qo'ng'iroq", "ic_phone") { dial(p) } }
            }.padding(.top, 10)
            stop("Restoran", Cr.green, a.restaurantName ?? "Restoran", a.restaurantAddress ?? "", current: toRest, done: !toRest).padding(.top, 14)
            if a.customerHidden == true {
                stop("Mijoz", Cr.orange, "Tuman: " + ((a.addressLabel ?? "").isEmpty ? "—" : a.addressLabel!),
                     "Ism, telefon va aniq manzil «Taomni oldim»dan keyin ochiladi" + (a.legToCustomerMin.map { " • restorandan mijozgacha ~\($0) daq" } ?? ""), current: false, done: false).padding(.top, 10)
            } else {
                stop("Mijoz", Cr.orange, (a.customerName ?? "").isEmpty ? "Mijoz" : a.customerName!, [a.addressLabel, a.addressNote].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " • "), current: true, done: false).padding(.top, 10)
                if let p = a.customerPhone, !p.isEmpty {
                    Button { dial(p) } label: {
                        HStack(spacing: 10) {
                            LgIcon(name: "ic_phone", color: Cr.green, size: 22)
                            VStack(alignment: .leading, spacing: 1) { Text(p).font(.system(size: 17, weight: .heavy)).foregroundStyle(Cr.text); Text("Bosing — mijozga qo'ng'iroq").font(.system(size: 12)).foregroundStyle(Cr.muted) }
                            Spacer()
                        }.padding(12).background(Cr.greenSoft, in: RoundedRectangle(cornerRadius: 14))
                    }.buttonStyle(.plain).padding(.top, 8)
                }
            }
            ForEach(Array((a.items ?? []).enumerated()), id: \.offset) { _, i in Text("• \(i.quantity ?? 0)× " + (i.name ?? "")).font(.system(size: 14)).foregroundStyle(Cr.text) }.padding(.top, 12)
            if let n = a.note, !n.isEmpty { Text("Izoh: " + n).font(.system(size: 13)).foregroundStyle(Cr.orangeDark).padding(.top, 4) }
            VStack(alignment: .leading, spacing: 2) {
                if let line = restaurantCashLine(a.payRestaurant, given: a.pickedUp == true) {
                    Text(line).font(.system(size: a.pickedUp == true ? 13 : 15, weight: .heavy)).foregroundStyle(a.pickedUp == true ? Cr.muted : Cr.green)
                }
                Text(collectLine(a.isPaid, a.collectAmount, paidText: "To'langan — mijozdan pul olinmaydi")).font(.system(size: 14, weight: .bold)).foregroundStyle(Cr.text)
                if a.freeDelivery == true && courier.showEarnings { Text("Mijozga yetkazish tekin — haqingizni LokmaGo to'laydi").font(.system(size: 12)).foregroundStyle(Cr.muted) }
            }.frame(maxWidth: .infinity, alignment: .leading).padding(12).background(Cr.orangeSoft, in: RoundedRectangle(cornerRadius: 14)).padding(.top, 10)
            if toRest && a.payRestaurant > 0 {
                Text("Taomni olayotganda restoranga \(som(a.payRestaurant)) naqd bering, keyin «Taomni oldim»ni bosing").font(.system(size: 13)).foregroundStyle(Cr.text)
                    .multilineTextAlignment(.center).frame(maxWidth: .infinity).padding(.top, 12)
            }
            if toRest { CrButton(title: "Taomni oldim", loading: courier.busy) { Task { await courier.pickup(a.key) } }.padding(.top, 12) }
            else { CrButton(title: "Topshirdim", loading: courier.busy, enabled: a.canDeliver ?? true) { Task { await courier.deliver(a.key) } }.padding(.top, 12) }
            // Taom olinmagan bo'lsa buyurtmadan voz kechish mumkin — buyurtma boshqa kuryerga o'tadi
            if toRest && a.pickedUp != true {
                if confirmRelease {
                    HStack(spacing: 8) {
                        Text("Aniq voz kechasizmi?").font(.system(size: 13)).foregroundStyle(Cr.text)
                        Spacer()
                        Button("Yo'q") { confirmRelease = false }.font(.system(size: 13, weight: .bold)).foregroundStyle(Cr.muted)
                        Button("Ha, qaytaraman") { confirmRelease = false; Task { await courier.release(a.key) } }.font(.system(size: 13, weight: .bold)).foregroundStyle(Cr.red)
                    }.padding(.top, 10)
                } else {
                    Button("Buyurtmadan voz kechish") { confirmRelease = true }.font(.system(size: 13, weight: .semibold)).foregroundStyle(Cr.muted)
                        .frame(maxWidth: .infinity).padding(.top, 10).disabled(courier.busy)
                }
            }
        }
    }
}

/// Mini-xarita (MapKit, kalit kerak emas): yo'l chizig'i + restoran + (taom olingach) mijoz + kuryer. Mijoz koordinatasini server oldin bermaydi.
struct MiniMapView: View {
    let a: CActive
    let route: CRoute?
    let me: CLoc?
    private func c(_ lat: Double?, _ lng: Double?) -> CLLocationCoordinate2D? { (lat != nil && lng != nil) ? CLLocationCoordinate2D(latitude: lat!, longitude: lng!) : nil }
    private var rest: CLLocationCoordinate2D? { c(a.restaurantLat, a.restaurantLng) }
    private var cust: CLLocationCoordinate2D? { a.customerHidden == true ? nil : c(a.lat, a.lng) }
    private var mine: CLLocationCoordinate2D? { c(me?.lat, me?.lng) }
    private var line: [CLLocationCoordinate2D] { (route?.points ?? []).filter { $0.count >= 2 }.map { CLLocationCoordinate2D(latitude: $0[0], longitude: $0[1]) } }
    private var mapKey: String { "\(a.key)-\(a.canPickup == true)-\(line.count)-\(mine != nil)" }
    var body: some View {
        Map(initialPosition: .automatic, interactionModes: []) {
            if line.count >= 2 { MapPolyline(coordinates: line).stroke(Cr.orange, lineWidth: 5) }
            if let r = rest { Marker("Restoran", systemImage: "fork.knife", coordinate: r).tint(Cr.green) }
            if let k = cust { Marker("Mijoz", systemImage: "house.fill", coordinate: k).tint(Cr.red) }
            if let m = mine { Marker("Siz", systemImage: "location.fill", coordinate: m).tint(.blue) }
        }
        .id(mapKey)                                                    // yo'l/holat o'zgarsa kamera qayta sig'diriladi
        .frame(height: 150).clipShape(RoundedRectangle(cornerRadius: 16))
        .allowsHitTesting(false)                                       // ro'yxat aylantirilganda xarita ushlab olmasin
    }
}

/// Mijozdan olinadigan JAMI naqd summa (yetkazish puli ajratilmaydi). Admin summani yashirgan bo'lsa server 0 yuboradi — faqat «naqd olinadi» yoziladi.
/// Naqd: kuryer taomni olayotganda restoranga TAOM pulini beradi (server 2026-12-18). nil — karta yoki eski buyurtma.
func restaurantCashLine(_ amount: Int64, given: Bool) -> String? {
    if amount <= 0 { return nil }
    return given ? "Restoranga berildi: \(som(amount))" : "Restoranga berasiz: \(som(amount)) naqd (taom puli)"
}

func collectLine(_ paid: Bool?, _ amount: Int64?, paidText: String) -> String {
    if paid == true { return paidText }
    if let a = amount, a > 0 { return "Mijozdan olinadi: \(som(a))" }
    return "Mijozdan naqd olinadi"
}
