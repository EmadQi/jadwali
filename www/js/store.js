// البيانات والحفظ التلقائي في الجهاز
import { DEFAULT_CATEGORIES, DEFAULT_SETTINGS, TABLE_SIZES, DESIGNS, FONTS } from './constants.js';
import { iso } from './time.js';

const KEY = 'jadwali:data';
const SCHEMA = 2;
const listeners = new Set();

/*
  شكل البيانات (الإصدار 2):
  schedules      [{ id, name }]                 أكثر من جدول (عادي، رمضان، اختبارات)
  activeSchedule id الجدول المعروض
  tasks          [{ id, scheduleId, title, days:[0..6] (0 = الأحد), start:'HH:MM'|null,
                    end:'HH:MM'|null, categoryId, color, note }]
  categories     [{ id, name, color }]
  done           { 'YYYY-MM-DD': [taskId, ...] }  علامة «تم» لكل تاريخ
  meds           [{ id, name, dose, form, times:['HH:MM'], days:[..], food, startDate,
                    endDate, color, note, remind, expiryDate, batch, gtin,
                    past?   كورس قديم مسجّل للأرشيف فقط (بدون أوقات ولا تنبيهات)
                    stopped? أوقفه المستخدم قبل موعده (endDate = يوم الإيقاف)
                    addedOn? يوم ما انضاف: الجرعات قبله بدون تسجيل تنحسب مأخوذة }]
                 الدواء ينتقل للأرشيف إذا انتهى تاريخه أو انوقف
  medLog         [{ id, medId, medName, dose, date:'YYYY-MM-DD', time:'HH:MM',
                    status:'taken'|'skipped', at: ISO, note }]
  appointments   [{ id, title, date:'YYYY-MM-DD', time:'HH:MM'|null, place, note, color,
                    remindDay, remindHour }]
  measures       [{ id, type, value:{...}, at: ISO, context, note, source:'manual'|'watch' }]
  measureReminders { [type]: { on, every, from:'HH:MM', to:'HH:MM' } }
*/

function defaults() {
  return {
    version: SCHEMA,
    schedules: [{ id: 's-main', name: 'جدولي' }],
    activeSchedule: 's-main',
    tasks: [],
    categories: DEFAULT_CATEGORIES.map((c) => ({ ...c })),
    done: {},
    meds: [],
    medLog: [],
    appointments: [],
    measures: [],
    measureReminders: {},
    settings: { ...DEFAULT_SETTINGS },
  };
}

const arr = (x) => (Array.isArray(x) ? x : []);
const obj = (x) => (x && typeof x === 'object' && !Array.isArray(x) ? x : {});

// تحويل أي بيانات قديمة (الإصدار 1) أو ناقصة إلى الشكل الحالي
export function normalize(d) {
  const base = defaults();
  if (!d || typeof d !== 'object') return base;
  const schedules = arr(d.schedules).length ? d.schedules : base.schedules;
  const firstId = schedules[0].id;
  return {
    version: SCHEMA,
    schedules,
    activeSchedule: schedules.some((s) => s.id === d.activeSchedule) ? d.activeSchedule : firstId,
    tasks: arr(d.tasks)
      .filter((t) => t && t.id && Array.isArray(t.days))
      .map((t) => ({ ...t, scheduleId: t.scheduleId || firstId })),
    categories: Array.isArray(d.categories) ? d.categories : base.categories,
    done: obj(d.done),
    meds: arr(d.meds).map((m) => withAddedOn(m, arr(d.medLog))),
    medLog: arr(d.medLog),
    appointments: arr(d.appointments),
    measures: arr(d.measures),
    measureReminders: obj(d.measureReminders),
    settings: cleanSettings({ ...base.settings, ...obj(d.settings), prayer: { ...base.settings.prayer, ...obj(obj(d.settings).prayer) } }),
  };
}

// الأدوية القديمة ما لها addedOn: الكورس اللي خلص وما له ولا جرعة مسجّلة انضاف بعد ما خلص،
// فكل جرعاته مأخوذة (addedOn = اليوم اللي بعد آخر يوم). الباقي يبقى مثل ما هو
function withAddedOn(m, logs) {
  if (!m || m.addedOn || m.past || !m.startDate || !m.endDate) return m;
  const today = iso(new Date());
  if (m.endDate >= today || logs.some((l) => l.medId === m.id)) return m;
  const next = new Date(`${m.endDate}T12:00`); next.setDate(next.getDate() + 1);
  return { ...m, addedOn: iso(next) };
}

