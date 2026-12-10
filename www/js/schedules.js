// الجداول كطبقات: دراسة، نادي، اختبارات… تشغّل اللي تبغاه ويظهرون مع بعض.
// الجدول «البديل» (مثل رمضان) لما يتشغّل يخفي الباقي.
import * as store from './store.js';
import { h, icon, openSheet, choose, toast, field } from './ui.js';

const SUGGEST = ['الدراسة', 'النادي', 'الاختبارات', 'رمضان'];
const countText = (n) => (n === 0 ? 'فاضي' : n === 1 ? 'مهمة' : n === 2 ? 'مهمتان' : n <= 10 ? `${n} مهام` : `${n} مهمة`);

function scheduleForm(existing = null) {
  const { schedules } = store.getState();
  let copy = null;
  let replace = !!existing?.replace;
  const name = h('input', { class: 'input input-lg', type: 'text', maxlength: '30', value: existing?.name || '', placeholder: 'مثال: النادي' });
  const err = h('div', { class: 'form-error', role: 'alert', hidden: true });
  const save = h('button', { type: 'button', class: 'btn btn-primary btn-block' }, icon('check'), existing ? 'حفظ' : 'إنشاء الجدول');
  const sheet = openSheet({ title: existing ? 'تعديل الجدول' : 'جدول جديد', body: h('div'), footer: save });

  function render() {
    sheet.setBody(h('div', { class: 'form' },
      field('اسم الجدول', name),
      existing ? null : h('div', { class: 'cat-chips' }, SUGGEST.map((s) => h('button', {
        type: 'button', class: 'chip chip-sm', onclick: () => { name.value = s; if (s === 'رمضان') { replace = true; render(); } },
      }, s))),
      h('label', { class: 'switch-row' },
        h('span', null, 'بديل عن باقي الجداول', h('small', null, 'لما تشغّله يخفي الجداول الثانية، مثل جدول رمضان أو الإجازة')),
        h('input', { type: 'checkbox', class: 'switch', checked: replace, onchange: (e) => { replace = e.target.checked; } })),
      existing ? null : field('يبدأ', h('div', { class: 'option-list' },
        [{ id: null, name: 'فاضي' }, ...schedules.map((s) => ({ id: s.id, name: `نسخة من «${s.name}»` }))].map((o) => h('button', {
          type: 'button', class: 'option-row', 'aria-pressed': String(copy === o.id), onclick: () => { copy = o.id; render(); },
        }, h('span', { class: 'radio-dot' }), o.name)))),
      err));
  }
  save.addEventListener('click', () => {
    const n = name.value.trim();
    if (!n) { err.hidden = false; err.textContent = 'اكتب اسم الجدول.'; return; }
    if (existing) store.setScheduleProps(existing.id, { name: n, replace });
    else { const id = store.addSchedule(n, copy); store.setScheduleProps(id, { replace }); }
    toast(existing ? 'تم الحفظ' : `تم إنشاء «${n}»`);
    sheet.close();
  });
  render();
}

export function openSchedules() {
  let unsub = null;
  const sheet = openSheet({ title: 'جداولي', body: h('div'), onClose: () => unsub && unsub() });
  unsub = store.subscribe(render);

  function render() {
    if (sheet.closed) return;
    const { schedules, tasks } = store.getState();
    const shown = store.visibleIds();
    sheet.setBody(h('div', { class: 'form' },
      h('p', { class: 'muted' }, 'شغّل الجداول اللي تبغى تشوفها مع بعض. الأدوية والمواعيد تظهر دائماً.'),
      h('div', { class: 'option-list' }, schedules.map((s) => {
        const n = tasks.filter((t) => t.scheduleId === s.id).length;
        const on = s.visible !== false;
        const hiddenByReplace = on && !shown.includes(s.id);
        return h('div', { class: 'sched-row' },
          h('label', { class: 'option-row sched-toggle' },
            h('span', { class: 'grow' }, h('b', null, s.name), h('small', { class: 'muted' },
              [countText(n), s.replace ? 'بديل' : null, hiddenByReplace ? 'مخفي بسبب جدول بديل' : null].filter(Boolean).join(' · '))),
            h('input', {
              type: 'checkbox', class: 'switch', checked: on, 'aria-label': `إظهار ${s.name}`,
              onchange: (e) => store.setScheduleProps(s.id, { visible: e.target.checked }),
            })),
          h('button', { type: 'button', class: 'icon-btn', 'aria-label': `تعديل ${s.name}`, onclick: () => scheduleForm(s) }, icon('edit')),
          schedules.length > 1 ? h('button', { type: 'button', class: 'icon-btn danger', 'aria-label': `حذف ${s.name}`, onclick: () => remove(s, n) }, icon('trash')) : null);
      })),
      h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: () => scheduleForm() }, icon('plus'), 'جدول جديد')));
  }
  render();
}

async function remove(s, n) {
  const ok = await choose({
    title: 'حذف الجدول',
    message: n ? `«${s.name}» فيه ${countText(n)} وبتنحذف معه. ما تقدر ترجعها.` : `متأكد تبغى تحذف «${s.name}»؟`,
    options: [{ label: 'حذف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
  });
  if (ok) { store.deleteSchedule(s.id); toast('تم حذف الجدول'); }
}

// اسم الجدول اللي ينكتب على المهمة (لما أكثر من جدول ظاهر)
export function scheduleLabeler() {
  const ids = store.visibleIds();
  if (ids.length < 2) return () => null;
  const names = new Map(store.getState().schedules.map((s) => [s.id, s.name]));
  return (t) => names.get(t.scheduleId) || null;
}

// عنوان زر الجداول فوق
export function schedulesTitle() {
  const { schedules } = store.getState();
  if (schedules.length < 2) return 'جدولي';
  const ids = store.visibleIds();
  return ids.length === 1 ? schedules.find((s) => s.id === ids[0])?.name || 'جدولي' : ids.length === 2 ? 'جدولان' : `${ids.length} جداول`;
}
