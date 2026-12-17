// بيانات تجريبية لسنتين: تعرض أغلب خصائص التطبيق، وتنمسح بضغطة وترجع بياناتك
import * as store from './store.js';
import { choose, toast } from './ui.js';
import { iso, fromIso, todayIso, addDays, WEEK, WORK_DAYS } from './time.js';

const FLAG = 'jadwali:demo';
const SAVED = 'jadwali:before-demo';
export const isDemo = () => localStorage.getItem(FLAG) === '1';
// بيانات المستخدم الأصلية وقت التجربة (التنبيهات تبقى عليها)
export const realData = () => (isDemo() ? store.normalize(JSON.parse(localStorage.getItem(SAVED) || 'null')) : store.getState());

// عشوائي ثابت عشان البيانات تطلع نفسها كل مرة
function rng(seed) { return () => ((seed = (seed * 1664525 + 1013904223) >>> 0) / 2 ** 32); }

// كلاريتين كل ربيع لأربع سنوات متتالية، آخرها ربيع انتهى قبل اليوم.
// الثلاثة الأولى كورسات سابقة (بدون تسجيل جرعات)، والأخير متابع بجرعاته
function springCourses(T, id) {
  const thisYear = +T.slice(0, 4);
  const last = T > `${thisYear}-04-20` ? thisYear : thisYear - 1;
  const base = { name: 'كلاريتين', dose: '10 ملغ', form: 'tablet', days: [...WEEK], food: 'any', color: '#7C3AED', expiryDate: '', batch: '', gtin: '' };
  return [
    { ...base, id: id('m', 7), times: [], startDate: `${last - 3}-03-15`, endDate: `${last - 3}-04-13`, past: true, perDay: 1, missed: 2, note: 'حساسية الربيع', remind: false },
    { ...base, id: id('m', 11), times: [], startDate: `${last - 2}-03-05`, endDate: `${last - 2}-03-25`, past: true, perDay: 1, missed: 0, note: 'حساسية الربيع', remind: false },
    { ...base, id: id('m', 12), times: [], startDate: `${last - 1}-03-01`, endDate: `${last - 1}-04-14`, past: true, perDay: 1, missed: 3, note: 'حساسية الربيع (موسم طويل)', remind: false },
    { ...base, id: id('m', 13), times: ['21:00'], startDate: `${last}-03-10`, endDate: `${last}-04-06`, food: 'after', note: 'حساسية الربيع', remind: true },
  ];
}

