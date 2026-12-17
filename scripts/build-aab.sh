#!/usr/bin/env bash
# Google Play uchun IMZOLANGAN .aab + telefonga o'rnatiladigan .apk — BITTA buyruq, bir xil kalit va versiya (macOS / Linux):
#   scripts/build-aab.sh                       # versiya kodi avtomatik (YYMMDDHH: har doim oldingisidan katta)
#   VERSION_NAME=1.2.0 scripts/build-aab.sh    # ko'rinadigan versiya
#   KEYSTORE_PATH=~/.lokmago-signing/new-release-key/lokmago-release.jks scripts/build-aab.sh
# Parol EKRANDA KO'RINMAYDI va hech qayerga YOZILMAYDI (faqat shu jarayonning muhitida). Natija tekshiriladi:
# imzo (debug kalit emas), Play Console'dagi «Upload key» bilan solishtirish uchun SHA-256, ichida production server, test serverlar yo'q.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; cd "$ROOT"
say() { printf '\n\033[1m%s\033[0m\n' "$*"; }; die() { printf '\n\033[31mXATO: %s\033[0m\n' "$*" >&2; exit 1; }

# ---- JDK 17+ va Android SDK ----
if [ -z "${JAVA_HOME:-}" ]; then
  for j in "$HOME/tools/jdk-21/Contents/Home" "$HOME/tools/jdk-21" "/Applications/Android Studio.app/Contents/jbr/Contents/Home"; do
    [ -x "$j/bin/java" ] && { export JAVA_HOME="$j"; break; }
  done
fi
[ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ] || die "JDK topilmadi (JAVA_HOME ni o'rnating yoki Android Studio'ni o'rnating)"
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
[ -d "$ANDROID_HOME/platforms" ] || die "Android SDK topilmadi: $ANDROID_HOME (Android Studio -> SDK Manager)"
[ -f app/google-services.json ] || die "app/google-services.json yo'q — bunday ilovaga push kelmaydi"

