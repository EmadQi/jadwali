#!/usr/bin/env python3
"""
تنبيه Graphify: قبل البحث أو قراءة ملف كود، يقترح استخدام خريطة الكود (graphify-out/graph.json)
عشان يقل استهلاك التوكن. يقترح بس ولا يمنع أي أداة أبداً، ومرة كل 15 دقيقة على الأكثر.
"""
import json, os, sys, time

root = os.environ.get("CLAUDE_PROJECT_DIR") or os.getcwd()
graph = os.path.join(root, "graphify-out", "graph.json")
stamp = os.path.join(root, "graphify-out", ".nudge-at")
try:
    json.load(sys.stdin)
except Exception:
    pass
if not os.path.exists(graph):
    msg = ("خريطة الكود (Graphify) ما هي مرسومة في هالجلسة. ارسمها مرة: "
           "`python3 -m venv ~/.local/graphify && ~/.local/graphify/bin/pip install graphifyy==0.9.132 && ~/.local/graphify/bin/graphify update .` "
           "(محلي، بدون إنترنت بعد التركيب وبدون ذكاء اصطناعي). وكمّل عادي لو ما تحتاجها.")
    os.makedirs(os.path.dirname(stamp), exist_ok=True)
else:
    msg = ("فيه خريطة للكود في graphify-out/. قبل البحث الواسع أو قراءة ملف كامل جرّب: "
           "`~/.local/graphify/bin/graphify def NAME` و`callers NAME` و`outline FILE` و`query \"سؤال\"`، "
           "واقرأ بعدها بس الأسطر اللي تدلّك عليها. القراءة العادية مسموحة دايمًا.")
try:
    if time.time() - os.path.getmtime(stamp) < 900:
        sys.exit(0)
except OSError:
    pass
try:
    os.makedirs(os.path.dirname(stamp), exist_ok=True)
    open(stamp, "w").close()
except OSError:
    pass
print(json.dumps({"hookSpecificOutput": {"hookEventName": "PreToolUse", "additionalContext": msg}}, ensure_ascii=False))
sys.exit(0)
