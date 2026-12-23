#!/usr/bin/env python3
"""الفحص الآلي السريع: يكشف الأخطاء المعروفة في ملفات المستودع دون بناء.
يعمل مع كل رفع (.github/workflows/guard.yml). إن وجد خطأ فأصلحه، ولا تعطّل الفحص ولا تستثنِ الخطأ لتتجاوزه."""
import os, re, subprocess, sys
import xml.etree.ElementTree as ET
import xml.parsers.expat

# ---- إعدادات جدولي ----
MAIN_MANIFEST = "native/app/src/main/AndroidManifest.xml"
GRADLE = "native/app/build.gradle.kts"  # المعرّف الأصلي لنسخة المستخدم، ومعرّف ثانٍ لنسخة التجربة
GRADLE_ID = r'applicationId = if \(\w+\) "io\.github\.emadqi\.jadwali" else "io\.github\.emadqi\.jadwali\.next"'
# كل صلاحية جديدة تحتاج موافقة عماد أولًا، ثم تُضاف هنا في ملفها
READ = {"health.READ_" + x for x in ("HEART_RATE", "RESTING_HEART_RATE", "OXYGEN_SATURATION", "BLOOD_PRESSURE", "BLOOD_GLUCOSE", "WEIGHT", "BODY_TEMPERATURE")}
ALARM = {"POST_NOTIFICATIONS", "RECEIVE_BOOT_COMPLETED", "USE_EXACT_ALARM", "SCHEDULE_EXACT_ALARM"}
WRITE = {"health.WRITE_" + x for x in ("HEART_RATE", "OXYGEN_SATURATION", "BLOOD_PRESSURE", "BLOOD_GLUCOSE", "WEIGHT")}  # نسخة الاختبار فقط، ولا تصل إلى المستخدم
PERMISSIONS = {
    MAIN_MANIFEST: READ | ALARM | {"INTERNET"},  # الإنترنت لإرسال «راسل المبرمج» فقط (وافق عماد 23 ديسمبر 2026)
    "native/app/src/debug/AndroidManifest.xml": WRITE,
}
# مكتبة قراءة العلبة تضيف هذه، فيجب أن يبقى سطر إزالة كل واحدة في التطبيق الجديد
REMOVED = ("android.permission.ACCESS_NETWORK_STATE", "TransportBackendDiscovery", "JobInfoSchedulerService", "AlarmManagerSchedulerBroadcastReceiver")
# الاتصال بالإنترنت في هذا الملف وحده، وإلى نموذج «رأيك في جدولي» وحده
NETWORK_FILE = "native/app/src/main/java/io/github/emadqi/jadwali/data/Feedback.kt"
FORM = "https://docs.google.com/forms/d/e/1FAIpQLSfglYDCrQIMyGv_fLbGaSbCPzuNQ4GAp3U-v_tekp1D1auUiQ/formResponse"
# قرار عماد (23 ديسمبر 2026): ملفات الخط الثلاثة هذه تبقى مكانها. القرار لها وحدها، وأي ملف خط ثمانية آخر يُكشف
APPROVED_FONTS = {f"native/app/src/main/assets/fonts/thmanyahsans-{w}.otf" for w in ("Regular", "Medium", "Bold")}
# ليست أسرارًا: كلمة سر ملف الاختبار المعلنة في CLAUDE.md، وقيمة وهمية في اختبار سكل gradle-run الجاهز
KNOWN_VALUES = {"test1234", "secret-canary-274"}
ARABIC_RULE = "اكتب لعماد دائمًا بعربية فصيحة"

A = "{http://schemas.android.com/apk/res/android}"
NODE = "{http://schemas.android.com/tools}node"
TEXT = (".kt", ".kts", ".java", ".gradle", ".xml", ".sh", ".py", ".yml", ".yaml", ".json", ".md", ".html", ".js", ".mjs", ".css", ".properties", ".toml", ".txt", ".env", ".pub", ".gitignore")
SECRETS = {
    "مفتاح خاص": r"-----BEGIN [A-Z ]*PRIVATE KEY-----",
    "مفتاح خدمة": r"AIza[0-9A-Za-z_-]{35}|AKIA[0-9A-Z]{16}|gh[pousr]_[0-9A-Za-z]{36}|github_pat_[0-9A-Za-z_]{40,}|\bsk-[A-Za-z0-9_-]{24,}|xox[abprs]-[0-9A-Za-z-]{20,}",
}
ASSIGNED = re.compile(r"""(?i)(?:password|passwd|secret|api_?key|access_?token|auth_?token)["']?\s*[:=]\s*["']([^"'$\s{}]{6,})["']""")
TRACKERS = re.compile(r"(?i)firebase|crashlytics|google-services|play-services-(?:ads|analytics|measurement)|sentry|appsflyer|mixpanel|\bamplitude\b|bugsnag|facebook-(?:core|android-sdk)")
NETWORK = re.compile(r"(?i)\bjavax?\.net\b|\bopenConnection\b|\bopenStream\b|\bSocket(?:Channel)?\b|\bandroid\.net\.http\b|\bDownloadManager\b|okhttp|retrofit|\bktor\b|\bvolley\b|cronet")
EMOJI = re.compile("[\U0001F300-\U0001FAFF\u2705\u274C\u2B50\u2764\u26A0]")