# ---- Kalit (Play Console -> Ilova yaxlitligi -> «Upload key certificate» SHA-256 bilan bir xil bo'lishi SHART) ----
# Manba tartibi: muhit o'zgaruvchilari -> ENV_FILE (standart: ./env.properties, git'da yo'q) -> so'rash.
ENV_FILE="${ENV_FILE:-$ROOT/env.properties}"
prop() { [ -f "$ENV_FILE" ] && sed -n "s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" "$ENV_FILE" | tail -1 | tr -d '\r' || true; }
[ -f "$ENV_FILE" ] && echo "Sozlamalar: $ENV_FILE"
KS="${KEYSTORE_PATH:-$(prop KEYSTORE_PATH)}"; KS="${KS/#\~/$HOME}"
ALIAS="${KEY_ALIAS:-$(prop KEY_ALIAS)}"; ALIAS="${ALIAS:-lokmago}"
KEYSTORE_PASSWORD="${KEYSTORE_PASSWORD:-$(prop KEYSTORE_PASSWORD)}"
KEY_PASSWORD="${KEY_PASSWORD:-$(prop KEY_PASSWORD)}"
if [ -z "$KS" ]; then
  KEYS=(); for k in "$HOME"/.lokmago-signing/*.jks "$HOME"/.lokmago-signing/*/*.jks; do [ -f "$k" ] && KEYS+=("$k"); done   # bash 3.2 (macOS): mapfile yo'q
  [ ${#KEYS[@]} -gt 0 ] || die "Kalit topilmadi (~/.lokmago-signing). scripts/generate-keystore.sh bilan yarating"
  if [ ${#KEYS[@]} -eq 1 ]; then KS="${KEYS[0]}"; else
    echo "Qaysi kalit Play Console'da ro'yxatdan o'tgan? (SHA-256 ni Play Console bilan solishtiring)"
    for i in "${!KEYS[@]}"; do echo "  $((i+1))) ${KEYS[$i]}"; done
    read -r -p "Raqam: " n; KS="${KEYS[$((n-1))]:-}"
  fi
fi
[ -f "$KS" ] || die "Kalit fayli yo'q: $KS"
fp() { printf '\n' | keytool -list -v -keystore "$1" 2>/dev/null | awk '/SHA256:/{print $2; exit}'; }
say "Kalit: $KS  (alias: $ALIAS)"
echo "SHA-256: $(fp "$KS")"
for other in "$HOME"/.lokmago-signing/*.jks "$HOME"/.lokmago-signing/*/*.jks; do
  [ -f "$other" ] && [ "$other" != "$KS" ] && echo "  (boshqa kalit ham bor: $other  SHA-256: $(fp "$other"))"
done
echo "Play Console'dagi «Upload key certificate» SHA-256 shu bilan BIR XIL bo'lsin. Boshqasi kerak bo'lsa: KEYSTORE_PATH=... scripts/build-aab.sh"
if [ -z "${KEYSTORE_PASSWORD:-}" ]; then read -r -s -p "Kalit paroli: " KEYSTORE_PASSWORD; echo; fi
[ -n "$KEYSTORE_PASSWORD" ] || die "Parol bo'sh"
keytool -list -keystore "$KS" -storepass "$KEYSTORE_PASSWORD" -alias "$ALIAS" >/dev/null 2>&1 || die "Parol noto'g'ri yoki '$ALIAS' nomli kalit yo'q"

# ---- Versiya: Play bir xil versionCode'ni qabul qilmaydi ----
VC="${VERSION_CODE:-$(date -u +%y%m%d%H)}"
VN="${VERSION_NAME:-1.1.0}"
[ "$VC" -le 2100000000 ] || die "VERSION_CODE juda katta (Play chegarasi 2100000000)"

export KEYSTORE_PATH="$KS" KEY_ALIAS="$ALIAS" KEYSTORE_PASSWORD KEY_PASSWORD="${KEY_PASSWORD:-$KEYSTORE_PASSWORD}"
export VERSION_CODE="$VC" VERSION_NAME="$VN"
export PROD_API_HOST="${PROD_API_HOST:-apilokma.poppolizol.uz}"
export API_URL="${API_URL:-https://$PROD_API_HOST}" SOCKET_URL="${SOCKET_URL:-https://$PROD_API_HOST}"
export API_PATH_PREFIX="${API_PATH_PREFIX:-api/}" SOCKET_PATH="${SOCKET_PATH:-/socket.io/}"

say "Yig'ilmoqda: LGO Business $VN (kod $VC) -> $API_URL"
# AAB (Play) va APK (to'g'ridan-to'g'ri o'rnatish) — BITTA yig'ishda: bir xil kod, kalit, versiya va server
./gradlew --no-daemon :app:bundleRelease :app:assembleRelease
APK="app/build/outputs/apk/release/app-release.apk"
[ -f "$APK" ] || die "APK topilmadi: $APK (imzolanmagan bo'lsa nomi app-release-unsigned.apk bo'ladi)"

AAB="app/build/outputs/bundle/release/app-release.aab"
[ -f "$AAB" ] || die "AAB topilmadi: $AAB"

say "Tekshiruv"
fail=0
# Imzo: AAB'ni imzolagan sertifikat AYNAN tanlangan kalitniki bo'lishi shart (jarsigner ba'zi JDK'larda yo'q — keytool har doim bor)
want="$(fp "$KS")"
got="$(keytool -printcert -jarfile "$AAB" 2>/dev/null | awk '/SHA256:/{print $2; exit}')"
if [ -z "$got" ]; then echo "FAIL: AAB imzolanmagan"; fail=1
elif [ "$got" != "$want" ]; then echo "FAIL: AAB boshqa kalit bilan imzolangan ($got)"; fail=1
else echo "ok:   imzo — tanlangan kalit ($got)"; fi
keytool -printcert -jarfile "$AAB" 2>/dev/null | grep -qi "CN=Android Debug" && { echo "FAIL: DEBUG kalit bilan imzolangan"; fail=1; }
if command -v jarsigner >/dev/null 2>&1; then
  jarsigner -verify "$AAB" 2>&1 | grep -q "jar verified" && echo "ok:   jarsigner: fayl butun" || { echo "FAIL: jarsigner tasdiqlamadi (fayl buzilgan?)"; fail=1; }
fi
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
unzip -q "$AAB" 'base/dex/*' -d "$T"
grep -aq "https://$PROD_API_HOST" "$T"/base/dex/*.dex && echo "ok:   server: https://$PROD_API_HOST" || { echo "FAIL: https://$PROD_API_HOST topilmadi"; fail=1; }
# Faqat MANZIL ko'rinishidagi test serverlar. Bitta «localhost» so'zi kutubxonalarda (Socket.IO/OkHttp standart qiymati) bor — u xato emas.
# `|| true`: moslik topilmasa grep 1 qaytaradi — `set -e -o pipefail` skriptni jimgina to'xtatardi («TAYYOR» chiqmasdi)
bad="$(cat "$T"/base/dex/*.dex | grep -aoE "(https?|wss?)://(localhost|127\.0\.0\.1|10\.0\.2\.2|[A-Za-z0-9.-]*ngrok[A-Za-z0-9.-]*|api-test[A-Za-z0-9.-]*)[^[:space:]\"]{0,40}" | sort -u | head -5 || true)"
if [ -n "$bad" ]; then echo "FAIL: test server manzili bor:"; echo "$bad" | sed 's/^/      /'; fail=1; else echo "ok:   test server manzillari yo'q"; fi
# APK: imzo AAB bilan BIR XIL kalitdan (apksigner — Android SDK build-tools ichida); ichida ham production server
AS="$(ls -d "$ANDROID_HOME"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)"
if [ -n "$AS" ]; then
  apkfp="$("$AS" verify --print-certs "$APK" 2>/dev/null | awk -F': ' '/certificate SHA-256 digest/{print toupper($2); exit}' || true)"
  wantn="$(echo "$want" | tr -d ':' | tr 'a-f' 'A-F')"
  if [ -z "$apkfp" ]; then echo "FAIL: APK imzolanmagan"; fail=1
  elif [ "$apkfp" != "$wantn" ]; then echo "FAIL: APK boshqa kalit bilan imzolangan"; fail=1
  else echo "ok:   APK imzosi — AAB bilan bir xil kalit"; fi
else echo "eslatma: apksigner topilmadi — APK imzosi tekshirilmadi"; fi
mkdir -p "$T/apk"; unzip -q "$APK" 'classes*.dex' -d "$T/apk"
grep -aq "https://$PROD_API_HOST" "$T"/apk/classes*.dex && echo "ok:   APK server: https://$PROD_API_HOST" || { echo "FAIL: APK ichida https://$PROD_API_HOST yo'q"; fail=1; }
# R8: kuryer javob turlari saqlangan bo'lishi SHART. Aks holda Retrofit imzosi Continuation<Object> bo'lib qoladi va
# «Qabul qilish»/«Taomni oldim» IllegalArgumentException beradi (2026-12-18 hodisasi). Qoida: app/proguard-rules.pro
for t in CAcceptRes CPickupRes COfferDto CActiveDto; do
  if grep -aq "Luz/lokmago/restaurant/courier/$t;" "$T"/apk/classes*.dex; then :; else echo "FAIL: APK ichida kuryer turi $t yo'q (R8 o'chirgan) — qabul qilish ishlamaydi"; fail=1; fi
done
[ "$fail" = 0 ] && echo "ok:   kuryer API javob turlari saqlangan (qabul qilish / taomni oldim)"
[ "$fail" = 0 ] || die "Tekshiruvdan o'tmadi — bu fayllarni YUKLAMANG / tarqatmang"

OUT="$ROOT/../LGO-Business-$VN-$VC.aab"; OUTAPK="$ROOT/../LGO-Business-$VN-$VC.apk"
cp "$AAB" "$OUT"; cp "$APK" "$OUTAPK"
DIR="$(cd "$(dirname "$OUT")" && pwd)"
say "TAYYOR (ikkalasi bir xil versiya $VN / $VC):"
echo "  AAB (Google Play):          $DIR/$(basename "$OUT")  ($(du -h "$OUT" | cut -f1))"
echo "  APK (telefonga o'rnatish):  $DIR/$(basename "$OUTAPK")  ($(du -h "$OUTAPK" | cut -f1))"
echo "Imzo SHA-256: $want  <- Play Console «Upload key» bilan solishtiring"
echo "Play Console -> Ilova -> Test / Production -> Yangi reliz -> shu .aab ni yuklang."
