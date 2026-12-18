// يطلّع نتائج حساب الأدوية (doseStats والسجل والتجميع والالتزام) من كود التطبيق القديم نفسه،
// عشان MedsTest في التطبيق الجديد يتأكد إن الحساب مطابق. الوقت ثابت: 18 ديسمبر 2026 الساعة 1:30 الظهر.
// التشغيل: node scripts/make_meds_expected.mjs (يحتاج Playwright). ينحذف مع www يوم التبديل.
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
    let body = await readFile(p);
    // الدوال الداخلية في meds.js نصدّرها للاختبار بس (الملف نفسه ما يتغيّر)
    if (p.endsWith('health/meds.js')) body = `${body}\nexport { historyRows, groupItems, adherence, statsShort, rangeText };\n`;
    rs.writeHead(200, { 'content-type': types[extname(p)] || 'application/octet-stream' }); rs.end(body);
  } catch { rs.writeHead(404); rs.end(); }
}).listen(0);

const input = JSON.parse(await readFile(join(res, 'backup-plain.json'), 'utf8'));
// حالات زيادة: دواء انحذف وباقي سجله، دواء يبدأ بعدين، إيقاف في أول يوم، ودواء انضاف بعد بدايته
input.medLog.push(
  { id: 'x1', medId: 'gone', medName: 'دواء محذوف', dose: '5 مل', date: '2026-10-01', time: '08:00', status: 'taken', at: '2026-10-01T05:00:00.000Z', note: '' },
  { id: 'x2', medId: 'gone', medName: 'دواء محذوف', dose: '5 مل', date: '2026-10-04', time: '08:00', status: 'skipped', at: '2026-10-04T05:00:00.000Z', note: 'نسيت' },
);
input.meds.push(
  { id: 'soon', name: 'مضاد حيوي', dose: '', form: 'capsule', times: ['09:00'], days: [0, 1, 2, 3, 4, 5, 6], food: 'any', startDate: '2026-12-25', endDate: '2027-01-01', color: '#2563EB', note: '', remind: true },
  { id: 'stop1', name: 'بنادول', dose: '500 ملغ', form: 'tablet', times: ['08:00', '20:00'], days: [0, 1, 2, 3, 4, 5, 6], food: 'after', startDate: '2026-12-10', endDate: '2026-12-10', stopped: true, color: '#DC2626', note: '', remind: true, addedOn: '2026-12-10' },
  { id: 'late', name: 'فيتامين ب', dose: '', form: 'tablet', times: ['07:00', '13:00', '22:00'], days: [0, 2, 4], food: 'with', startDate: '2026-11-01', endDate: '', color: '#16A34A', note: '', remind: true, addedOn: '2026-12-01' },
  { id: 'nofreq', name: 'كريم', past: true, form: 'cream', times: [], days: [0, 1, 2, 3, 4, 5, 6], food: 'any', startDate: '2026-01-01', endDate: '2026-01-10', color: '#64748B', note: '', remind: false, perDay: 0, missed: 0 },
);

const browser = await chromium.launch();
const page = await browser.newPage({ timezoneId: 'Asia/Riyadh' });
await page.clock.setFixedTime(new Date('2026-12-18T13:30:00+03:00'));
await page.goto(`http://127.0.0.1:${server.address().port}/`);
const out = await page.evaluate(async (data) => {
  const store = await import('./js/store.js');
  const meds = await import('./js/health/meds.js');
  store.replaceAll(data);
  const s = store.getState();
  const rows = meds.historyRows();
  const strip = (r) => ({ id: r.id, deleted: !!r.deleted, courseNo: r.courseNo || 0, courseOf: r.courseOf || 0, stats: r.stats });
  return {
    state: s,
    stats: Object.fromEntries(s.meds.map((m) => [m.id, {
      stats: meds.doseStats(m), short: meds.statsShort(meds.doseStats(m)) || null, range: meds.courseRange(m), archived: meds.isArchived(m),
    }])),
    rows: rows.map(strip),
    groups: meds.groupItems(rows).map((it) => (it.courses ? it.courses : [it.row]).map((r) => r.id)),
    adherence: meds.adherence(),
  };
}, input);
await browser.close();
server.close();

await writeFile(join(res, 'meds-state.json'), JSON.stringify(out.state));
delete out.state;
await writeFile(join(res, 'meds-expected.json'), JSON.stringify(out, null, 1));
console.log('meds', Object.keys(out.stats).length, 'rows', out.rows.length, 'groups', out.groups.length, 'adherence', JSON.stringify(out.adherence));
