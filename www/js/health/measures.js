// القياسات الصحية: الإدخال، الرسم البياني، والتذكير كل عدد ساعات
import * as store from '../store.js';
import { h, icon, openSheet, choose, toast, field } from '../ui.js';
import { REMIND_HINT } from '../native.js';
import { watchCard } from './connect.js';
import { fmt, hhmm, iso, fromIso, todayIso, fmtDate, fmtDateLong, toMin } from '../time.js';

export const MEASURES = {
  bp: {
    name: 'الضغط', unit: 'mmHg', icon: 'heart', color: '#DC2626',
    fields: [{ k: 'sys', label: 'الانقباضي (الرقم الأعلى)', min: 50, max: 260 }, { k: 'dia', label: 'الانبساطي (الرقم الأدنى)', min: 30, max: 160 }],
    series: [{ k: 'sys', name: 'الانقباضي', color: '#DC2626' }, { k: 'dia', name: 'الانبساطي', color: '#2563EB' }],
  },
  glucose: {
    name: 'السكر', unit: 'mg/dL', icon: 'drop', color: '#7C3AED',
    fields: [{ k: 'v', label: 'القراءة', min: 20, max: 600 }],
    contexts: ['صائم', 'قبل الأكل', 'بعد الأكل بساعتين', 'قبل النوم', 'عشوائي'],
  },
  weight: { name: 'الوزن', unit: 'كجم', icon: 'scale', color: '#0F9D8A', fields: [{ k: 'v', label: 'الوزن', min: 2, max: 350, step: '0.1' }] },
  temp: { name: 'الحرارة', unit: '°م', icon: 'thermo', color: '#EA580C', fields: [{ k: 'v', label: 'الحرارة', min: 33, max: 43, step: '0.1' }] },
  hr: { name: 'النبض', unit: 'نبضة/د', icon: 'pulse', color: '#DB2777', fields: [{ k: 'v', label: 'النبض', min: 25, max: 240 }] },
  spo2: { name: 'الأكسجين', unit: '%', icon: 'wind', color: '#0891B2', fields: [{ k: 'v', label: 'نسبة الأكسجين', min: 50, max: 100 }] },
};
const TYPES = Object.keys(MEASURES);
const EVERY = [1, 2, 3, 4, 6, 8, 12, 24];

export const fmtValue = (type, v) => (type === 'bp' ? `${v.sys}/${v.dia}` : `${v.v}`);
const atLabel = (at) => { const d = new Date(at); return `${fmtDate(d)} · ${fmt(hhmm(d))}`; };

/* ---------- إدخال قراءة ---------- */

export function openMeasureForm(type, existing = null) {
  const cfg = MEASURES[type];
  const d = existing ? structuredClone(existing) : { type, value: {}, at: new Date().toISOString(), context: '', note: '', source: 'manual' };
  const localAt = () => { const x = new Date(d.at); return `${iso(x)}T${hhmm(x)}`; };
  let error = '';
  const save = h('button', { class: 'btn btn-primary btn-block', type: 'button', onclick: submit }, icon('check'), 'حفظ القراءة');
  const sheet = openSheet({ title: `${existing ? 'تعديل' : 'تسجيل'} ${cfg.name}`, size: 'small', body: h('div'), footer: save });
  const inputs = {};

  function render() {
    const nums = h('div', { class: cfg.fields.length > 1 ? 'time-row' : '' }, cfg.fields.map((f) => {
      const el = h('input', {
        class: 'input input-num', type: 'number', inputmode: f.step ? 'decimal' : 'numeric', step: f.step || '1',
        min: f.min, max: f.max, value: d.value[f.k] ?? '', 'aria-label': f.label, placeholder: '—',
      });
      inputs[f.k] = el;
      return h('label', { class: 'time-field' }, h('span', null, f.label), h('div', { class: 'num-wrap' }, el, h('span', { class: 'unit' }, cfg.unit)));
    }));
    const at = h('input', { class: 'input', type: 'datetime-local', value: localAt() });
    at.addEventListener('change', () => { if (at.value) d.at = new Date(at.value).toISOString(); });
    const note = h('input', { class: 'input', type: 'text', maxlength: '120', value: d.note, placeholder: 'اختياري' });
    note.addEventListener('input', () => { d.note = note.value; });

    sheet.setBody(h('div', { class: 'form' },
      nums,
      cfg.contexts ? field('وقت القياس', h('div', { class: 'cat-chips' }, cfg.contexts.map((c) => h('button', {
        type: 'button', class: 'chip chip-sm', 'aria-pressed': String(d.context === c),
        onclick: () => { keepValues(); d.context = d.context === c ? '' : c; render(); },
      }, c)))) : null,
      field('التاريخ والوقت', at),
      field('ملاحظة', note),
      error ? h('div', { class: 'form-error', role: 'alert' }, error) : null,
    ));
    if (!existing) setTimeout(() => inputs[cfg.fields[0].k]?.focus(), 250);
  }

  function keepValues() {
    for (const f of cfg.fields) { const n = parseFloat(inputs[f.k].value); d.value[f.k] = Number.isFinite(n) ? n : undefined; }
  }

  function submit() {
    keepValues();
    error = '';
    for (const f of cfg.fields) {
      const v = d.value[f.k];
      if (v === undefined) { error = `اكتب قيمة ${f.label}.`; break; }
      if (v < f.min || v > f.max) { error = `يجب أن تكون قيمة ${f.label} بين ${f.min} و ${f.max}.`; break; }
    }
    if (!error && type === 'bp' && d.value.dia >= d.value.sys) error = 'يجب أن يكون الانبساطي أقل من الانقباضي.';
    if (error) { render(); return; }
    store.saveMeasure({ ...d, id: existing?.id, note: d.note.trim() });
    sheet.close();
    toast(`تم تسجيل ${cfg.name}: ${fmtValue(type, d.value)}`);
  }
  render();
}

