// اختبار التطبيق الحقيقي على محاكي أندرويد (يشتغل في GitHub Actions).
// يتكلم مع WebView مباشرة عن طريق DevTools، بدون أي مكتبة. الاستخدام: node tests/android.mjs app-debug.apk [app-release.apk]
import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import assert from 'node:assert/strict';

const APK = process.argv[2];
const PKG = 'io.github.emadqi.jadwali';
const OUT = 'test-output';
mkdirSync(OUT, { recursive: true });

const adbRaw = (...a) => execFileSync('adb', a, { maxBuffer: 64e6 });
const adb = (...a) => adbRaw(...a).toString().trim();
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function until(what, fn, ms = 40_000) {
  const end = Date.now() + ms;
  let last;
  while (Date.now() < end) {
    try { const v = await fn(); if (v) return v; } catch (e) { last = e; }
    await sleep(400);
  }
  throw new Error(`انتهى الوقت: ${what}${last ? ` (${last.message})` : ''}`);
}

let ws, seq = 0;
const pending = new Map();
const errors = [];
async function attach() {
  const pid = await until('تشغيل التطبيق', () => adb('shell', 'pidof', PKG));
  await until('فتح WebView', () => {
    adb('forward', 'tcp:9333', `localabstract:webview_devtools_remote_${pid}`);
    return fetch('http://127.0.0.1:9333/json').then((r) => r.json()).then((l) => l.some((t) => t.url.startsWith('https://localhost')));
  });
  const list = await (await fetch('http://127.0.0.1:9333/json')).json();
  ws = new WebSocket(list.find((t) => t.url.startsWith('https://localhost')).webSocketDebuggerUrl);
  await new Promise((ok, no) => { ws.onopen = ok; ws.onerror = no; });
  ws.onmessage = (m) => {
    const d = JSON.parse(m.data);
    if (d.id) { pending.get(d.id)?.(d); pending.delete(d.id); }
    else if (d.method === 'Runtime.exceptionThrown') errors.push(d.params.exceptionDetails.exception?.description || d.params.exceptionDetails.text);
  };
  await send('Runtime.enable');
  await until('رسم الواجهة', () => js(`document.querySelectorAll('.tab-btn').length === 2`));
}
const send = (method, params = {}) => new Promise((ok) => { const id = ++seq; pending.set(id, ok); ws.send(JSON.stringify({ id, method, params })); });
async function js(expression) {
  const r = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
  const x = r.result?.exceptionDetails;
  if (r.error || x) throw new Error(r.error?.message || x.exception?.description || x.text);
  return r.result.result.value;
}
const launch = () => adb('shell', 'am', 'start', '-W', '-n', `${PKG}/.MainActivity`);
const kill = () => { ws?.close(); adb('shell', 'am', 'force-stop', PKG); };
const back = () => adb('shell', 'input', 'keyevent', 'BACK');
async function shot(name) { await sleep(900); writeFileSync(`${OUT}/${name}.png`, adbRaw('exec-out', 'screencap', '-p')); }
const data = async () => JSON.parse(await js(`localStorage.getItem('jadwali:data')`));
const click = (sel, text) => until(`زر ${text || sel}`, () => js(`(() => {
  const el = [...document.querySelectorAll(${JSON.stringify(sel)})].filter((e) => !${JSON.stringify(text || '')} || e.textContent.trim().includes(${JSON.stringify(text || '')})).pop();
  if (!el || el.disabled) return false; el.click(); return true; })()`));
const setting = (k, v) => js(`import('/js/store.js').then((s) => { s.setSetting(${JSON.stringify(k)}, ${JSON.stringify(v)}); return s.flush(); })`);

let failed = 0;
async function step(name, fn) {
  try { await fn(); console.log(`✅ ${name}`); }
  catch (e) { failed++; console.log(`❌ ${name}\n   ${e.stack}`); try { await shot(`fail-${failed}`); } catch {} }
}

try { adb('uninstall', PKG); } catch {}
adb('install', APK);
adb('shell', 'cmd', 'uimode', 'night', 'no');
launch();
await attach();

