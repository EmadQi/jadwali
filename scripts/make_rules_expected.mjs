// يطلّع قواعد التنبيهات (buildRules) من كود التطبيق القديم نفسه، عشان RulesTest في التطبيق الجديد
// يتأكد إنها مطابقة. الوقت ثابت: 18 ديسمبر 2026 الساعة 1:30 الظهر.
// التشغيل: node scripts/make_rules_expected.mjs (يحتاج Playwright). ينحذف مع www يوم التبديل.
import { createRequire } from 'node:module';
const { chromium } = createRequire(import.meta.url)('playwright');
import { createServer } from 'node:http';
import { readFile, writeFile } from 'node:fs/promises';
import { join, extname } from 'node:path';

const root = new URL('../www/', import.meta.url).pathname;
const res = new URL('../native/app/src/test/resources/', import.meta.url).pathname;
const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json' };
const server = createServer(async (req, rs) => {
  const p = join(root, decodeURIComponent(new URL(req.url, 'http://x').pathname).replace(/\/$/, '/index.html'));
  try {
    const body = await readFile(p);
    rs.writeHead(200, { 'content-type': types[extname(p)] || 'application/octet-stream' }); rs.end(body);
  } catch { rs.writeHead(404); rs.end(); }
}).listen(0);

const input = JSON.parse(await readFile(join(res, 'meds-state.json'), 'utf8'));
const sid = input.activeSchedule;
// حالات زيادة: مهام بتنبيه (قبل نص الليل، وقت بدون تنبيه، جدول مخفي)، ومواعيد (قبل الساعة 1، بدون وقت، قديم)، وقياسات
input.tasks.push(
  { id: 'r1', scheduleId: sid, title: 'مهمة الفجر', days: [0, 3], start: '00:20', end: '01:00', categoryId: null, color: '#0F9D8A', note: 'ملاحظة', remind: 30 },
  { id: 'r2', scheduleId: sid, title: 'مهمة الحين', days: [1], start: '09:00', end: null, categoryId: null, color: '#0F9D8A', note: '', remind: 0 },
  { id: 'r3', scheduleId: sid, title: 'مهمة 5', days: [2, 4], start: '18:00', end: '19:30', categoryId: null, color: '#0F9D8A', note: '', remind: 5 },
  { id: 'r4', scheduleId: sid, title: 'بدون وقت', days: [2], start: null, end: null, categoryId: null, color: '#0F9D8A', note: '', remind: 10 },
  { id: 'r5', scheduleId: 'hidden-x', title: 'جدول ثاني', days: [2], start: '10:00', end: null, categoryId: null, color: '#0F9D8A', note: '', remind: 10 },
);
input.appointments.push(
  { id: 'a1', title: 'موعد بدري', date: '2026-12-20', time: '00:30', place: 'المستشفى', note: '', color: '#2563EB', remindDay: true, remindHour: true },
  { id: 'a2', title: 'موعد بدون وقت', date: '2026-12-22', time: null, place: '', note: 'صايم', color: '#2563EB', remindDay: true, remindHour: true },
  { id: 'a3', title: 'موعد قديم', date: '2026-12-10', time: '10:00', place: '', note: '', color: '#2563EB', remindDay: true, remindHour: true },
  { id: 'a4', title: 'موعد أمس', date: '2026-12-17', time: '16:00', place: '', note: '', color: '#2563EB', remindDay: false, remindHour: true },
);
input.measureReminders = { bp: { on: true, every: 6, from: '08:00', to: '22:00' }, glucose: { on: true, every: 8, from: '22:00', to: '06:00' }, hr: { on: false, every: 6, from: '08:00', to: '22:00' } };

const browser = await chromium.launch();
const page = await browser.newPage({ timezoneId: 'Asia/Riyadh' });
await page.clock.setFixedTime(new Date('2026-12-18T13:30:00+03:00'));
await page.goto(`http://127.0.0.1:${server.address().port}/`);
const out = await page.evaluate(async (data) => {
  const store = await import('./js/store.js');
  const rem = await import('./js/reminders.js');
  store.replaceAll(data);
  const s = store.getState();
  return { state: s, rules: rem.buildRules(s) };
}, input);
await browser.close();
server.close();

await writeFile(join(res, 'rules-state.json'), JSON.stringify(out.state));
await writeFile(join(res, 'rules-expected.json'), JSON.stringify(out.rules, null, 1));
console.log('rules', out.rules.length, Object.entries(out.rules.reduce((a, r) => ((a[r.kind] = (a[r.kind] || 0) + 1), a), {})).join(' '));
