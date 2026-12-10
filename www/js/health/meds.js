// الأدوية: نموذج الدواء، جرعات اليوم، تسجيل الجرعة، والسجل
import * as store from '../store.js';
import { h, icon, openSheet, choose, toast, swatches, field, segmented } from '../ui.js';
import { dayPicker } from '../form.js';
import { openScan } from '../scan/review.js';
import { TASK_COLORS } from '../constants.js';
import {
  DAY_NAMES, WEEK, fmt, parts, iso, fromIso, todayIso, addDays, nowMin, toMin, fmtDate, fmtDateLong, hhmm, relDays, daysUntil,
} from '../time.js';

export const FORMS = [
  ['tablet', 'حبة'], ['capsule', 'كبسولة'], ['syrup', 'شراب'], ['injection', 'إبرة'],
  ['drops', 'قطرة'], ['inhaler', 'بخاخ'], ['cream', 'مرهم'], ['other', 'أخرى'],
];
export const FOOD = [['before', 'قبل الأكل'], ['after', 'بعد الأكل'], ['with', 'مع الأكل'], ['any', 'لا يهم']];
const PRESETS = [
  ['مرة', ['08:00']],
  ['مرتين', ['08:00', '20:00']],
  ['3 مرات', ['08:00', '14:00', '20:00']],
  ['4 مرات', ['06:00', '12:00', '18:00', '00:00']],
];

const formLabel = (id) => FORMS.find((f) => f[0] === id)?.[1] || '';
export const foodLabel = (id) => (id && id !== 'any' ? FOOD.find((f) => f[0] === id)?.[1] : '');

export function medSubtitle(m) {
  // نعزل الجرعة (FSI…PDI) عشان «20 mg» ما ينقلب وسط النص العربي
  return [m.dose ? `\u2068${m.dose}\u2069` : '', foodLabel(m.food)].filter(Boolean).join(' · ');
}

function daysText(days) {
  if (days.length === 7) return 'كل يوم';
  if (days.join() === '0,1,2,3,4') return 'الأحد – الخميس';
  return days.map((d) => DAY_NAMES[d]).join('، ');
}

/* ---------- الصلاحية ---------- */

// حالة صلاحية الدواء: منتهي، أو قريب (30 يوم)، أو سليم
export function expiryState(isoDate) {
  if (!isoDate) return null;
  const n = daysUntil(isoDate);
  if (n < 0) return { level: 'expired', text: 'منتهي الصلاحية' };
  if (n <= 30) return { level: 'soon', text: `الصلاحية تنتهي ${relDays(n)}` };
  return null;
}

function expiryNote(isoDate) {
  const st = expiryState(isoDate);
  return st ? h('div', { class: `expiry-note ${st.level}`, role: 'status' }, icon('warn'), st.text) : null;
}

/* ---------- نموذج الدواء ---------- */

