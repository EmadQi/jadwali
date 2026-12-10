// تحويل جزء من الواجهة إلى صورة: نضع العنصر داخل SVG (foreignObject) مع التصميم
// والخطوط مضمّنة، ثم يرسمه المتصفح نفسه على canvas. لأن المتصفح هو اللي يرسم النص،
// الحروف العربية تتصل والاتجاه يطلع صح، بدون أي مكتبة خارجية.
import { FONTS } from '../constants.js';

const cache = new Map();
const text = (url) => cache.get(url) || cache.set(url, fetch(url).then((r) => r.text())).get(url);

function toDataUrl(url) {
  if (!cache.has(url)) {
    cache.set(url, fetch(url).then((r) => r.blob()).then((b) => new Promise((ok) => {
      const fr = new FileReader();
      fr.onload = () => ok(fr.result);
      fr.readAsDataURL(b);
    })));
  }
  return cache.get(url);
}

// التصميم كامل + خطوط العائلة المستخدمة فقط (مضمّنة كبيانات)
async function styles(family) {
  const [app, fonts] = await Promise.all([text('css/app.css'), text('css/fonts.css')]);
  const name = family.replace(/'/g, '');
  const faces = (fonts.match(/@font-face\{[^}]+\}/g) || []).filter((f) => f.includes(`'${name}'`));
  const inlined = await Promise.all(faces.map(async (f) => {
    const url = f.match(/url\(\.\.\/([^)]+)\)/)[1];
    return f.replace(/url\([^)]+\)/, `url(${await toDataUrl(url)})`);
  }));
  // :root داخل الصورة هو حاوية التصدير
  return inlined.join('\n') + '\n' + app.replace(/:root/g, '.x-root');
}

// حاوية مخفية بنفس إعدادات المظهر، نرسم فيها محتوى التصدير ونقيسه
export function makeHost(width, { theme } = {}) {
  const root = document.documentElement;
  const host = document.createElement('div');
  host.className = 'x-root export-host';
  host.dir = 'rtl';
  host.lang = 'ar';
  host.dataset.theme = theme || root.dataset.theme;
  host.dataset.density = root.dataset.density || 'comfy';
  host.style.cssText = `${root.style.cssText};width:${width}px`;
  // المسرح خارج الشاشة، والحاوية نفسها بدون أي تموضع (عشان تطلع صح داخل الصورة)
  const stage = document.createElement('div');
  stage.className = 'export-stage';
  stage.append(host);
  document.body.append(stage);
  host.remove = () => stage.remove();
  return host;
}

// ارتفاعات يسمح القص عندها بين صفحات PDF (بين الصفوف، ما يقص بطاقة بالنص)
const BREAKS = '.tl-row, .clist-row, .clist-prayer, .period, .cards-grid > *, .today-block, .today-hero, .x-day, .x-block, .x-row, tr, .wcol';

export async function capture(host, { scale = 2, breakAt = BREAKS } = {}) {
  await document.fonts.ready;
  const width = host.offsetWidth;
  const height = Math.ceil(host.scrollHeight);
  const top = host.getBoundingClientRect().top;
  const breaks = [...host.querySelectorAll(breakAt)].map((el) => Math.round((el.getBoundingClientRect().top - top) * scale));

  const fam = getComputedStyle(document.documentElement).getPropertyValue('--font').trim() || FONTS[0].family;
  const css = await styles(fam.split(',')[0]);
  const rootSize = parseFloat(getComputedStyle(document.documentElement).fontSize);
  const xhtml = new XMLSerializer().serializeToString(host);
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" style="font-size:${rootSize}px">`
    + `<foreignObject x="0" y="0" width="100%" height="100%"><div xmlns="http://www.w3.org/1999/xhtml">`
    + `<style>${css.replace(/</g, '\\3c ')}</style></div>${xhtml}</foreignObject></svg>`;

  const img = new Image();
  img.src = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
  await img.decode();
  // الرسم الأول يبدأ تحميل الخطوط المضمّنة داخل الصورة، والثاني بعدها يطلع بالخط الصحيح
  const warm = document.createElement('canvas');
  warm.width = 4; warm.height = 4;
  warm.getContext('2d').drawImage(img, 0, 0, 4, 4);
  await new Promise((r) => setTimeout(r, 250));

  const canvas = document.createElement('canvas');
  canvas.width = Math.round(width * scale);
  canvas.height = Math.round(height * scale);
  const ctx = canvas.getContext('2d');
  ctx.fillStyle = getComputedStyle(host).backgroundColor || '#fff';
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.drawImage(img, 0, 0, canvas.width, canvas.height);
  return { canvas, breaks: [...new Set(breaks)].filter((b) => b > 0).sort((a, b) => a - b) };
}

export const toBlob = (canvas, type = 'image/png', q = 0.92) => new Promise((ok) => canvas.toBlob(ok, type, q));
