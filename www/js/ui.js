// أدوات الواجهة: إنشاء العناصر، الأيقونات، اللوحات السفلية، التأكيد، الإشعار

export function h(tag, attrs, ...children) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v == null || v === false) continue;
    if (k === 'class') el.className = v;
    else if (k === 'html') el.innerHTML = v;
    else if (k.startsWith('on') && typeof v === 'function') el.addEventListener(k.slice(2).toLowerCase(), v);
    else if (k === 'value') el.value = v;
    else if (v === true) el.setAttribute(k, '');
    else el.setAttribute(k, v);
  }
  for (const c of children.flat(Infinity)) {
    if (c == null || c === false) continue;
    el.append(c.nodeType ? c : document.createTextNode(String(c)));
  }
  return el;
}

const P = {
  plus: '<path d="M12 5v14M5 12h14"/>',
  settings: '<path d="M20 7h-9M14 17H5"/><circle cx="17" cy="17" r="3"/><circle cx="7" cy="7" r="3"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>',
  moon: '<path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"/>',
  edit: '<path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z"/>',
  copy: '<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>',
  trash: '<path d="M3 6h18M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/>',
  x: '<path d="M18 6 6 18M6 6l12 12"/>',
  check: '<path d="M20 6 9 17l-5-5"/>',
  clock: '<circle cx="12" cy="12" r="10"/><path d="M12 6v6l4 2"/>',
  note: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6M16 13H8M16 17H8"/>',
  timeline: '<circle cx="6" cy="6" r="2"/><circle cx="6" cy="18" r="2"/><path d="M6 8v8M11 6h10M11 18h10"/>',
  cards: '<rect x="3" y="3" width="18" height="7" rx="2"/><rect x="3" y="14" width="18" height="7" rx="2"/>',
  grid: '<rect x="3" y="3" width="18" height="18" rx="2"/><path d="M3 9h18M3 15h18M9 3v18M15 3v18"/>',
  list: '<path d="M8 6h13M8 12h13M8 18h13M3.5 6h.01M3.5 12h.01M3.5 18h.01"/>',
  today: '<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="4"/>',
  tag: '<path d="M12 2H2v10l9.3 9.3a1 1 0 0 0 1.4 0l8.6-8.6a1 1 0 0 0 0-1.4Z"/><circle cx="7" cy="7" r="1.5"/>',
  calendar: '<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4M8 2v4M3 10h18"/>',
  pill: '<path d="m10.5 20.5 10-10a4.95 4.95 0 1 0-7-7l-10 10a4.95 4.95 0 1 0 7 7Z"/><path d="m8.5 8.5 7 7"/>',
  heart: '<path d="M19 14c1.5-1.5 3-3.2 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.8 0-3 .5-4.5 2-1.5-1.5-2.7-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4 3 5.5l7 7Z"/>',
  pulse: '<path d="M22 12h-4l-3 9L9 3l-3 9H2"/>',
  pin: '<path d="M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z"/><circle cx="12" cy="10" r="3"/>',
  history: '<path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5M12 7v5l4 2"/>',
  bell: '<path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9"/><path d="M10.3 21a1.94 1.94 0 0 0 3.4 0"/>',
  thermo: '<path d="M14 4v10.54a4 4 0 1 1-4 0V4a2 2 0 0 1 4 0Z"/>',
  scale: '<circle cx="12" cy="5" r="3"/><path d="M6.5 8a2 2 0 0 0-1.9 1.46L2.1 18.5A2 2 0 0 0 4 21h16a2 2 0 0 0 1.9-2.54L19.4 9.5A2 2 0 0 0 17.48 8Z"/>',
  drop: '<path d="M12 22a7 7 0 0 0 7-7c0-2-1-3.9-3-5.5s-3.5-4-4-6.5c-.5 2.5-2 4.9-4 6.5C6 11.1 5 13 5 15a7 7 0 0 0 7 7z"/>',
  wind: '<path d="M17.7 7.7a2.5 2.5 0 1 1 1.8 4.3H2M9.6 4.6A2 2 0 1 1 11 8H2M12.6 19.4A2 2 0 1 0 14 16H2"/>',
  undo: '<path d="M9 14 4 9l5-5"/><path d="M4 9h10.5a5.5 5.5 0 0 1 0 11H11"/>',
  skip: '<circle cx="12" cy="12" r="10"/><path d="m4.9 4.9 14.2 14.2"/>',
  back: '<path d="m15 18-6-6 6-6"/>',
  textsize: '<path d="M2 19 7.5 5 13 19M4 14.5h7"/><path d="m14 19 3.5-9 3.5 9M15.2 16h4.6"/>',
  share: '<path d="M12 3v12M7 8l5-5 5 5"/><path d="M5 13v6a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6"/>',
  download: '<path d="M12 3v12M7 10l5 5 5-5"/><path d="M5 21h14"/>',
  report: '<path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z"/><path d="M14 3v5h5M9 13h6M9 17h4"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="m21 21-4.3-4.3"/>',
  down: '<path d="m6 9 6 6 6-6"/>',
  mosque: '<path d="M12 3c-.6 1.6-2.2 2.4-3.3 3.4A5 5 0 0 0 7 10h10a5 5 0 0 0-1.7-3.6C14.2 5.4 12.6 4.6 12 3z"/><path d="M5 21V12h14v9M9.5 21v-3.5a2.5 2.5 0 0 1 5 0V21M3 21h18"/>',
  layers: '<path d="m12 3 9 5-9 5-9-5 9-5z"/><path d="m3 13 9 5 9-5"/>',
  camera: '<path d="M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.5-3z"/><circle cx="12" cy="13" r="3"/>',
  image: '<rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="9" cy="9" r="2"/><path d="m21 15-3.09-3.09a2 2 0 0 0-2.82 0L6 21"/>',
  warn: '<path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3"/><path d="M12 9v4M12 17h.01"/>',
};