/* ---------- الرسم البياني ---------- */

// رسم خطي بسيط لآخر 30 قراءة. نقطة لكل قراءة، والضغط بخطين
function chart(type, rows) {
  const cfg = MEASURES[type];
  const series = cfg.series || [{ k: 'v', name: cfg.name, color: cfg.color }];
  const data = rows.slice(-30);
  if (data.length < 2) return h('p', { class: 'muted chart-empty' }, 'الرسم البياني يظهر بعد قراءتين على الأقل.');

  const W = 340, H = 170, L = 34, R = 12, T = 14, B = 26;
  const vals = data.flatMap((r) => series.map((s) => r.value[s.k]));
  let lo = Math.min(...vals), hi = Math.max(...vals);
  const padV = Math.max((hi - lo) * 0.15, type === 'temp' ? 0.3 : 2);
  lo -= padV; hi += padV;
  // في الاتجاه العربي: الأقدم يمين والأحدث يسار
  const x = (i) => W - R - (i * (W - L - R)) / (data.length - 1);
  const y = (v) => T + ((hi - v) * (H - T - B)) / (hi - lo);
  const dec = type === 'temp' || type === 'weight' ? 1 : 0;
  const ticks = [hi - padV, (hi + lo) / 2, lo + padV];

  const svgNS = 'http://www.w3.org/2000/svg';
  const s = (tag, attrs, text) => { const e = document.createElementNS(svgNS, tag); for (const k in attrs) e.setAttribute(k, attrs[k]); if (text != null) e.textContent = text; return e; };
  const svg = s('svg', { viewBox: `0 0 ${W} ${H}`, class: 'chart-svg', role: 'img', 'aria-label': `رسم بياني لقراءات ${cfg.name}` });

  for (const t of ticks) {
    svg.append(s('line', { x1: L, x2: W - R, y1: y(t), y2: y(t), class: 'grid' }));
    svg.append(s('text', { x: 4, y: y(t) + 4, class: 'axis' }, t.toFixed(dec)));
  }
  svg.append(s('text', { x: W - R, y: H - 6, class: 'axis', 'text-anchor': 'end' }, fmtDate(new Date(data[0].at))));
  svg.append(s('text', { x: L, y: H - 6, class: 'axis', 'text-anchor': 'start' }, fmtDate(new Date(data[data.length - 1].at))));

  for (const se of series) {
    svg.append(s('polyline', { points: data.map((r, i) => `${x(i)},${y(r.value[se.k])}`).join(' '), class: 'line', stroke: se.color }));
    data.forEach((r, i) => svg.append(s('circle', { cx: x(i), cy: y(r.value[se.k]), r: 4, class: 'pt', fill: se.color })));
  }
  const cross = s('line', { y1: T, y2: H - B, class: 'cross', visibility: 'hidden' });
  svg.append(cross);

  const tip = h('div', { class: 'chart-tip', hidden: true });
  const wrap = h('div', { class: 'chart' }, svg, tip);

  // لمس أو تمرير: يظهر خط عمودي وقيمة أقرب قراءة
  const show = (ev) => {
    const box = svg.getBoundingClientRect();
    const px = ((ev.clientX - box.left) / box.width) * W;
    let best = 0;
    data.forEach((_, i) => { if (Math.abs(x(i) - px) < Math.abs(x(best) - px)) best = i; });
    const r = data[best];
    cross.setAttribute('x1', x(best)); cross.setAttribute('x2', x(best)); cross.setAttribute('visibility', 'visible');
    tip.hidden = false;
    tip.replaceChildren(h('b', null, `${fmtValue(type, r.value)} ${cfg.unit}`), h('small', null, atLabel(r.at)));
    const left = (x(best) / W) * box.width;
    tip.style.left = `${Math.min(Math.max(left, 70), box.width - 70)}px`;
  };
  svg.addEventListener('pointermove', show);
  svg.addEventListener('pointerdown', show);
  svg.addEventListener('pointerleave', () => { tip.hidden = true; cross.setAttribute('visibility', 'hidden'); });

  const legend = series.length > 1
    ? h('div', { class: 'legend' }, series.map((se) => h('span', null, h('i', { style: `background:${se.color}` }), se.name)))
    : null;
  return h('div', null, legend, wrap);
}