def main():
    os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
    names = subprocess.run(["git", "ls-files", "-co", "--exclude-standard", "-z"], capture_output=True, check=True).stdout.decode().split("\0")
    files = [f for f in names if f and os.path.isfile(f)]
    if not files: sys.exit("FAILED: لا توجد ملفات للفحص")
    bad, trees = [], {}
    def err(f, why, line=None): bad.append(f"{f}{':' + str(line) if line else ''}: {why}")
    def read(f): return open(f, encoding="utf-8", errors="replace").read()

    for f in files:
        low, base = f.lower(), os.path.basename(f)
        if low.endswith((".p12", ".pfx", ".jks", ".keystore", ".pem")) or base.lower() in (".env", "google-services.json", "local.properties"):
            err(f, "ملف مفتاح أو أسرار داخل المستودع"); continue
        if low.endswith((".apk", ".aab")): err(f, "ملف تطبيق مبني داخل المستودع"); continue
        if not low.endswith(TEXT) and "." in base: continue
        text = read(f)
        for n, line in enumerate(text.splitlines(), 1):
            # لا تُطبع القيمة نفسها حتى لا تظهر في السجل
            for name, rx in SECRETS.items():
                if re.search(rx, line): err(f, f"{name} مكتوب في الملف", n)
            if any(v not in KNOWN_VALUES for v in ASSIGNED.findall(line)): err(f, "كلمة سر أو مفتاح مكتوب في الملف", n)
            if low.endswith((".kt", ".java", ".kts", ".toml", ".gradle")) and TRACKERS.search(line): err(f, "مكتبة تتبع أو إعلانات أو تقارير أعطال", n)
            if f != NETWORK_FILE and ("/src/main/" in f and low.endswith((".kt", ".java")) or low.endswith((".kts", ".toml", ".gradle"))) and NETWORK.search(line): err(f, "اتصال بالإنترنت خارج إرسال الرسالة", n)
            if f == NETWORK_FILE and any(u != FORM for u in re.findall(r"https?://[^\s\"]+", line)): err(f, "عنوان غير نموذج «رأيك في جدولي»", n)
            if "/src/main/" in f and low.endswith((".kt", ".java", ".xml")):
                if EMOJI.search(line): err(f, "رمز تعبيري بدل الأيقونة", n)
                if re.search(r"\bandroid\.webkit\b|\bWebView\b", line): err(f, "صفحة ويب داخل التطبيق", n)
        if not low.endswith(".xml"): continue
        try: xml.parsers.expat.ParserCreate().Parse(text.encode(), True)
        except xml.parsers.expat.ExpatError as e: err(f, f"ملف غير سليم، وقد يكون السبب شرطتين متتاليتين داخل تعليق ({e})"); continue
        if base != "AndroidManifest.xml": continue
        trees[f] = ET.fromstring(text)
        for e in trees[f].iter():
            if not e.tag.startswith("uses-permission") or e.get(NODE) == "remove": continue
            p = e.get(A + "name") or ""
            if p.removeprefix("android.permission.") not in PERMISSIONS.get(f, set()): err(f, f"صلاحية لم يوافق عليها عماد: {p}")

    main_tree = trees.get(MAIN_MANIFEST)
    app = main_tree.find("application") if main_tree is not None else None
    if app is None:
        if not any(b.startswith(MAIN_MANIFEST) for b in bad): err(MAIN_MANIFEST, "تعذّرت قراءة ملف التطبيق الرئيسي")
    else:
        # allowBackup وحده لا يمنع النقل بين الجوالات من أندرويد 12
        if app.get(A + "allowBackup") != "false" or app.get(A + "dataExtractionRules") != "@xml/no_transfer": err(MAIN_MANIFEST, "النسخ السحابي أو النقل بين الجوالات غير موقوف")
        if app.get(A + "supportsRtl") != "true": err(MAIN_MANIFEST, "دعم الكتابة من اليمين غير مفعّل")
        gone = [e.get(A + "name") or "" for e in main_tree.iter() if e.get(NODE) == "remove"]
        for r in REMOVED:
            if not any(g.endswith(r) for g in gone): err(MAIN_MANIFEST, f"اختفى سطر إزالة {r}، فتعود صلاحية الشبكة أو إحصائيات المكتبة")
    if not os.path.isfile(GRADLE) or not re.search(r"^\s*" + GRADLE_ID, read(GRADLE), re.M): err(GRADLE, "تغيّر معرّف التطبيق، فلن يُثبَّت التحديث فوق القديم")
    head = "\n".join(read("CLAUDE.md").split("\n")[:3]) if os.path.isfile("CLAUDE.md") else ""
    if ARABIC_RULE not in head: err("CLAUDE.md", "قاعدة الكلام مع عماد بالعربية ليست في أول الملف", 3)

    # في GitHub Actions تأتي حالة المستودع (خاص أم عام) من الحدث نفسه
    fonts = [f for f in files if f not in APPROVED_FONTS and "thmanyah" in f.lower() and f.lower().endswith((".otf", ".ttf", ".woff", ".woff2"))]
    private = os.environ.get("REPO_PRIVATE", "")
    if fonts and private == "false": err(os.path.dirname(fonts[0]), f"خط ثمانية في مستودع عام ({len(fonts)} ملفات)، ورخصته تمنع إتاحته للتنزيل")
    if fonts and os.environ.get("GITHUB_ACTIONS") and private not in ("true", "false"): err(fonts[0], "لم تُعرف حالة المستودع: خاص أم عام")

    if bad:
        print("\n".join(bad)); sys.exit(f"FAILED: {len(bad)} خطأ. أصلحها قبل إكمال العمل، ولا تعطّل الفحص.")
    print(f"GUARD PASSED: {len(files)} ملفًا" + ("" if private or not fonts else " (حالة المستودع تُفحص عند الرفع)"))

if __name__ == "__main__": main()
