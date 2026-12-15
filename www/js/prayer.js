// أوقات الصلاة بطريقة أم القرى، والتاريخ الهجري.
// الحساب فلكي على الجهاز بدون إنترنت: الفجر عند 18.5° تحت الأفق،
// العصر بظل المثل (الجمهور)، والعشاء بعد المغرب بـ 90 دقيقة (120 في رمضان).
import { CITIES } from './constants.js';

const rad = (d) => (d * Math.PI) / 180;
const deg = (r) => (r * 180) / Math.PI;
const fix = (a, b) => ((a % b) + b) % b;
const sin = (d) => Math.sin(rad(d)), cos = (d) => Math.cos(rad(d)), tan = (d) => Math.tan(rad(d));
const asin = (x) => deg(Math.asin(x)), acos = (x) => deg(Math.acos(x));
const atan2 = (y, x) => deg(Math.atan2(y, x)), acot = (x) => deg(Math.atan(1 / x));

function julian(y, m, d) {
  if (m <= 2) { y -= 1; m += 12; }
  const A = Math.floor(y / 100), B = 2 - A + Math.floor(A / 4);
  return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + B - 1524.5;
}

// ميل الشمس ومعادلة الزمن
function sun(jd) {
  const D = jd - 2451545.0;
  const g = fix(357.529 + 0.98560028 * D, 360);
  const q = fix(280.459 + 0.98564736 * D, 360);
  const L = fix(q + 1.915 * sin(g) + 0.020 * sin(2 * g), 360);
  const e = 23.439 - 0.00000036 * D;
  const ra = fix(atan2(cos(e) * sin(L), cos(L)) / 15, 24);
  return { decl: asin(sin(e) * sin(L)), eqt: q / 15 - ra };
}

const PRAYERS = [
  { id: 'fajr', name: 'الفجر' },
  { id: 'sunrise', name: 'الشروق' },
  { id: 'dhuhr', name: 'الظهر' },
  { id: 'asr', name: 'العصر' },
  { id: 'maghrib', name: 'المغرب' },
  { id: 'isha', name: 'العشاء' },
];

const hijriMonth = new Intl.DateTimeFormat('en-u-ca-islamic-umalqura', { month: 'numeric' });
export const isRamadan = (date) => parseInt(hijriMonth.format(date), 10) === 9;

// date: تاريخ اليوم، loc: { lat, lng, tz } → [{ id, name, time:'HH:MM' }]
export function prayerTimes(date, { lat, lng, tz }) {
  const jd = julian(date.getFullYear(), date.getMonth() + 1, date.getDate()) - lng / (15 * 24);
  const noon = (t) => fix(12 - sun(jd + t).eqt, 24);
  const angleTime = (angle, t, before) => {
    const { decl } = sun(jd + t);
    const x = acos((-sin(angle) - sin(decl) * sin(lat)) / (cos(decl) * cos(lat))) / 15;
    return noon(t) + (before ? -x : x);
  };
  const asrTime = (t) => {
    const { decl } = sun(jd + t);
    return angleTime(-acot(1 + tan(Math.abs(lat - decl))), t, false);
  };

  const shift = tz - lng / 15;
  const raw = {
    fajr: angleTime(18.5, 5 / 24, true),
    sunrise: angleTime(0.833, 6 / 24, true),
    dhuhr: noon(12 / 24),
    asr: asrTime(13 / 24),
    maghrib: angleTime(0.833, 18 / 24, false),
  };
  const mins = Object.fromEntries(Object.entries(raw).map(([k, v]) => [k, Math.round((v + shift) * 60)]));
  mins.isha = mins.maghrib + (isRamadan(date) ? 120 : 90);

  return PRAYERS.map((p) => {
    const m = fix(mins[p.id], 1440);
    return { ...p, time: `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}` };
  });
}

// الموقع من الإعدادات: مدينة من القائمة أو موقع الجهاز
export function locationOf(cfg) {
  if (cfg?.mode === 'gps' && cfg.lat != null) {
    return { lat: cfg.lat, lng: cfg.lng, tz: cfg.tz ?? -new Date().getTimezoneOffset() / 60, name: cfg.label || 'موقعي' };
  }
  const c = CITIES.find((x) => x.id === cfg?.city) || CITIES[0];
  return { lat: c.lat, lng: c.lng, tz: c.tz, name: c.name };
}

// يطلب موقع الجهاز (في أندرويد يمر عبر إذن الموقع).
// نبدأ بالموقع التقريبي لأنه أسرع، ولو ما توفّر (خدمة دقة الموقع مقفلة) نجرّب GPS
export async function detectLocation() {
  if (!navigator.geolocation) throw new Error('unsupported');
  const get = (opts) => new Promise((ok, fail) => navigator.geolocation.getCurrentPosition(ok, fail, { maximumAge: 3_600_000, ...opts }));
  let p;
  try { p = await get({ timeout: 15000 }); }
  catch (e) {
    if (e.code === 1) throw e; // المستخدم رفض الإذن
    p = await get({ timeout: 30000, enableHighAccuracy: true });
  }
  return { lat: +p.coords.latitude.toFixed(4), lng: +p.coords.longitude.toFixed(4), tz: -new Date().getTimezoneOffset() / 60 };
}

/* ---------- التاريخ الهجري ---------- */

const hijriFmt = new Intl.DateTimeFormat('ar-SA-u-ca-islamic-umalqura-nu-latn', { day: 'numeric', month: 'long', year: 'numeric' });
// «29 جمادى الآخرة 1448» بدون «هـ» المكررة
export const fmtHijri = (date) => hijriFmt.format(date).replace(/\s*هـ$/, '');
