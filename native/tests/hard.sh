#!/bin/bash
# فحص المتانة على المحاكي (من security.yml): بيانات تالفة ومتطرفة، والقتل أثناء الحفظ، وتغيير المنطقة الزمنية. يفشل لو انهار التطبيق أو توقفت التنبيهات.
bad=0
PKG=io.github.emadqi.jadwali.next
T="$PKG.test/androidx.test.runner.AndroidJUnitRunner"; C=io.github.emadqi.jadwali.HardSeed
adb install -r "$1" > /dev/null && adb install -r "$2" > /dev/null || { echo "فشل التثبيت"; exit 1; }
adb shell settings put global hide_error_dialogs 1
t() { local m=$1; shift; adb shell am instrument -w "$@" -e class "$C#$m" "$T" > /tmp/t.txt 2>&1; if grep -q "^OK (" /tmp/t.txt; then echo "  ✓ $m"; else bad=1; echo "  ✗ $m"; grep -m3 -E "Error|Exception" /tmp/t.txt; fi; }
open() {  # يفتح التطبيق الحقيقي مرتين (الثانية تكشف القفل المتكرر)
  for i in 1 2; do
    adb shell am force-stop $PKG; adb logcat -c
    adb shell am start -W -n $PKG/io.github.emadqi.jadwali.MainActivity > /dev/null; sleep 5
    if [ -n "$(adb shell pidof $PKG)" ] && ! adb logcat -d | grep -q "FATAL EXCEPTION"; then r="يعمل"; else r="انهار"; bad=1; fi
    echo "  فتح $i: $r"
  done
  adb logcat -d | grep -E "FATAL EXCEPTION" -A2 | grep -vE "FATAL|Process:" | head -1 | cut -c1-200
  if adb logcat -d | grep -E "sync failed|ANR in" | head -2 | cut -c1-160 | grep .; then bad=1; fi
}
while read -r -u 3 case tab htab view; do
  echo "== $case ($tab $htab $view)"
  adb shell am force-stop $PKG
  t seed -e case $case -e tab $tab -e htab $htab ${view:+-e view $view}
  open
  [ "$case" = ok ] && [ "$tab" = schedule ] && { echo "  اسم الدواء في سجل الجوال: $(adb logcat -d | grep -c SECRETMED)"; }
done 3<<'LIST'
ok schedule meds timeline
ok health meds
med-date schedule meds timeline
med-date health meds
med-start health meds
med-time schedule meds timeline
appt-date schedule meds timeline
appt-date health appts
appt-time health appts
measure-at health measures
measure-value health measures
measure-every health measures
gps schedule meds timeline
color schedule meds timeline
color health meds
long schedule meds timeline
long schedule meds grid
long health meds
long health appts
many schedule meds timeline
many schedule meds grid
LIST
echo "== تغيير المنطقة الزمنية"
adb shell am force-stop $PKG; t seed -e case ok -e tab schedule -e htab meds
for z in Pacific/Kiritimati America/Los_Angeles Asia/Riyadh; do adb shell cmd alarm set-timezone $z; echo "  $(adb shell getprop persist.sys.timezone)"; open; done
adb shell am force-stop $PKG; t same
echo "== القتل أثناء الحفظ (5 مرات)"
for i in 1 2 3 4 5; do
  adb shell am force-stop $PKG; t seed -e case ok -e tab schedule -e htab meds
  adb shell am instrument -w -e class "$C#saveForever" "$T" > /dev/null 2>&1 & sleep $((4 + i))
  adb shell am force-stop $PKG; wait
  t afterKill; echo "  $(adb exec-out cat /sdcard/Android/data/$PKG/files/hard-kill.txt)"
done
[ $bad = 0 ] && echo "كل تجارب المتانة نجحت" || echo "فيه تجارب فشلت"
exit $bad