// template: تعبئة مبدئية لدواء جديد (مثل تكرار كورس من الأرشيف)
export function openMedForm(med = null, { template = null } = {}) {
  const d = med ? structuredClone(med) : {
    name: '', dose: '', form: 'tablet', times: ['08:00'], days: [...WEEK], food: 'after',
    startDate: todayIso(), endDate: '', color: '#DB2777', note: '', remind: true,
    expiryDate: '', batch: '', gtin: '', ...template,
  };
  d.expiryDate ||= ''; d.batch ||= ''; d.gtin ||= '';
  let error = '';
  const save = h('button', { class: 'btn btn-primary btn-block', type: 'button', onclick: submit }, icon('check'), med ? 'حفظ التعديل' : 'إضافة الدواء');
  const sheet = openSheet({ title: med ? 'تعديل الدواء' : 'دواء جديد', size: 'tall', body: h('div'), footer: save });

  const text = (key, attrs) => {
    const el = h('input', { class: 'input', type: 'text', value: d[key], dir: 'auto', ...attrs });
    el.addEventListener('input', () => { d[key] = el.value; });
    return el;
  };

  function render() {
    const times = h('div', { class: 'times-list' }, d.times.map((t, i) => {
      const inp = h('input', { class: 'input', type: 'time', value: t, 'aria-label': `الوقت ${i + 1}` });
      inp.addEventListener('change', () => { d.times[i] = inp.value; });
      return h('div', { class: 'time-item' }, inp,
        d.times.length > 1 ? h('button', { type: 'button', class: 'icon-btn', 'aria-label': 'حذف الوقت', onclick: () => { d.times.splice(i, 1); render(); } }, icon('x')) : null);
    }));

    const start = h('input', { class: 'input', type: 'date', value: d.startDate || '' });
    start.addEventListener('change', () => { d.startDate = start.value; });
    const end = h('input', { class: 'input', type: 'date', value: d.endDate || '' });
    end.addEventListener('change', () => { d.endDate = end.value; render(); });
    const note = h('textarea', { class: 'input', rows: '2', maxlength: '300', placeholder: 'مثال: لا يؤخذ مع الحليب' }, d.note);
    note.addEventListener('input', () => { d.note = note.value; });

    const expiry = h('input', { class: 'input', type: 'date', value: d.expiryDate });
    expiry.addEventListener('change', () => { d.expiryDate = expiry.value; render(); });
    const batch = h('input', { class: 'input', type: 'text', value: d.batch, maxlength: '20', dir: 'ltr', placeholder: 'اختياري' });
    batch.addEventListener('input', () => { d.batch = batch.value; });

    sheet.setBody(h('div', { class: 'form' },
      h('button', { type: 'button', class: 'scan-cta', onclick: () => openScan({ onApply: fromScan }) },
        h('span', { class: 'scan-cta-ic' }, icon('camera')),
        h('span', null, h('b', null, 'صوّر العلبة'), h('small', null, 'يقرأ الاسم والتركيز وتاريخ الانتهاء'))),
      field('اسم الدواء', text('name', { maxlength: '60', placeholder: 'مثال: جلوكوفاج' })),
      field('الجرعة', text('dose', { maxlength: '40', placeholder: 'مثال: حبة واحدة، 5 مل، 500 ملغ' })),
      field('الشكل', h('div', { class: 'cat-chips' }, FORMS.map(([id, label]) => h('button', {
        type: 'button', class: 'chip', 'aria-pressed': String(d.form === id), onclick: () => { d.form = id; render(); },
      }, label)))),
      field('أوقات الجرعات', h('div', null,
        h('div', { class: 'quick quick-wrap' }, PRESETS.map(([label, ts]) => h('button', {
          type: 'button', class: 'chip chip-sm', onclick: () => { d.times = [...ts]; render(); },
        }, label))),
        times,
        h('button', { type: 'button', class: 'link-btn', onclick: () => { d.times.push('12:00'); render(); } }, '+ إضافة وقت'))),
      field('الأيام', dayPicker(d.days, (v) => { d.days = v; render(); })),
      field('مع الأكل', segmented(FOOD.map(([value, label]) => ({ value, label })), d.food, (v) => { d.food = v; render(); })),
      h('div', { class: 'time-row' },
        h('label', { class: 'time-field' }, h('span', null, 'تاريخ البداية'), start),
        h('label', { class: 'time-field' }, h('span', null, 'نهاية العلاج (اختياري)'),
          h('div', { class: 'with-clear' }, end,
            d.endDate ? h('button', { type: 'button', class: 'icon-btn icon-btn-sm', 'aria-label': 'مسح تاريخ النهاية', onclick: () => { d.endDate = ''; render(); } }, icon('x')) : null))),
      h('div', { class: 'time-row' },
        h('label', { class: 'time-field' }, h('span', null, 'انتهاء الصلاحية (اختياري)'), expiry),
        h('label', { class: 'time-field' }, h('span', null, 'رقم التشغيلة'), batch)),
      expiryNote(d.expiryDate),
      field('اللون', swatches(TASK_COLORS, d.color, (c) => { d.color = c; render(); })),
      h('label', { class: 'switch-row' },
        h('span', null, 'تنبيه وقت الجرعة', h('small', null, 'يشتغل في نسخة الجوال')),
        h('input', { type: 'checkbox', class: 'switch', checked: d.remind, onchange: (e) => { d.remind = e.target.checked; } })),
      field('ملاحظة', note),
      error ? h('div', { class: 'form-error', role: 'alert' }, error) : null,
    ));
  }

  // تعبئة النموذج من نتيجة التصوير، بدون مسح اللي كتبه المستخدم
  function fromScan(r) {
    if (r.name) d.name = r.name;
    if (r.dose) d.dose = r.dose;
    if (r.form) d.form = r.form;
    if (r.expiryDate) d.expiryDate = r.expiryDate;
    if (r.batch) d.batch = r.batch;
    if (r.gtin) d.gtin = r.gtin;
    render();
    toast('تمت التعبئة من الصورة، راجعها وكمّل الأوقات');
  }

  function submit() {
    error = '';
    d.times = [...new Set(d.times.filter(Boolean))].sort();
    if (!d.name.trim()) error = 'اكتب اسم الدواء.';
    else if (!d.times.length) error = 'أضف وقتاً واحداً على الأقل.';
    else if (!d.days.length) error = 'اختر يوماً واحداً على الأقل.';
    else if (d.endDate && d.startDate && d.endDate < d.startDate) error = 'تاريخ النهاية قبل تاريخ البداية.';
    if (error) { render(); sheet.body.scrollTo({ top: sheet.body.scrollHeight, behavior: 'smooth' }); return; }
    store.saveMed({ ...d, id: med?.id, stopped: med?.stopped && d.endDate === med.endDate ? true : undefined, name: d.name.trim(), dose: d.dose.trim(), note: d.note.trim(), batch: d.batch.trim(), days: [...d.days].sort() });
    sheet.close();
    toast(med ? 'تم حفظ الدواء' : 'تمت إضافة الدواء');
  }
  render();
}

