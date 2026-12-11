// الأيام والأوقات. الأسبوع يبدأ بالأحد، والوقت بأرقام إنجليزية مع صباحاً ومساءً

export const DAY_NAMES = ['الأحد', 'الاثنين', 'الثلاثاء', 'الأربعاء', 'الخميس', 'الجمعة', 'السبت'];
export const DAY_SHORT = ['أحد', 'اثنين', 'ثلاثاء', 'أربعاء', 'خميس', 'جمعة', 'سبت'];
export const WEEK = [0, 1, 2, 3, 4, 5, 6];
export const WORK_DAYS = [0, 1, 2, 3, 4];

export const today = () => new Date().getDay();
export const nowMin = () => { const d = new Date(); return d.getHours() * 60 + d.getMinutes(); };

export function toMin(s) {
  if (!s) return null;
  const [h, m] = s.split(':').map(Number);
  return h * 60 + m;
}

// '15:30' → { time: '3:30', period: 'مساءً' }
export function parts(s) {
  const m = toMin(s);
  if (m === null) return null;
  const h24 = Math.floor(m / 60);
  const h = h24 % 12 || 12;
  return { time: `${h}:${String(m % 60).padStart(2, '0')}`, period: h24 < 12 ? 'صباحاً' : 'مساءً' };
}

export function fmt(s) {
  const p = parts(s);
  return p ? `${p.time} ${p.period}` : '';
}

export function fmtRange(t) {
  if (!t.start) return 'خلال اليوم';
  return t.end ? `${fmt(t.start)} – ${fmt(t.end)}` : fmt(t.start);
}

// نهاية المهمة بالدقائق. بدون نهاية نعتبرها ٣٠ دقيقة،
// ولو النهاية قبل البداية فهي تمتد لليوم التالي (مثل النوم)
export function endMin(t) {
  const s = toMin(t.start);
  if (s === null) return null;
  let e = toMin(t.end);
  if (e === null) return s + 30;
  if (e <= s) e += 1440;
  return e;
}

export const crossesMidnight = (t) => t.start && t.end && toMin(t.end) <= toMin(t.start);

// ترتيب: مهام «خلال اليوم» أولاً ثم حسب وقت البداية
export function sortTasks(list) {
  return [...list].sort((a, b) => (toMin(a.start) ?? -1) - (toMin(b.start) ?? -1));
}

// تاريخ اليوم المطلوب في الأسبوع الحالي
export function dateOf(day) {
  const d = new Date();
  d.setHours(12, 0, 0, 0);
  d.setDate(d.getDate() - d.getDay() + day);
  return d;
}

const dateFmt = new Intl.DateTimeFormat('ar-u-ca-gregory-nu-latn', { day: 'numeric', month: 'long' });
const longFmt = new Intl.DateTimeFormat('ar-u-ca-gregory-nu-latn', { weekday: 'long', day: 'numeric', month: 'long' });
const monthFmt = new Intl.DateTimeFormat('ar-u-ca-gregory-nu-latn', { month: 'short' });
const yearFmt = new Intl.DateTimeFormat('ar-u-ca-gregory-nu-latn', { day: 'numeric', month: 'long', year: 'numeric' });
export const fmtDate = (d) => dateFmt.format(d);
// مع السنة (للسجلات الطويلة)
export const fmtDateY = (d) => yearFmt.format(d);
export const fmtDateLong = (d) => longFmt.format(d);
export const fmtMonth = (d) => monthFmt.format(d);

/* ---------- التواريخ بصيغة YYYY-MM-DD ---------- */

const pad = (n) => String(n).padStart(2, '0');
export const iso = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
export const fromIso = (s) => { const [y, m, d] = s.split('-').map(Number); return new Date(y, m - 1, d, 12); };
export const todayIso = () => iso(new Date());
export const hhmm = (d) => `${pad(d.getHours())}:${pad(d.getMinutes())}`;

export function addDays(isoStr, n) {
  const d = fromIso(isoStr);
  d.setDate(d.getDate() + n);
  return iso(d);
}

export const daysUntil = (isoStr) => Math.round((fromIso(isoStr) - fromIso(todayIso())) / 86_400_000);

export function relDays(n) {
  if (n === 0) return 'اليوم';
  if (n === 1) return 'بكرة';
  if (n === 2) return 'بعد يومين';
  if (n === -1) return 'أمس';
  if (n === -2) return 'قبل يومين';
  const a = Math.abs(n);
  const unit = a <= 10 ? 'أيام' : 'يوماً';
  return n > 0 ? `بعد ${a} ${unit}` : `قبل ${a} ${unit}`;
}
