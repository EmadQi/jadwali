#!/usr/bin/env bash
# اختبار التطبيق الجديد على محاكي أندرويد (من native.yml):
# استيراد نسخة احتياطية حقيقية، قتل التطبيق، التأكد إن كل شي باقي، فشل الحفظ، الهجري، شاشة الجدول والإعدادات،
# والاستخدام اليومي من الواجهة (مهمة و«تم» و«أخذتها») مع القتل، وفتح النسخة الموقّعة.
# الاستخدام: bash native/tests/e2e.sh app-debug.apk app-debug-androidTest.apk [jadwali-next.apk]
set -uo pipefail
DEBUG=$1; TESTAPK=$2; RELEASE=${3:-}
PKG=io.github.emadqi.jadwali.next
OUT=test-output; mkdir -p "$OUT"
fail=0
step() { echo; echo "== $*"; }
bad() { echo "✗ $*"; fail=1; }

run() {  # $1 = الاختبار، $2 = الصنف (الافتراضي StoreTest)
  adb shell am instrument -w -e class "io.github.emadqi.jadwali.${2:-StoreTest}#$1" "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/$1.txt" 2>&1
  if grep -q "^OK (" "$OUT/$1.txt"; then echo "✓ $1"; else cat "$OUT/$1.txt"; bad "$1"; fi
}

screen() {  # $1 = اسم الصورة، الباقي نصوص لازم تظهر
  local name=$1; shift
  adb shell am start -W -n "$PKG/io.github.emadqi.jadwali.MainActivity" > /dev/null
  local ok=""
  for i in $(seq 1 15); do
    sleep 1
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/$name.xml" > /dev/null 2>&1 || continue
    ok=1; for t in "$@"; do grep -qF "$t" "$OUT/$name.xml" || ok=""; done
    [ -n "$ok" ] && break
  done
  adb exec-out screencap -p > "$OUT/$name.png"
  if [ -n "$ok" ]; then echo "✓ الشاشة $name فيها: $*"; else bad "الشاشة $name ما فيها: $*"; fi
}

step "تثبيت"
adb install -r "$DEBUG" && adb install -r "$TESTAPK" || { echo "فشل التثبيت"; exit 1; }

step "استيراد نسخة حقيقية (مقفولة بكلمة سر) في قاعدة التطبيق"
run importRealBackup
step "قتل التطبيق، وبعدها البيانات لازم تكون كلها موجودة"
adb shell am force-stop "$PKG"
run survivesRestart
step "فشل الحفظ يطلع تنبيه"
run failedSaveShowsError

step "التاريخ الهجري مثل التطبيق القديم"
run sameAsOldApp HijriTest

step "شاشة الجدول بعد الاستيراد (نهاري وليلي)"
adb shell am force-stop "$PKG"
screen home "جدولي" "الخط الزمني" "الفجر" "إضافة مهمة"
adb shell am force-stop "$PKG"
adb shell cmd uimode night yes
screen home-dark "جدولي" "الفجر"
adb shell cmd uimode night no

step "شاشة الإعدادات"
adb shell am force-stop "$PKG"
screen home3 "الإعدادات"
xy=$(python3 -c '
import re,sys
x=open(sys.argv[1],encoding="utf-8").read()
m=re.search(r"content-desc=\"الإعدادات\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",x)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else None' "$OUT/home3.xml")
if [ -n "$xy" ]; then
  adb shell input tap $xy
  ok=""; for i in $(seq 1 10); do sleep 1; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/settings.xml" >/dev/null 2>&1
    grep -qF "المظهر" "$OUT/settings.xml" && grep -qF "حجم الجدول" "$OUT/settings.xml" && { ok=1; break; }; done
  adb exec-out screencap -p > "$OUT/settings.png"
  [ -n "$ok" ] && echo "✓ الإعدادات فيها «المظهر» و«حجم الجدول»" || bad "الإعدادات ما فيها «المظهر» و«حجم الجدول»"
else bad "ما لقيت زر الإعدادات"; fi

step "الاستخدام اليومي من الواجهة: إضافة مهمة، «تم»، «أخذتها»، وبعد القتل كله باقي"
adb shell am force-stop "$PKG"
run dailyUse UiTest
adb shell am force-stop "$PKG"
run dailyUseSurvivesRestart UiTest
adb shell am force-stop "$PKG"
screen daily "مهمة المحاكي" "دواء المحاكي"

if [ -n "$RELEASE" ] && [ -f "$RELEASE" ]; then
  step "النسخة الموقّعة (المصغّرة) تفتح"
  adb uninstall "$PKG.test" > /dev/null; adb uninstall "$PKG" > /dev/null
  adb install "$RELEASE" || bad "تثبيت النسخة الموقّعة"
  screen release "جدولي" "الخط الزمني" "إضافة مهمة"
fi

echo
[ $fail = 0 ] && echo "كل الاختبارات نجحت" || echo "فيه اختبارات فشلت"
exit $fail
