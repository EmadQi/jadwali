#!/usr/bin/env bash
# اختبار التطبيق الجديد على محاكي أندرويد (من native.yml):
# استيراد نسخة احتياطية حقيقية، قتل التطبيق، التأكد إن كل شي باقي، فشل الحفظ، الهجري، شاشة الجدول والإعدادات،
# والاستخدام اليومي من الواجهة (مهمة و«تم» و«أخذتها») مع القتل، وصحتي (الأدوية والأرشيف والسجل)، والتنبيهات، وفتح النسخة الموقّعة.
# الاستخدام: bash native/tests/e2e.sh app-debug.apk app-debug-androidTest.apk [jadwali-next.apk]
set -uo pipefail
DEBUG=$1; TESTAPK=$2; RELEASE=${3:-}
PKG=io.github.emadqi.jadwali.next
OUT=test-output; mkdir -p "$OUT"
fail=0
step() { echo; echo "== $*"; }
bad() { echo "✗ $*"; fail=1; }

# نافذة «X isn't responding» من تطبيقات المحاكي نفسه (مثل Pixel Launcher) تطلع أحياناً فوق جدولي
# حتى مع hide_error_dialogs: نضغط «Wait» فيها. ترجع 0 لو لقتها وقفلتها.
close_anr() {
  adb shell uiautomator dump /sdcard/anr.xml > /dev/null 2>&1 || return 1
  local x; x=$(adb exec-out cat /sdcard/anr.xml 2>/dev/null)
  echo "$x" | grep -q "isn't responding" || return 1
  local b; b=$(echo "$x" | grep -o 'text="Wait"[^>]*bounds="[^"]*"' | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  set -- $b
  if [ $# -eq 4 ]; then adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); else adb shell input keyevent KEYCODE_BACK; fi
  echo "(قفلت نافذة خطأ من المحاكي)"; sleep 1; return 0
}

run() {  # $1 = الاختبار، $2 = الصنف (الافتراضي StoreTest). لو فشل ولقينا نافذة خطأ المحاكي، نقفلها ونعيده مرة
  local try
  for try in 1 2; do
    close_anr
    adb shell am instrument -w -e class "io.github.emadqi.jadwali.${2:-StoreTest}#$1" "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/$1.txt" 2>&1
    if grep -q "^OK (" "$OUT/$1.txt"; then echo "✓ $1"; return; fi
    [ $try = 1 ] && close_anr && { echo "(أعيد $1 بعد نافذة الخطأ)"; continue; }
    break
  done
  cat "$OUT/$1.txt"; bad "$1"
}

# خلل معروف معروض على عماد ولم يقرر بعد إصلاحه: يظهر في النتيجة بوضوح ولا يوقفها. بعد الإصلاح يتحول إلى run
known() {  # $1 = الاختبار، $2 = الصنف، $3 = الوصف، $4 = نص الفشل المتوقع (أي فشل غيره = خطأ جديد)
  close_anr
  adb shell am instrument -w -e class "io.github.emadqi.jadwali.$2#$1" "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/$1.txt" 2>&1
  if grep -q "^OK (" "$OUT/$1.txt"; then bad "$1 صار ينجح: حوّله من known إلى run"
  elif grep -q "$4" "$OUT/$1.txt"; then echo "! خلل معروف بانتظار قرار عماد: $3"
  else cat "$OUT/$1.txt"; bad "$1 فشل لسبب غير الخلل المعروف"; fi
}

screen() {  # $1 = اسم الصورة، الباقي نصوص لازم تظهر
  local name=$1; shift
  adb shell am start -W -n "$PKG/io.github.emadqi.jadwali.MainActivity" > /dev/null
  local ok=""
  for i in $(seq 1 15); do
    sleep 1
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/$name.xml" > /dev/null 2>&1 || continue
    grep -q "isn't responding" "$OUT/$name.xml" && { close_anr; continue; }
    ok=1; for t in "$@"; do grep -qF "$t" "$OUT/$name.xml" || ok=""; done
    [ -n "$ok" ] && break
  done
  adb exec-out screencap -p > "$OUT/$name.png"
  if [ -n "$ok" ]; then echo "✓ الشاشة $name فيها: $*"; else bad "الشاشة $name ما فيها: $*"; fi
}

ui() { adb shell uiautomator dump /sdcard/t.xml > /dev/null 2>&1 && adb exec-out cat /sdcard/t.xml 2>/dev/null; }
tap() {  # يضغط أول عنصر text أو content-desc يطابق النمط $1، وينتظره لين 20 ثانية
  local i b
  for i in $(seq 1 10); do
    b=$(ui | tr '>' '\n' | grep -E "(text|content-desc)=\"($1)\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
    set -- "$1" $b
    if [ $# -eq 5 ]; then adb shell input tap $(( ($2 + $4) / 2 )) $(( ($3 + $5) / 2 )); sleep 2; return 0; fi
    set -- "$1"; close_anr || sleep 1
  done
  echo "ما لقيت: $1"; return 1
}
release_scan() {  # من الواجهة: صحتي > إضافة دواء > صوّر العلبة > من الصور. النموذج ممكن ما ينزل في المحاكي، بس «صار خطأ» = المكتبة مكسورة
  local x="" i try
  adb push native/tests/box.png /sdcard/Pictures/box.png > /dev/null
  adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null 2>&1
  adb logcat -c
  if tap "صحتي" && tap "إضافة دواء" && tap "صوّر العلبة"; then
    for try in 1 2 3; do
      tap "من الصور" && tap "(Photo|Media|Image|صورة).*(taken|20[0-9][0-9]).*" || break
      # أندرويد 17: الصورة تتحدد بس، ولازم «Done» بعدها
      if ui | grep -q 'text="Done"'; then tap "Done"; fi
      for i in $(seq 1 20); do
        x=$(ui); echo "$x" | grep -qE "يتجهّز|صار خطأ|راجع المعلومات|ما قدرت أقرأ" && break; sleep 1
      done
      echo "$x" | grep -q "يتجهّز" || break
      sleep 20
    done
  fi
  adb exec-out screencap -p > "$OUT/release-scan.png"; ui > "$OUT/release-scan.xml"
  adb logcat -d -s JadwaliScan:W | tail -25
  if echo "$x" | grep -q "صار خطأ"; then bad "قراءة العلبة في النسخة المصغّرة: صار خطأ"
  elif echo "$x" | grep -qi "PANADOL"; then echo "✓ قرأ العلبة في النسخة المصغّرة"
  elif echo "$x" | grep -q "يتجهّز"; then echo "✓ المكتبة تشتغل في النسخة المصغّرة، والنموذج ما نزل في المحاكي"
  else bad "تصوير العلبة في النسخة المصغّرة: ما وصل لنتيجة"; grep -oE '(text|content-desc)="[^"]+"' "$OUT/release-scan.xml" | head -40; fi
}

step "تجهيز المحاكي"
# نافذة «X isn't responding» من تطبيقات المحاكي نفسه (مثل Pixel Launcher) تغطّي الشاشة وتفشّل الصور والضغط
adb shell settings put global hide_error_dialogs 1
adb shell settings put global anr_show_background 0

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
screen home "جدولي" "خط زمني" "الفجر" "إضافة مهمة"
adb shell am force-stop "$PKG"
adb shell cmd uimode night yes
screen home-dark "جدولي" "الفجر"
adb shell cmd uimode night no

step "الإعدادات: تنفتح، و«حجم الجدول» ينحفظ"
adb shell am force-stop "$PKG"
run settingsSave UiTest

step "التصاميم: زجاج وقهوة ورمل من الإعدادات، كل واحد ينحفظ ويتصوّر نهاري وليلي"
for d in Zujaj Qahwa Raml; do
  adb shell am force-stop "$PKG"
  run design$d UiTest
  adb shell am force-stop "$PKG"
  screen "design-$d" "جدولي" "الفجر" "إضافة مهمة"
  adb shell am force-stop "$PKG"
  adb shell cmd uimode night yes
  screen "design-$d-dark" "جدولي" "الفجر"
  adb shell cmd uimode night no
done

step "الاستخدام اليومي من الواجهة: إضافة مهمة، «تم»، «أخذتها»، وبعد القتل كله باقي"
adb shell am force-stop "$PKG"
run dailyUse UiTest
adb shell am force-stop "$PKG"
run dailyUseSurvivesRestart UiTest
adb shell am force-stop "$PKG"
screen daily "مهمة المحاكي" "دواء المحاكي"

step "صحتي من الواجهة: «أخذت»، إضافة دواء، إيقافه للأرشيف، وسجل الأدوية، وبعد القتل كله باقي"
adb shell am force-stop "$PKG"
run healthUse UiTest
adb shell am force-stop "$PKG"
run healthSurvivesRestart UiTest
adb shell am force-stop "$PKG"
screen health "صحتي" "جرعات اليوم" "دواء المحاكي" "سجل الأدوية" "إضافة دواء"
adb shell am force-stop "$PKG"
adb shell cmd uimode night yes
screen health-dark "صحتي" "جرعات اليوم"
adb shell cmd uimode night no

step "القياسات والمواعيد من الواجهة: قراءة ضغط وموعد، وبعد القتل باقين"
adb shell am force-stop "$PKG"
run measuresAndAppts UiTest
adb shell am force-stop "$PKG"
screen appts "صحتي" "القادمة" "موعد المحاكي" "إضافة موعد"
adb shell am force-stop "$PKG"
adb shell cmd uimode night yes
screen appts-dark "صحتي" "موعد المحاكي"
adb shell cmd uimode night no

step "المدخلات الخاطئة من الواجهة: رسالة واضحة، ولا شيء خاطئ ينحفظ، والصحيح يبقى بعد القتل (docs/CHECK.md)"
for t in medForm measureForm apptForm settingsForms; do adb shell am force-stop "$PKG"; run $t InputTest; done
adb shell am force-stop "$PKG"
known arabicDigits InputTest "القياسات: الأرقام العربية (١٢٥) ما تنحفظ، وتطلع «اكتب قيمة»" "الأرقام العربية ما انحفظت"
adb shell am force-stop "$PKG"
run taskForm InputTest
adb shell am force-stop "$PKG"
run savedSurvivesRestart InputTest
for f in input-task input-med input-measure input-arabic settings; do
  adb exec-out cat "/sdcard/Android/data/$PKG/files/$f.png" > "$OUT/$f.png" && [ -s "$OUT/$f.png" ] || bad "صورة $f ما طلعت"
done

step "القياسات بالبيانات التجريبية (الرسم ينرسم)"
adb shell am force-stop "$PKG"
run measuresDemo UiTest
adb shell am force-stop "$PKG"
screen measures "صحتي" "الضغط" "الوزن" "mmHg"

step "طرق العرض: بطاقات وأسبوعي وقائمة (بالبيانات التجريبية)"
for v in Cards:cards:"الصباح" Grid:grid:"الأحد" List:list:"الفجر"; do
  IFS=: read -r name id text <<< "$v"
  adb shell am force-stop "$PKG"
  run "view$name" UiTest
  adb shell am force-stop "$PKG"
  screen "view-$id" "جدولي" "$text"
done
adb shell am force-stop "$PKG"
adb shell cmd uimode night yes
screen view-list-dark "جدولي" "الفجر"
adb shell cmd uimode night no

step "بطاقة الجرعة: تنبيه الصلاحية يظهر على كل العروض والتصاميم"
adb shell am force-stop "$PKG"
run expiryNeverHidden CardTest

step "اسم التطبيق ما يتداخل مع التاريخ (التصاميم الثلاثة، نهاري وليلي، وتكبير الخط)"
adb shell am force-stop "$PKG"
run titleClearOfDate BrandTest
adb logcat -d | grep -o "BRAND .*" | tail -24
run brandSheet BrandTest
adb exec-out run-as "$PKG" cat files/brand.png > "$OUT/brand.png"

step "البحث"
adb shell am force-stop "$PKG"
run searchFinds UiTest

step "التصدير صورة وPDF (اليوم والأسبوع)"
adb shell am force-stop "$PKG"
run exportFiles UiTest
for f in export-day export-pdf export-week; do
  adb exec-out cat "/sdcard/Android/data/$PKG/files/$f.png" > "$OUT/$f.png" && [ -s "$OUT/$f.png" ] && echo "✓ $f" || bad "ملف $f ما طلع"
done

step "البيانات التجريبية: تحميل، وقتل، ومسح، وبيانات المستخدم ترجع كما هي"
adb shell am force-stop "$PKG"
run demoLoad UiTest
adb shell am force-stop "$PKG"
screen demo "جدولي" "بيانات تجريبية"
adb shell am force-stop "$PKG"
run demoClear UiTest
adb shell am force-stop "$PKG"
run demoClearedAfterRestart UiTest

step "الودجت: يعرض مهام اليوم والجرعة الجاية، ويتحدّث بعد «تم» (نهاري وليلي)"
for mode in dark light; do
  adb shell am force-stop "$PKG"
  adb shell cmd uimode night $([ $mode = dark ] && echo yes || echo no)
  run widgetShowsToday WidgetTest
  adb exec-out cat "/sdcard/Android/data/$PKG/files/widget.png" > "$OUT/widget-$mode.png"
done

step "بيانات تالفة: التطبيق يفتح، وينبّه المستخدم، والتنبيهات ما توقف"
for v in "gps:موقع أوقات الصلاة" "appt-date:موعد: موعد"; do
  adb shell am force-stop "$PKG"
  adb shell am instrument -w -e case "${v%%:*}" -e tab schedule -e htab meds -e class io.github.emadqi.jadwali.HardSeed#seed "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | grep -q "^OK (" || bad "تجهيز ${v%%:*}"
  adb shell am force-stop "$PKG"; adb logcat -c
  screen issues "جدولي" "غير صحيح" "${v#*:}"
  sleep 2; if adb logcat -d | grep -q "sync failed"; then bad "التنبيهات توقفت"; else echo "✓ التنبيهات تحدّثت"; fi
done

step "الساعة الذكية: قراءات Health Connect تنسحب، وما تتكرر، وتبقى بعد القتل"
adb shell am force-stop "$PKG"
run watchNeedsPermission HealthTest
for p in READ_HEART_RATE READ_RESTING_HEART_RATE READ_OXYGEN_SATURATION READ_BLOOD_PRESSURE READ_BLOOD_GLUCOSE READ_WEIGHT READ_BODY_TEMPERATURE \
  WRITE_HEART_RATE WRITE_OXYGEN_SATURATION WRITE_BLOOD_PRESSURE WRITE_BLOOD_GLUCOSE WRITE_WEIGHT; do adb shell pm grant "$PKG" "android.permission.health.$p"; done
run watchSyncs HealthTest
adb shell am force-stop "$PKG"
run watchSurvivesRestart HealthTest
run watchCard HealthTest
adb shell am force-stop "$PKG"
screen measures "القياسات" "72.4" "121/79"

step "تصوير العلبة: المراجعة تعبّي النموذج، والقارئ الحقيقي ما يعلّق ولا يطيح"
adb shell am force-stop "$PKG"
run scanReview HealthTest
run scanReads HealthTest
adb exec-out cat "/sdcard/Android/data/$PKG/files/scan.txt"; echo
for f in watch-card scan-review; do adb exec-out cat "/sdcard/Android/data/$PKG/files/$f.png" > "$OUT/$f.png"; done

step "راسل المبرمج: الفشل يبان والنص يبقى، والنجاح يطلع (إرسال وهمي)"
adb shell am force-stop "$PKG"
run feedbackLight FeedbackUiTest
run feedbackDark FeedbackUiTest
for f in feedback feedback-dark; do adb exec-out cat "/sdcard/Android/data/$PKG/files/$f.png" > "$OUT/$f.png"; done

step "التنبيهات: مقفلة وقت التجربة، وبعد التشغيل تنبيه جرعة حقيقي و«أخذتها» منه، وبعد القتل باقية"
adb shell am force-stop "$PKG"
run offByDefault NotifyTest
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS
run doseNotice NotifyTest
adb shell am force-stop "$PKG"
run takenSurvivesRestart NotifyTest

if [ -n "$RELEASE" ] && [ -f "$RELEASE" ]; then
  step "النسخة الموقّعة (المصغّرة) تفتح"
  adb uninstall "$PKG.test" > /dev/null; adb uninstall "$PKG" > /dev/null
  adb install "$RELEASE" || bad "تثبيت النسخة الموقّعة"
  screen release "جدولي" "خط زمني" "إضافة مهمة"
  step "تصوير العلبة في النسخة المصغّرة نفسها (القارئ يشتغل، أو يقول إنه يتجهّز)"
  release_scan
fi

if [ -f apk/old.apk ] && [ -f apk/jadwali.apk ]; then bash native/tests/switch.sh apk/old.apk apk/jadwali.apk || fail=1; fi

echo
[ $fail = 0 ] && echo "كل الاختبارات نجحت" || echo "فيه اختبارات فشلت"
exit $fail
