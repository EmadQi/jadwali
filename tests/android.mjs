// اختبار التطبيق الحقيقي على محاكي أندرويد (يشتغل في GitHub Actions).
// يتكلم مع WebView مباشرة عن طريق DevTools، بدون أي مكتبة. الاستخدام: node tests/android.mjs app-debug.apk [app-release.apk]
import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import assert from 'node:assert/strict';

const APK = process.argv[2];
const PKG = 'io.github.emadqi.jadwali';
const OUT = 'test-output';
mkdirSync(OUT, { recursive: true });

// كل أمر adb له حد (uiautomator dump ممكن يعلّق في أندرويد 17)
const adbRaw = (...a) => execFileSync('adb', a, { maxBuffer: 64e6, timeout: a[0] === 'install' || a.includes('-W') ? 180_000 : 45_000 });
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
async function evaluate(expression) {
  let timer;
  try {
    return await Promise.race([send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true }),
      new Promise((_, no) => { timer = setTimeout(() => no(new Error('js: ما رد خلال 30 ثانية')), 30_000); })]);
  } finally { clearTimeout(timer); }
}
async function js(expression) {
  let r;
  try { r = await evaluate(expression); } catch (e) {
    // الصفحة ما ردّت (التطبيق في الخلفية أو انقطع الاتصال): نرجّع التطبيق للواجهة ونتصل من جديد ونعيد مرة
    console.log(`   ↻ ${e.message}: نعيد الاتصال`);
    ws?.close(); launch(); await attach();
    r = await evaluate(expression);
  }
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
  for (const x of ['App', 'Filesystem', 'Share', 'SystemBars', 'Jadwali', 'Reminders']) assert.ok(p.includes(x), `ناقص ${x}`);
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

await step('قتل التطبيق فوراً بعد الحفظ (بدون أي انتظار): النسخة الفورية ترجّع آخر تعديل', async () => {
  await js(`import('/js/store.js').then((s) => s.saveTask({ title: 'حفظ فوري', days: [0,1,2,3,4,5,6], start: '10:30', end: null, categoryId: null, color: '#0F9D8A', note: '' }))`);
  // ننتظر النسخة الفورية في ملف التطبيق بس (مو localStorage)، ونقتله على طول
  await until('النسخة الفورية', () => { try { return adb('shell', 'run-as', PKG, 'cat', 'files/save-mirror.json').includes('حفظ فوري'); } catch { return false; } }, 10_000);
  kill();
  launch();
  await attach();
  await until('رجع آخر تعديل', async () => (await data()).tasks.some((t) => t.title === 'حفظ فوري'), 15_000);
  // وانكتب في localStorage نفسه: يبقى بعد فتحة ثانية حتى لو انمسح الملف
  await sleep(1500);
  kill();
  adb('shell', 'run-as', PKG, 'rm', '-f', 'files/save-mirror.json');
  launch();
  await attach();
  assert.ok((await data()).tasks.some((t) => t.title === 'حفظ فوري'), 'ما انكتب في التخزين بعد الاسترجاع');
  // ملف تالف ما يطيّح التطبيق ولا يمسح شي
  kill();
  adb('shell', 'run-as', PKG, 'sh', '-c', `'echo garbage > files/save-mirror.json'`);
  launch();
  await attach();
  assert.ok((await data()).tasks.some((t) => t.title === 'حفظ فوري'));
});

await step('تثبيت تحديث فوق النسخة الحالية ما يمسح شي', async () => {
  kill();
  adb('install', '-r', APK);
  launch();
  await attach();
  const s = await data();
  assert.ok(s.tasks.some((t) => t.id === before[0]) && s.tasks.some((t) => t.title === 'حفظ مفاجئ'));
});

// يضغط زر في النافذة المفتوحة بنصه
const pickOption = (label) => until(`زر ${label}`, () => js(`(() => { const b = [...document.querySelectorAll('.sheet-wrap.open button')].find((x) => x.textContent.trim() === ${JSON.stringify(label)}); if (b) b.click(); return !!b; })()`));

/* ---------- التنبيهات ---------- */
// ساعة الجوال نفسه بعد عدد دقايق
const deviceTime = (plusMin) => js(`(() => { const d = new Date(Date.now() + ${plusMin} * 60000); const p = (n) => String(n).padStart(2, '0');
  return { date: d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate()), time: p(d.getHours()) + ':' + p(d.getMinutes()) }; })()`);
const notifications = () => adb('shell', 'dumpsys', 'notification', '--noredact').split('NotificationRecord(').slice(1)
  .filter((r) => r.includes(`pkg=${PKG}`) && !/mArchive/.test(r.split('\n')[0])).map((r) => r.match(/tag=(\S+?)[ ,]/)?.[1] || r.match(/\|1\|(.+?\|.+?\|.+?)\|\d+/)?.[1] || '');
const shown = (id) => notifications().some((t) => t === id);
// المنبّهات المنتظرة فقط (dumpsys يعرض بعدها إحصائيات القديمة بنفس الاسم)
const armed = () => new RegExp(`#\\d+: Alarm\\{[^}]*${PKG.replaceAll('.', '\\.')}\\}`).test(adb('shell', 'dumpsys', 'alarm'));
// زر في شاشة أندرويد نفسها (مو في صفحتنا)
async function tapUi(what, re, ms = 30_000) {
  const b = await until(what, () => {
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml');
    const node = adb('shell', 'cat', '/sdcard/ui.xml').match(/<node [^>]*>/g).find((n) => re.test(n));
    return node?.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/);
  }, ms);
  adb('shell', 'input', 'tap', String((+b[1] + +b[3]) >> 1), String((+b[2] + +b[4]) >> 1));
}
const saveMed = (id, times, extra = {}) => js(`import('/js/store.js').then((s) => { s.saveMed({ id: '${id}', name: 'دواء ${id}', dose: '5 مل', form: 'syrup', days: [0,1,2,3,4,5,6],
  food: 'after', startDate: '', endDate: '', color: '#DB2777', note: '', remind: true, times: ${JSON.stringify(times)}, ...${JSON.stringify(extra)} }); return s.flush(); })`);
const status = () => js(`Capacitor.Plugins.Reminders.getStatus()`);
// مثل ما يسوي أندرويد لما يحتاج الذاكرة: التطبيق ينقتل وهو بالخلفية
async function killInBackground() {
  adb('shell', 'input', 'keyevent', 'HOME');
  await sleep(2500);
  ws?.close();
  await until('قتل التطبيق', () => { adb('shell', 'am', 'kill', PKG); try { return !adb('shell', 'pidof', PKG); } catch { return true; } });
}