// القيم لازم تكون من الخيارات المتاحة (حجم الجدول، التصميم، خط التصميم)
function cleanSettings(s) {
  if (!TABLE_SIZES.some((x) => x.v === s.tableSize)) s.tableSize = DEFAULT_SETTINGS.tableSize;
  if (!TABLE_SIZES.some((x) => x.v === s.healthSize)) s.healthSize = DEFAULT_SETTINGS.healthSize;
  if (!DESIGNS.some((x) => x.id === s.design)) s.design = DEFAULT_SETTINGS.design;
  if (s.designFont !== 'auto' && !FONTS.some((f) => f.id === s.designFont)) s.designFont = 'auto';
  return s;
}

function load() {
  try {
    const raw = localStorage.getItem(KEY);
    if (raw) return normalize(JSON.parse(raw));
  } catch (e) {
    console.warn('تعذّر قراءة البيانات', e);
  }
  return defaults();
}

let state = load();
let timer = null;

// نتيجة آخر حفظ: لو فشل نطلق حدث jadwali:save-error (الواجهة تعرض تنبيه واضح)،
// ولو رجع اشتغل بعد فشل نطلق jadwali:save-ok
let lastSaveOk = true;
export const saveOk = () => lastSaveOk;

function writeNow() {
  clearTimeout(timer);
  timer = null;
  let error = null;
  try {
    const json = JSON.stringify(state);
    const t = Date.now();
    localStorage.setItem(SAVED_AT, String(t));
    localStorage.setItem(KEY, json);
    // نتأكد إن اللي انكتب هو نفسه اللي في الذاكرة
    if (localStorage.getItem(KEY) !== json) throw new Error('readback mismatch');
    mirror(json, t);
  } catch (e) {
    console.error('تعذّر الحفظ', e);
    error = e;
  }
  const ok = !error;
  if (!ok) dispatchEvent(new CustomEvent('jadwali:save-error', { detail: { error, quota: error?.name === 'QuotaExceededError' } }));
  else if (!lastSaveOk) dispatchEvent(new CustomEvent('jadwali:save-ok'));
  lastSaveOk = ok;
  return ok;
}

/* ---------- النسخة الفورية (أندرويد) ----------
   WebView يكتب localStorage على القرص بعد ثانية تقريباً، فلو انقفل التطبيق بالقوة قبلها يضيع آخر تعديل.
   مع كل حفظ نكتب نفس البيانات فوراً في ملف خاص بالتطبيق (JadwaliPlugin.mirrorSave)، ووقت الفتح
   لو الملف أحدث من localStorage نرجع له (restoreMirror). */
const SAVED_AT = 'jadwali:saved-at';
const nativeJadwali = () => (window.Capacitor?.isNativePlatform?.() ? window.Capacitor.Plugins?.Jadwali : null);
function mirror(json, t) {
  const J = nativeJadwali();
  if (J?.mirrorSave) J.mirrorSave({ json, t }).catch((e) => console.warn('تعذّرت النسخة الفورية', e));
}
// ترجع true لو رجّعنا بيانات أحدث من الملف
export async function restoreMirror() {
  const J = nativeJadwali();
  if (!J?.mirrorLoad) return false;
  try {
    const m = await J.mirrorLoad();
    if (!m?.json || !(Number(m.t) > Number(localStorage.getItem(SAVED_AT) || 0))) return false;
    if (m.json === localStorage.getItem(KEY)) return false;
    state = normalize(JSON.parse(m.json));
    const ok = writeNow();
    listeners.forEach((fn) => fn(state));
    return ok;
  } catch (e) {
    console.warn('تعذّر استرجاع النسخة الفورية', e);
    return false;
  }
}

// يحفظ الحين (بدون انتظار) ويرجع true لو وصل للتخزين
export const flush = () => writeNow();

function persist() {
  clearTimeout(timer);
  timer = setTimeout(writeNow, 120);
}

// لا نضيّع آخر تعديل إذا انقفل التطبيق فجأة
addEventListener('pagehide', () => timer && writeNow());
document.addEventListener('visibilitychange', () => document.hidden && timer && writeNow());

export const getState = () => state;
export const subscribe = (fn) => (listeners.add(fn), () => listeners.delete(fn));