/* ---------- التذكير كل عدد ساعات ---------- */

export function reminderTimes(cfg) {
  if (!cfg?.on) return [];
  const from = toMin(cfg.from), to = toMin(cfg.to);
  const out = [];
  for (let m = from; m <= (to >= from ? to : to + 1440); m += cfg.every * 60) out.push(m % 1440);
  return out;
}

function reminderBox(type) {
  const cfg = { on: false, every: 6, from: '08:00', to: '22:00', ...(store.getState().measureReminders[type] || {}) };
  const set = (patch) => store.setMeasureReminder(type, { ...cfg, ...patch });
  const times = reminderTimes(cfg);
  const from = h('input', { class: 'input', type: 'time', value: cfg.from });
  from.addEventListener('change', () => from.value && set({ from: from.value }));
  const to = h('input', { class: 'input', type: 'time', value: cfg.to });
  to.addEventListener('change', () => to.value && set({ to: to.value }));

  return h('section', { class: 'panel' },
    h('label', { class: 'switch-row switch-flat' },
      h('span', null, h('b', null, icon('bell'), ' ذكّرني بالقياس'), h('small', null, REMIND_HINT)),
      h('input', { type: 'checkbox', class: 'switch', checked: cfg.on, onchange: (e) => set({ on: e.target.checked }) })),
    cfg.on ? h('div', { class: 'form' },
      field('كل', h('div', { class: 'cat-chips' }, EVERY.map((n) => h('button', {
        type: 'button', class: 'chip chip-sm', 'aria-pressed': String(cfg.every === n), onclick: () => set({ every: n }),
      }, n === 1 ? 'ساعة' : n === 2 ? 'ساعتين' : n === 24 ? 'يوم' : `${n} ساعات`)))),
      h('div', { class: 'time-row' },
        h('label', { class: 'time-field' }, h('span', null, 'من'), from),
        h('label', { class: 'time-field' }, h('span', null, 'إلى'), to)),
      h('p', { class: 'field-hint' }, `${times.length} ${times.length <= 2 ? 'تنبيه' : 'تنبيهات'} يومياً: `, times.map((m) => fmt(`${Math.floor(m / 60)}:${String(m % 60).padStart(2, '0')}`)).join('، ')),
    ) : null);
}

/* ---------- تفاصيل نوع قياس ---------- */