await step('يفتح كتطبيق أندرويد مع كل الإضافات', async () => {
  assert.equal(await js(`Capacitor.isNativePlatform()`), true);
  const p = await js(`Object.keys(Capacitor.Plugins)`);
  for (const x of ['App', 'Filesystem', 'Share', 'SystemBars', 'Jadwali']) assert.ok(p.includes(x), `ناقص ${x}`);
  console.log('   WebView', await js(`navigator.userAgent.match(/Chrome\\/([\\d.]+)/)[1]`), '| حافة الشاشة', await js(`getComputedStyle(document.querySelector('.topbar')).paddingTop`));
});

const before = [];
await step('إضافة مهمة من النموذج، ثم الخروج وقتل التطبيق: البيانات ترجع', async () => {
  await click('#fab');
  await until('النموذج', () => js(`!!document.querySelector('.input-lg')`));
  await js(`(() => { const t = document.querySelector('.input-lg'); t.value = 'اختبار الحفظ'; t.dispatchEvent(new Event('input'));
    const s = document.querySelector('input[type=time]'); s.value = '09:30'; s.dispatchEvent(new Event('change')); })()`);
  await click('.sheet-foot .btn-primary', 'إضافة المهمة');
  await until('الحفظ', async () => (await data()).tasks.some((t) => t.title === 'اختبار الحفظ'));
  adb('shell', 'input', 'keyevent', 'HOME');
  await sleep(1500);
  kill();
  launch();
  await attach();
  const t = (await data()).tasks.find((x) => x.title === 'اختبار الحفظ');
  assert.equal(t?.start, '09:30');
  before.push(t.id);
});

await step('قتل التطبيق فجأة بعد الحفظ مباشرة (بدون خروج): البيانات ترجع', async () => {
  await js(`import('/js/store.js').then((s) => s.saveTask({ title: 'حفظ مفاجئ', days: [0,1,2,3,4,5,6], start: '10:00', end: null, categoryId: null, color: '#0F9D8A', note: '' }))`);
  await until('الحفظ', async () => (await data()).tasks.some((t) => t.title === 'حفظ مفاجئ'));
  await sleep(1000);
  kill();
  launch();
  await attach();
  assert.ok((await data()).tasks.some((t) => t.title === 'حفظ مفاجئ'), 'ضاع آخر تعديل');
});

await step('تثبيت تحديث فوق النسخة الحالية ما يمسح شي', async () => {
  kill();
  adb('install', '-r', APK);
  launch();
  await attach();
  const s = await data();
  assert.ok(s.tasks.some((t) => t.id === before[0]) && s.tasks.some((t) => t.title === 'حفظ مفاجئ'));
});

await step('البيانات التجريبية: تحميل ثم مسح يرجّع الأصلية', async () => {
  const mine = (await data()).tasks.length;
  js(`import('/js/demo.js').then((d) => d.loadDemo()).then(() => 1)`);
  await click('.dialog-actions .btn', 'تحميل');
  await until('التجريبية', async () => (await data()).medLog.length > 100);
  js(`import('/js/demo.js').then((d) => d.clearDemo()).then(() => 1)`);
  await click('.dialog-actions .btn', 'مسح');
  await until('الأصلية', async () => (await data()).tasks.length === mine && (await data()).medLog.length === 0);
  js(`import('/js/demo.js').then((d) => d.loadDemo()).then(() => 1)`);
  await click('.dialog-actions .btn', 'تحميل');
  await until('التجريبية', async () => (await data()).medLog.length > 100);
});

