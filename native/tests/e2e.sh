#!/usr/bin/env bash
# اختبار التطبيق الجديد على محاكي أندرويد (من native.yml):
# استيراد نسخة احتياطية حقيقية، قتل التطبيق، التأكد إن كل شي باقي، فشل الحفظ، وفتح الشاشة (debug ثم release الموقّعة).
# الاستخدام: bash native/tests/e2e.sh app-debug.apk app-debug-androidTest.apk [jadwali-next.apk]
set -uo pipefail
DEBUG=$1; TESTAPK=$2; RELEASE=${3:-}
PKG=io.github.emadqi.jadwali.next
OUT=test-output; mkdir -p "$OUT"
fail=0
step() { echo; echo "== $*"; }
bad() { echo "✗ $*"; fail=1; }

run() {
  adb shell am instrument -w -e class "io.github.emadqi.jadwali.StoreTest#$1" "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/$1.txt" 2>&1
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

step "الشاشة بعد الاستيراد (نهاري وليلي)"
adb shell am force-stop "$PKG"
screen home "سجل الجرعات" "1599" "2994" "استيراد نسخة احتياطية"
adb shell am force-stop "$PKG"
adb shell cmd uimode night yes
screen home-dark "سجل الجرعات" "1599"
adb shell cmd uimode night no

if [ -n "$RELEASE" ] && [ -f "$RELEASE" ]; then
  step "النسخة الموقّعة (المصغّرة) تفتح"
  adb uninstall "$PKG.test" > /dev/null; adb uninstall "$PKG" > /dev/null
  adb install "$RELEASE" || bad "تثبيت النسخة الموقّعة"
  screen release "ما فيه بيانات للحين" "استيراد نسخة احتياطية"
fi

echo
[ $fail = 0 ] && echo "كل الاختبارات نجحت" || echo "فيه اختبارات فشلت"
exit $fail
