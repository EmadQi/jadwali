// كاتب PDF صغير: كل صفحة A4 فيها صورة JPEG من التصدير.
// نقص الصورة الطويلة على صفحات، ونختار مكان القص بين الصفوف عشان ما تنقسم بطاقة.
import { toBlob } from './capture.js';

const A4 = [595.28, 841.89];

function slices(height, pageH, breaks) {
  const out = [];
  let start = 0;
  while (start < height) {
    let end = Math.min(start + pageH, height);
    if (end < height) {
      const ok = breaks.filter((b) => b > start + pageH * 0.45 && b <= end);
      if (ok.length) end = ok[ok.length - 1];
    }
    out.push([start, end]);
    start = end;
  }
  return out;
}

// landscape: للشبكة الأسبوعية العريضة
export async function canvasToPdf({ canvas, breaks }, { landscape = false } = {}) {
  const [A4W, A4H] = landscape ? [A4[1], A4[0]] : A4;
  const pageH = Math.floor(canvas.width * (A4H / A4W));
  const pages = [];
  for (const [y0, y1] of slices(canvas.height, pageH, breaks)) {
    const c = document.createElement('canvas');
    c.width = canvas.width;
    c.height = y1 - y0;
    const ctx = c.getContext('2d');
    ctx.drawImage(canvas, 0, y0, c.width, c.height, 0, 0, c.width, c.height);
    const jpg = new Uint8Array(await (await toBlob(c, 'image/jpeg', 0.9)).arrayBuffer());
    pages.push({ jpg, w: c.width, h: c.height });
  }
  return writePdf(pages, A4W, A4H);
}

function writePdf(pages, A4W, A4H) {
  const enc = new TextEncoder();
  const parts = [];
  const offsets = [];
  let size = 0;
  const push = (x) => { const b = typeof x === 'string' ? enc.encode(x) : x; parts.push(b); size += b.length; };
  const obj = (n, body) => { offsets[n] = size; push(`${n} 0 obj\n`); body(); push('\nendobj\n'); };

  push('%PDF-1.4\n%\xE2\xE3\xCF\xD3\n');
  const n = pages.length;
  const pageIds = pages.map((_, i) => 3 + i * 3);
  obj(1, () => push('<< /Type /Catalog /Pages 2 0 R >>'));
  obj(2, () => push(`<< /Type /Pages /Count ${n} /Kids [${pageIds.map((id) => `${id} 0 R`).join(' ')}] >>`));
  pages.forEach((p, i) => {
    const id = pageIds[i];
    const drawW = A4W, drawH = (p.h / p.w) * A4W;
    const content = `q ${drawW.toFixed(2)} 0 0 ${drawH.toFixed(2)} 0 ${(A4H - drawH).toFixed(2)} cm /Im0 Do Q`;
    obj(id, () => push(`<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${A4W} ${A4H}] /Resources << /XObject << /Im0 ${id + 2} 0 R >> >> /Contents ${id + 1} 0 R >>`));
    obj(id + 1, () => push(`<< /Length ${content.length} >>\nstream\n${content}\nendstream`));
    obj(id + 2, () => {
      push(`<< /Type /XObject /Subtype /Image /Width ${p.w} /Height ${p.h} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${p.jpg.length} >>\nstream\n`);
      push(p.jpg);
      push('\nendstream');
    });
  });
  const total = 3 + n * 3;
  const xref = size;
  push(`xref\n0 ${total}\n0000000000 65535 f \n`);
  for (let i = 1; i < total; i++) push(`${String(offsets[i]).padStart(10, '0')} 00000 n \n`);
  push(`trailer\n<< /Size ${total} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF`);
  return new Blob(parts, { type: 'application/pdf' });
}
