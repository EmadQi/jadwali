// البحث في المهام (كل الجداول) والأدوية والمواعيد
import * as store from './store.js';
import { h, icon, openSheet } from './ui.js';
import { DAY_NAMES, fmtRange, fmt, fromIso, fmtDate } from './time.js';
import { medSubtitle, courseRange, isArchived } from './health/meds.js';

// نتجاهل التشكيل والفروق بين أشكال الألف والتاء المربوطة والياء
export const norm = (s) => String(s || '').toLowerCase()
  .replace(/[ً-ْـ]/g, '')
  .replace(/[أإآ]/g, 'ا').replace(/ة/g, 'ه').replace(/ى/g, 'ي');

export function searchAll(q) {
  const n = norm(q.trim());
  if (!n) return [];
  const hit = (...fields) => fields.some((f) => norm(f).includes(n));
  const { tasks, meds, appointments, schedules, activeSchedule, categories } = store.getState();
  const sName = (id) => schedules.find((s) => s.id === id)?.name;
  const cName = (id) => categories.find((c) => c.id === id)?.name;
  return [
    ...tasks.filter((t) => hit(t.title, t.note, cName(t.categoryId))).map((t) => ({
      kind: 'task', ref: t, color: t.color, title: t.title,
      sub: [fmtRange(t), t.days.length === 7 ? 'كل الأيام' : t.days.map((d) => DAY_NAMES[d]).join('، '),
        !store.visibleIds().includes(t.scheduleId) ? `جدول «${sName(t.scheduleId)}» (مخفي)` : schedules.length > 1 ? sName(t.scheduleId) : null].filter(Boolean).join(' · '),
    })),
    ...meds.filter((m) => hit(m.name, m.dose, m.note)).map((m) => ({
      kind: 'med', ref: m, color: m.color, title: m.name,
      sub: [medSubtitle(m), isArchived(m) ? courseRange(m) : m.times.map(fmt).join('، ')].filter(Boolean).join(' · '),
    })),
    ...appointments.filter((a) => hit(a.title, a.place, a.note)).map((a) => ({
      kind: 'appt', ref: a, color: a.color, title: a.title, sub: [fmtDate(fromIso(a.date)), a.time ? fmt(a.time) : null, a.place].filter(Boolean).join(' · '),
    })),
  ];
}

const KIND = { task: ['مهمة', 'calendar'], med: ['دواء', 'pill'], appt: ['موعد', 'pin'] };

export function openSearch({ onPick }) {
  const input = h('input', { class: 'input input-lg', type: 'search', placeholder: 'ابحث عن مهمة أو دواء أو موعد', 'aria-label': 'بحث', enterkeyhint: 'search' });
  const results = h('div', { class: 'search-results', 'aria-live': 'polite' });
  const sheet = openSheet({ title: 'بحث', size: 'tall', body: h('div', { class: 'form' }, h('div', { class: 'search-box' }, icon('search'), input), results) });

  function render() {
    const q = input.value;
    const list = searchAll(q);
    results.replaceChildren(!q.trim() ? h('p', { class: 'muted search-hint' }, 'اكتب كلمة من العنوان أو الملاحظة أو التصنيف.')
      : !list.length ? h('p', { class: 'muted search-hint' }, `لا توجد نتائج عن «${q.trim()}».`)
        : h('ul', { class: 'search-list' }, list.map((r) => h('li', null, h('button', {
          type: 'button', class: 'search-item', style: `--c:${r.color}`,
          onclick: () => { sheet.close(); setTimeout(() => onPick(r), 180); },
        }, h('span', { class: 'search-ic' }, icon(KIND[r.kind][1])),
          h('span', { class: 'search-text' }, h('b', null, r.title), h('small', null, r.sub)),
          h('span', { class: 'pill' }, KIND[r.kind][0]))))));
  }
  input.addEventListener('input', render);
  render();
  setTimeout(() => input.focus(), 250);
}
