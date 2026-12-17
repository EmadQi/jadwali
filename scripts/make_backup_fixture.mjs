// يطلّع نسختين احتياطيتين حقيقيتين من كود التطبيق القديم (www) للاختبار في التطبيق الجديد:
// backup-plain.json (البيانات التجريبية لسنتين) وbackup-locked.json (نفسها بكلمة السر test1234).
// التشغيل: node scripts/make_backup_fixture.mjs (يحتاج Playwright). ينحذف مع www يوم التبديل.
import { createRequire } from 'node:module';
const { chromium } = createRequire(import.meta.url)('playwright');
import { createServer } from 'node:http';
import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { join, extname } from 'node:path';

const root = new URL('../www/', import.meta.url).pathname;
const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.woff2': 'font/woff2', '.svg': 'image/svg+xml' };
const server = createServer(async (req, res) => {
  const p = join(root, decodeURIComponent(new URL(req.url, 'http://x').pathname).replace(/\/$/, '/index.html'));
  try { res.writeHead(200, { 'content-type': types[extname(p)] || 'application/octet-stream' }); res.end(await readFile(p)); }
  catch { res.writeHead(404); res.end(); }
}).listen(0);
const url = `http://127.0.0.1:${server.address().port}/`;

const browser = await chromium.launch();
const page = await browser.newPage();
await page.goto(url);
const out = await page.evaluate(async () => {
  const demo = await import('./js/demo.js');
  const store = await import('./js/store.js');
  const backup = await import('./js/export/backup.js');
  // نفس اللي يسويه exportBackup بالضبط
  const data = { app: 'jadwali', exportedAt: new Date().toISOString(), ...store.normalize(demo.buildDemo()) };
  const text = JSON.stringify(data, null, 1);
  return { plain: text, locked: JSON.stringify(await backup.encrypt(text, 'test1234')) };
});
await browser.close();
server.close();

for (const dir of ['native/app/src/test/resources', 'native/app/src/androidTest/assets']) {
  const d = new URL(`../${dir}/`, import.meta.url).pathname;
  await mkdir(d, { recursive: true });
  await writeFile(join(d, 'backup-plain.json'), out.plain);
  await writeFile(join(d, 'backup-locked.json'), out.locked);
}
console.log('plain', out.plain.length, 'locked', out.locked.length);