/* ---------- تسجيل جرعة ---------- */

const canLog = (dose) => dose.date <= todayIso();

export function quickLog(dose, status) {
  store.logDose(dose.med, dose.date, dose.time, status, dose.log?.note || '');
  toast(status === 'taken' ? `تم تسجيل ${dose.med.name}` : status ? 'تم تسجيل التخطي' : 'تم إلغاء التسجيل');
}

export function openDoseSheet(dose) {
  const { med } = dose;
  const note = h('textarea', { class: 'input', rows: '2', maxlength: '300', placeholder: 'مثال: حسيت بدوخة بعدها' }, dose.log?.note || '');
  const doLog = (status) => {
    store.logDose(med, dose.date, dose.time, status, note.value.trim());
    sheet.close();
    toast(status === 'taken' ? 'تم التسجيل: أخذته' : status === 'skipped' ? 'تم التسجيل: تخطيت' : 'تم إلغاء التسجيل');
  };
  const log = dose.log;
  const sheet = openSheet({
    title: med.name, size: 'small',
    body: h('div', null,
      h('div', { class: 'action-summary', style: `--c:${med.color}` },
        h('div', null, icon('clock'), `${fmt(dose.time)} · ${fmtDateLong(fromIso(dose.date))}`),
        h('div', null, icon('pill'), [formLabel(med.form), medSubtitle(med)].filter(Boolean).join(' · ') || '—'),
        med.note ? h('div', { class: 'action-note' }, icon('note'), med.note) : null,
        log ? h('div', { class: `log-state ${log.status}` }, icon(log.status === 'taken' ? 'check' : 'skip'),
          log.status === 'taken' ? `أخذته الساعة ${fmt(hhmm(new Date(log.at)))}` : 'تخطيت هذه الجرعة') : null,
      ),
      canLog(dose) ? h('div', { class: 'form' },
        field('ملاحظة (اختياري)', note),
        h('div', { class: 'dose-buttons' },
          h('button', { type: 'button', class: 'btn btn-ok', onclick: () => doLog('taken') }, icon('check'), 'أخذته'),
          h('button', { type: 'button', class: 'btn btn-ghost', onclick: () => doLog('skipped') }, icon('skip'), 'تخطيت')),
        log ? h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: () => doLog(null) }, icon('undo'), 'إلغاء التسجيل') : null,
      ) : h('p', { class: 'dialog-msg' }, 'ما تقدر تسجّل جرعة في تاريخ قادم.'),
    ),
  });
}

