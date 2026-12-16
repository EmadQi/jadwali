// ودجت الشاشة الرئيسية (تطبيق أندرويد): نرسل لـ Widget.kt مهام ومواعيد الأيام الجاية جاهزة للعرض،
// وهو يعرض يومه حتى لو التطبيق مقفل. الجرعة الجاية ياخذها من محرّك التنبيهات نفسه.
// وقت البيانات التجريبية يعرض بيانات المستخدم الأصلية (مثل التنبيهات)
import * as store from './store.js';
import { isNative } from './native.js';
import { h, icon, toast } from './ui.js';
import { realData } from './demo.js';
import { fmtRange, toMin, todayIso, addDays, fromIso } from './time.js';

const Widget = isNative ? window.Capacitor.Plugins.Widget : null;
const DAYS = 14;

// الجداول الظاهرة من البيانات نفسها (مثل store.visibleIds)
function shownSchedules(s) {
  const on = s.schedules.filter((x) => x.visible !== false);
  const ids = (on.some((x) => x.replace) ? on.filter((x) => x.replace) : on).map((x) => x.id);
  return ids.length ? ids : [s.activeSchedule];
}

const row = (title, start, end, color, label, extra = {}) => ({
  title, label, color: color || '#B9532C', start: start ? toMin(start) : -1, end: end ? toMin(end) : -1, ...extra,
});
const byTime = (a, b) => a.start - b.start || a.title.localeCompare(b.title, 'ar');

// مهام يوم من الأسبوع (0 = الأحد)
const tasksOf = (s, shown, day) => s.tasks.filter((t) => shown.includes(t.scheduleId) && t.days.includes(day));

export function snapshot(s = realData()) {
  const shown = shownSchedules(s);
  const week = [0, 1, 2, 3, 4, 5, 6].map((d) => tasksOf(s, shown, d).map((t) => row(t.title, t.start, t.end, t.color, fmtRange(t))).sort(byTime));
  const days = {};
  for (let i = 0; i < DAYS; i++) {
    const date = addDays(todayIso(), i);
    const done = s.done[date] || [];
    days[date] = [
      ...tasksOf(s, shown, fromIso(date).getDay()).map((t) => row(t.title, t.start, t.end, t.color, fmtRange(t), { done: done.includes(t.id) })),
      ...s.appointments.filter((a) => a.date === date).map((a) => row(a.title, a.time, null, a.color, a.time ? `موعد · ${fmtRange({ start: a.time })}` : 'موعد', { kind: 'appt' })),
    ].sort(byTime);
  }
  return { week, days };
}

let timer = null;
async function send() {
  clearTimeout(timer);
  timer = null;
  try { await Widget.update({ data: snapshot() }); } catch (e) { console.error('تعذّر تحديث الودجت', e); }
}

export const widgetStatus = () => (Widget ? Widget.getStatus() : Promise.resolve({ count: 0, canPin: false }));
export const pinWidget = () => Widget.pin();

export function setupWidget() {
  if (!Widget) return;
  store.subscribe(() => { clearTimeout(timer); timer = setTimeout(send, 500); });
  // كل ما فتح أو قفل التطبيق (يمكن تغيّر اليوم)
  document.addEventListener('visibilitychange', send);
  send();
}

/* ---------- قسم الإعدادات ---------- */

// زر «أضف الودجت»: الجوال يسأل المستخدم وين يحطه. لو الشاشة الرئيسية ما تدعم الطلب، نشرح الطريقة اليدوية
const MANUAL = 'اضغط مطولاً على مكان فاضي في الشاشة الرئيسية، ثم «الأدوات» (Widgets)، وابحث عن «جدولي».';
export function widgetSection() {
  if (!Widget) return null;
  const box = h('div');
  const fill = (st) => box.replaceChildren(
    h('p', { class: 'field-hint' }, st.count ? 'مضاف على الشاشة الرئيسية ✓ يعرض مهام اليوم والجرعة الجاية.' : 'مهام اليوم والجرعة الجاية على الشاشة الرئيسية، بدون ما تفتح التطبيق.'),
    st.canPin ? h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: async () => {
      try { const r = await pinWidget(); if (!r.asked) toast(MANUAL); } catch (e) { console.error(e); toast(MANUAL); }
    } }, icon('plus'), st.count ? 'أضف ودجت ثاني' : 'أضف الودجت للشاشة الرئيسية') : h('p', { class: 'field-hint' }, MANUAL),
  );
  widgetStatus().then(fill).catch(() => fill({ count: 0, canPin: false }));
  return [h('h3', { class: 'section-title' }, 'الودجت'), box];
}
