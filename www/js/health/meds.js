// الأدوية: نموذج الدواء، جرعات اليوم، تسجيل الجرعة، والسجل
import * as store from '../store.js';
import { h, icon, openSheet, choose, toast, swatches, field, segmented } from '../ui.js';
import { dayPicker } from '../form.js';
import { REMIND_HINT, haptic } from '../native.js';
import { openScan } from '../scan/review.js';
import { norm } from '../search.js';
import { TASK_COLORS } from '../constants.js';
import {
  DAY_NAMES, WEEK, fmt, parts, iso, fromIso, todayIso, addDays, nowMin, toMin, fmtDate, fmtDateY, fmtDateLong, hhmm, relDays, daysUntil,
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
        h('span', null, 'تنبيه وقت الجرعة', h('small', null, REMIND_HINT)),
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
    toast('تمت التعبئة من الصورة، راجعها وأكمل الأوقات');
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

// «أخذتها» من داخل التطبيق: اهتزاز خفيف بس بعد ما ينكتب التسجيل في التخزين
const takenFeedback = (status) => { if (status === 'taken' && store.flush()) haptic(); };

export function quickLog(dose, status) {
  store.logDose(dose.med, dose.date, dose.time, status, dose.log?.note || '');
  takenFeedback(status);
  toast(status === 'taken' ? `تم تسجيل ${dose.med.name}` : status ? 'تم تسجيل التخطي' : 'تم إلغاء التسجيل');
}

export function openDoseSheet(dose) {
  const { med } = dose;
  const note = h('textarea', { class: 'input', rows: '2', maxlength: '300', placeholder: 'مثال: شعرت بدوخة بعدها' }, dose.log?.note || '');
  const doLog = (status) => {
    store.logDose(med, dose.date, dose.time, status, note.value.trim());
    takenFeedback(status);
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
      ) : h('p', { class: 'dialog-msg' }, 'لا يمكن تسجيل جرعة في تاريخ قادم.'),
    ),
  });
}

/* ---------- صف الجرعة (يُستخدم في الصحة) ---------- */