export function update(mutator) {
  mutator(state);
  persist();
  listeners.forEach((fn) => fn(state));
}

export const uid = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 7);

// حفظ / حذف عنصر في أي قائمة
function upsert(list, item) {
  let id = item.id;
  update((s) => {
    const i = s[list].findIndex((x) => x.id === item.id);
    if (i >= 0) s[list][i] = item;
    else { id = uid(); s[list].push({ ...item, id }); }
  });
  return id;
}
const removeFrom = (list, id) => update((s) => { s[list] = s[list].filter((x) => x.id !== id); });

/* ---------- المهام ---------- */

// الجداول الظاهرة (طبقات): كل جدول مفعّل يظهر مع غيره، إلا لو فيه جدول «يحل محل الباقي»
// مفعّل (مثل رمضان)، وقتها تظهر الجداول البديلة بس
export function visibleIds() {
  const on = state.schedules.filter((x) => x.visible !== false);
  const replacing = on.filter((x) => x.replace);
  const list = (replacing.length ? replacing : on).map((x) => x.id);
  return list.length ? list : [state.activeSchedule];
}

export const tasksForDay = (day) => {
  const ids = visibleIds();
  return state.tasks.filter((t) => ids.includes(t.scheduleId) && t.days.includes(day));
};

export function saveTask(task) {
  update((s) => {
    const clean = { ...task, days: [...new Set(task.days)].sort((a, b) => a - b) };
    const i = s.tasks.findIndex((t) => t.id === task.id);
    if (i >= 0) s.tasks[i] = { ...s.tasks[i], ...clean };
    else s.tasks.push({ ...clean, id: uid(), scheduleId: clean.scheduleId || s.activeSchedule });
    // آخر جدول أضفت له يصير الافتراضي للمهمة الجاية
    if (clean.scheduleId) s.activeSchedule = clean.scheduleId;
  });
}

// day: لو المهمة في أكثر من يوم، نحذفها من هذا اليوم فقط
export function deleteTask(id, day = null) {
  update((s) => {
    const t = s.tasks.find((x) => x.id === id);
    if (!t) return;
    if (day !== null && t.days.length > 1) t.days = t.days.filter((d) => d !== day);
    else s.tasks = s.tasks.filter((x) => x.id !== id);
  });
}

// النسخ يسوّي مهمة مستقلة لكل يوم
export function copyTask(id, days) {
  update((s) => {
    const t = s.tasks.find((x) => x.id === id);
    if (!t) return;
    for (const d of days) s.tasks.push({ ...structuredClone(t), id: uid(), days: [d] });
  });
}

/* ---------- الإنجاز ---------- */

export const isDone = (date, taskId) => (state.done[date] || []).includes(taskId);

export function toggleDone(date, taskId) {
  update((s) => {
    const list = s.done[date] || [];
    s.done[date] = list.includes(taskId) ? list.filter((x) => x !== taskId) : [...list, taskId];
    if (!s.done[date].length) delete s.done[date];
  });
}

/* ---------- الجداول ---------- */

export const activeSchedule = () => state.schedules.find((x) => x.id === state.activeSchedule) || state.schedules[0];

export function setActiveSchedule(id) {
  update((s) => { s.activeSchedule = id; });
}

export function setScheduleProps(id, props) {
  update((s) => { const x = s.schedules.find((y) => y.id === id); if (x) Object.assign(x, props); });
}

// يتأكد إن الجدول ظاهر (للبحث مثلاً)
export function showSchedule(id) {
  update((s) => {
    const x = s.schedules.find((y) => y.id === id);
    if (!x) return;
    x.visible = true;
    // لو فيه جدول بديل مفعّل وهذا مو بديل، نطفي البديل عشان يبان
    if (!x.replace) s.schedules.forEach((y) => { if (y.replace) y.visible = false; });
  });
}

// copyFrom: نسخ مهام جدول موجود للجدول الجديد
export function addSchedule(name, copyFrom = null) {
  const id = uid();
  update((s) => {
    s.schedules.push({ id, name, visible: true, replace: false });
    if (copyFrom) {
      s.tasks.filter((t) => t.scheduleId === copyFrom)
        .forEach((t) => s.tasks.push({ ...structuredClone(t), id: uid(), scheduleId: id }));
    }
    s.activeSchedule = id;
  });
  return id;
}


