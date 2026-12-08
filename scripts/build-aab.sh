#!/usr/bin/env bash
# Google Play uchun IMZOLANGAN .aab — bitta buyruq (macOS / Linux):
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
./gradlew --no-daemon :app:bundleRelease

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
bad="$(cat "$T"/base/dex/*.dex | grep -aoE "(https?|wss?)://(localhost|127\.0\.0\.1|10\.0\.2\.2|[A-Za-z0-9.-]*ngrok[A-Za-z0-9.-]*|api-test[A-Za-z0-9.-]*)[^[:space:]\"]{0,40}" | sort -u | head -5)"
if [ -n "$bad" ]; then echo "FAIL: test server manzili bor:"; echo "$bad" | sed 's/^/      /'; fail=1; else echo "ok:   test server manzillari yo'q"; fi
[ "$fail" = 0 ] || die "Tekshiruvdan o'tmadi — bu faylni Play'ga YUKLAMANG"

OUT="$ROOT/../LGO-Business-$VN-$VC.aab"
cp "$AAB" "$OUT"
say "TAYYOR: $(cd "$(dirname "$OUT")" && pwd)/$(basename "$OUT")  ($(du -h "$OUT" | cut -f1))"
echo "Imzo SHA-256: $want  <- Play Console «Upload key» bilan solishtiring"
echo "Play Console -> Ilova -> Test / Production -> Yangi reliz -> shu .aab ni yuklang."
