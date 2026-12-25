#!/usr/bin/env bash
# التبديل على المحاكي: التطبيق القديم الحقيقي (آخر إصدار) فيه بيانات سنتين، نثبّت الجديد فوقه، وكل عنصر لازم ينتقل كما هو.
# الاستخدام: bash native/tests/switch.sh old.apk jadwali.apk
set -uo pipefail
PKG=io.github.emadqi.jadwali; OUT=test-output; mkdir -p "$OUT"; fail=0
D=/data/data/$PKG; F=$D/files/save-mirror.json
bad() { echo "✗ $*"; fail=1; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
echo; echo "== التبديل من التطبيق القديم"
adb root > /dev/null; sleep 3; adb wait-for-device; adb shell id -u | grep -q '^0' || { bad "المحاكي ما يعطي root"; exit 1; }
adb uninstall $PKG > /dev/null 2>&1
adb install "$1" > /dev/null || { bad "تثبيت القديم"; exit 1; }
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $PKG/.MainActivity > /dev/null; sleep 12
adb shell am force-stop $PKG
# نحط البيانات في ملف القديم بوقت أحدث، والقديم نفسه يقراها ويحفظها من جديد (فالملف اللي بعدها من كوده هو)
T=$(( $(adb shell date +%s | tr -d '\r') * 1000 ))
{ echo "$T"; sed 's/demo-/real-/g' native/app/src/test/resources/backup-plain.json; } > /tmp/seed.json
adb push /tmp/seed.json $F > /dev/null
adb shell "chown \$(stat -c %u:%g $D/files) $F; restorecon $F"
adb shell am start -W -n $PKG/.MainActivity > /dev/null
for i in $(seq 40); do sleep 1; t=$(adb shell "head -n 1 $F" | tr -d '\r'); [ "$t" != "$T" ] && break; done
[ "$t" != "$T" ] || bad "القديم ما قرأ البيانات"
sleep 4; shot switch-old
adb pull $F /tmp/old.json > /dev/null
adb logcat -c
adb install -r "$2" || { bad "الجديد ما تثبّت فوق القديم"; exit 1; }
sleep 12
adb shell dumpsys alarm | grep -E "Alarm\{.* $PKG" > /tmp/alarms.txt
[ -s /tmp/alarms.txt ] && echo "✓ التنبيه الجاي محطوط قبل ما ينفتح التطبيق" || bad "ما فيه منبّه بعد التبديل"
cat > /tmp/cmp.py <<'EOF'
import json,sqlite3,sys
old=json.loads(open('/tmp/old.json',encoding='utf-8').read().split('\n',1)[1])
db=sqlite3.connect('/tmp/db/jadwali.db'); ok=True
for k in ['schedules','tasks','categories','meds','medLog','appointments','measures']:
    new=[json.loads(r[0]) for r in db.execute('select json from item where kind=? order by pos',(k,))]
    same=new==old[k]; ok&=same; print('✓' if same else '✗',k,len(old[k]),len(new))
kv={k:json.loads(v) for k,v in db.execute('select key,json from kv')}
for k in ['activeSchedule','done','measureReminders']:
    same=kv.get(k)==old[k]; ok&=same; print('✓' if same else '✗',k)
diff={k for k,v in old['settings'].items() if kv['settings'].get(k)!=v}; ok&=not diff; print('✓' if not diff else '✗','settings',diff or '')
sys.exit(not ok)
EOF
check() { rm -rf /tmp/db; mkdir /tmp/db; for x in jadwali.db jadwali.db-wal jadwali.db-shm; do adb pull $D/databases/$x /tmp/db/ > /dev/null 2>&1; done; python3 /tmp/cmp.py || bad "$1"; }
check "البيانات اختلفت بعد التبديل (قبل الفتح)"
see() {  # اسم الصورة ثم نصوص لازم تظهر
  local n=$1 ok="" i t; shift
  adb shell am start -W -n $PKG/.MainActivity > /dev/null
  for i in $(seq 15); do sleep 1; adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/$n.xml" > /dev/null 2>&1 || continue
    ok=1; for t in "$@"; do grep -qF "$t" "$OUT/$n.xml" || ok=""; done; [ -n "$ok" ] && break; done
  shot $n; [ -n "$ok" ] && echo "✓ الشاشة $n فيها: $*" || bad "الشاشة $n ما فيها: $*"
}
see switch "انتقلت بياناتك" "حسناً"
b=$(grep -o 'text="حسناً"[^>]*bounds="[^"]*"' "$OUT/switch.xml" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' '); set -- $b
[ $# -eq 4 ] && adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 2
adb shell am force-stop $PKG
see switch-home "جدولي" "خط زمني" "إضافة مهمة"
grep -q "انتقلت بياناتك" "$OUT/switch-home.xml" && bad "الرسالة رجعت بعد إغلاقها"
check "البيانات اختلفت بعد إعادة الفتح"
adb logcat -d | grep -E "FATAL EXCEPTION|sync failed|JadwaliReminders.*(replaced|receiver)|widget refresh failed" | head -3 | grep . && bad "أخطاء في السجل"
[ $fail = 0 ] && echo "✓ التبديل نجح"
exit $fail
