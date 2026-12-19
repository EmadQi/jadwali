#!/usr/bin/env python3
"""
فحص قبل ما ينتهي الرد: لو آخر رد لعماد أغلبه إنجليزي، يرجّعه ويطلب إعادته بالعربي.
ما يحسب الأكواد (``` و`...`) ولا الروابط ولا أسماء الملفات.
"""
import json, re, sys

data = json.load(sys.stdin)
if data.get("stop_hook_active"):
    sys.exit(0)

text = data.get("last_assistant_message")
if not isinstance(text, str):
    text = ""
    try:
        with open(data.get("transcript_path", ""), encoding="utf-8") as f:
            lines = f.readlines()
        for line in reversed(lines):
            try:
                e = json.loads(line)
            except Exception:
                continue
            msg = e.get("message") or {}
            if e.get("type") == "user" and any(
                isinstance(c, dict) and c.get("type") == "text" for c in (msg.get("content") or []) if not isinstance(msg.get("content"), str)
            ):
                break
            if e.get("type") == "assistant":
                parts = [c.get("text", "") for c in msg.get("content", []) if isinstance(c, dict) and c.get("type") == "text"]
                if parts:
                    text = "\n".join(parts)
                    break
    except Exception:
        sys.exit(0)

clean = re.sub(r"```.*?```", " ", text, flags=re.S)
clean = re.sub(r"`[^`]*`", " ", clean)
clean = re.sub(r"https?://\S+|\S+\.(kt|js|json|md|yml|sh|py|apk|xml|png|pdf)\b|\S*/\S*", " ", clean)
latin = len(re.findall(r"[A-Za-z]", clean))
arabic = len(re.findall(r"[\u0600-\u06FF]", clean))
if latin > 20 and latin > arabic:
    print(json.dumps({
        "decision": "block",
        "reason": "الرد طلع أغلبه إنجليزي. عماد لازم يشوف كل رسالة بالعربي (CLAUDE.md أول سطر). أعد كتابة نفس الرد بالعربي البسيط، والإنجليزي بس لأسماء الملفات والأوامر.",
    }, ensure_ascii=False))
sys.exit(0)