await step('رمل وزجاج بالنهاري والليلي + كل العروض + صحتي', async () => {
  for (const design of ['raml', 'zujaj']) for (const theme of ['light', 'dark']) {
    await setting('design', design); await setting('theme', theme);
    assert.deepEqual(await js(`[document.documentElement.dataset.design, document.documentElement.dataset.theme]`), [design, theme]);
    await setting('tab', 'schedule'); await shot(`${design}-${theme}-schedule`);
    await setting('tab', 'health'); await shot(`${design}-${theme}-health`);
  }
  await setting('tab', 'schedule');
  for (const design of ['raml', 'zujaj']) {
    await setting('design', design); await setting('theme', 'light');
    await js(`scrollTo(0, 500)`);
    await until('تغطية شريط الحالة', () => js(`getComputedStyle(document.querySelector('.status-shade')).opacity === '1'`));
    await shot(`${design}-light-scrolled`);
    await js(`scrollTo(0, 0)`);
  }
  for (const v of ['cards', 'grid', 'list', 'today', 'timeline']) {
    await setting('view', v);
    assert.ok(await js(`document.querySelector('#view').children.length >= 2`), v);
    await shot(`view-${v}`);
  }
  const fonts = await js(`document.fonts.ready.then(() => [...document.fonts].filter((f) => f.status === 'loaded').map((f) => f.family))`);
  assert.ok(fonts.some((f) => /Plex/.test(f)), `الخطوط: ${fonts}`);
});

await step('التصميم يبقى بعد إعادة الفتح', async () => {
  await setting('design', 'zujaj'); await setting('theme', 'dark'); await sleep(1000);
  kill(); launch(); await attach();
  assert.deepEqual(await js(`[document.documentElement.dataset.design, document.documentElement.dataset.theme]`), ['zujaj', 'dark']);
});

await step('الوضع التلقائي يتبع ليلي الجوال', async () => {
  await setting('design', 'raml'); await setting('theme', 'auto');
  assert.equal(await js(`document.documentElement.dataset.theme`), 'light');
  adb('shell', 'cmd', 'uimode', 'night', 'yes');
  await until('ليلي', () => js(`document.documentElement.dataset.theme === 'dark'`));
  await shot('auto-dark');
  adb('shell', 'cmd', 'uimode', 'night', 'no');
  await until('نهاري', () => js(`document.documentElement.dataset.theme === 'light'`));
});

await step('زر الرجوع: يقفل اللوحة، ثم للجدول، ثم يطلع بدون ما يقفل التطبيق', async () => {
  await setting('tab', 'health');
  await click('#btn-settings');
  await until('الإعدادات', () => js(`!!document.querySelector('.settings')`));
  await shot('settings');
  back();
  await until('قفل اللوحة', () => js(`!document.querySelector('.sheet')`));
  assert.equal((await data()).settings.tab, 'health');
  back();
  await until('الجدول', async () => (await data()).settings.tab === 'schedule');
  back();
  await until('الخروج', () => !/topResumedActivity=.*jadwali/.test(adb('shell', 'dumpsys', 'activity', 'activities')));
  assert.ok(adb('shell', 'pidof', PKG));
  launch();
  await until('الرجوع', () => js(`!document.hidden`));
});

await step('التصدير صورة وPDF والحفظ في التنزيلات', async () => {
  for (const [scope, format, view] of [['day', 'png', 'timeline'], ['week', 'pdf', 'grid']]) {
    const r = await js(`Promise.all([import('/js/export/sheet.js'), import('/js/export/share.js')]).then(async ([s, d]) => {
      const r = await s.renderExport({ scope: '${scope}', format: '${format}', view: '${view}', day: 0 });
      return { name: r.name, size: r.blob.size, how: await d.download(r.blob, r.name) }; })`);
    assert.equal(r.how, 'saved');
    const path = `/sdcard/Download/${r.name}`;
    assert.equal(+adb('shell', 'stat', '-c', '%s', path), r.size);
    adb('pull', path, `${OUT}/${r.name}`);
    adb('shell', 'rm', path);
  }
});

