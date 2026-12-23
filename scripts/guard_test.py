#!/usr/bin/env python3
"""يزرع في نسخة مؤقتة خطأً مقصودًا في كل مرة، ويتأكد أن guard.py يكشفه لسببه. لا يمس ملفات المستودع.
المقارنة بنتيجة النسخة قبل الزرع، فتعمل التجربة حتى لو في المستودع مشكلة قائمة: المطلوب خطأ جديد واحد بالضبط."""
import collections, os, re, shutil, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor
ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
M, G, K = "native/app/src/main/AndroidManifest.xml", "native/app/build.gradle.kts", "native/app/src/main/java/Planted.kt"
PERM = '<uses-permission android:name="android.permission.%s" />\n    <application'

def swap(f, a, b):
    def go(d):
        p = os.path.join(d, f); t = open(p, encoding="utf-8").read(); assert a in t, (f, a)
        open(p, "w", encoding="utf-8").write(t.replace(a, b, 1))
    return go
def add(f, text):
    def go(d):
        p = os.path.join(d, f); os.makedirs(os.path.dirname(p) or d, exist_ok=True); open(p, "w", encoding="utf-8").write(text)
    return go
def forced(f):  # .gitignore يتجاهل هذه الملفات، والخطر أن تُضاف قسرًا
    def go(d): add(f, "x")(d); subprocess.run(["git", "-C", d, "add", "-f", f], check=True)
    return go
def drop(f, rx):
    def go(d):
        p = os.path.join(d, f); t = open(p, encoding="utf-8").read(); new = re.sub(rx, "", t, count=1); assert new != t, (f, rx)
        open(p, "w", encoding="utf-8").write(new)
    return go
def font(d): add("native/app/src/main/assets/planted/thmanyah-planted.otf", "x")(d)

# القيم المزيفة مقطّعة حتى لا يراها الفحص أسرارًا في هذا الملف
CASES = [
    ("صلاحية الكاميرا", swap(M, "<application", PERM % "CAMERA"), {}, "صلاحية لم يوافق عليها"),
    ("صلاحية في التطبيق القديم", swap("android/app/src/main/AndroidManifest.xml", "<application", PERM % "READ_CONTACTS"), {}, "صلاحية لم يوافق عليها"),
    ("كتابة الصحة في نسخة المستخدم", swap(M, "<application", PERM % "health.WRITE_WEIGHT"), {}, "صلاحية لم يوافق عليها"),
    ("ملف صلاحيات جديد", add("native/app/src/release/AndroidManifest.xml", '<manifest xmlns:android="http://schemas.android.com/apk/res/android"><uses-permission android:name="android.permission.INTERNET"/></manifest>'), {}, "صلاحية لم يوافق عليها"),
    ("حذف سطر إزالة الإنترنت", drop(M, r'<uses-permission android:name="android\.permission\.INTERNET" tools:node="remove" />'), {}, "اختفى سطر إزالة android.permission.INTERNET"),
    ("حذف إزالة الإحصائيات", drop(M, r'<service android:name="[\w.]*TransportBackendDiscovery" tools:node="remove" />'), {}, "اختفى سطر إزالة TransportBackendDiscovery"),
    ("كلمة سر", add(K, 'val pass' + 'word = "Planted' + '12345"\n'), {}, "كلمة سر أو مفتاح"),
    ("مفتاح خدمة", add("notes.md", "gh" + "p_" + "a1B2" * 9), {}, "مفتاح خدمة"),
    ("مفتاح خاص", add("notes.txt", "-----BEGIN PRIV" + "ATE KEY-----"), {}, "مفتاح خاص"),
    ("سر في ملفات الويب القديمة", add("www/js/planted.js", "const k='AI" + "za" + "x" * 35 + "'"), {}, "مفتاح خدمة"),
    ("ملف مفتاح", forced("native/key.p12"), {}, "ملف مفتاح"),
    ("ملف تطبيق مكشوف", forced("planted.apk"), {}, "ملف تطبيق مبني"),
    ("تتبع", swap(G, "dependencies {", 'dependencies {\n    implementation("com.google.fire' + 'base:x:1")'), {}, "مكتبة تتبع"),
    ("صفحة ويب", add(K, "import android.web" + "kit.WebView\n"), {}, "صفحة ويب"),
    ("رمز تعبيري", add(K, 'val a = "' + chr(0x1F381) + '"\n'), {}, "رمز تعبيري"),
    ("ملف غير سليم", add("native/app/src/main/res/values/planted.xml", "<resources><!-- a -- b --></resources>"), {}, "غير سليم"),
    ("نسخ سحابي", swap(M, 'allowBackup="false"', 'allowBackup="true"'), {}, "النسخ السحابي"),
    ("نقل بين الجوالات", drop(M, r'android:dataExtractionRules="@xml/no_transfer"'), {}, "النقل بين الجوالات"),
    ("معرّف الجديد", swap(G, '"io.github.emadqi.jadwali" else', '"io.github.emadqi.jadwali2" else'), {}, "معرّف التطبيق"),
    ("معرّف القديم", swap("android/app/build.gradle", 'applicationId "io.', 'applicationId "com.'), {}, "معرّف التطبيق"),
    ("قاعدة العربية", swap("CLAUDE.md", "اكتب لعماد دائمًا بعربية فصيحة", "Hello"), {}, "قاعدة الكلام"),
    ("حالة مستودع مجهولة", font, {"GITHUB_ACTIONS": "true"}, "لم تُعرف حالة المستودع"),
    ("خط في مستودع عام", font, {"REPO_PRIVATE": "false"}, "خط ثمانية"),
]
names = subprocess.run(["git", "-C", ROOT, "ls-files", "-co", "--exclude-standard", "-z"], capture_output=True, check=True).stdout.decode().split("\0")
names = [f for f in names if f and os.path.isfile(os.path.join(ROOT, f))]