export function deleteSchedule(id) {
  update((s) => {
    if (s.schedules.length < 2) return;
    s.schedules = s.schedules.filter((x) => x.id !== id);
    s.tasks = s.tasks.filter((t) => t.scheduleId !== id);
    if (s.activeSchedule === id) s.activeSchedule = s.schedules[0].id;
  });
}

/* ---------- التصنيفات ---------- */

export const categoryById = (id) => state.categories.find((c) => c.id === id) || null;

export function saveCategory(cat) {
  update((s) => {
    const i = s.categories.findIndex((c) => c.id === cat.id);
    if (i >= 0) {
      const old = s.categories[i];
      // المهام اللي لونها نفس لون التصنيف القديم تتبع اللون الجديد
      s.tasks.forEach((t) => {
        if (t.categoryId === cat.id && t.color === old.color) t.color = cat.color;
      });
      s.categories[i] = cat;
    } else {
      s.categories.push({ ...cat, id: cat.id || uid() });
    }
  });
}

export function deleteCategory(id) {
  update((s) => {
    s.categories = s.categories.filter((c) => c.id !== id);
    s.tasks.forEach((t) => { if (t.categoryId === id) t.categoryId = null; });
  });
}

/* ---------- الأدوية ---------- */

// addedOn: يوم ما انضاف الدواء. الجرعات اللي قبله (كورس بدأ قبل ما يسجّله) تنحسب مأخوذة
export const saveMed = (m) => upsert('meds', state.meds.some((x) => x.id === m.id) ? m : { ...m, addedOn: iso(new Date()) });
// حذف الدواء لا يحذف سجله: السجل يحتفظ باسم الدواء وجرعته
export const deleteMed = (id) => removeFrom('meds', id);

export function medsForDate(date) {
  const day = date.getDay();
  const d = iso(date);
  // الكورس الموقوف: جرعاته تختفي من يوم الإيقاف، والسجل السابق يبقى
  return state.meds.filter((m) => !m.past && m.days.includes(day)
    && (!m.startDate || m.startDate <= d) && (!m.endDate || m.endDate >= d)
    && !(m.stopped && d >= m.endDate));
}

export const findLog = (medId, date, time) =>
  state.medLog.find((l) => l.medId === medId && l.date === date && l.time === time) || null;

// كل الجرعات المطلوبة في تاريخ معيّن، مرتبة بالوقت
export function dosesForDate(date) {
  const d = iso(date);
  return medsForDate(date)
    .flatMap((med) => med.times.map((time) => ({ med, time, date: d, log: findLog(med.id, d, time) })))
    .sort((a, b) => a.time.localeCompare(b.time));
}

// status: 'taken' | 'skipped' | null (إلغاء التسجيل)
// at: وقت الأخذ الفعلي، لو انضغط «أخذتها» من التنبيه قبل ما ينفتح التطبيق
export function logDose(med, date, time, status, note = '', at = null) {
  update((s) => {
    const old = s.medLog.find((l) => l.medId === med.id && l.date === date && l.time === time);
    s.medLog = s.medLog.filter((l) => l !== old);
    if (status) {
      s.medLog.push({
        id: old?.id || uid(), medId: med.id, medName: med.name, dose: med.dose,
        date, time, status, at: at || (old?.status === status ? old.at : new Date().toISOString()), note,
      });
    }
  });
}

/* ---------- المواعيد ---------- */

export const saveAppointment = (a) => upsert('appointments', a);
export const deleteAppointment = (id) => removeFrom('appointments', id);
export const appointmentsOn = (date) => state.appointments.filter((a) => a.date === date);

/* ---------- القياسات ---------- */

export const saveMeasure = (m) => upsert('measures', m);
export const deleteMeasure = (id) => removeFrom('measures', id);
export const measuresOf = (type) =>
  state.measures.filter((m) => m.type === type).sort((a, b) => a.at.localeCompare(b.at));

export function setMeasureReminder(type, cfg) {
  update((s) => { s.measureReminders[type] = cfg; });
}

/* ---------- النسخ الاحتياطي ---------- */

// يستبدل كل البيانات بنسخة مستوردة (بعد تحويلها للشكل الحالي)
export function replaceAll(data) {
  state = normalize(data);
  writeNow();
  listeners.forEach((fn) => fn(state));
}

/* ---------- الإعدادات ---------- */

export function setSetting(key, value) {
  update((s) => { s.settings[key] = value; });
}