await step('النسخة الاحتياطية تنكتب كاملة وتفتح قائمة المشاركة، والاسترجاع يرجّعها', async () => {
  const tasks = (await data()).tasks.length;
  js(`import('/js/export/backup.js').then((b) => b.exportBackup())`).catch(() => {});
  await until('قائمة المشاركة', () => /chooser|resolver/i.test(adb('shell', 'dumpsys', 'activity', 'activities').match(/topResumedActivity=.*/)?.[0] || ''));
  await shot('share');
  back();
  await until('الرجوع للتطبيق', () => /topResumedActivity=.*jadwali/.test(adb('shell', 'dumpsys', 'activity', 'activities')));
  const name = adb('shell', 'run-as', PKG, 'ls', 'cache').split(/\s+/).find((f) => f.startsWith('jadwali-backup'));
  const backup = JSON.parse(adb('shell', 'run-as', PKG, 'cat', `cache/${name}`));
  assert.equal(backup.tasks.length, tasks);
  await js(`import('/js/store.js').then((s) => s.replaceAll({ tasks: [] }))`);
  assert.equal((await data()).tasks.length, 0);
  await js(`import('/js/store.js').then((s) => s.replaceAll(${JSON.stringify(backup)}))`);
  assert.equal((await data()).tasks.length, tasks);
});

await step('تنبيه فشل الحفظ يظهر ويختفي لما يرجع الحفظ', async () => {
  await js(`(() => { window.__set = Storage.prototype.setItem; Storage.prototype.setItem = () => { throw new Error('x'); }; })()`);
  await js(`import('/js/store.js').then((s) => s.flush())`);
  assert.ok(await js(`document.getElementById('save-alert').textContent.includes('الجهاز رفض الحفظ')`));
  await shot('save-error');
  await js(`(() => { Storage.prototype.setItem = window.__set; })()`);
  await js(`import('/js/store.js').then((s) => s.flush())`);
  assert.ok(await js(`!document.getElementById('save-alert')`));
});

await step('تحديد الموقع لأوقات الصلاة', async () => {
  for (const p of ['COARSE', 'FINE']) adb('shell', 'pm', 'grant', PKG, `android.permission.ACCESS_${p}_LOCATION`);
  await js(`0`);
  const t = setInterval(() => { try { adb('emu', 'geo', 'fix', '39.17', '21.54'); } catch {} }, 1000);
  try {
    const p = await js(`import('/js/prayer.js').then((m) => m.detectLocation()).catch((e) => { throw new Error('location ' + e.code + ' ' + e.message); })`);
    assert.ok(Math.abs(p.lat - 21.54) < 0.1 && Math.abs(p.lng - 39.17) < 0.1, JSON.stringify(p));
  } finally { clearInterval(t); }
});

await step('«راسل المبرمج» يفتح النموذج في متصفح الجوال والتطبيق يبقى مكانه', async () => {
  await click('#btn-settings');
  await click('.settings .btn', 'راسل المبرمج');
  await until('الأنواع', () => js(`document.querySelectorAll('.sheet .action').length === 3`));
  await shot('feedback');
  await click('.sheet .action', 'اقتراح');
  const out = await until('فتح المتصفح', () => {
    const a = adb('shell', 'dumpsys', 'activity', 'activities');
    return !/topResumedActivity=.*jadwali/.test(a) && a;
  });
  assert.match(out, /docs\.google\.com/);
  launch();
  await until('الرجوع', () => js(`!document.hidden`));
  assert.ok((await js(`location.href`)).startsWith('https://localhost'));
  while (await js(`!!document.querySelector('.sheet-wrap.open')`)) { back(); await sleep(500); }
});

await step('بدون أخطاء JavaScript', async () => assert.deepEqual(errors, []));

ws.close();

// النسخة الموقّعة (اللي تنزل للمستخدم) ما تسمح بـ DevTools، فنتأكد إنها تتثبت وتفتح وتتحدّث فوق نفسها
const SIGNED = process.argv[3];
if (SIGNED && existsSync(SIGNED)) await step('النسخة الموقّعة تتثبت وتفتح وتتحدّث', async () => {
  adb('uninstall', PKG);
  adb('install', SIGNED);
  launch();
  await sleep(6000);
  assert.ok(adb('shell', 'pidof', PKG));
  await shot('signed');
  adb('install', '-r', SIGNED);
  launch();
  await sleep(4000);
  assert.ok(adb('shell', 'pidof', PKG));
});
writeFileSync(`${OUT}/logcat.txt`, adbRaw('logcat', '-d', '-t', '3000'));
console.log(failed ? `\nفشل ${failed}` : '\nكل الاختبارات نجحت');
process.exit(failed ? 1 : 0);