/* ---------- صف الجرعة (يُستخدم في الصحة) ---------- */

export function doseRow(dose) {
  const p = parts(dose.time);
  const { log } = dose;
  const isToday = dose.date === todayIso();
  const late = !log && isToday && nowMin() > toMin(dose.time) + 30;
  return h('div', { class: `dose-row${log ? ` is-${log.status}` : ''}${late ? ' is-late' : ''}`, style: `--c:${dose.med.color}` },
    h('button', { type: 'button', class: 'dose-main', onclick: () => openDoseSheet(dose) },
      h('span', { class: 'dose-time' }, h('b', null, p.time), h('small', null, p.period)),
      h('span', { class: 'dose-info' },
        h('span', { class: 'dose-name' }, dose.med.name),
        h('small', null, medSubtitle(dose.med) || formLabel(dose.med.form)),
        log ? h('small', { class: `log-tag ${log.status}` }, log.status === 'taken' ? `✓ أخذته ${fmt(hhmm(new Date(log.at)))}` : 'تخطيت')
          : late ? h('small', { class: 'log-tag late' }, 'متأخرة') : null)),
    !log && canLog(dose) ? h('button', {
      type: 'button', class: 'dose-check', 'aria-label': `أخذت ${dose.med.name}`, onclick: () => quickLog(dose, 'taken'),
    }, icon('check')) : null,
  );
}

/* ---------- السجل ---------- */

// نسبة الالتزام في آخر 7 أيام (الجرعات اللي حان وقتها فقط)
function adherence() {
  let due = 0, taken = 0;
  const today = todayIso(), now = nowMin();
  for (let i = 0; i < 7; i++) {
    const date = addDays(today, -i);
    for (const dose of store.dosesForDate(fromIso(date))) {
      if (date === today && toMin(dose.time) > now) continue;
      due++;
      if (dose.log?.status === 'taken') taken++;
    }
  }
  return { due, taken, pct: due ? Math.round((taken / due) * 100) : null };
}

export function openMedLog() {
  let unsub = null;
  const sheet = openSheet({ title: 'سجل الأدوية', size: 'tall', body: h('div'), onClose: () => unsub && unsub() });
  unsub = store.subscribe(render);

  function render() {
    const logs = [...store.getState().medLog].sort((a, b) => (b.date + b.time).localeCompare(a.date + a.time));
    const a = adherence();
    const groups = new Map();
    for (const l of logs) { if (!groups.has(l.date)) groups.set(l.date, []); groups.get(l.date).push(l); }

    sheet.setBody(h('div', { class: 'form' },
      a.pct !== null ? h('div', { class: 'stat-tile' },
        h('div', { class: 'stat-num' }, `${a.pct}%`),
        h('div', null, h('b', null, 'الالتزام آخر 7 أيام'), h('small', null, `أخذت ${a.taken} من ${a.due} جرعة`))) : null,
      !logs.length ? h('div', { class: 'empty' }, icon('history', 'empty-ic'), h('p', null, 'ما فيه تسجيلات بعد. سجّل جرعاتك من صفحة الصحة أو من الجدول.')) : null,
      [...groups].map(([date, items]) => h('section', { class: 'log-day' },
        h('h3', { class: 'log-date' }, fmtDateLong(fromIso(date)), h('small', null, relDays(daysUntil(date)))),
        items.map((l) => h('div', { class: `log-item ${l.status}` },
          icon(l.status === 'taken' ? 'check' : 'skip', 'log-ic'),
          h('div', { class: 'log-body' },
            h('div', null, h('b', null, l.medName), l.dose ? ` · ${l.dose}` : ''),
            h('small', null, `موعدها ${fmt(l.time)}`, l.status === 'taken' ? ` · أخذتها ${fmt(hhmm(new Date(l.at)))}` : ' · تخطيت'),
            l.note ? h('p', { class: 'log-note' }, icon('note'), l.note) : null)))))));
  }
  render();
}