await step('أول دواء: نشرح ثم نطلب إذن التنبيهات', async () => {
  // المهام اللي انضافت من النموذج قبل لها تنبيه افتراضي: نقفله عشان نختبر الأدوية لحالها
  await js(`import('/js/store.js').then((s) => s.update((x) => { x.tasks = x.tasks.map((t) => ({ ...t, remind: null })); }))`);
  // upsert يعطي معرّف جديد لو ما لقاه، فنضيف الأدوية أول بالمعرّفات اللي نبيها
  await js(`import('/js/store.js').then((s) => s.update((x) => { for (const id of ['t1', 't2', 't3']) x.meds.push({ id, name: id, dose: '', form: 'tablet', days: [], times: [], food: 'any', remind: false, color: '#DB2777', note: '' }); }))`);
  await saveMed('t1', [(await deviceTime(-5)).time]);
  await click('.dialog-actions .btn', 'نعم، نبّهني');
  await tapUi('سماح', /permission_allow_button"/);
  await until('مسموحة', async () => (await status()).enabled);
  const s = await status();
  assert.ok(s.next.key === 'med:t1' && s.next.due > Date.now() + 23 * 3600e3 && armed(), JSON.stringify(s));
});

await step('تنبيه الجرعة يوصل في وقته والتطبيق مقتول، وزر «أخذتها» يسجّلها', async () => {
  const t = await deviceTime(2);
  await saveMed('t1', [t.time]);
  await until('الجدولة', async () => (await status()).next?.time === t.time);
  await killInBackground();
  const id = `med:t1|${t.date}|${t.time}`;
  await until('التنبيه', () => shown(id), 150_000);
  const late = adb('shell', 'date', '+%H:%M');
  assert.equal(late, t.time, `تأخر: ${late}`);
  adb('shell', 'cmd', 'statusbar', 'expand-notifications');
  await sleep(2500);
  await shot('notification');
  await tapUi('أخذتها', /text="أخذتها"/);
  await until('اختفى', () => !shown(id));
  adb('shell', 'cmd', 'statusbar', 'collapse');
  launch(); await attach();
  const log = await until('السجل', async () => (await data()).medLog.find((l) => l.medId === 't1' && l.date === t.date && l.time === t.time));
  assert.equal(log.status, 'taken');
  // نقتله على طول بعد التسجيل: localStorage ممكن ما كتب على القرص، فالجرعة لازم تبقى معلّقة في أندرويد
  assert.equal((await js(`Capacitor.Plugins.Reminders.getPending()`)).items.length, 1, 'انمسحت قبل ما نتأكد إنها على القرص');
  kill(); launch(); await attach();
  // لو ضاع الحفظ ترجع من المعلّق، ومرة وحدة بس
  await until('رجعت', async () => (await data()).medLog.some((l) => l.medId === 't1'));
  assert.equal((await data()).medLog.filter((l) => l.medId === 't1').length, 1, 'تكررت الجرعة');
  await sleep(8000);
  kill(); launch(); await attach();
  await until('مسح المعلّق بعد ما انقرت من القرص', async () => (await js(`Capacitor.Plugins.Reminders.getPending()`)).items.length === 0);
  assert.equal((await data()).medLog.filter((l) => l.medId === 't1').length, 1, 'ضاعت الجرعة أو تكررت بعد فتحة ثانية');
});

await step('يوصل وقت خمول الجوال (Doze)، والضغط عليه يفتح الجرعة، والتسجيل داخل التطبيق يشيله', async () => {
  const t = await deviceTime(2);
  await saveMed('t2', [t.time]);
  await until('الجدولة', async () => (await status()).next?.time === t.time);
  await killInBackground();
  adb('shell', 'dumpsys', 'battery', 'unplug');
  adb('shell', 'input', 'keyevent', 'SLEEP');
  console.log('  ', adb('shell', 'dumpsys', 'deviceidle', 'force-idle'));
  const id = `med:t2|${t.date}|${t.time}`;
  try {
    await until('التنبيه', () => shown(id), 150_000);
    assert.equal(adb('shell', 'date', '+%H:%M'), t.time);
  } finally {
    adb('shell', 'dumpsys', 'deviceidle', 'unforce');
    adb('shell', 'dumpsys', 'battery', 'reset');
    adb('shell', 'input', 'keyevent', 'WAKEUP');
    adb('shell', 'wm', 'dismiss-keyguard');
  }
  await sleep(1500);
  adb('shell', 'cmd', 'statusbar', 'expand-notifications');
  await tapUi('التنبيه', /text="وقت الجرعة: دواء t2"/);
  await attach();
  await until('لوحة الجرعة', () => js(`document.querySelector('.sheet-title')?.textContent === 'دواء t2'`));
  await shot('notification-open');
  await click('.btn-ok', 'أخذته');
  await until('التسجيل', async () => (await data()).medLog.some((l) => l.medId === 't2'));
  await until('اختفى', () => !shown(id));
});

await step('المواعيد والقياسات تنجدول، والجرعة المسجّلة والدواء المحذوف ما ينبّهون', async () => {
  const s0 = await data();
  await js(`import('/js/store.js').then((s) => { s.update((x) => { x.meds = x.meds.map((m) => ({ ...m, remind: false })); });
    s.saveAppointment({ title: 'عيادة', date: ${JSON.stringify(await js(`import('/js/time.js').then((t) => t.addDays(t.todayIso(), 40))`))}, time: '10:30', place: '', note: '', color: '#0891B2', remindDay: true, remindHour: true }); })`);
  let n = await until('الموعد', async () => { const x = (await status()).next; return x?.kind === 'appt' && x; });
  assert.equal(n.time, '20:00');
  const m = await deviceTime(2);
  await js(`import('/js/store.js').then((s) => s.setMeasureReminder('bp', { on: true, every: 24, from: '${m.time}', to: '${m.time}' }))`);
  await until('القياس', async () => (await status()).next?.key === 'measure:bp');
  await until('تنبيه القياس والتطبيق مفتوح', () => shown(`measure:bp|${m.date}|${m.time}`), 150_000);
  await js(`import('/js/store.js').then((s) => { s.setMeasureReminder('bp', { on: false, every: 24, from: '08:00', to: '08:00' }); s.update((x) => { x.appointments = []; }); })`);
  await until('ما فيه شي', async () => !(await status()).next && !armed() && !notifications().length);
  const f = await deviceTime(3);
  await saveMed('t3', [f.time]);
  await until('الجدولة', async () => (await status()).next?.date === f.date);
  await js(`import('/js/store.js').then((s) => s.logDose(s.getState().meds.find((x) => x.id === 't3'), '${f.date}', '${f.time}', 'taken'))`);
  await until('تخطى المسجّلة', async () => (await status()).next?.due > Date.now() + 20 * 3600e3);
  assert.ok(s0.meds.length === 3);
});

await step('المهام: «نبّهني» من نموذج المهمة يوصل والتطبيق مقتول، والإلغاء يوقفه', async () => {
  const start = await deviceTime(7);
  const fire = await deviceTime(2);
  await js(`import('/js/form.js').then((f) => f.openTaskForm({ day: new Date().getDay() }))`);
  await until('النموذج', () => js(`!!document.querySelector('.sheet-wrap.open .input-lg')`));
  assert.ok(await js(`[...document.querySelectorAll('.switch-row')].find((r) => r.textContent.includes('نبّهني'))?.querySelector('input').checked`), 'التنبيه مو مفعّل افتراضياً');
  await js(`(() => { const t = document.querySelector('.sheet-wrap.open .input-lg'); t.value = 'اجتماع الفريق'; t.dispatchEvent(new Event('input'));
    const s = document.querySelector('.sheet-wrap.open .time-row input[type=time]'); s.value = '${start.time}'; s.dispatchEvent(new Event('change')); })()`);
  await click('.sheet-wrap.open .remind-chips .chip', 'قبل 5 دقائق');
  await shot('task-remind');
  await click('.sheet-wrap.open .btn-primary', 'إضافة المهمة');
  const task = await until('انحفظت', async () => (await data()).tasks.find((t) => t.title === 'اجتماع الفريق'));
  assert.equal(task.remind, 5);
  await until('الجدولة', async () => (await status()).next?.key === `task:${task.id}`);
  await killInBackground();
  const id = `task:${task.id}|${fire.date}|${fire.time}`;
  await until('تنبيه المهمة', () => shown(id), 150_000);
  launch(); await attach();
  // نقفل التنبيه للمهمة: ما يبقى لها شي مجدول
  await js(`import('/js/store.js').then((s) => s.saveTask({ ...s.getState().tasks.find((t) => t.id === '${task.id}'), remind: null }))`);
  await until('انلغى', async () => (await status()).next?.key !== `task:${task.id}`);
  assert.equal((await data()).tasks.find((t) => t.id === task.id).remind, null);
  await js(`import('/js/store.js').then((s) => s.deleteTask('${task.id}'))`);
});

await step('كورس قديم انضاف بعد ما خلص: جرعاته كاملة، وتبقى بعد إعادة الفتح', async () => {
  const end = await js(`import('/js/time.js').then((t) => t.addDays(t.todayIso(), -30))`);
  const start = await js(`import('/js/time.js').then((t) => t.addDays(t.todayIso(), -100))`);
  // دواء قديم بدون addedOn (مثل اللي انحفظ قبل التحديث)
  await js(`import('/js/store.js').then((s) => { s.update((x) => { x.meds.push({ id: 'old1', name: 'نساسيتو', dose: 'حبه', form: 'tablet', times: ['08:00'], days: [0,1,2,3,4,5,6], food: 'after', startDate: '${start}', endDate: '${end}', color: '#DB2777', note: '', remind: false }); }); return s.flush(); })`);
  await sleep(6000);
  kill(); launch(); await attach();
  const st = await js(`Promise.all([import('/js/store.js'), import('/js/health/meds.js')]).then(([s, m]) => m.doseStats(s.getState().meds.find((x) => x.id === 'old1')))`);
  assert.ok(st.expected === 71 && st.taken === 71, JSON.stringify(st));
  // جديد بدأ قبل 5 أيام: الأيام اللي قبل الإضافة مأخوذة
  await js(`import('/js/store.js').then((s) => { s.saveMed({ name: 'جديد قديم', dose: '', form: 'tablet', times: ['00:00'], days: [0,1,2,3,4,5,6], food: 'any', startDate: '${await js(`import('/js/time.js').then((t) => t.addDays(t.todayIso(), -5))`)}', endDate: '', color: '#000000', note: '', remind: false }); return s.flush(); })`);
  await sleep(6000);
  kill(); launch(); await attach();
  const n = await js(`Promise.all([import('/js/store.js'), import('/js/health/meds.js')]).then(([s, m]) => { const x = s.getState().meds.find((y) => y.name === 'جديد قديم'); return { addedOn: x.addedOn, ...m.doseStats(x) }; })`);
  assert.ok(n.addedOn && n.taken === n.expected - 1, JSON.stringify(n)); // جرعة اليوم بس ناقصة
  await js(`import('/js/store.js').then((s) => { s.update((x) => { x.meds = x.meds.filter((m) => m.id !== 'old1' && m.name !== 'جديد قديم'); }); return s.flush(); })`);
});

await step('خط ثمانية: موجود في قائمة الخطوط ويتحمّل، ويبقى بعد إعادة الفتح', async () => {
  await click('#btn-settings');
  await click('.settings .font-option', 'ثمانية');
  await until('الخط تغيّر', () => js(`getComputedStyle(document.documentElement).getPropertyValue('--font').includes('Thmanyah')`));
  await js(`document.querySelector('.settings .font-option[aria-checked="true"]').scrollIntoView({ block: 'center' })`);
  await shot('font-thmanyah');
  while (await js(`!!document.querySelector('.sheet-wrap.open')`)) { back(); await sleep(500); }
  await sleep(1500);
  kill(); launch(); await attach();
  await until('الخط تحمّل بعد الفتح', () => js(`Promise.all(['400', '700'].map((w) => document.fonts.load(w + " 16px 'Thmanyah Sans'", 'جدولي'))).then((r) => r.every((f) => f.some((x) => x.status === 'loaded'))).catch(() => false)`));
  assert.ok(await js(`getComputedStyle(document.documentElement).getPropertyValue('--font').includes('Thmanyah')`), 'الخط ما انحفظ');
  await shot('app-thmanyah');
  const k = (await data()).settings.design === 'original' ? 'font' : 'designFont';
  await setting(k, k === 'font' ? 'ibm' : 'auto');
});

// نصوص الشاشة (الشاشة الرئيسية مثلاً) من uiautomator
function screenText() {
  adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml');
  return [...adb('shell', 'cat', '/sdcard/ui.xml').matchAll(/text="([^"]*)"/g)].map((m) => m[1]).join(' | ');
}

await step('الودجت: يتضاف من الإعدادات، ويعرض مهام اليوم والجرعة الجاية، ويتحدّث', async () => {
  // المهمة أول اليوم عشان تطلع أول سطر في الودجت (مهام الخطوات اللي قبل ممكن تدفها تحت الشاشة)
  const d = await deviceTime(30);
  await js(`import('/js/store.js').then((s) => { s.saveTask({ title: 'مهمة الودجت', days: [new Date().getDay()], start: '00:05', end: null, categoryId: null, color: '#0F9D8A', note: '', remind: null }); return s.flush(); })`);
  await saveMed('t1', [d.time]);
  // اللي يعرضه الودجت: المهمة، والجرعة الجاية من محرّك التنبيهات
  const p = await until('بيانات الودجت', async () => { const x = await js(`Capacitor.Plugins.Widget.preview()`); return x.rows.includes('مهمة الودجت') && x.dose?.includes('دواء t1') && x; });
  assert.ok(p.dose.includes('5 مل'), JSON.stringify(p));

  await click('#btn-settings');
  await js(`[...document.querySelectorAll('.settings .section-title')].find((x) => x.textContent === 'الودجت').scrollIntoView()`);
  await click('.settings .btn', 'أضف الودجت');
  await sleep(2000);
  await shot('widget-pin-dialog');
  // الزر «Add to home screen» (أندرويد 15 و17)، ونضغط على وسطه
  await tapUi('إضافة الودجت', /text="(Add to home screen|Add|ADD|Add automatically|إضافة)"/);
  await until('انضاف', async () => (await js(`Capacitor.Plugins.Widget.getStatus()`)).count > 0);
  while (await js(`!!document.querySelector('.sheet-wrap.open')`)) { back(); await sleep(500); }

  adb('shell', 'input', 'keyevent', 'HOME');
  let seen = '';
  try {
    await until('الودجت على الشاشة الرئيسية', () => { const x = seen = screenText(); return x.includes('مهمة الودجت') && x.includes('دواء t1') && x; });
  } catch (e) { await shot('widget-home-fail'); throw new Error(`${e.message} | الشاشة: ${seen.slice(0, 600)}`); }
  await shot('widget-home');

  // تعديل من التطبيق يوصل للودجت، ويبقى بعد قتل التطبيق
  launch(); await attach();
  await js(`import('/js/store.js').then((s) => { const x = s.getState().tasks.find((y) => y.title === 'مهمة الودجت'); s.saveTask({ ...x, title: 'مهمة الودجت ٢' }); return s.flush(); })`);
  await sleep(1500);
  await killInBackground();
  await until('تحدّث الودجت', () => screenText().includes('مهمة الودجت ٢'));

  // الضغط على الجرعة في الودجت يفتح الجرعة في التطبيق
  await tapUi('جرعة الودجت', /text="[^"]*دواء t1[^"]*"/);
  await attach();
  await until('انفتحت الجرعة', () => js(`!!document.querySelector('.sheet-wrap.open') && document.querySelector('.sheet-wrap.open').textContent.includes('دواء t1')`));
  await shot('widget-dose-open');
  while (await js(`!!document.querySelector('.sheet-wrap.open')`)) { back(); await sleep(500); }

  await js(`import('/js/store.js').then((s) => { s.update((x) => { x.tasks = x.tasks.filter((y) => !y.title.startsWith('مهمة الودجت')); x.meds = x.meds.map((m) => (m.id === 't1' ? { ...m, remind: false } : m)); }); return s.flush(); })`);
  await until('الودجت فضى', async () => !(await js(`Capacitor.Plugins.Widget.preview()`)).rows.some((r) => r.startsWith('مهمة الودجت')));
});

await step('قسم التنبيهات في الإعدادات والتنبيه التجريبي', async () => {
  await click('#btn-settings');
  await click('.settings .btn', 'تجربة التنبيه');
  await js(`[...document.querySelectorAll('.settings .section-title')].find((x) => x.textContent === 'التنبيهات').scrollIntoView()`);
  await shot('settings-reminders');
  await until('التجريبي', () => shown('test|'), 60_000);
  while (await js(`!!document.querySelector('.sheet-wrap.open')`)) { back(); await sleep(500); }
});

const record = (id) => adb('shell', 'dumpsys', 'notification', '--noredact').split('NotificationRecord(').find((r) => r.includes(`pkg=${PKG}`) && r.includes(id)) || '';
await step('الخصوصية: شاشة القفل بدون تفاصيل (إلا لو اخترتها)، والفتح من تطبيق ثاني ينتجاهل، واسم الدواء في الودجت', async () => {
  // الافتراضي: مخفية في شاشة القفل، ومعها نسخة عامة بدون الاسم
  await js(`Capacitor.Plugins.Reminders.test({ title: 'تنبيه تجريبي', body: 'تجربة الخصوصية' })`);
  await until('التجريبي', () => shown('test|'), 60_000);
  let r = record('test|');
  assert.match(r, /vis=PRIVATE/, r.slice(0, 600));
  console.log('   شاشة القفل:', (r.match(/publicVersion=.{0,160}/) || [''])[0]);
  assert.match(r, /publicVersion=/, 'ما فيه نسخة لشاشة القفل');
  // من الإعدادات: نظهرها
  await click('#btn-settings');
  await until('قسم الخصوصية', () => js(`[...document.querySelectorAll('.settings .section-title')].some((x) => x.textContent === 'الخصوصية')`));
  await js(`[...document.querySelectorAll('.settings .section-title')].find((x) => x.textContent === 'الخصوصية').scrollIntoView()`);
  await shot('settings-privacy');
  await js(`import('/js/reminders.js').then((m) => m.setPrivacy({ lockDetails: true }))`);
  await until('انحفظ', async () => (await data()).settings.privacy?.lockDetails === true);
  await js(`Capacitor.Plugins.Reminders.test({ title: 'تنبيه تجريبي', body: 'تجربة الخصوصية' })`);
  r = await until('ظاهر في شاشة القفل', () => /vis=PUBLIC/.test(record('test|')) && record('test|'), 60_000);
  await js(`import('/js/reminders.js').then((m) => m.setPrivacy({ lockDetails: false }))`);
  while (await js(`!!document.querySelector('.sheet-wrap.open')`)) { back(); await sleep(500); }

  // تطبيق ثاني يفتح جدولي بطلب «تنبيه» مزوّر: ما تنفتح أي نافذة
  const t1 = (await data()).meds.find((m) => m.id === 't1');
  const fake = JSON.stringify({ key: 'med:t1', id: 'med:t1|2030-01-01|09:00', kind: 'dose', date: '2030-01-01', time: '09:00' });
  adb('shell', 'am', 'start', '-n', `${PKG}/.MainActivity`, '-a', 'reminder:fake', '--es', 'reminder', `'${fake}'`, '--es', 'jadwali-token', 'wrong');
  await sleep(3000);
  await attach();
  assert.equal(await js(`!!document.querySelector('.sheet-wrap.open')`), false, 'انفتحت نافذة من طلب مزوّر');
  if (t1) {
    // الودجت: الاسم ظاهر افتراضياً، ويختفي لما نقفله
    await until('الاسم ظاهر', async () => (await js(`Capacitor.Plugins.Widget.preview()`)).dose?.includes('دواء'));
    await js(`import('/js/reminders.js').then((m) => m.setPrivacy({ widgetMedName: false }))`);
    const d = await until('الاسم مخفي', async () => { const x = (await js(`Capacitor.Plugins.Widget.preview()`)).dose; return x?.startsWith('جرعة ·') && !x.includes('دواء') && x; });
    console.log('   ودجت:', d);
    await js(`import('/js/reminders.js').then((m) => m.setPrivacy({ widgetMedName: true }))`);
    await until('رجع الاسم', async () => (await js(`Capacitor.Plugins.Widget.preview()`)).dose?.includes('دواء'));
  }
});

await step('لو انقفلت التنبيهات من الجوال يطلع شريط واضح', async () => {
  await setting('tab', 'health');
  await sleep(1000);
  // سحب الإذن يقفل التطبيق، فنفتحه بعده
  ws.close();
  adb('shell', 'pm', 'revoke', PKG, 'android.permission.POST_NOTIFICATIONS');
  await sleep(1500); launch(); await attach();
  try {
    await until('مقفلة', async () => !(await status()).enabled);
    await until('الشريط', () => js(`!!document.getElementById('reminders-bar')`));
    await shot('reminders-off');
  } finally { adb('shell', 'pm', 'grant', PKG, 'android.permission.POST_NOTIFICATIONS'); }
  adb('shell', 'input', 'keyevent', 'HOME'); await sleep(1000); launch();
  await until('اختفى الشريط', () => js(`!document.getElementById('reminders-bar')`));
  await setting('tab', 'schedule');
});

await step('البيانات التجريبية: تحميل ثم مسح يرجّع الأصلية', async () => {
  const mine = (await data()).tasks.length, logs = (await data()).medLog.length;
  js(`import('/js/demo.js').then((d) => d.loadDemo()).then(() => 1)`);
  await click('.dialog-actions .btn', 'تحميل');
  await until('التجريبية', async () => (await data()).medLog.length > 100);
  js(`import('/js/demo.js').then((d) => d.clearDemo()).then(() => 1)`);
  await click('.dialog-actions .btn', 'مسح');
  await until('الأصلية', async () => (await data()).tasks.length === mine && (await data()).medLog.length === logs);
  js(`import('/js/demo.js').then((d) => d.loadDemo()).then(() => 1)`);
  await click('.dialog-actions .btn', 'تحميل');
  await until('التجريبية', async () => (await data()).medLog.length > 100);
});

await step('رمل وزجاج بالنهاري والليلي + كل العروض + صحتي', async () => {
  for (const design of ['raml', 'zujaj']) for (const theme of ['light', 'dark']) {
    await setting('design', design); await setting('theme', theme);
    assert.deepEqual(await js(`[document.documentElement.dataset.design, document.documentElement.dataset.theme]`), [design, theme]);
    await setting('tab', 'schedule'); await shot(`${design}-${theme}-schedule`);
    // الواجهة بدون علامات «مولّدة»: أيقونات Phosphor، والتبويب المختار أيقونته معبّاة، وبدون شريط جانبي في البطاقة
    const look = await js(`(() => { const f = document.querySelector('.tab-btn.on .ic-f'), c = document.querySelector('.task-card');
      return { box: document.querySelector('.tab-btn .ic svg')?.getAttribute('viewBox'), filled: f ? getComputedStyle(f).display : '',
        side: c ? parseFloat(getComputedStyle(c).borderInlineStartWidth) : 0 }; })()`);
    assert.equal(look.box, '0 0 256 256'); assert.equal(look.filled, 'block'); assert.ok(look.side <= 1, `شريط جانبي: ${look.side}`);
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

await step('تغيير الحجم من زر الجدول وزر صحتي، ويبقى بعد إعادة الفتح', async () => {
  const zoom = () => js(`+getComputedStyle(document.querySelector('#view')).zoom`);
  for (const [tab, key] of [['schedule', 'tableSize'], ['health', 'healthSize']]) {
    await setting('tab', tab);
    await click('.head-size');
    await click('.sheet [role=radio], .sheet .seg button, .sheet button', 'صغير');
    await until('الحفظ', async () => (await data()).settings[key] === 'sm');
    assert.equal(await zoom(), 0.8);
    await shot(`size-${tab}`);
    back();
    await until('القفل', () => js(`!document.querySelector('.sheet')`));
  }
  await sleep(1000);
  kill(); launch(); await attach();
  assert.equal(await zoom(), 0.8);
  await setting('healthSize', 'lg'); await setting('tableSize', 'md'); await setting('tab', 'schedule');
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
    // adb pull يفشل أحياناً في المحاكي: نعيد
    for (let i = 0; ; i++) { try { adb('pull', path, `${OUT}/${r.name}`); break; } catch (e) { if (i >= 3) throw e; await sleep(2000); } }
    adb('shell', 'rm', path);
  }
});

await step('النسخة الاحتياطية تنكتب كاملة وتفتح قائمة المشاركة، والاسترجاع يرجّعها', async () => {
  const tasks = (await data()).tasks.length;
  js(`import('/js/export/backup.js').then((b) => b.exportBackup())`).catch(() => {});
  await pickOption('بدون كلمة سر');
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

await step('النسخة الاحتياطية بكلمة سر: الملف مقفول، وكلمة السر الغلط ترفض، والصحيحة ترجّع كل شي', async () => {
  const tasks = (await data()).tasks.length;
  adb('shell', 'run-as', PKG, 'sh', '-c', `'rm -f cache/jadwali-backup*'`);
  js(`import('/js/export/backup.js').then((b) => b.exportBackup())`).catch(() => {});
  await pickOption('بكلمة سر');
  await until('خانة كلمة السر', () => js(`document.querySelectorAll('.pass-form input[type=password]').length === 2`));
  await js(`(() => { const [a, b] = document.querySelectorAll('.pass-form input'); a.value = 'سر-1234'; b.value = 'سر-1234'; })()`);
  await shot('backup-password');
  await pickOption('موافق');
  await until('قائمة المشاركة', () => /chooser|resolver/i.test(adb('shell', 'dumpsys', 'activity', 'activities').match(/topResumedActivity=.*/)?.[0] || ''));
  back();
  await until('الرجوع للتطبيق', () => /topResumedActivity=.*jadwali/.test(adb('shell', 'dumpsys', 'activity', 'activities')));
  const name = adb('shell', 'run-as', PKG, 'ls', 'cache').split(/\s+/).find((f) => f.startsWith('jadwali-backup'));
  const raw = adb('shell', 'run-as', PKG, 'cat', `cache/${name}`);
  const box = JSON.parse(raw);
  assert.equal(box.enc, 'aes-gcm');
  assert.ok(!raw.includes('اختبار الحفظ') && !raw.includes('دواء t1') && !('tasks' in box), 'البيانات مكشوفة في الملف');
  const res = await js(`import('/js/export/backup.js').then(async (b) => {
    const box = ${raw};
    const bad = await b.decrypt(box, 'غلط');
    const good = JSON.parse(await b.decrypt(box, 'سر-1234'));
    return { bad, tasks: good.tasks.length };
  })`);
  assert.equal(res.bad, null, 'كلمة السر الغلط فتحت الملف');
  assert.equal(res.tasks, tasks);
});

const dayOn = () => js(`[...document.querySelectorAll('#days .day-btn')].findIndex((b) => b.classList.contains('on'))`);
const motion = () => js(`import('/js/motion.js').then((m) => ({ ...m.motionStats, can: m.canAnimate() }))`);
const reduceMotion = (on) => send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-reduced-motion', value: on ? 'reduce' : 'no-preference' }] });

// قبل خطوات السلاسة: نقفل أي نافذة باقية من الخطوات اللي قبل
const closeSheets = async () => { while (await js(`!!document.querySelector('.sheet-wrap.open')`)) { back(); await sleep(500); } };

await step('انتقالات ناعمة: تغيير اليوم وطريقة العرض والقسم، وفورية مع «تقليل الحركة»', async () => {
  await closeSheets();
  await setting('tab', 'schedule'); await setting('view', 'timeline');
  await reduceMotion(false);
  const m0 = await motion();
  assert.ok(m0.can, 'View Transitions مو مدعومة في WebView');
  // اليوم: الحركة تمشي، والاتجاه حسب ترتيب الأيام
  const d0 = await dayOn();
  const d1 = d0 === 6 ? 5 : d0 + 1;
  const dir = await js(`(() => { document.querySelectorAll('#days .day-btn')[${d1}].click(); return document.documentElement.dataset.vt; })()`);
  assert.equal(dir, d1 > d0 ? 'next' : 'prev');
  await until('اليوم تغيّر', async () => (await dayOn()) === d1);
  await shot('motion-day');
  await click('#viewbar .view-btn', 'بطاقات');
  await until('العرض تغيّر', async () => (await data()).settings.view === 'cards');
  await click('#tabbar .tab-btn', 'صحتي');
  await until('القسم تغيّر', async () => (await data()).settings.tab === 'health');
  await click('#tabbar .tab-btn', 'الجدول');
  await until('رجع للجدول', async () => (await data()).settings.tab === 'schedule');
  const m1 = await motion();
  assert.equal(m1.animated - m0.animated, 4, JSON.stringify([m0, m1]));
  await until('خلصت الحركة', () => js(`!document.documentElement.dataset.vt`));
  // تقليل الحركة: فوري (نفس اللحظة) وبدون View Transition
  await reduceMotion(true);
  assert.equal((await motion()).can, false);
  const now = await js(`(() => { document.querySelectorAll('#days .day-btn')[${d0}].click(); return [...document.querySelectorAll('#days .day-btn')].findIndex((b) => b.classList.contains('on')); })()`);
  assert.equal(now, d0, 'التغيير مو فوري');
  const m2 = await motion();
  assert.ok(m2.instant === m1.instant + 1 && m2.animated === m1.animated, JSON.stringify(m2));
  // نرجّع إعداد المحاكي مثل ما كان
  await send('Emulation.setEmulatedMedia', { features: [] });
  await setting('view', 'timeline');
});

// سحب بأصابع وهمية (نفس أحداث المؤشر)، للحالات اللي ما ينفع فيها سحب حقيقي (حافة الشاشة ترجع)
const fakeSwipe = (x0, y0, x1, y1, target = '#view') => js(`(async () => {
  const el = document.querySelector(${JSON.stringify(target)});
  const fire = (type, x, y) => (type === 'pointerdown' ? el : document.elementFromPoint(x, y) || el).dispatchEvent(new PointerEvent(type, { bubbles: true, pointerId: 7, pointerType: 'touch', isPrimary: true, clientX: x, clientY: y }));
  fire('pointerdown', ${x0}, ${y0});
  for (let i = 1; i <= 5; i++) { fire('pointermove', ${x0} + (${x1} - ${x0}) * i / 5, ${y0} + (${y1} - ${y0}) * i / 5); await new Promise((r) => setTimeout(r, 16)); }
  fire('pointerup', ${x1}, ${y1});
  await new Promise((r) => setTimeout(r, 400));
  return [...document.querySelectorAll('#days .day-btn')].findIndex((b) => b.classList.contains('on'));
})()`);

await step('السحب بين الأيام: باتجاه RTL، وما يتعارض مع التمرير والشبكة والنوافذ وحافة الشاشة', async () => {
  await closeSheets();
  await setting('tab', 'schedule'); await setting('view', 'timeline');
  await js(`document.querySelectorAll('#days .day-btn')[2].click()`);
  await until('الثلاثاء', async () => (await dayOn()) === 2);
  // سحب حقيقي على الشاشة: لليمين = اليوم اللي بعده (مثل شريط الأيام)
  const g = await js(`(() => { const r = document.getElementById('view').getBoundingClientRect(); return { w: innerWidth, y: Math.round(Math.min(r.top + 200, innerHeight - 150)), dpr: devicePixelRatio }; })()`);
  const px = (v) => String(Math.round(v * g.dpr));
  adb('shell', 'input', 'swipe', px(g.w * 0.25), px(g.y), px(g.w * 0.8), px(g.y), '180');
  try { await until('السحب لليمين', async () => (await dayOn()) === 3, 10_000); } catch (e) {
    throw new Error(`${e.message} | السحب: ${await js(`(({ swipe, swipeTrail }) => swipe + ' ' + swipeTrail)(document.getElementById('view').dataset)`)} | ${JSON.stringify(g)}`);
  }
  adb('shell', 'input', 'swipe', px(g.w * 0.8), px(g.y), px(g.w * 0.25), px(g.y), '180');
  await until('السحب لليسار', async () => (await dayOn()) === 2);
  // التمرير العمودي يبقى تمرير ويوم ما يتغيّر
  await js(`import('/js/store.js').then((s) => { for (let i = 0; i < 14; i++) s.saveTask({ title: 'تمرير ' + i, days: [2], start: String(6 + i).padStart(2, '0') + ':00', end: null, categoryId: null, color: '#0F9D8A', note: '', remind: null }); return s.flush(); })`);
  await sleep(500);
  adb('shell', 'input', 'swipe', px(g.w * 0.5), px(g.y + 250), px(g.w * 0.55), px(g.y - 100), '250');
  await sleep(600);
  assert.ok((await js(`scrollY`)) > 50, 'ما تمرر');
  assert.equal(await dayOn(), 2, 'التمرير غيّر اليوم');
  await js(`window.scrollTo({ top: 0 })`);
  // الحالات: من حافة الشاشة، ونافذة مفتوحة، وعرض الشبكة، وآخر يوم
  assert.equal(await fakeSwipe(8, g.y, g.w * 0.7, g.y), 2, 'سحب من الحافة غيّر اليوم');
  assert.equal(await fakeSwipe(g.w * 0.3, g.y, g.w * 0.8, g.y), 3, 'السحب الوهمي ما يشتغل');
  await js(`import('/js/form.js').then((f) => f.openTaskForm({ day: 3 }))`);
  await until('النافذة', () => js(`!!document.querySelector('.sheet-wrap.open')`));
  assert.equal(await fakeSwipe(g.w * 0.3, g.y, g.w * 0.8, g.y), 3, 'السحب والنافذة مفتوحة غيّر اليوم');
  while (await js(`!!document.querySelector('.sheet-wrap.open')`)) { back(); await sleep(500); }
  await setting('view', 'grid'); await sleep(400);
  assert.equal(await fakeSwipe(g.w * 0.3, g.y, g.w * 0.8, g.y), 3, 'السحب في الشبكة غيّر اليوم');
  await setting('view', 'timeline'); await sleep(400);
  await js(`document.querySelectorAll('#days .day-btn')[6].click()`);
  await until('السبت', async () => (await dayOn()) === 6);
  assert.equal(await fakeSwipe(g.w * 0.3, g.y, g.w * 0.8, g.y), 6, 'بعد السبت');
  await js(`import('/js/store.js').then((s) => { s.update((x) => { x.tasks = x.tasks.filter((t) => !t.title.startsWith('تمرير ')); }); return s.flush(); })`);
});

await step('اهتزاز خفيف لما تسجّل «أخذتها» داخل التطبيق، بعد الحفظ بس', async () => {
  const t = await deviceTime(-2);
  // البيانات التجريبية شغّالة هنا (الأدوية t1..t3 مو موجودة)، فنضيف دواء باسم ونلقاه بالاسم
  await closeSheets();
  await js(`import('/js/store.js').then((s) => { s.saveMed({ name: 'دواء الاهتزاز', dose: '', form: 'tablet', days: [0,1,2,3,4,5,6], food: 'any', startDate: '', endDate: '', color: '#DB2777', note: '', remind: false, times: ['${t.time}'] }); return s.flush(); })`);
  await setting('tab', 'health'); await setting('healthTab', 'meds');
  const n0 = await js(`import('/js/native.js').then((n) => n.hapticLog.length)`);
  await click('.dose-check[aria-label^="أخذت دواء الاهتزاز "]');
  await until('انسجلت', async () => (await data()).medLog.some((l) => l.medName === 'دواء الاهتزاز' && l.date === t.date && l.time === t.time && l.status === 'taken'));
  assert.equal(await js(`import('/js/native.js').then((n) => n.hapticLog.length)`), n0 + 1, 'ما اهتز');
  assert.equal(typeof (await js(`Capacitor.Plugins.Jadwali.haptic()`)).vibrated, 'boolean');
  // لو الحفظ فشل: ما يهتز
  await js(`import('/js/store.js').then((s) => { const m = s.getState().meds.find((x) => x.name === 'دواء الاهتزاز'); s.logDose(m, '${t.date}', '${t.time}', null); return s.flush(); })`);
  await sleep(500);
  await js(`(() => { window.__set = Storage.prototype.setItem; Storage.prototype.setItem = () => { throw new Error('x'); }; })()`);
  await click('.dose-check[aria-label^="أخذت دواء الاهتزاز "]');
  await sleep(500);
  await js(`(() => { Storage.prototype.setItem = window.__set; })()`);
  assert.equal(await js(`import('/js/native.js').then((n) => n.hapticLog.length)`), n0 + 1, 'اهتز والحفظ فاشل');
  await js(`import('/js/store.js').then((s) => s.flush())`);
  await until('رجع الحفظ', () => js(`!document.getElementById('save-alert')`));
  await setting('tab', 'schedule');
});

await step('جرعات اليوم: الدواء المنتهي ينبّه، وزر «أخذتها» علامته باهتة واسمه فيه الوقت', async () => {
  const t = await deviceTime(-1);
  // البيانات التجريبية شغّالة هنا، فنضيف الدواء باسم ونلقاه بالاسم ونحذفه بعدين
  await closeSheets();
  await js(`import('/js/store.js').then((s) => { s.saveMed({ name: 'دواء منتهي', dose: '', form: 'tablet', days: [0,1,2,3,4,5,6], food: 'any', startDate: '', endDate: '', expiryDate: '2020-01-01', color: '#2563EB', note: '', remind: false, times: ['${t.time}'] }); return s.flush(); })`);
  await setting('tab', 'health'); await setting('healthTab', 'meds');
  const label = await js(`import('/js/time.js').then((m) => 'أخذت دواء منتهي ' + m.fmt('${t.time}'))`);
  await until('ظهر الدواء', () => js(`!!document.querySelector(${JSON.stringify(`.dose-check[aria-label="${label}"]`)})`));
  const row = await js(`(() => { const b = document.querySelector(${JSON.stringify(`.dose-check[aria-label="${label}"]`)}); const r = b.closest('.dose-row');
    return { expired: r.querySelector('.log-tag.expired')?.textContent.trim() || '', faint: +getComputedStyle(b.querySelector('.ic')).opacity }; })()`);
  assert.equal(row.expired, 'منتهي الصلاحية');
  assert.ok(row.faint < 0.5, `العلامة مو باهتة: ${row.faint}`);
  await shot('dose-expired');
  await js(`import('/js/store.js').then((s) => { const m = s.getState().meds.find((x) => x.name === 'دواء منتهي'); s.deleteMed(m.id); return s.flush(); })`);
  await setting('tab', 'schedule');
});

// صورة علبة مرسومة: الاسم والتركيز بخط كبير، وباركود EAN-13 تحتهم
const boxImage = `(async () => {
  const c = document.createElement('canvas'); c.width = 1000; c.height = 720;
  const g = c.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height); g.fillStyle = '#000';
  g.font = 'bold 120px sans-serif'; g.fillText('PANADOL', 70, 170);
  g.font = '72px sans-serif'; g.fillText('500 mg Tablets', 70, 290);
  const d = '628108601101'.split('').map(Number);
  const code = d.join('') + (10 - d.reduce((s, n, i) => s + n * (i % 2 ? 3 : 1), 0) % 10) % 10;
  const L = ['0001101', '0011001', '0010011', '0111101', '0100011', '0110001', '0101111', '0111011', '0110111', '0001011'];
  const R = L.map((x) => x.replace(/./g, (b) => (b === '0' ? '1' : '0'))), G = R.map((x) => [...x].reverse().join(''));
  const P = ['LLLLLL', 'LLGLGG', 'LLGGLG', 'LLGGGL', 'LGLLGG', 'LGGLLG', 'LGGGLL', 'LGLGLG', 'LGLGGL', 'LGGLGL'][+code[0]];
  const n = [...code].map(Number);
  const bits = '101' + n.slice(1, 7).map((v, i) => (P[i] === 'L' ? L : G)[v]).join('') + '01010' + n.slice(7).map((v) => R[v]).join('') + '101';
  [...bits].forEach((b, i) => { if (b === '1') g.fillRect(200 + i * 5, 380, 5, 250); });
  return { code, blob: await new Promise((ok) => c.toBlob(ok, 'image/png')) };
})()`;

await step('تصوير العلبة: يقرأ الاسم والتركيز والباركود داخل الجوال (ML Kit)، وتتعبّى شاشة المراجعة', async () => {
  await closeSheets();
  // النموذج ينزل من خدمات قوقل. المحاكي ما فيه متجر Play فممكن ما ينزل أبداً: نستنى شوي، ولو ما نزل
  // نتأكد إن الرسالة واضحة وما يعلّق (القراءة نفسها انختبرت بنفس الكود والنماذج داخل التطبيق، نسخة 1.0.47)
  let r;
  for (let i = 0; ; i++) {
    r = await js(`(async () => {
      const { code, blob } = await ${boxImage};
      const e = await import('/js/scan/engine.js');
      const t = Date.now();
      try { return { code, caps: e.capabilities(), raw: await e.analyzeImage(blob), ms: Date.now() - t }; }
      catch (err) { return { wait: err.code === 'NOT_READY', error: String(err.message || err), ms: Date.now() - t }; }
    })()`);
    if (r.raw || !r.wait || i >= 3) break;
    await sleep(10_000);
  }
  if (!r.raw) {
    assert.ok(r.wait, `القارئ: ${r.error}`);
    assert.ok(r.ms < 45_000, `علّق ${r.ms}ms`);
    console.log(`   ⚠️ نموذج القراءة ما نزل في المحاكي (بدون متجر Play)، والرسالة واضحة: ${r.error}`);
    await js(`import('/js/scan/review.js').then((m) => m.openScan({ onApply() {} }))`);
    await until('شاشة التصوير', () => js(`!!document.querySelector('.sheet-wrap.open .scan-buttons')`));
    await closeSheets();
    return;
  }
  console.log(`   القراءة خلال ${r.ms}ms: ${r.raw.blocks.map((b) => b.text).join(' / ')} | ${r.raw.barcodes.map((b) => b.format + ':' + b.raw).join(' ')}`);
  assert.ok(r.caps.native && r.caps.text && r.caps.barcode, JSON.stringify(r.caps));
  assert.ok(r.raw.blocks.some((b) => /PANADOL/i.test(b.text) && b.height > 0), 'ما قرأ الاسم');
  assert.ok(r.raw.blocks.some((b) => /500\s*mg/i.test(b.text)), 'ما قرأ التركيز');
  assert.ok(r.raw.barcodes.some((b) => b.raw === r.code && b.format === 'ean_13'), 'ما قرأ الباركود');
  // نفس النتيجة تعبّي شاشة «تصوير علبة الدواء»
  await js(`(async () => { const { blob } = await ${boxImage}; const e = await import('/js/scan/engine.js'); const m = await import('/js/scan/review.js');
    const s = m.openScan({ onApply() {} }); await s.feed(await e.analyzeImage(blob)); })()`);
  await until('الاسم في المراجعة', () => js(`/PANADOL/i.test(document.querySelector('.sheet-wrap.open .input-lg')?.value || '')`));
  await shot('scan-review');
  // صورة فاضية: رسالة واضحة بدون خطأ
  const empty = await js(`(async () => { const c = document.createElement('canvas'); c.width = 400; c.height = 300; const g = c.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, 400, 300);
    const e = await import('/js/scan/engine.js'); return e.analyzeImage(await new Promise((ok) => c.toBlob(ok, 'image/png'))); })()`);
  assert.equal(empty.blocks.length + empty.barcodes.length, 0, JSON.stringify(empty));
  await closeSheets();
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

await step('بعد إعادة تشغيل الجوال: التنبيه يوصل بدون ما ينفتح التطبيق', async () => {
  js(`import('/js/demo.js').then((d) => d.clearDemo()).then(() => 1)`);
  await click('.dialog-actions .btn', 'مسح');
  await until('الأصلية', async () => (await data()).meds.some((m) => m.id === 't1'));
  const t = await deviceTime(2);
  await saveMed('t1', [t.time]);
  // التاريخ كمان: لو الجرعة مسجّلة يصير الجاي بكرة بنفس الوقت
  await until('الجدولة', async () => { const n = (await status()).next; return n?.time === t.time && n.date === t.date; });
  await sleep(1000);
  ws.close();
  adb('reboot');
  await sleep(5000);
  adb('wait-for-device');
  await until('التشغيل', () => adb('shell', 'getprop', 'sys.boot_completed') === '1', 240_000);
  await until('التنبيه', () => shown(`med:t1|${t.date}|${t.time}`), 240_000);
  await until('منبّه بكرة', armed);
  adb('shell', 'wm', 'dismiss-keyguard');
  launch(); await attach();
});

await step('الساعة الذكية: قراءات Health Connect تنحفظ في القياسات «من الساعة»، وتبقى بعد إعادة الفتح، وما تتكرر', async () => {
  const H = 'Capacitor.Plugins.Health';
  const before = await js(`${H}.status()`);
  console.log(`   Health Connect: ${JSON.stringify(before)}`);
  assert.equal(before.available, 'ok');
  assert.deepEqual(before.granted, []);
  // الإذن (بدل نافذة Health Connect) + قراءات تجريبية كأنها من الساعة (نسخة الاختبار بس)
  for (const p of ['READ_HEART_RATE', 'READ_RESTING_HEART_RATE', 'READ_OXYGEN_SATURATION', 'READ_BLOOD_PRESSURE', 'READ_BLOOD_GLUCOSE', 'READ_WEIGHT', 'READ_BODY_TEMPERATURE',
    'WRITE_HEART_RATE', 'WRITE_OXYGEN_SATURATION', 'WRITE_BLOOD_PRESSURE', 'WRITE_BLOOD_GLUCOSE', 'WRITE_WEIGHT']) adb('shell', 'pm', 'grant', PKG, `android.permission.health.${p}`);
  assert.equal((await js(`${H}.status()`)).granted.length, 7);
  await js(`${H}.testInsert()`);
  await setting('tab', 'health'); await setting('healthTab', 'measures');
  const n = await js(`import('/js/health/connect.js').then(async (c) => { const s = await import('/js/store.js'); s.setSetting('watch', { on: true, at: null }); return c.syncWatch(); })`);
  assert.ok(n >= 5, `انسحب ${n}`);
  const check = async () => {
    const w = (await data()).measures.filter((m) => m.source === 'watch');
    const by = (t) => w.filter((m) => m.type === t);
    assert.deepEqual(by('bp').map((m) => m.value), [{ sys: 121, dia: 79 }]);
    assert.deepEqual(by('spo2').map((m) => m.value.v), [97]);
    assert.deepEqual(by('weight').map((m) => m.value.v), [72.4]);
    assert.deepEqual(by('glucose').map((m) => m.value.v), [104]);
    assert.deepEqual(by('hr').map((m) => m.value.v), [72]);
    return w.length;
  };
  const count = await check();
  await until('البطاقة', () => js(`document.querySelector('.watch-card')?.textContent.includes('مربوطة')`));
  await until('من الساعة في الصفحة', () => js(`document.body.textContent.includes('121/79') || document.body.textContent.includes('121')`));
  await shot('watch-linked');
  // بعد قتل التطبيق: القراءات في التخزين، والمزامنة تلقائية وما تكرر
  kill(); launch(); await attach();
  await until('مزامنة الفتح', async () => (await data()).settings.watch?.at);
  await sleep(1500);
  assert.equal(await check(), count, 'تكررت القراءات');
  await js(`import('/js/health/connect.js').then((c) => c.syncWatch())`);
  assert.equal(await check(), count, 'تكررت بعد مزامنة ثانية');
  // إيقاف الربط: ما تنسحب قراءات جديدة
  await js(`import('/js/store.js').then((s) => { s.setSetting('watch', { on: false, at: null }); return s.flush(); })`);
  assert.equal(await js(`import('/js/health/connect.js').then((c) => c.syncWatch())`), 0);
  await setting('tab', 'schedule');
});

await step('المتانة: نص طويل جداً ورموز، ونسخة احتياطية تالفة، وتغيير المنطقة الزمنية', async () => {
  // نص طويل فيه رموز وكود: ينحفظ مثل ما هو ويطلع نص (ما ينفّذ)
  const long = 'مهمة ' + 'ط'.repeat(3000) + ' <img src=x onerror="window.__xss=1"> 😀 & " \' \\ ' + '٫٪'.repeat(50);
  await setting('tab', 'schedule'); await setting('view', 'list');
  await js(`import('/js/store.js').then((s) => { s.saveTask({ title: ${JSON.stringify(long)}, days: [0,1,2,3,4,5,6], start: '05:00', end: null, categoryId: null, color: '#0F9D8A', note: ${JSON.stringify(long)}, remind: null }); return s.flush(); })`);
  // WebView يكتب على القرص بعد ثانية تقريباً (شوف «أخطاء ما تتكرر»)، مثل خطوة «قتل التطبيق فجأة»
  await sleep(1500);
  kill(); launch(); await attach();
  await until('النص الطويل بعد إعادة الفتح', async () => (await data()).tasks.some((t) => t.title === long && t.note === long));
  await sleep(800);
  assert.equal(await js(`!!window.__xss || !!document.querySelector('#view img[src="x"]')`), false, 'النص انفّذ كـ HTML');
  // ملفات تالفة: normalize ما يطيح وما يرجّع شي ناقص
  const bad = await js(`import('/js/store.js').then((s) => [null, 5, 'x', [], { tasks: 'x', meds: [null, 1, {}], medLog: {}, measures: [{ type: 'bp' }], settings: 7 }, { tasks: [{}], schedules: 'y' }]
    .map((d) => { try { const n = s.normalize(d); return ['tasks', 'meds', 'medLog', 'measures', 'appointments', 'schedules'].every((k) => Array.isArray(n[k])) && typeof n.settings === 'object' ? 'ok' : 'ناقص'; } catch (e) { return 'طاح: ' + e.message; } }))`);
  assert.deepEqual(bad, bad.map(() => 'ok'), JSON.stringify(bad));
  const before = (await data()).tasks.length;
  // تغيير المنطقة الزمنية: التطبيق يفتح والبيانات مثل ما هي
  const tz = adb('shell', 'getprop', 'persist.sys.timezone') || 'UTC';
  try {
    adb('shell', 'service', 'call', 'alarm', '3', 's16', 'America/New_York');
    kill(); launch(); await attach();
    await until('بعد تغيير المنطقة', async () => (await data()).tasks.length === before);
    await until('الجدول يطلع', () => js(`document.querySelectorAll('#days .day-btn').length === 7`));
  } finally {
    adb('shell', 'service', 'call', 'alarm', '3', 's16', tz);
  }
  await js(`import('/js/store.js').then((s) => { for (const t of s.getState().tasks.filter((x) => x.title.length > 2000)) s.deleteTask(t.id); return s.flush(); })`);
  await setting('view', 'timeline');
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