export function openMeasureDetail(type) {
  const cfg = MEASURES[type];
  let unsub = null;
  const add = h('button', { class: 'btn btn-primary btn-block', type: 'button', onclick: () => openMeasureForm(type) }, icon('plus'), `تسجيل ${cfg.name}`);
  const sheet = openSheet({ title: cfg.name, size: 'tall', body: h('div'), footer: add, onClose: () => unsub && unsub() });
  unsub = store.subscribe(render);

  function render() {
    const rows = store.measuresOf(type);
    const top = sheet.body.scrollTop;
    sheet.setBody(h('div', { class: 'form' },
      h('section', { class: 'panel' }, chart(type, rows)),
      reminderBox(type),
      h('section', { class: 'panel' },
        h('div', { class: 'panel-head' }, h('h3', null, 'القراءات'), h('span', { class: 'pill' }, rows.length)),
        rows.length ? h('ul', { class: 'reading-list' }, [...rows].reverse().map((r) => h('li', null,
          h('button', { type: 'button', class: 'reading', onclick: () => readingActions(r) },
            h('span', { class: 'reading-val' }, h('b', null, fmtValue(type, r.value)), h('small', null, cfg.unit)),
            h('span', { class: 'reading-meta' },
              h('span', null, atLabel(r.at)),
              [r.context, r.note, r.source === 'watch' ? 'من الساعة' : null].filter(Boolean).length
                ? h('small', null, [r.context, r.note, r.source === 'watch' ? 'من الساعة' : null].filter(Boolean).join(' · ')) : null))))) : h('p', { class: 'muted' }, 'لا توجد قراءات بعد.')),
    ));
    sheet.body.scrollTop = top;
  }
  render();
}

async function readingActions(r) {
  const cfg = MEASURES[r.type];
  const res = await choose({
    title: `${cfg.name}: ${fmtValue(r.type, r.value)} ${cfg.unit}`,
    message: atLabel(r.at),
    options: [{ label: 'تعديل', value: 'edit', kind: 'primary' }, { label: 'حذف', value: 'delete', kind: 'danger-soft' }, { label: 'إلغاء', value: null }],
  });
  if (res === 'edit') openMeasureForm(r.type, r);
  if (res === 'delete') {
    const ok = await choose({ title: 'حذف القراءة', message: 'هل تريد حذف هذه القراءة؟', options: [{ label: 'حذف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }] });
    if (ok) { store.deleteMeasure(r.id); toast('تم حذف القراءة'); }
  }
}

/* ---------- صفحة القياسات داخل «الصحة» ---------- */

export function chooseMeasureType() {
  const sheet = openSheet({
    title: 'تسجيل قياس', size: 'small',
    body: h('div', { class: 'measure-grid' }, TYPES.map((t) => h('button', {
      type: 'button', class: 'measure-tile', style: `--c:${MEASURES[t].color}`,
      onclick: () => { sheet.close(); setTimeout(() => openMeasureForm(t), 200); },
    }, h('span', { class: 'measure-ic' }, icon(MEASURES[t].icon)), h('b', null, MEASURES[t].name)))),
  });
}

export function renderMeasures() {
  const today = todayIso();
  return h('div', { class: 'health-stack' },
    h('div', { class: 'measure-grid' }, TYPES.map((t) => {
      const cfg = MEASURES[t];
      const rows = store.measuresOf(t);
      const last = rows[rows.length - 1];
      const rem = store.getState().measureReminders[t];
      return h('div', { class: 'measure-tile', style: `--c:${cfg.color}` },
        h('button', { type: 'button', class: 'measure-open', onclick: () => openMeasureDetail(t), 'aria-label': `تفاصيل ${cfg.name}` },
          h('span', { class: 'measure-top' }, h('span', { class: 'measure-ic' }, icon(cfg.icon)), h('b', null, cfg.name),
            rem?.on ? h('span', { class: 'measure-bell', title: `تذكير كل ${rem.every} ساعات` }, icon('bell')) : null),
          last ? h('span', { class: 'measure-val' }, h('b', null, fmtValue(t, last.value)), h('small', null, cfg.unit))
            : h('span', { class: 'measure-val muted' }, '—'),
          h('small', { class: 'muted' }, last ? (iso(new Date(last.at)) === today ? `اليوم ${fmt(hhmm(new Date(last.at)))}` : fmtDate(new Date(last.at))) : 'لا توجد قراءة')),
        h('button', { type: 'button', class: 'measure-add', 'aria-label': `تسجيل ${cfg.name}`, onclick: () => openMeasureForm(t) }, icon('plus')));
    })),
    // إعادة الرسم بعد ما تتغيّر حالة الربط (تحديث فاضي للبيانات يرسم الصفحة)
    watchCard(() => store.update(() => {})),
  );
}