export function doseRow(dose) {
  const p = parts(dose.time);
  const { log } = dose;
  const isToday = dose.date === todayIso();
  const late = !log && isToday && nowMin() > toMin(dose.time) + 30;
  // الدواء المنتهي ينبّه هنا بعد، مو بس في «أدويتي» تحت
  const expired = expiryState(dose.med.expiryDate)?.level === 'expired';
  return h('div', { class: `dose-row${log ? ` is-${log.status}` : ''}${late ? ' is-late' : ''}`, style: `--c:${dose.med.color}` },
    h('button', { type: 'button', class: 'dose-main', onclick: () => openDoseSheet(dose) },
      h('span', { class: 'dose-time' }, h('b', null, p.time), h('small', null, p.period)),
      h('span', { class: 'dose-info' },
        h('span', { class: 'dose-name' }, dose.med.name),
        h('small', null, medSubtitle(dose.med) || formLabel(dose.med.form)),
        log ? h('small', { class: `log-tag ${log.status}` }, log.status === 'taken' ? `✓ أخذته ${fmt(hhmm(new Date(log.at)))}` : 'تخطيت')
          : late ? h('small', { class: 'log-tag late' }, 'متأخرة') : null,
        expired ? h('small', { class: 'log-tag expired' }, icon('warn'), 'منتهي الصلاحية') : null)),
    // الوقت في اسم الزر: الدواء اللي يتكرر في اليوم يتميّز للقارئ الصوتي
    !log && canLog(dose) ? h('button', {
      type: 'button', class: 'dose-check', 'aria-label': `أخذت ${dose.med.name} ${fmt(dose.time)}`, onclick: () => quickLog(dose, 'taken'),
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

// السجل: تبويب «كل دواء» (سطر لكل دواء أو كورس)، وتبويب «يوم بيوم»
let logTab = 'meds';

export function openMedLog() {
  let unsub = null;
  const sheet = openSheet({ title: 'سجل الأدوية', size: 'tall', body: h('div'), onClose: () => unsub && unsub() });
  unsub = store.subscribe(render);

  function render() {
    sheet.setBody(h('div', { class: 'form' },
      segmented([{ value: 'meds', label: 'كل دواء' }, { value: 'days', label: 'يوم بيوم' }], logTab, (v) => { logTab = v; render(); }),
      logTab === 'meds' ? historyBody() : dayLogBody()));
  }
  render();
}

// كل دواء أو كورس بسطر: من، إلى، عدد الأيام، والجرعات المأخوذة من المفروضة
// البحث بالاسم يبقى محفوظ بين التحديثات
let histQuery = '';

// الدواء الواحد ممكن يكون له أكثر من كورس على فترات مختلفة: كل كورس بسطره،
// والبحث بالاسم يجيب كل كورساته مع مجموعها
function historyBody() {
  const rows = historyRows();
  if (!rows.length) {
    return h('div', { class: 'empty' }, icon('history', 'empty-ic'), h('p', null, 'لا توجد أدوية بعد. أضف أدويتك أو كورساتك السابقة لتظهر هنا.'));
  }
  const input = h('input', { class: 'input', type: 'search', value: histQuery, placeholder: 'ابحث باسم الدواء', 'aria-label': 'ابحث باسم الدواء', enterkeyhint: 'search' });
  const list = h('div', { class: 'form', 'aria-live': 'polite' });
  const group = (title, items) => (items.length ? h('section', { class: 'log-day' },
    h('h3', { class: 'log-date' }, title, h('small', null, items.length)),
    items.map(itemView)) : null);

  function fill() {
    const q = norm(histQuery.trim());
    if (!q) {
      const items = groupItems(rows);
      list.replaceChildren(...[
        group('المستمرة', items.filter((it) => it.active)),
        group('المنتهية', items.filter((it) => !it.active)),
      ].filter(Boolean));
      return;
    }
    // نتائج البحث: الدواء المتكرر بكرت واحد فيه كل كورساته
    const hits = rows.filter((r) => norm(r.name).includes(q));
    if (!hits.length) { list.replaceChildren(h('p', { class: 'muted search-hint' }, `لا يوجد دواء باسم «${histQuery.trim()}».`)); return; }
    const items = groupItems(hits);
    list.replaceChildren(...(items.length > 1 ? [searchTotal(hits)] : []), ...items.map(itemView));
  }
  input.addEventListener('input', () => { histQuery = input.value; fill(); });
  fill();
  return h('div', { class: 'form' },
    h('p', { class: 'field-hint' }, 'مرجع لتاريخ جرعاتك. الدواء الذي تكرر يظهر مرة واحدة بعدد كورساته، وكل كورس بتاريخه وأيامه. اضغط على أي كورس لعرض الجرعات الناقصة بتواريخها.'),
    h('div', { class: 'search-box' }, icon('search'), input),
    list);
}

// مجموع نتائج البحث: عدد الكورسات، وأول وآخر تاريخ، والجرعات كلها
function searchTotal(hits) {
  const names = [...new Set(hits.map((r) => r.name.trim()))];
  const withDoses = hits.filter((r) => r.stats?.expected);
  const taken = withDoses.reduce((n, r) => n + r.stats.taken, 0);
  const expected = withDoses.reduce((n, r) => n + r.stats.expected, 0);
  const dated = hits.filter((r) => r.stats?.from && !r.stats.upcoming);
  const first = dated.map((r) => r.stats.from).sort()[0];
  const ongoing = dated.some((r) => r.stats.ongoing);
  const last = dated.map((r) => r.stats.to).sort().pop();
  const n = hits.length;
  const days = totalDays(hits);
  return h('div', { class: 'stat-tile hist-total' },
    h('div', { class: 'stat-num' }, n),
    h('div', null,
      h('b', null, `${names.length === 1 ? names[0] : 'النتائج'}: ${n === 1 ? 'كورس واحد' : n === 2 ? 'كورسين' : n <= 10 ? `${n} كورسات` : `${n} كورس`}`),
      first ? h('small', null, `من ${fmtDateY(fromIso(first))} إلى ${ongoing ? 'اليوم' : fmtDateY(fromIso(last))}`) : null,
      days ? h('small', null, `مجموع الأيام ${durText(days)}`) : null,
      expected ? h('small', null, `الجرعات ${taken} من ${expected}${expected - taken ? ` · ناقص ${expected - taken}` : ''}`) : null));
}

// مجموع أيام الكورسات (كل كورس بأيامه، واللي ما بدأ ما ينحسب)
const totalDays = (rs) => rs.reduce((n, r) => n + (r.stats && !r.stats.upcoming ? r.stats.days || 0 : 0), 0);
const courseCount = (n) => (n === 1 ? 'كورس واحد' : n === 2 ? 'كورسين' : n <= 10 ? `${n} كورسات` : `${n} كورس`);
const isActive = (r) => !!(r.stats?.ongoing || r.stats?.upcoming);

// الدواء الواحد بأكثر من كورس يصير عنصر واحد، والباقي كل واحد بسطره.
// الترتيب: الأحدث أول (حسب آخر كورس)
function groupItems(rows) {
  const byName = new Map();
  for (const r of rows) { const k = norm(r.name.trim()); if (!byName.has(k)) byName.set(k, []); byName.get(k).push(r); }
  const key = (r) => (r.stats?.ongoing || r.stats?.upcoming ? r.stats.from : r.stats?.to || '');
  const items = [...byName.values()].map((list) => {
    if (list.length === 1) return { row: list[0], active: isActive(list[0]), key: key(list[0]) };
    const courses = [...list].sort((a, b) => (a.stats?.from || '').localeCompare(b.stats?.from || ''));
    return { courses, active: courses.some(isActive), key: courses.map(key).sort().pop() };
  });
  return items.sort((a, b) => b.key.localeCompare(a.key));
}

const itemView = (it) => (it.courses ? groupCard(it.courses) : historyRow(it.row));

// كرت الدواء المتكرر: الاسم، تكرر كم كورس، من أي سنة لأي سنة، ومجموع الأيام،
// وتحته كل كورس بتاريخه وعدد أيامه
function groupCard(courses) {
  const latest = courses[courses.length - 1];
  const dated = courses.filter((r) => r.stats?.from && !r.stats.upcoming);
  const days = totalDays(courses);
  const firstY = dated.length ? fromIso(dated[0].stats.from).getFullYear() : null;
  const lastY = dated.length ? fromIso(dated[dated.length - 1].stats.to).getFullYear() : null;
  const years = firstY === null ? '' : firstY === lastY ? `في ${firstY}` : `من ${firstY} إلى ${lastY}`;
  const withDoses = courses.filter((r) => r.stats?.expected);
  const taken = withDoses.reduce((n, r) => n + r.stats.taken, 0);
  const expected = withDoses.reduce((n, r) => n + r.stats.expected, 0);
  const sameDose = new Set(courses.map((r) => r.dose || '')).size === 1;
  const active = courses.some(isActive);
  return h('div', { class: 'med-card hist-group', style: `--c:${latest.color}` },
    h('span', { class: 'med-ic' }, icon('pill')),
    h('span', { class: 'med-body' },
      h('b', null, latest.name, sameDose && latest.dose ? h('small', { class: 'hist-dose' }, `⁨${latest.dose}⁩`) : null,
        h('small', { class: `log-tag hist-tag${active ? ' on' : ''}` }, `تكرر ${courseCount(courses.length)}`)),
      h('small', { class: 'hist-sum' }, h('b', null, `مجموع الأيام ${durText(days)}`), years ? ` · ${years}` : ''),
      expected ? h('small', null, `الجرعات ${taken} من ${expected}${expected - taken ? ` · ناقص ${expected - taken}` : ' · كاملة'}`) : null,
      h('span', { class: 'hist-courses' }, courses.map((r) => courseLine(r, !sameDose)))));
}

// سطر الكورس داخل الكرت: رقمه وتاريخه، وجنبه عدد أيامه
function courseLine(r, showDose) {
  const st = r.stats;
  const when = !st?.from ? '' : st.upcoming ? `يبدأ ${fmtDateY(fromIso(st.from))}`
    : `${fmtDateY(fromIso(st.from))} ← ${st.ongoing ? 'مستمر حتى اليوم' : fmtDateY(fromIso(st.to))}`;
  const days = st && !st.upcoming ? durText(st.days) : '—';
  return h('button', { type: 'button', class: `hist-cline${st?.missing ? ' has-gap' : ''}${isActive(r) ? ' on' : ''}`, onclick: () => openHistoryDetail(r),
    'aria-label': `الكورس ${r.courseNo} من ${r.courseOf}: ${when}، ${days}` },
    h('span', { class: 'hist-cline-main' },
      h('b', null, `الكورس ${r.courseNo}`, r.deleted ? h('small', null, ' · محذوف') : null, showDose && r.dose ? h('small', null, ` · ⁨${r.dose}⁩`) : null),
      h('small', null, when)),
    h('span', { class: 'hist-cline-days' }, days));
}

function historyRow(r) {
  const st = r.stats;
  const tag = r.deleted ? 'محذوف' : r.med?.past ? 'كورس سابق' : r.med?.stopped ? 'موقوف' : st?.upcoming ? 'يبدأ قريبًا' : st?.ongoing ? 'مستمر' : 'انتهى';
  return h('button', { type: 'button', class: `med-card hist-row${st?.missing ? ' has-gap' : ''}`, style: `--c:${r.color}`, onclick: () => openHistoryDetail(r) },
    h('span', { class: 'med-ic' }, icon('pill')),
    h('span', { class: 'med-body' },
      h('b', null, r.name, r.dose ? h('small', { class: 'hist-dose' }, `⁨${r.dose}⁩`) : null, h('small', { class: `log-tag hist-tag${st?.ongoing ? ' on' : ''}` }, tag)),
      r.courseNo ? h('small', { class: 'hist-course' }, `الكورس ${r.courseNo} من ${r.courseOf}`) : null,
      h('small', null, rangeText(st)),
      doseLine(st)));
}

// «من … إلى … · 30 يوماً»
function rangeText(st) {
  if (!st?.from) return '';
  if (st.upcoming) return `يبدأ ${fmtDateY(fromIso(st.from))}`;
  const from = fmtDateY(fromIso(st.from));
  if (st.ongoing) {
    const end = st.plannedEnd ? ` (ينتهي ${fmtDateY(fromIso(st.plannedEnd))})` : '';
    return `من ${from} · مستمر${end} · ${durText(st.days)} حتى اليوم`;
  }
  return `من ${from} إلى ${fmtDateY(fromIso(st.to))} · ${durText(st.days)}`;
}

// «الجرعات 56 من 60 · ناقص 4 (تخطيت 1، ما تسجّلت 3)»
function doseLine(st, { full = false } = {}) {
  if (!st || st.upcoming) return null;
  if (st.expected === null) {
    if (st.taken === null) return h('small', { class: 'muted' }, 'لا يوجد عدد جرعات مسجّل');
    return h('small', { class: 'hist-doses' }, `أخذت ${doseCount(st.taken)}`, st.skipped ? ` · تخطيت ${doseCount(st.skipped)}` : '');
  }
  if (!st.expected) return h('small', { class: 'muted' }, 'لا توجد جرعات مستحقة بعد');
  const parts = [];
  if (st.skipped) parts.push(`تخطيت ${st.skipped}`);
  if (st.unrecorded) parts.push(`${st.past ? 'فاتتك' : 'لم تُسجَّل'} ${st.unrecorded}`);
  return h('span', { class: 'hist-doses-wrap' },
    h('small', { class: 'hist-doses' },
      h('b', null, `الجرعات ${st.taken} من ${st.expected}`),
      st.missing ? h('span', { class: 'hist-gap' }, ` · ناقص ${st.missing}`) : h('span', { class: 'hist-full' }, ' · كاملة'),
      st.missing && (full || !st.past) ? ` (${parts.join('، ')})` : ''),
    h('span', { class: 'progress hist-bar' }, h('span', { style: `width:${Math.round((st.taken / st.expected) * 100)}%` })));
}

const doseCount = (n) => (n === 1 ? 'جرعة واحدة' : n === 2 ? 'جرعتين' : n >= 3 && n <= 10 ? `${n} جرعات` : `${n} جرعة`);

// تفاصيل دواء من السجل: الملخص + الجرعات الناقصة بتواريخها
function openHistoryDetail(r) {
  const st = r.stats;
  const gaps = st?.gaps || [];
  const notes = store.getState().medLog.filter((l) => l.medId === r.id && l.note && l.status === 'taken')
    .sort((a, b) => (b.date + b.time).localeCompare(a.date + a.time));
  openSheet({
    title: r.name, size: 'tall',
    body: h('div', { class: 'form' },
      h('div', { class: 'action-summary', style: `--c:${r.color}` },
        r.med ? h('div', null, icon('pill'), [formLabel(r.med.form), medSubtitle(r.med)].filter(Boolean).join(' · ') || '—') : r.dose ? h('div', null, icon('pill'), r.dose) : null,
        r.med && !r.med.past && r.med.times?.length ? h('div', null, icon('clock'), `${r.med.times.map(fmt).join('، ')} · ${daysText(r.med.days)}`) : null,
        r.courseNo ? h('div', { class: 'hist-course' }, icon('history'), `الكورس ${r.courseNo} من ${r.courseOf}`) : null,
        st?.from ? h('div', null, icon('history'), rangeText(st)) : null,
        doseLine(st, { full: true }),
        r.med?.note ? h('div', { class: 'action-note' }, icon('note'), r.med.note) : null),
      r.deleted ? h('p', { class: 'field-hint' }, 'حُذف الدواء من القائمة، وبقي سجله. لا يُحسب عدد الجرعات المفروضة لأن مواعيده حُذفت معه.') : null,
      gaps.length ? h('section', { class: 'log-day' },
        h('h3', { class: 'log-date' }, 'الجرعات الناقصة', h('small', null, gaps.length)),
        gaps.map((g) => h('div', { class: `log-item ${g.status || 'missed'}` },
          icon(g.status === 'skipped' ? 'skip' : 'warn', 'log-ic'),
          h('div', { class: 'log-body' },
            h('div', null, h('b', null, fmtDateLong(fromIso(g.date))), ` ${fromIso(g.date).getFullYear()}`),
            h('small', null, `موعدها ${fmt(g.time)} · ${g.status === 'skipped' ? 'تخطيت' : 'لم تُسجَّل'}`),
            g.note ? h('p', { class: 'log-note' }, icon('note'), g.note) : null)))) : null,
      notes.length ? h('section', { class: 'log-day' },
        h('h3', { class: 'log-date' }, 'ملاحظاتك على الجرعات', h('small', null, notes.length)),
        notes.map((l) => h('div', { class: 'log-item taken' }, icon('note', 'log-ic'),
          h('div', { class: 'log-body' },
            h('small', null, `${fmtDateY(fromIso(l.date))} · ${fmt(l.time)}`),
            h('p', { class: 'log-note' }, l.note))))) : null),
  });
}

// يوم بيوم: كل تسجيل بتاريخه (السجل القديم كما هو)
function dayLogBody() {
  const logs = [...store.getState().medLog].sort((a, b) => (b.date + b.time).localeCompare(a.date + a.time));
  const a = adherence();
  const groups = new Map();
  for (const l of logs) { if (!groups.has(l.date)) groups.set(l.date, []); groups.get(l.date).push(l); }
  return h('div', { class: 'form' },
    a.pct !== null ? h('div', { class: 'stat-tile' },
      h('div', { class: 'stat-num' }, `${a.pct}%`),
      h('div', null, h('b', null, 'الالتزام آخر 7 أيام'), h('small', null, `أخذت ${a.taken} من ${a.due} جرعة`))) : null,
    !logs.length ? h('div', { class: 'empty' }, icon('history', 'empty-ic'), h('p', null, 'لا توجد تسجيلات بعد. سجّل جرعاتك من صفحة الصحة أو من الجدول.')) : null,
    [...groups].map(([date, items]) => h('section', { class: 'log-day' },
      h('h3', { class: 'log-date' }, fmtDateLong(fromIso(date)), h('small', null, relDays(daysUntil(date)))),
      items.map((l) => h('div', { class: `log-item ${l.status}` },
        icon(l.status === 'taken' ? 'check' : 'skip', 'log-ic'),
        h('div', { class: 'log-body' },
          h('div', null, h('b', null, l.medName), l.dose ? ` · ${l.dose}` : ''),
          h('small', null, `موعدها ${fmt(l.time)}`, l.status === 'taken' ? ` · أخذتها ${fmt(hhmm(new Date(l.at)))}` : ' · تخطيت'),
          l.note ? h('p', { class: 'log-note' }, icon('note'), l.note) : null))))));
}

/* ---------- صفحة الأدوية داخل «الصحة» ---------- */

/* ---------- الكورسات والأرشيف ---------- */

const archived = (m, today = todayIso()) => m.past || m.stopped || (m.endDate && m.endDate < today);
export const isArchived = (m) => !!archived(m);
const daysBetween = (a, b) => Math.round((fromIso(b) - fromIso(a)) / 86_400_000) + 1;
const durText = (n) => (n === 1 ? 'يوم واحد' : n === 2 ? 'يومان' : n <= 10 ? `${n} أيام` : `${n} يوماً`);

// إحصائيات الدواء أو الكورس من أول يوم لآخر يوم (أو لين اليوم إذا مستمر):
// عدد الأيام، والجرعات المفروضة (حسب الأوقات والأيام)، والمأخوذة، والناقصة بتواريخها.
// الجرعات اللي ما حان وقتها اليوم ما تنحسب.
export function doseStats(m, logs = store.getState().medLog) {
  if (!m.startDate) return null;
  const today = todayIso();
  if (m.startDate > today) return { from: m.startDate, upcoming: true };
  // الموقوف: جرعاته تختفي من يوم الإيقاف، فآخر يوم له هو اليوم اللي قبله
  let to = m.endDate || '';
  if (m.stopped && to) to = to > m.startDate ? addDays(to, -1) : m.startDate;
  const ongoing = !m.past && !m.stopped && (!to || to >= today);
  const last = ongoing ? today : to;
  const base = { from: m.startDate, to: last, ongoing, plannedEnd: ongoing && m.endDate ? m.endDate : '', days: daysBetween(m.startDate, last), past: !!m.past };

  if (m.past) {
    // كورس سابق: المفروض = الأيام × مرات اليوم (لو انكتبت)، والناقص من اللي كتبه المستخدم
    const per = +m.perDay || 0;
    if (!per) return { ...base, expected: null, taken: null, skipped: 0, missing: 0, unrecorded: 0, gaps: [] };
    const expected = base.days * per;
    const missed = Math.min(expected, Math.max(0, +m.missed || 0));
    return { ...base, expected, taken: expected - missed, skipped: 0, missing: missed, unrecorded: missed, gaps: [] };
  }

  const mine = new Map();
  for (const l of logs) if (l.medId === m.id) mine.set(`${l.date} ${l.time}`, l);
  const now = nowMin();
  let expected = 0, taken = 0, skipped = 0;
  const gaps = [];
  if (m.times?.length) {
    for (let d = m.startDate; d <= last; d = addDays(d, 1)) {
      if (!m.days.includes(fromIso(d).getDay())) continue;
      for (const time of m.times) {
        if (d === today && toMin(time) > now) continue;
        expected++;
        const l = mine.get(`${d} ${time}`);
        // قبل ما ينضاف الدواء ما كان يقدر يسجّل: نحسبها مأخوذة
        if (l?.status === 'taken' || (!l && m.addedOn && d < m.addedOn)) taken++;
        else { if (l?.status === 'skipped') skipped++; gaps.push({ date: d, time, status: l?.status || null, note: l?.note || '' }); }
      }
    }
  }
  gaps.reverse(); // الأحدث أول
  const missing = expected - taken;
  return { ...base, expected, taken, skipped, missing, unrecorded: missing - skipped, gaps };
}

// سطر الأرشيف: «الجرعات 12 من 14 · ناقص 2» أو نسبة فاضية
function statsShort(st) {
  if (!st || st.upcoming || st.expected === null || !st.expected) return null;
  return `الجرعات ${st.taken} من ${st.expected}${st.missing ? ` · ناقص ${st.missing}` : ' · كاملة'}`;
}

// كل صفوف السجل: الأدوية الموجودة + أدوية انحذفت وباقي لها تسجيلات
function historyRows() {
  const { meds, medLog } = store.getState();
  const rows = meds.map((m) => ({ id: m.id, med: m, name: m.name, dose: m.dose, color: m.color, stats: doseStats(m, medLog) }));
  const known = new Set(meds.map((m) => m.id));
  const orphans = new Map();
  for (const l of medLog) {
    if (known.has(l.medId)) continue;
    const o = orphans.get(l.medId) || { id: l.medId, name: l.medName, dose: l.dose, color: '#64748B', deleted: true, logs: [] };
    o.logs.push(l); orphans.set(l.medId, o);
  }
  for (const o of orphans.values()) {
    const dates = o.logs.map((l) => l.date).sort();
    const from = dates[0], to = dates[dates.length - 1];
    o.stats = {
      from, to, ongoing: false, days: daysBetween(from, to), expected: null,
      taken: o.logs.filter((l) => l.status === 'taken').length, skipped: o.logs.filter((l) => l.status === 'skipped').length, missing: 0, gaps: [],
    };
    rows.push(o);
  }
  // نفس الدواء على فترات: نرقّم كورساته حسب التاريخ (الأقدم = 1)
  const byName = new Map();
  for (const r of rows) { const k = norm(r.name.trim()); if (!byName.has(k)) byName.set(k, []); byName.get(k).push(r); }
  for (const list of byName.values()) {
    if (list.length < 2) continue;
    list.sort((a, b) => (a.stats?.from || '').localeCompare(b.stats?.from || ''))
      .forEach((r, i) => { r.courseNo = i + 1; r.courseOf = list.length; });
  }
  // المستمرة: الأحدث بداية أول. المنتهية: الأحدث نهاية أول
  return rows.sort((a, b) => (b.stats?.ongoing ? b.stats.from : b.stats?.to || '').localeCompare(a.stats?.ongoing ? a.stats.from : a.stats?.to || ''));
}

export function courseRange(m) {
  const st = doseStats(m);
  if (!st) return m.endDate ? `انتهى ${fmtDateY(fromIso(m.endDate))}` : '';
  return rangeText(st);
}

// كورس قديم: يروح للأرشيف مباشرة، بدون أوقات ولا تنبيهات
export function openPastCourse(existing = null) {
  const d = existing ? structuredClone(existing) : { name: '', dose: '', form: 'tablet', startDate: '', endDate: '', note: '', color: '#64748B' };
  d.perDay = d.perDay ? String(d.perDay) : ''; d.missed = d.missed ? String(d.missed) : '';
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
      h('p', { class: 'field-hint' }, 'لتسجيل دواء أخذته سابقًا. لا يظهر في الجدول وليس له تنبيهات.'),
      field('اسم الدواء', input('name', { type: 'text', maxlength: '60', dir: 'auto', placeholder: 'مثال: أوجمنتين' })),
      field('الجرعة (اختياري)', input('dose', { type: 'text', maxlength: '40', dir: 'auto', placeholder: 'مثال: 1 جرام مرتين يومياً' })),
      field('الشكل', h('div', { class: 'cat-chips' }, FORMS.map(([id, label]) => h('button', {
        type: 'button', class: 'chip', 'aria-pressed': String(d.form === id), onclick: () => { d.form = id; render(); },
      }, label)))),
      h('div', { class: 'time-row' },
        h('label', { class: 'time-field' }, h('span', null, 'من'), input('startDate', { type: 'date', max: todayIso() })),
        h('label', { class: 'time-field' }, h('span', null, 'إلى'), input('endDate', { type: 'date', max: todayIso() }))),
      h('div', { class: 'time-row' },
        h('label', { class: 'time-field' }, h('span', null, 'عدد المرات في اليوم (اختياري)'), input('perDay', { type: 'number', min: '1', max: '24', inputmode: 'numeric', dir: 'ltr', placeholder: 'مثال: 2' })),
        h('label', { class: 'time-field' }, h('span', null, 'جرعات فاتتك (اختياري)'), input('missed', { type: 'number', min: '0', inputmode: 'numeric', dir: 'ltr', placeholder: '0' }))),
      h('p', { class: 'field-hint' }, 'إذا كتبت عدد المرات في اليوم، يحسب السجل عدد الجرعات المفروضة والناقصة.'),
      field('ملاحظة', note),
      error ? h('div', { class: 'form-error', role: 'alert' }, error) : null));
  }
  function submit() {
    error = !d.name.trim() ? 'اكتب اسم الدواء.' : !d.startDate || !d.endDate ? 'حدد تاريخ البداية والنهاية.'
      : d.endDate < d.startDate ? 'تاريخ النهاية قبل البداية.' : d.endDate > todayIso() ? 'يجب أن يكون الكورس السابق منتهيًا.'
        : d.perDay && !(+d.perDay >= 1 && +d.perDay <= 24 && Number.isInteger(+d.perDay)) ? 'يجب أن يكون عدد المرات في اليوم رقمًا من 1 إلى 24.'
          : d.missed && !(+d.missed >= 0 && Number.isInteger(+d.missed)) ? 'يجب أن يكون عدد الجرعات التي فاتتك رقمًا.'
            : d.missed && +d.missed > 0 && !d.perDay ? 'اكتب عدد المرات في اليوم لحساب الجرعات التي فاتتك.'
              : d.perDay && +d.missed > daysBetween(d.startDate, d.endDate) * +d.perDay ? 'الجرعات التي فاتتك أكثر من جرعات الكورس كله.' : '';
    if (error) { render(); return; }
    store.saveMed({ ...d, id: existing?.id, past: true, name: d.name.trim(), dose: d.dose.trim(), note: d.note.trim(), times: [], days: [...WEEK], food: 'any', remind: false,
      perDay: d.perDay ? +d.perDay : 0, missed: d.perDay && d.missed ? +d.missed : 0 });
    sheet.close();
    toast(existing ? 'تم الحفظ' : 'تمت الإضافة للأرشيف');
  }
  render();
}

// تكرار كورس من الأرشيف: نفس البيانات، يبدأ اليوم، وبنفس المدة لو كانت محددة
function repeatCourse(m) {
  const { id, stopped, past, log, perDay, missed, addedOn, ...rest } = structuredClone(m);
  const len = !past && m.startDate && m.endDate ? daysBetween(m.startDate, m.endDate) : 0;
  openMedForm(null, { template: {
    ...rest, startDate: todayIso(), endDate: len ? addDays(todayIso(), len - 1) : '',
    times: m.times?.length ? m.times : ['08:00'], days: m.days?.length ? m.days : [...WEEK], remind: true,
    food: m.food || 'after', expiryDate: '', batch: '', gtin: '',
  } });
}

async function archiveActions(m) {
  const r = await choose({
    title: m.name,
    message: [medSubtitle(m) || formLabel(m.form), courseRange(m), statsShort(doseStats(m)), m.note].filter(Boolean).join('\n'),
    options: [{ label: 'تكرار الكورس', value: 'repeat', kind: 'primary' }, { label: 'تعديل', value: 'edit' }, { label: 'حذف', value: 'delete', kind: 'danger-soft' }, { label: 'إلغاء', value: null }],
  });
  if (r === 'repeat') repeatCourse(m);
  if (r === 'edit') (m.past ? openPastCourse(m) : openMedForm(m));
  if (r === 'delete') {
    const ok = await choose({ title: 'حذف من الأرشيف', message: `هل تريد حذف «${m.name}» من الأرشيف؟`, options: [{ label: 'حذف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }] });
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
      title: 'إيقاف الدواء', message: `سيتوقف «${m.name}» من اليوم وينتقل إلى الأرشيف، ويبقى سجل جرعاته. يمكنك تكراره من الأرشيف لاحقًا.`,
      options: [{ label: 'إيقاف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
    });
    if (ok) { store.saveMed({ ...m, endDate: todayIso(), stopped: true }); toast(`تم إيقاف ${m.name}`); }
  }
  if (r === 'delete') {
    const ok = await choose({
      title: 'حذف الدواء', message: `هل تريد حذف «${m.name}»؟ سيبقى سجل الجرعات السابقة محفوظاً.`,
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
      const line = statsShort(doseStats(m));
      return h('button', { type: 'button', class: 'med-card ended', style: `--c:${m.color}`, onclick: () => archiveActions(m) },
        h('span', { class: 'med-ic' }, icon('pill')),
        h('span', { class: 'med-body' },
          h('b', null, m.name, m.stopped ? h('small', { class: 'log-tag' }, 'موقوف') : null),
          h('small', null, courseRange(m)),
          h('small', { class: 'muted' }, [medSubtitle(m) || formLabel(m.form), line].filter(Boolean).join(' · '))));
    })) : h('p', { class: 'muted' }, 'الكورسات المنتهية تنتقل هنا تلقائياً.'),
    h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: () => openPastCourse() }, icon('plus'), 'إضافة كورس سابق'));

  if (!meds.length) {
    return h('div', { class: 'health-stack' },
      h('div', { class: 'empty' }, icon('pill', 'empty-ic'),
        h('p', null, 'أضف أدويتك وأوقاتها لتظهر في الجدول مع تذكير بكل جرعة.'),
        h('button', { type: 'button', class: 'btn btn-primary', onclick: () => openMedForm() }, icon('plus'), 'أضف دواء')),
      archive.length ? h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: openMedLog }, icon('history'), 'سجل الأدوية') : null,
      archivePanel);
  }

  return h('div', { class: 'health-stack' },
    h('section', { class: 'panel' },
      h('div', { class: 'panel-head' },
        h('h3', null, 'جرعات اليوم'),
        doses.length ? h('span', { class: 'pill' }, `${takenCount} من ${doses.length}`) : null),
      doses.length ? h('div', { class: 'progress' }, h('span', { style: `width:${(takenCount / doses.length) * 100}%` })) : null,
      doses.length ? h('div', { class: 'dose-list' }, doses.map(doseRow)) : h('p', { class: 'muted' }, 'لا توجد جرعات اليوم.')),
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