export function buildDemo() {
  const r = rng(7);
  const T = todayIso();
  const at = (date, time) => { const d = fromIso(date); const [h, m] = time.split(':'); d.setHours(+h, +m, 0, 0); return d.toISOString(); };
  const id = (p, i) => `demo-${p}-${i}`;
  const DAYS = 730;
  const start = addDays(T, -DAYS);

  const schedules = [
    { id: 's-main', name: 'جدولي', visible: true, replace: false },
    { id: 's-study', name: 'الدراسة', visible: true, replace: false },
    { id: 's-club', name: 'النادي', visible: true, replace: false },
    { id: 's-ramadan', name: 'رمضان', visible: false, replace: true },
  ];
  let n = 0;
  const t = (scheduleId, title, days, s, e, categoryId, color, note = '') => ({ id: id('t', n++), scheduleId, title, days, start: s, end: e, categoryId, color, note });
  const tasks = [
    t('s-main', 'الدوام', WORK_DAYS, '08:00', '15:00', 'c-work', '#2563EB'),
    t('s-main', 'اجتماع الفريق', [0], '09:30', '10:30', 'c-work', '#2563EB', 'مراجعة خطة الأسبوع'),
    t('s-main', 'شرب ٨ أكواب ماء', WEEK, null, null, 'c-personal', '#0F9D8A'),
    t('s-main', 'تمرين المشي', [0, 2, 4], '18:00', '18:45', 'c-sport', '#16A34A'),
    t('s-main', 'زيارة الوالدين', [5], '17:00', '20:00', 'c-family', '#EA580C'),
    t('s-main', 'قراءة كتاب', WEEK, '21:30', '22:00', 'c-personal', '#0F9D8A'),
    t('s-main', 'النوم', WEEK, '23:00', '06:00', 'c-personal', '#64748B'),
    t('s-study', 'محاضرة الإحصاء', [1, 3], '16:00', '17:30', 'c-study', '#7C3AED', 'قاعة 204'),
    t('s-study', 'مذاكرة', [0, 1, 2, 3, 6], '19:30', '21:00', 'c-study', '#7C3AED'),
    t('s-club', 'تمرين السباحة', [2, 6], '20:00', '21:00', 'c-sport', '#0891B2'),
    t('s-club', 'مباراة الأسبوع', [4], '21:00', '22:30', 'c-sport', '#0891B2'),
    t('s-ramadan', 'السحور', WEEK, '03:30', null, 'c-family', '#7C3AED'),
    t('s-ramadan', 'الدوام', WORK_DAYS, '10:00', '15:00', 'c-work', '#2563EB'),
    t('s-ramadan', 'الإفطار', WEEK, '17:05', '17:45', 'c-family', '#EA580C'),
    t('s-ramadan', 'التراويح', WEEK, '20:30', '21:30', 'c-personal', '#0F9D8A'),
  ];

  // علامات «تم» لآخر أسبوعين
  const done = {};
  for (let i = 1; i <= 14; i++) {
    const date = addDays(T, -i); const day = fromIso(date).getDay();
    const list = tasks.filter((x) => x.scheduleId !== 's-ramadan' && x.days.includes(day) && r() < 0.75).map((x) => x.id);
    if (list.length) done[date] = list;
  }

  const meds = [
    { id: id('m', 1), name: 'جلوكوفاج', dose: '500 ملغ', form: 'tablet', times: ['08:00', '20:00'], days: [...WEEK], food: 'after', startDate: start, endDate: '', color: '#DB2777', note: 'مع الفطور والعشاء', remind: true, expiryDate: addDays(T, 20), batch: 'B2391', gtin: '' },
    { id: id('m', 2), name: 'فيتامين د', dose: '50,000 وحدة', form: 'capsule', times: ['13:00'], days: [5], food: 'with', startDate: addDays(T, -400), endDate: '', color: '#CA8A04', note: 'كل جمعة', remind: true, expiryDate: addDays(T, 300), batch: '', gtin: '' },
    { id: id('m', 3), name: 'أوميبرازول', dose: '20 ملغ', form: 'capsule', times: ['07:30'], days: [...WEEK], food: 'before', startDate: addDays(T, -5), endDate: addDays(T, 9), color: '#2563EB', note: 'كورس أسبوعين', remind: true, expiryDate: addDays(T, -3), batch: '', gtin: '' },
    // الأرشيف
    { id: id('m', 4), name: 'أوجمنتين', dose: '1 جرام', form: 'tablet', times: ['08:00', '20:00'], days: [...WEEK], food: 'after', startDate: addDays(T, -95), endDate: addDays(T, -89), color: '#EA580C', note: 'التهاب جيوب', remind: true, expiryDate: '', batch: '', gtin: '' },
    { id: id('m', 5), name: 'بروفين', dose: '400 ملغ', form: 'tablet', times: ['09:00', '21:00'], days: [...WEEK], food: 'after', startDate: addDays(T, -40), endDate: addDays(T, -36), stopped: true, color: '#16A34A', note: 'أوقفته بعد ما خف الألم', remind: true, expiryDate: '', batch: '', gtin: '' },
    { id: id('m', 6), name: 'زيثرومكس', dose: '500 ملغ', form: 'tablet', times: [], days: [...WEEK], food: 'any', startDate: addDays(T, -420), endDate: addDays(T, -416), past: true, color: '#64748B', note: 'التهاب حلق', remind: false },
    // نفس الدواء على ثلاث فترات (كورس سابق + كورس انتهى + مستمر)
    { id: id('m', 8), name: 'أوميغا 3', dose: '1000 ملغ', form: 'capsule', times: [], days: [...WEEK], food: 'any', startDate: addDays(T, -560), endDate: addDays(T, -471), past: true, perDay: 1, missed: 6, color: '#0891B2', note: 'الكورس الأول', remind: false },
    { id: id('m', 9), name: 'أوميغا 3', dose: '1000 ملغ', form: 'capsule', times: ['14:00'], days: [...WEEK], food: 'with', startDate: addDays(T, -300), endDate: addDays(T, -211), color: '#0891B2', note: 'الكورس الثاني', remind: true, expiryDate: '', batch: '', gtin: '' },
    { id: id('m', 10), name: 'أوميغا 3', dose: '1000 ملغ', form: 'capsule', times: ['14:00'], days: [...WEEK], food: 'with', startDate: addDays(T, -45), endDate: addDays(T, 44), color: '#0891B2', note: 'الكورس الثالث', remind: true, expiryDate: '', batch: '', gtin: '' },
    // دواء تكرر على أربع سنوات (حساسية الربيع كل سنة): يطلع في السجل مرة وحدة بأربع كورسات
    ...springCourses(T, id),
  ];

  // سجل الجرعات: التزام تقريباً 90٪، وفيه تخطي بين فترة وفترة
  const medLog = []; let li = 0;
  const now = new Date();
  for (const m of meds) {
    if (m.past) continue;
    const last = m.stopped ? addDays(m.endDate, -1) : (m.endDate && m.endDate < T ? m.endDate : T);
    for (let d = m.startDate; d <= last; d = addDays(d, 1)) {
      if (!m.days.includes(fromIso(d).getDay())) continue;
      for (const time of m.times) {
        if (new Date(at(d, time)) > now) continue;
        const x = r();
        if (x > 0.93) continue; // نسيها
        const status = x > 0.88 ? 'skipped' : 'taken';
        medLog.push({ id: id('l', li++), medId: m.id, medName: m.name, dose: m.dose, date: d, time, status, at: at(d, time), note: status === 'skipped' ? 'كنت مسافر' : '' });
      }
    }
  }

  const appointments = [
    { id: id('a', 1), title: 'عيادة الباطنية', date: addDays(T, 3), time: '10:30', place: 'مستشفى الملك فهد – عيادة 12', note: 'إحضار التحاليل', color: '#0891B2', remindDay: true, remindHour: true },
    { id: id('a', 2), title: 'تحليل دم شامل', date: addDays(T, 10), time: '08:00', place: 'المختبر', note: 'صائم 10 ساعات', color: '#7C3AED', remindDay: true, remindHour: true },
    { id: id('a', 3), title: 'تجديد الرخصة', date: addDays(T, 24), time: null, place: '', note: '', color: '#EA580C', remindDay: true, remindHour: false },
    { id: id('a', 4), title: 'طبيب الأسنان', date: addDays(T, -20), time: '17:00', place: 'عيادة الابتسامة', note: 'تنظيف', color: '#0F9D8A', remindDay: true, remindHour: true },
    { id: id('a', 5), title: 'متابعة السكر', date: addDays(T, -92), time: '09:00', place: 'مستشفى الملك فهد', note: 'التراكمي 6.4', color: '#DB2777', remindDay: true, remindHour: true },
  ];

  // القياسات: النبض والأكسجين من الساعة يومياً، والباقي يدوي
  const measures = []; let mi = 0;
  const add = (type, value, date, time, extra = {}) => {
    const a = at(date, time);
    if (new Date(a) <= now) measures.push({ id: id('x', mi++), type, value, at: a, context: '', note: '', source: 'manual', ...extra });
  };
  const rnd = (a, b) => Math.round(a + r() * (b - a));
  for (let i = DAYS; i >= 0; i--) {
    const d = addDays(T, -i);
    const fit = 1 - i / DAYS; // يتحسن مع الوقت
    add('hr', { v: rnd(64, 78) - Math.round(fit * 5) }, d, '07:00', { source: 'watch', context: 'وقت الراحة' });
    add('hr', { v: rnd(95, 135) }, d, '18:30', { source: 'watch', context: 'بعد التمرين' });
    add('spo2', { v: rnd(95, 99) }, d, '03:00', { source: 'watch', context: 'أثناء النوم' });
    if (i % 3 === 0) add('bp', { sys: rnd(128, 142) - Math.round(fit * 12), dia: rnd(82, 92) - Math.round(fit * 7) }, d, '08:30');
    if (i % 2 === 0) add('glucose', { v: rnd(105, 135) - Math.round(fit * 15) }, d, '06:45', { context: 'صائم' });
    if (i % 9 === 0) add('glucose', { v: rnd(140, 175) - Math.round(fit * 15) }, d, '15:00', { context: 'بعد الأكل بساعتين' });
    if (i % 7 === 0) add('weight', { v: Math.round((92 - fit * 8 + (r() - 0.5)) * 10) / 10 }, d, '07:15');
  }
  // نوبة حرارة قبل 3 شهور (وقت الأوجمنتين)
  [38.6, 38.9, 38.2, 37.6, 37.0].forEach((v, k) => add('temp', { v }, addDays(T, -96 + k), '20:00', { note: k === 0 ? 'بداية الالتهاب' : '' }));

  return {
    version: 2, schedules, activeSchedule: 's-main', tasks, done, meds, medLog, appointments, measures,
    measureReminders: { bp: { on: true, every: 24, from: '08:00', to: '08:00' } },
    settings: store.getState().settings,
  };
}