/* ---------- صفحة الأدوية داخل «الصحة» ---------- */

/* ---------- الكورسات والأرشيف ---------- */

const archived = (m, today = todayIso()) => m.past || m.stopped || (m.endDate && m.endDate < today);
const daysBetween = (a, b) => Math.round((fromIso(b) - fromIso(a)) / 86_400_000) + 1;
const durText = (n) => (n === 1 ? 'يوم واحد' : n === 2 ? 'يومان' : n <= 10 ? `${n} أيام` : `${n} يوماً`);

// نسبة الالتزام خلال الكورس (من السجل). null إذا ما فيه جرعات متوقعة
function courseAdherence(m) {
  if (m.past || !m.startDate || !m.times.length) return null;
  const end = m.stopped ? addDays(m.endDate, -1) : m.endDate;
  let expected = 0;
  for (let d = m.startDate; d <= end; d = addDays(d, 1)) if (m.days.includes(fromIso(d).getDay())) expected += m.times.length;
  if (!expected) return null;
  const taken = store.getState().medLog.filter((l) => l.medId === m.id && l.status === 'taken').length;
  return Math.min(100, Math.round((taken / expected) * 100));
}

export function courseRange(m) {
  if (!m.startDate) return m.endDate ? `انتهى ${fmtDate(fromIso(m.endDate))}` : '';
  const end = m.endDate || todayIso();
  return `من ${fmtDate(fromIso(m.startDate))} إلى ${fmtDate(fromIso(end))} · ${durText(daysBetween(m.startDate, end))}`;
}

// كورس قديم: يروح للأرشيف مباشرة، بدون أوقات ولا تنبيهات
export function openPastCourse(existing = null) {
  const d = existing ? structuredClone(existing) : { name: '', dose: '', form: 'tablet', startDate: '', endDate: '', note: '', color: '#64748B' };
  let error = '';
  const save = h('button', { class: 'btn btn-primary btn-block', type: 'button', onclick: submit }, icon('check'), existing ? 'حفظ' : 'إضافة للأرشيف');
  const sheet = openSheet({ title: existing ? 'تعديل كورس سابق' : 'كورس سابق', body: h('div'), footer: save });
  const input = (key, attrs) => {
    const el = h('input', { class: 'input', value: d[key] || '', ...attrs });
    el.addEventListener(attrs.type === 'date' ? 'change' : 'input', () => { d[key] = el.value; });
    return el;
  };
  function render() {
    const note = h('textarea', { class: 'input', rows: '2', maxlength: '300', placeholder: 'مثال: التهاب حلق، وصفه د. خالد' }, d.note);
    note.addEventListener('input', () => { d.note = note.value; });
    sheet.setBody(h('div', { class: 'form' },
      h('p', { class: 'field-hint' }, 'لتسجيل دواء أخذته قبل. ما يظهر في الجدول ولا له تنبيهات.'),
      field('اسم الدواء', input('name', { type: 'text', maxlength: '60', dir: 'auto', placeholder: 'مثال: أوجمنتين' })),
      field('الجرعة (اختياري)', input('dose', { type: 'text', maxlength: '40', dir: 'auto', placeholder: 'مثال: 1 جرام مرتين يومياً' })),
      field('الشكل', h('div', { class: 'cat-chips' }, FORMS.map(([id, label]) => h('button', {
        type: 'button', class: 'chip', 'aria-pressed': String(d.form === id), onclick: () => { d.form = id; render(); },
      }, label)))),
      h('div', { class: 'time-row' },
        h('label', { class: 'time-field' }, h('span', null, 'من'), input('startDate', { type: 'date', max: todayIso() })),
        h('label', { class: 'time-field' }, h('span', null, 'إلى'), input('endDate', { type: 'date', max: todayIso() }))),
      field('ملاحظة', note),
      error ? h('div', { class: 'form-error', role: 'alert' }, error) : null));
  }
  function submit() {
    error = !d.name.trim() ? 'اكتب اسم الدواء.' : !d.startDate || !d.endDate ? 'حدد تاريخ البداية والنهاية.'
      : d.endDate < d.startDate ? 'تاريخ النهاية قبل البداية.' : d.endDate > todayIso() ? 'الكورس السابق لازم يكون منتهي.' : '';
    if (error) { render(); return; }
    store.saveMed({ ...d, id: existing?.id, past: true, name: d.name.trim(), dose: d.dose.trim(), note: d.note.trim(), times: [], days: [...WEEK], food: 'any', remind: false });
    sheet.close();
    toast(existing ? 'تم الحفظ' : 'تمت الإضافة للأرشيف');
  }
  render();
}