def guard(plant, env, fonts=True):
    """نتيجة الفحص على نسخة مؤقتة: رمز الخروج، والأخطاء دون أرقام الأسطر (الزرع يزيحها)"""
    with tempfile.TemporaryDirectory() as d:
        for f in names:
            if not fonts and "thmanyah" in f.lower(): continue
            os.makedirs(os.path.dirname(os.path.join(d, f)), exist_ok=True); shutil.copy(os.path.join(ROOT, f), os.path.join(d, f))
        subprocess.run(["git", "init", "-q", d], check=True)
        if plant: plant(d)
        e = {k: v for k, v in os.environ.items() if k not in ("REPO_PRIVATE", "GITHUB_ACTIONS")} | {"PYTHONIOENCODING": "utf-8"} | env
        r = subprocess.run([sys.executable, os.path.join(d, "scripts/guard.py")], capture_output=True, text=True, encoding="utf-8", env=e)
        if r.returncode not in (0, 1) or "Traceback" in r.stderr: raise RuntimeError(r.stderr)
        return r.returncode, collections.Counter(re.sub(r":\d+: ", ": ", l) for l in r.stdout.splitlines() if "GUARD PASSED" not in l)

def case(c):
    name, plant, env, want = c
    fonts = not env  # حالتا الخط تبدآن من نسخة بلا خط، ليكون المزروع هو الجديد
    _, before = guard(None, env, fonts); code, after = guard(plant, env, fonts)
    new = list((after - before).elements())
    return name, code == 1 and len(new) == 1 and want in new[0] and not before - after, new

code, base = guard(None, {})
assert code == (1 if base else 0), "رمز الخروج لا يطابق النتيجة"
with ThreadPoolExecutor(4) as pool: results = list(pool.map(case, CASES))
for name, ok, new in results: print("OK   " if ok else "WRONG", name, "" if ok else new)
failed = sum(not ok for _, ok, _ in results)
if failed: sys.exit(f"FAILED: {failed} لم يعمل كما يجب")
print(f"GUARD TEST PASSED: {len(CASES)} خطأً مقصودًا كُشفت كلها")
