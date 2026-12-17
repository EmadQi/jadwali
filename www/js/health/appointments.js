// المواعيد بتاريخ محدد (مثل موعد المستشفى): تظهر مرة وحدة في تاريخها
import * as store from '../store.js';
import { h, icon, openSheet, choose, toast, swatches, field } from '../ui.js';
import { TASK_COLORS } from '../constants.js';
import { fmt, fromIso, todayIso, addDays, fmtDateLong, fmtMonth, relDays, daysUntil, nowMin, toMin } from '../time.js';

export function openAppointmentForm(appt = null, { date } = {}) {
  const d = appt ? structuredClone(appt) : {
    title: '', date: date || addDays(todayIso(), 1), time: '', place: '', note: '',
    color: '#0891B2', remindDay: true, remindHour: true,
  };
  d.time ||= '';
  let error = '';
  const save = h('button', { class: 'btn btn-primary btn-block', type: 'button', onclick: submit }, icon('check'), appt ? 'حفظ التعديل' : 'إضافة الموعد');
  const sheet = openSheet({ title: appt ? 'تعديل الموعد' : 'موعد جديد', size: 'tall', body: h('div'), footer: save });

  const input = (key, attrs) => {
    const el = h('input', { class: 'input', value: d[key], ...attrs });
    el.addEventListener(attrs.type === 'text' ? 'input' : 'change', () => { d[key] = el.value; });
    return el;
  };

  function render() {
    const note = h('textarea', { class: 'input', rows: '2', maxlength: '300', placeholder: 'مثال: إحضار التحاليل السابقة' }, d.note);
    note.addEventListener('input', () => { d.note = note.value; });
    const sw = (key, label, hint) => h('label', { class: 'switch-row' }, h('span', null, label, h('small', null, hint)),
      h('input', { type: 'checkbox', class: 'switch', checked: d[key], onchange: (e) => { d[key] = e.target.checked; } }));

    sheet.setBody(h('div', { class: 'form' },
      field('عنوان الموعد', input('title', { type: 'text', maxlength: '70', placeholder: 'مثال: موعد عيادة الباطنية' })),
      h('div', { class: 'time-row' },
        h('label', { class: 'time-field' }, h('span', null, 'التاريخ'), input('date', { type: 'date' })),
        h('label', { class: 'time-field' }, h('span', null, 'الوقت (اختياري)'), input('time', { type: 'time' }))),
      field('المكان (اختياري)', input('place', { type: 'text', maxlength: '80', placeholder: 'مثال: مستشفى الملك فهد – عيادة 12' })),
      field('التذكير', h('div', { class: 'stack-8' },
        sw('remindDay', 'قبلها بيوم', 'تنبيه الساعة 8 مساءً في اليوم السابق'),
        sw('remindHour', 'قبلها بساعة', 'إذا حدّدت وقت الموعد'))),
      field('اللون', swatches(TASK_COLORS, d.color, (c) => { d.color = c; render(); })),
      field('ملاحظة', note),
      error ? h('div', { class: 'form-error', role: 'alert' }, error) : null,
    ));
  }

  function submit() {
    error = '';
    if (!d.title.trim()) error = 'اكتب عنوان الموعد.';
    else if (!d.date) error = 'حدّد تاريخ الموعد.';
    if (error) { render(); sheet.body.scrollTo({ top: sheet.body.scrollHeight, behavior: 'smooth' }); return; }
    store.saveAppointment({ ...d, id: appt?.id, title: d.title.trim(), place: d.place.trim(), note: d.note.trim(), time: d.time || null });
    sheet.close();
    toast(appt ? 'تم حفظ الموعد' : 'تمت إضافة الموعد');
  }
  render();
}

export async function openAppointmentActions(a) {
  const when = [fmtDateLong(fromIso(a.date)), a.time ? fmt(a.time) : null].filter(Boolean).join(' · ');
  const r = await choose({
    title: a.title,
    message: [when, a.place, a.note].filter(Boolean).join('\n'),
    options: [{ label: 'تعديل', value: 'edit', kind: 'primary' }, { label: 'حذف', value: 'delete', kind: 'danger-soft' }, { label: 'إلغاء', value: null }],
  });
  if (r === 'edit') openAppointmentForm(a);
  if (r === 'delete') {
    const ok = await choose({
      title: 'حذف الموعد', message: `هل تريد حذف «${a.title}»؟`,
      options: [{ label: 'حذف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
    });
    if (ok) { store.deleteAppointment(a.id); toast('تم حذف الموعد'); }
  }
}

const isPast = (a) => {
  const n = daysUntil(a.date);
  return n < 0 || (n === 0 && a.time && toMin(a.time) + 60 < nowMin());
};

function apptCard(a) {
  const date = fromIso(a.date);
  const n = daysUntil(a.date);
  return h('button', { type: 'button', class: `appt-card${isPast(a) ? ' past' : ''}`, style: `--c:${a.color}`, onclick: () => openAppointmentActions(a) },
    h('span', { class: 'appt-date' }, h('b', null, date.getDate()), h('small', null, fmtMonth(date))),
    h('span', { class: 'appt-body' },
      h('b', null, a.title),
      h('small', null, [fmtDateLong(date), a.time ? fmt(a.time) : null].filter(Boolean).join(' · ')),
      a.place ? h('small', { class: 'appt-place' }, icon('pin'), a.place) : null),
    h('span', { class: `pill${n >= 0 && n <= 1 ? ' pill-today' : ''}` }, relDays(n)));
}

export function renderAppointments() {
  const all = [...store.getState().appointments].sort((a, b) => (a.date + (a.time || '')).localeCompare(b.date + (b.time || '')));
  const upcoming = all.filter((a) => !isPast(a));
  const past = all.filter(isPast).reverse();

  if (!all.length) {
    return h('div', { class: 'empty' }, icon('calendar', 'empty-ic'),
      h('p', null, 'أضف مواعيدك القادمة (المستشفى، التحاليل، المراجعات) ليذكّرك التطبيق بها قبل موعدها.'),
      h('button', { type: 'button', class: 'btn btn-primary', onclick: () => openAppointmentForm() }, icon('plus'), 'أضف موعد'));
  }
  return h('div', { class: 'health-stack' },
    h('section', { class: 'panel' },
      h('div', { class: 'panel-head' }, h('h3', null, 'القادمة'), h('span', { class: 'pill' }, upcoming.length)),
      upcoming.length ? h('div', { class: 'appt-list' }, upcoming.map(apptCard)) : h('p', { class: 'muted' }, 'لا توجد مواعيد قادمة.')),
    past.length ? h('details', { class: 'panel' },
      h('summary', { class: 'panel-head' }, h('h3', null, 'السابقة'), h('span', { class: 'pill' }, past.length)),
      h('div', { class: 'appt-list' }, past.map(apptCard))) : null,
  );
}