// تكرار كورس من الأرشيف: نفس البيانات، يبدأ اليوم، وبنفس المدة لو كانت محددة
function repeatCourse(m) {
  const { id, stopped, past, log, ...rest } = structuredClone(m);
  const len = !past && m.startDate && m.endDate ? daysBetween(m.startDate, m.endDate) : 0;
  openMedForm(null, { template: {
    ...rest, startDate: todayIso(), endDate: len ? addDays(todayIso(), len - 1) : '',
    times: m.times?.length ? m.times : ['08:00'], days: m.days?.length ? m.days : [...WEEK], remind: true,
    food: m.food || 'after', expiryDate: '', batch: '', gtin: '',
  } });
}

async function archiveActions(m) {
  const adh = courseAdherence(m);
  const r = await choose({
    title: m.name,
    message: [medSubtitle(m) || formLabel(m.form), courseRange(m), adh !== null ? `الالتزام ${adh}%` : null, m.note].filter(Boolean).join('\n'),
    options: [{ label: 'تكرار الكورس', value: 'repeat', kind: 'primary' }, { label: 'تعديل', value: 'edit' }, { label: 'حذف', value: 'delete', kind: 'danger-soft' }, { label: 'إلغاء', value: null }],
  });
  if (r === 'repeat') repeatCourse(m);
  if (r === 'edit') (m.past ? openPastCourse(m) : openMedForm(m));
  if (r === 'delete') {
    const ok = await choose({ title: 'حذف من الأرشيف', message: `متأكد تبغى تحذف «${m.name}» من الأرشيف؟`, options: [{ label: 'حذف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }] });
    if (ok) { store.deleteMed(m.id); toast('تم الحذف'); }
  }
}

export async function medActions(m) {
  if (archived(m)) return archiveActions(m);
  const r = await choose({
    title: m.name,
    message: `${medSubtitle(m) || formLabel(m.form)} — ${m.times.map(fmt).join('، ')} — ${daysText(m.days)}`,
    options: [{ label: 'تعديل', value: 'edit', kind: 'primary' }, { label: 'إيقاف الدواء', value: 'stop' }, { label: 'حذف', value: 'delete', kind: 'danger-soft' }, { label: 'إلغاء', value: null }],
  });
  if (r === 'edit') openMedForm(m);
  if (r === 'stop') {
    const ok = await choose({
      title: 'إيقاف الدواء', message: `«${m.name}» يوقف من اليوم وينتقل للأرشيف، وسجل جرعاته يبقى. تقدر تكرره من الأرشيف بعدين.`,
      options: [{ label: 'إيقاف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
    });
    if (ok) { store.saveMed({ ...m, endDate: todayIso(), stopped: true }); toast(`تم إيقاف ${m.name}`); }
  }
  if (r === 'delete') {
    const ok = await choose({
      title: 'حذف الدواء', message: `متأكد تبغى تحذف «${m.name}»؟ سجل الجرعات السابقة يبقى محفوظاً.`,
      options: [{ label: 'حذف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
    });
    if (ok) { store.deleteMed(m.id); toast('تم حذف الدواء'); }
  }
}

// الأرشيف يبقى مفتوح/مسكّر بين التحديثات
let archiveOpen = false;

export function renderMeds() {
  const all = store.getState().meds;
  const meds = all.filter((m) => !archived(m));
  const archive = all.filter((m) => archived(m)).sort((a, b) => (b.endDate || '').localeCompare(a.endDate || ''));
  const doses = store.dosesForDate(new Date());
  const takenCount = doses.filter((d) => d.log?.status === 'taken').length;

  const archivePanel = h('details', { class: 'panel archive', open: archiveOpen || (!meds.length && archive.length) ? true : null, ontoggle: (e) => { archiveOpen = e.target.open; } },
    h('summary', { class: 'panel-head' }, h('h3', null, icon('history'), 'الأرشيف'), h('span', { class: 'pill' }, archive.length)),
    archive.length ? h('div', { class: 'med-list' }, archive.map((m) => {
      const adh = courseAdherence(m);
      return h('button', { type: 'button', class: 'med-card ended', style: `--c:${m.color}`, onclick: () => archiveActions(m) },
        h('span', { class: 'med-ic' }, icon('pill')),
        h('span', { class: 'med-body' },
          h('b', null, m.name, m.stopped ? h('small', { class: 'log-tag' }, 'موقوف') : null),
          h('small', null, courseRange(m)),
          h('small', { class: 'muted' }, [medSubtitle(m) || formLabel(m.form), adh !== null ? `الالتزام ${adh}%` : null].filter(Boolean).join(' · '))));
    })) : h('p', { class: 'muted' }, 'الكورسات المنتهية تنتقل هنا تلقائياً.'),
    h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: () => openPastCourse() }, icon('plus'), 'إضافة كورس سابق'));

  if (!meds.length) {
    return h('div', { class: 'health-stack' },
      h('div', { class: 'empty' }, icon('pill', 'empty-ic'),
        h('p', null, 'أضف أدويتك وأوقاتها، وتظهر لك في الجدول مع تذكير بكل جرعة.'),
        h('button', { type: 'button', class: 'btn btn-primary', onclick: () => openMedForm() }, icon('plus'), 'أضف دواء')),
      archivePanel);
  }

  return h('div', { class: 'health-stack' },
    h('section', { class: 'panel' },
      h('div', { class: 'panel-head' },
        h('h3', null, 'جرعات اليوم'),
        doses.length ? h('span', { class: 'pill' }, `${takenCount} من ${doses.length}`) : null),
      doses.length ? h('div', { class: 'progress' }, h('span', { style: `width:${(takenCount / doses.length) * 100}%` })) : null,
      doses.length ? h('div', { class: 'dose-list' }, doses.map(doseRow)) : h('p', { class: 'muted' }, 'ما فيه جرعات اليوم.')),
    h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: openMedLog }, icon('history'), 'سجل الأدوية'),
    h('section', { class: 'panel' },
      h('div', { class: 'panel-head' }, h('h3', null, 'أدويتي'), h('span', { class: 'pill' }, meds.length)),
      h('div', { class: 'med-list' }, meds.map((m) => {
        return h('button', { type: 'button', class: 'med-card', style: `--c:${m.color}`, onclick: () => medActions(m) },
          h('span', { class: 'med-ic' }, icon('pill')),
          h('span', { class: 'med-body' },
            h('b', null, m.name),
            h('small', null, [medSubtitle(m) || formLabel(m.form), daysText(m.days)].join(' · ')),
            h('span', { class: 'med-times' }, m.times.map((t) => h('span', { class: 'nb time-chip' }, fmt(t)))),
            m.endDate ? h('small', { class: 'muted' }, `كورس · ينتهي ${relDays(daysUntil(m.endDate))}`) : null,
            expiryNote(m.expiryDate)));
      }))),
    archivePanel,
  );
}
