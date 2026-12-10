# يولّد www/sw.js: قائمة كل ملفات التطبيق + رقم إصدار من محتواها.
# يشتغل تلقائياً قبل النشر (GitHub Actions). محلياً: python3 scripts/build_sw.py
import hashlib, json, os
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'www')
files, h = [], hashlib.sha1()
for d, _, names in sorted(os.walk(ROOT)):
    for n in sorted(names):
        if n in ('sw.js', '.DS_Store'):
            continue
        p = os.path.join(d, n)
        rel = os.path.relpath(p, ROOT).replace(os.sep, '/')
        files.append(rel)
        h.update(rel.encode()); h.update(open(p, 'rb').read())
version = h.hexdigest()[:10]
tpl = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'sw.template.js'), encoding='utf-8').read()
out = tpl.replace('__VERSION__', version).replace('__FILES__', json.dumps(['./'] + files, ensure_ascii=False))
open(os.path.join(ROOT, 'sw.js'), 'w', encoding='utf-8').write(out)
print(f'sw.js: {len(files)} ملف، الإصدار {version}')
