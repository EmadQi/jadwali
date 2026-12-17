# يولّد خريطة أيقونات Phosphor (MIT) لـ www/js/ui.js (const P و const PF).
# الاستخدام: npm pack @phosphor-icons/core && tar xzf phosphor-icons-core-*.tgz
#           python3 scripts/phosphor_icons.py package/assets > icons.js   ثم انسخها مكان P و PF في ui.js
# أيقونة جديدة: ضف اسمها في M (اسمنا: اسم Phosphor)، ولو تبيها معبّاة للزر المختار ضفها في FILLED
import re, sys, json
root = sys.argv[1]
M = {'plus':'plus','settings':'sliders-horizontal','sun':'sun','moon':'moon','edit':'pencil-simple','copy':'copy','trash':'trash',
 'x':'x','check':'check','clock':'clock','note':'note-pencil','timeline':'clock-clockwise','cards':'cards','grid':'squares-four','list':'list-bullets',
 'today':'target','tag':'tag','calendar':'calendar-blank','pill':'pill','heart':'heart','pulse':'heartbeat','pin':'map-pin',
 'history':'clock-counter-clockwise','bell':'bell','thermo':'thermometer-simple','scale':'barbell','drop':'drop','wind':'wind',
 'undo':'arrow-counter-clockwise','skip':'prohibit','back':'caret-left','textsize':'text-aa','share':'export','download':'download-simple',
 'report':'file-text','search':'magnifying-glass','down':'caret-down','mosque':'mosque','layers':'stack','camera':'camera','image':'image','warn':'warning'}
FILLED = ['calendar','heart','timeline','cards','grid','list','today','pill','pulse']
def inner(path):
    s = open(path, encoding='utf-8').read()
    return re.sub(r'^<svg[^>]*>|</svg>\s*$', '', s.strip())
out = ['const P = {']
for k, v in M.items(): out.append(f"  {k if k.isidentifier() else repr(k)}: {json.dumps(inner(f'{root}/regular/{v}.svg'))},")
out.append('};')
out.append('// النسخة المعبّاة للزر المختار (التبويب وطريقة العرض)')
out.append('const PF = {')
for k in FILLED: out.append(f"  {k}: {json.dumps(inner(f'{root}/fill/{M[k]}-fill.svg'))},")
out.append('};')
print('\n'.join(out))
