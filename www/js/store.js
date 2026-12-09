// البيانات والحفظ التلقائي في الجهاز
import { DEFAULT_CATEGORIES, DEFAULT_SETTINGS } from './constants.js';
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
                    endDate, color, note, remind }]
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
    meds: arr(d.meds),
    medLog: arr(d.medLog),
    appointments: arr(d.appointments),
    measures: arr(d.measures),
    measureReminders: obj(d.measureReminders),
    settings: { ...base.settings, ...obj(d.settings), prayer: { ...base.settings.prayer, ...obj(obj(d.settings).prayer) } },
  };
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

function writeNow() {
  clearTimeout(timer);
  timer = null;
  try {
    localStorage.setItem(KEY, JSON.stringify(state));
  } catch (e) {
    console.error('تعذّر الحفظ', e);
  }
}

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

export const tasksForDay = (day) =>
  state.tasks.filter((t) => t.scheduleId === state.activeSchedule && t.days.includes(day));

export function saveTask(task) {
  update((s) => {
    const clean = { ...task, days: [...new Set(task.days)].sort((a, b) => a - b) };
    const i = s.tasks.findIndex((t) => t.id === task.id);
    if (i >= 0) s.tasks[i] = { ...s.tasks[i], ...clean };
    else s.tasks.push({ ...clean, id: uid(), scheduleId: s.activeSchedule });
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

// copyFrom: نسخ مهام جدول موجود للجدول الجديد
export function addSchedule(name, copyFrom = null) {
  const id = uid();
  update((s) => {
    s.schedules.push({ id, name });
    if (copyFrom) {
      s.tasks.filter((t) => t.scheduleId === copyFrom)
        .forEach((t) => s.tasks.push({ ...structuredClone(t), id: uid(), scheduleId: id }));
    }
    s.activeSchedule = id;
  });
  return id;
}

export function renameSchedule(id, name) {
  update((s) => { const x = s.schedules.find((y) => y.id === id); if (x) x.name = name; });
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

export const saveMed = (m) => upsert('meds', m);
// حذف الدواء لا يحذف سجله: السجل يحتفظ باسم الدواء وجرعته
export const deleteMed = (id) => removeFrom('meds', id);

export function medsForDate(date) {
  const day = date.getDay();
  const d = iso(date);
  return state.meds.filter((m) => m.days.includes(day)
    && (!m.startDate || m.startDate <= d) && (!m.endDate || m.endDate >= d));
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
export function logDose(med, date, time, status, note = '') {
  update((s) => {
    const old = s.medLog.find((l) => l.medId === med.id && l.date === date && l.time === time);
    s.medLog = s.medLog.filter((l) => l !== old);
    if (status) {
      s.medLog.push({
        id: old?.id || uid(), medId: med.id, medName: med.name, dose: med.dose,
        date, time, status, at: old?.status === status ? old.at : new Date().toISOString(), note,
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

/* ---------- الإعدادات ---------- */

export function setSetting(key, value) {
  update((s) => { s.settings[key] = value; });
}
