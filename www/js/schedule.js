// بيانات الجدول المشتركة بين العرض والتصدير: عناصر اليوم، «تم»، نسبة الإنجاز، الصلاة
import * as store from './store.js';
import { quickLog } from './health/meds.js';
import { prayerTimes, locationOf } from './prayer.js';
import { dateOf, iso } from './time.js';

// كل اللي يظهر في يوم معيّن: المهام + جرعات الأدوية + المواعيد في تاريخه هذا الأسبوع
export function itemsForDay(day) {
  const date = dateOf(day);
  return [
    ...store.tasksForDay(day).map((t) => ({ kind: 'task', key: `t:${t.id}`, start: t.start, end: t.end, color: t.color, ref: t })),
    ...store.dosesForDate(date).map((d) => ({ kind: 'dose', key: `d:${d.med.id}@${d.time}`, start: d.time, end: null, color: d.med.color, ref: d })),
    ...store.appointmentsOn(iso(date)).map((a) => ({ kind: 'appt', key: `a:${a.id}`, start: a.time, end: null, color: a.color, ref: a })),
  ];
}

// «تم»: المهمة لها علامة في تاريخها، والجرعة تُعتبر منجزة إذا انسجلت «أخذتها»
export function isDoneOn(day, item) {
  if (item.kind === 'task') return store.isDone(iso(dateOf(day)), item.ref.id);
  if (item.kind === 'dose') return item.ref.log?.status === 'taken';
  return false;
}

export function toggleItem(day, item) {
  if (item.kind === 'task') store.toggleDone(iso(dateOf(day)), item.ref.id);
  else if (item.kind === 'dose') quickLog(item.ref, item.ref.log?.status === 'taken' ? null : 'taken');
}

// نسبة الإنجاز: المهام والجرعات (المواعيد ما لها علامة)
export function progress(days) {
  let total = 0, done = 0;
  for (const d of days) {
    for (const it of itemsForDay(d)) {
      if (it.kind === 'appt') continue;
      total++;
      if (isDoneOn(d, it)) done++;
    }
  }
  return { total, done, pct: total ? Math.round((done / total) * 100) : 0 };
}

export function prayersFor(day) {
  const cfg = store.getState().settings.prayer;
  return cfg?.on ? prayerTimes(dateOf(day), locationOf(cfg)) : [];
}

