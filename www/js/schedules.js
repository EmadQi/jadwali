// أكثر من جدول: عادي، رمضان، اختبارات… كل جدول له مهامه
import * as store from './store.js';
import { h, icon, openSheet, choose, toast, field } from './ui.js';

const SUGGEST = ['جدول رمضان', 'جدول الاختبارات', 'جدول الإجازة'];

function scheduleForm(existing = null) {
  const { schedules, activeSchedule } = store.getState();
  let copy = existing ? null : activeSchedule;
  const name = h('input', { class: 'input input-lg', type: 'text', maxlength: '30', value: existing?.name || '', placeholder: 'مثال: جدول رمضان' });
  const err = h('div', { class: 'form-error', role: 'alert', hidden: true });
  const save = h('button', { type: 'button', class: 'btn btn-primary btn-block' }, icon('check'), existing ? 'حفظ' : 'إنشاء الجدول');
  const sheet = openSheet({ title: existing ? 'تعديل الجدول' : 'جدول جديد', body: h('div'), footer: save });

  function render() {
    sheet.setBody(h('div', { class: 'form' },
      field('اسم الجدول', name),
      existing ? null : h('div', { class: 'cat-chips' }, SUGGEST.map((s) => h('button', {
        type: 'button', class: 'chip chip-sm', onclick: () => { name.value = s; },
      }, s))),
      existing ? null : field('يبدأ', h('div', { class: 'option-list' },
        [{ id: null, name: 'فاضي' }, ...schedules.map((s) => ({ id: s.id, name: `نسخة من «${s.name}»` }))].map((o) => h('button', {
          type: 'button', class: 'option-row', 'aria-pressed': String(copy === o.id), onclick: () => { copy = o.id; render(); },
        }, h('span', { class: 'radio-dot' }), o.name))), 'النسخ يفيد لو الجدول الجديد قريب من الحالي، وبعدها تعدّل اللي تبغى.'),
      err));
  }
  save.addEventListener('click', () => {
    const n = name.value.trim();
    if (!n) { err.hidden = false; err.textContent = 'اكتب اسم الجدول.'; return; }
    if (existing) { store.renameSchedule(existing.id, n); toast('تم حفظ الاسم'); }
    else { store.addSchedule(n, copy); toast(`تم إنشاء «${n}» وصار هو المعروض`); }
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
    const { schedules, activeSchedule, tasks } = store.getState();
    sheet.setBody(h('div', { class: 'form' },
      h('p', { class: 'muted' }, 'اختر الجدول المعروض. الأدوية والمواعيد مشتركة بين كل الجداول.'),
      h('div', { class: 'option-list' }, schedules.map((s) => {
        const n = tasks.filter((t) => t.scheduleId === s.id).length;
        return h('div', { class: 'sched-row' },
          h('button', {
            type: 'button', class: 'option-row', 'aria-pressed': String(s.id === activeSchedule),
            onclick: () => { store.setActiveSchedule(s.id); sheet.close(); toast(`الجدول المعروض: ${s.name}`); },
          }, h('span', { class: 'radio-dot' }), h('span', { class: 'grow' }, s.name), h('small', { class: 'muted' }, n === 0 ? 'فاضي' : n === 1 ? 'مهمة' : n === 2 ? 'مهمتان' : `${n} مهام`)),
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
    message: n ? `«${s.name}» فيه ${n} ${n <= 10 ? 'مهام' : 'مهمة'} وبتنحذف معه. ما تقدر ترجعها.` : `متأكد تبغى تحذف «${s.name}»؟`,
    options: [{ label: 'حذف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
  });
  if (ok) { store.deleteSchedule(s.id); toast('تم حذف الجدول'); }
}