export function icon(name, cls = '') {
  return h('span', {
    class: `ic ${cls}`, 'aria-hidden': 'true',
    html: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${P[name] || ''}</svg>`,
  });
}

/* ---------- اللوحة السفلية ---------- */

const stack = [];

export function openSheet({ title, body, footer, size = 'auto', onClose }) {
  const layer = document.getElementById('layer');
  const closeBtn = h('button', { class: 'icon-btn', type: 'button', 'aria-label': 'إغلاق' }, icon('x'));
  const bodyEl = h('div', { class: 'sheet-body' }, body);
  const panel = h('div', { class: `sheet sheet-${size}`, role: 'dialog', 'aria-modal': 'true', 'aria-label': title },
    h('div', { class: 'sheet-grip' }),
    h('div', { class: 'sheet-head' }, h('h2', { class: 'sheet-title' }, title), closeBtn),
    bodyEl,
    footer ? h('div', { class: 'sheet-foot' }, footer) : null,
  );
  const backdrop = h('div', { class: 'backdrop' });
  const wrap = h('div', { class: 'sheet-wrap' }, backdrop, panel);
  layer.append(wrap);
  document.body.classList.add('locked');
  // نقرأ المقاس عشان المتصفح يرسم الحالة المقفولة أولاً، ثم نفتح بحركة
  panel.getBoundingClientRect();
  wrap.classList.add('open');

  const api = {
    panel, body: bodyEl, closed: false,
    setBody(node) { bodyEl.replaceChildren(node); },
    close() {
      if (api.closed) return;
      api.closed = true;
      wrap.classList.remove('open');
      stack.splice(stack.indexOf(api), 1);
      if (!stack.length) document.body.classList.remove('locked');
      setTimeout(() => wrap.remove(), 260);
      onClose && onClose();
    },
  };
  backdrop.addEventListener('click', api.close);
  closeBtn.addEventListener('click', api.close);
  stack.push(api);
  return api;
}

export function closeTopSheet() {
  if (!stack.length) return false;
  stack[stack.length - 1].close();
  return true;
}

addEventListener('keydown', (e) => { if (e.key === 'Escape') closeTopSheet(); });

/* ---------- سؤال باختيارات (تأكيد الحذف وغيره) ---------- */

export function choose({ title, message, options }) {
  return new Promise((resolve) => {
    let picked = false;
    const actions = h('div', { class: 'dialog-actions' },
      options.map((o) => h('button', {
        class: `btn btn-${o.kind || 'ghost'}`, type: 'button',
        onclick: () => { picked = true; sheet.close(); resolve(o.value); },
      }, o.label)));
    const sheet = openSheet({
      title, size: 'small',
      body: h('div', null, message ? h('p', { class: 'dialog-msg' }, message) : null, actions),
      onClose: () => { if (!picked) resolve(null); },
    });
  });
}

/* ---------- إشعار قصير ---------- */

// error: إشعار خطأ (لون أحمر ويبقى أطول)
export function toast(msg, { error = false } = {}) {
  document.querySelectorAll('.toast').forEach((t) => t.remove());
  const t = h('div', { class: `toast${error ? ' toast-error' : ''}`, role: error ? 'alert' : 'status' }, icon(error ? 'warn' : 'check'), msg);
  document.body.append(t);
  t.getBoundingClientRect();
  t.classList.add('show');
  setTimeout(() => { t.classList.remove('show'); setTimeout(() => t.remove(), 300); }, error ? 5000 : 2200);
}

/* ---------- عناصر مشتركة ---------- */

// أزرار اختيار واحد (مثل: نهاري / ليلي)
export function segmented(options, value, onChange) {
  return h('div', { class: 'seg', role: 'radiogroup' },
    options.map((o) => h('button', {
      type: 'button', role: 'radio', 'aria-checked': String(o.value === value),
      class: o.value === value ? 'on' : '', onclick: () => onChange(o.value),
    }, o.icon ? icon(o.icon) : null, h('span', null, o.label))));
}

// دوائر الألوان
export function swatches(colors, value, onChange, { custom = true } = {}) {
  const wrap = h('div', { class: 'swatches', role: 'radiogroup' });
  const isPreset = colors.includes(value);
  for (const c of colors) {
    wrap.append(h('button', {
      type: 'button', role: 'radio', class: 'swatch', style: `--c:${c}`,
      'aria-checked': String(c === value), 'aria-label': c, onclick: () => onChange(c),
    }, icon('check')));
  }
  if (custom) {
    const input = h('input', { type: 'color', value: isPreset ? '#888888' : value, 'aria-label': 'لون مخصص' });
    // change وليس input: عشان ما ننقفل منتقي الألوان أثناء السحب
    input.addEventListener('change', () => onChange(input.value));
    wrap.append(h('label', {
      class: `swatch swatch-custom${!isPreset ? ' custom-on' : ''}`, style: !isPreset ? `--c:${value}` : '',
      'aria-checked': String(!isPreset), title: 'لون مخصص',
    }, input, icon(isPreset ? 'plus' : 'check')));
  }
  return wrap;
}

export const field = (label, control, hint) =>
  h('div', { class: 'field' }, h('div', { class: 'field-label' }, label), control, hint ? h('div', { class: 'field-hint' }, hint) : null);
