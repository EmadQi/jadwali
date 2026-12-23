#!/usr/bin/env bash
# النسخة المصغّرة: أصناف ML Kit اللي تنتشأ باسمها لازم تبقى فيها دالة البناء، وإلا تصوير العلبة يفشل دايمًا.
# الاستخدام: bash native/tests/dex_check.sh app.apk [apk ثاني…]   (يقبل classes.dex بعد)
set -euo pipefail
SDK=${ANDROID_HOME:-/opt/android-sdk}
DUMP=$SDK/build-tools/$(ls "$SDK/build-tools" | sort -V | tail -1)/dexdump
for f in "$@"; do
  "$DUMP" "$f" | awk -v f="$f" '
    /Class descriptor/ { name = ($0 ~ /mlkit.*Registrar;/) ? $NF : ""; if (name != "") { n++; has[name] = 0 } }
    name != "" && /name +: .<init>./ { has[name] = 1 }
    END { for (c in has) if (!has[c]) { print "✗ بدون دالة بناء: " c; bad = 1 }
          if (n < 4) { print "✗ أصناف ML Kit ناقصة (" n + 0 ") في " f; bad = 1 }
          if (!bad) print "✓ أصناف ML Kit سليمة (" n ") في " f; exit bad }'
done
