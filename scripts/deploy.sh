#!/bin/sh
# نشر نسخة التجربة: يولّد sw.js وينسخ www لفرع gh-pages ويرفعه
set -e
cd "$(dirname "$0")/.."
python3 scripts/build_sw.py
tmp=$(mktemp -d)
cp -R www/. "$tmp"
touch "$tmp/.nojekyll"
cd "$tmp"
git init -q -b gh-pages
git add -A
git commit -q -m "نشر $(date '+%Y-%m-%d %H:%M')"
git push -q -f "$(cd - >/dev/null && git remote get-url origin)" gh-pages
cd - >/dev/null && rm -rf "$tmp"
echo "تم النشر: https://emadqi.github.io/jadwali/"