export async function loadDemo() {
  const ok = await choose({
    title: 'بيانات تجريبية',
    message: 'سيُملأ التطبيق بجدول وأدوية وقياسات لسنتين لتجرّب كل الخصائص. بياناتك الحالية تُحفظ وتعود عند مسح البيانات التجريبية.',
    options: [{ label: 'تحميل', value: true, kind: 'primary' }, { label: 'إلغاء', value: false }],
  });
  if (!ok) return;
  try {
    if (!isDemo()) localStorage.setItem(SAVED, JSON.stringify(store.getState()));
    localStorage.setItem(FLAG, '1');
  } catch {
    toast('تعذّر حفظ بياناتك قبل التجربة، فلم تُحمَّل البيانات التجريبية. لم يتغيّر شيء.', { error: true });
    return;
  }
  store.replaceAll(buildDemo());
  toast('تم تحميل البيانات التجريبية');
}

export async function clearDemo() {
  const ok = await choose({
    title: 'مسح البيانات التجريبية',
    message: 'ستُمسح كل البيانات التجريبية (حتى ما عدّلته فيها)، وتعود بياناتك السابقة.',
    options: [{ label: 'مسح', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
  });
  if (!ok) return;
  const saved = localStorage.getItem(SAVED);
  const settings = store.getState().settings;
  localStorage.removeItem(FLAG); localStorage.removeItem(SAVED);
  const back = saved ? JSON.parse(saved) : {};
  store.replaceAll({ ...back, settings: back.settings || settings });
  toast('تم المسح ورجعت بياناتك');
}
