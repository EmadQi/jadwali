#!/bin/bash
# المستودع عام، والملفات المرفقة ينزّلها أي أحد: نسخ التجربة تنتقل بين الوظائف مشفّرة بس (قرار عماد: ما فيه نسخة علنية).
# المفتاح مشتق من سر المستودع KEYSTORE_BASE64 (عشوائي وطويل)، وما ينطبع. الاستخدام: bundle.sh lock <مجلد> <ملف> | open <ملف> <مجلد>
set -euo pipefail
[ -n "${KEYSTORE_BASE64:-}" ] || { echo "سر التوقيع مو موجود"; exit 1; }
export BUNDLE_KEY=$(printf 'jadwali-bundle:%s' "$KEYSTORE_BASE64" | sha256sum | cut -d' ' -f1)
if [ "$1" = lock ]; then tar -C "$2" -cf - . | openssl enc -aes-256-cbc -pbkdf2 -salt -pass env:BUNDLE_KEY -out "$3"
else mkdir -p "$3"; openssl enc -d -aes-256-cbc -pbkdf2 -pass env:BUNDLE_KEY -in "$2" | tar -C "$3" -xf -; fi
