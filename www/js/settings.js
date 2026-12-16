// الإعدادات: المظهر، اللون، الخط، المقاسات، التصنيفات
import * as store from './store.js';
import { h, icon, openSheet, choose, toast, segmented, swatches, field } from './ui.js';
import { ACCENTS, FONTS, SCALES, TABLE_SIZES, TASK_COLORS, CITIES, DESIGNS } from './constants.js';
import { prayerTimes, locationOf, detectLocation } from './prayer.js';
import { fmt } from './time.js';
import { setBars, isNative } from './native.js';
import { remindersSection, privacySection } from './reminders.js';
import { widgetSection } from './widget.js';
import { openFeedback } from './feedback.js';
import { exportBackup, importBackup } from './export/backup.js';
import { isDemo, loadDemo, clearDemo } from './demo.js';

// قسم أوقات الصلاة: تشغيل/إيقاف، والموقع (مدينة أو موقع الجهاز)، ومعاينة أوقات اليوم
function prayerSection(cfg) {
  const setP = (patch) => store.setSetting('prayer', { ...cfg, ...patch });
  const loc = locationOf(cfg);
  const times = prayerTimes(new Date(), loc);
  const select = h('select', { class: 'input', 'aria-label': 'المدينة', onchange: (e) => setP({ mode: 'city', city: e.target.value }) },
    CITIES.map((c) => h('option', { value: c.id, selected: cfg.mode !== 'gps' && cfg.city === c.id }, c.name)));

  async function useGps(btn) {
    btn.disabled = true;
    btn.lastChild.textContent = 'جاري تحديد موقعك…';
    try {
      const p = await detectLocation();
      setP({ mode: 'gps', ...p, label: 'موقعي الحالي' });
      toast('تم تحديث أوقات الصلاة حسب موقعك');
    } catch {
      btn.disabled = false;
      btn.lastChild.textContent = 'استخدم موقعي';
      toast('ما قدرت أحدد موقعك. اسمح بالوصول للموقع، أو اختر مدينتك.');
    }
  }

  return [
    h('h3', { class: 'section-title' }, 'أوقات الصلاة'),
    h('label', { class: 'switch-row' },
      h('span', null, 'إظهار الصلاة في الجدول', h('small', null, 'فواصل بين المهام بطريقة أم القرى')),
      h('input', { type: 'checkbox', class: 'switch', checked: cfg.on, onchange: (e) => setP({ on: e.target.checked }) })),
    cfg.on ? [
      field('المدينة', select, cfg.mode === 'gps' ? `الأوقات الحين حسب موقعك (${cfg.lat}, ${cfg.lng}). اختيار مدينة يلغي الموقع.` : null),
      h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: (e) => useGps(e.currentTarget) }, icon('pin'), h('span', null, cfg.mode === 'gps' ? 'تحديث موقعي' : 'استخدم موقعي')),
      h('div', { class: 'prayer-preview', 'aria-label': `أوقات اليوم في ${loc.name}` },
        times.map((t) => h('div', { class: 'pp-cell' }, h('small', null, t.name), h('b', null, fmt(t.time))))),
    ] : null,
  ];
}

const designOf = (s) => DESIGNS.find((d) => d.id === s.design) || DESIGNS[0];

// تطبيق الإعدادات على الصفحة كلها
export function applySettings(s) {
  const root = document.documentElement;
  const dark = s.theme === 'dark' || (s.theme === 'auto' && matchMedia('(prefers-color-scheme: dark)').matches);
  const design = designOf(s);
  const original = design.id === 'original';
  root.dataset.theme = dark ? 'dark' : 'light';
  root.dataset.density = s.density;
  if (original) delete root.dataset.design;
  else root.dataset.design = design.id;
  // رمل وزجاج لهم لونهم وخطهم من designs.css، فما نحط قيم على الصفحة تغطي عليها
  if (original) root.style.setProperty('--accent', s.accent);
  else root.style.removeProperty('--accent');
  const fontId = original ? s.font : s.designFont;
  const font = FONTS.find((f) => f.id === fontId) || (original ? FONTS[0] : null);
  if (font) root.style.setProperty('--font', font.family);
  else root.style.removeProperty('--font');
  root.style.setProperty('--scale', s.scale);
  root.dataset.tab = s.tab === 'health' ? 'health' : 'schedule';
  root.style.setProperty('--hzoom', (TABLE_SIZES.find((x) => x.v === s.healthSize) || TABLE_SIZES[2]).zoom);
  root.style.setProperty('--tzoom', (TABLE_SIZES.find((x) => x.v === s.tableSize) || TABLE_SIZES[1]).zoom);
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.content = design.bar[dark ? 1 : 0];
  setBars(design.bar[dark ? 1 : 0], dark);
}

export const isDark = () => document.documentElement.dataset.theme === 'dark';

function categoryEditor(cat) {
  const draft = cat ? { ...cat } : { name: '', color: TASK_COLORS[store.getState().categories.length % TASK_COLORS.length] };
  const name = h('input', { class: 'input', type: 'text', value: draft.name, maxlength: '24', placeholder: 'اسم التصنيف' });
  const err = h('div', { class: 'form-error', hidden: true });
  const saveBtn = h('button', { class: 'btn btn-primary btn-block', type: 'button' }, icon('check'), cat ? 'حفظ' : 'إضافة');
  const sheet = openSheet({ title: cat ? 'تعديل التصنيف' : 'تصنيف جديد', size: 'small', body: h('div'), footer: saveBtn });
  const render = () => sheet.setBody(h('div', { class: 'form' },
    field('الاسم', name),
    field('اللون', swatches(TASK_COLORS, draft.color, (c) => { draft.color = c; render(); })),
    err));
  saveBtn.addEventListener('click', () => {
    draft.name = name.value.trim();
    if (!draft.name) { err.hidden = false; err.textContent = 'اكتب اسم التصنيف.'; return; }
    store.saveCategory(draft);
    sheet.close();
    toast(cat ? 'تم حفظ التصنيف' : 'تمت إضافة التصنيف');
  });
  render();
}

async function removeCategory(cat) {
  const used = store.getState().tasks.filter((t) => t.categoryId === cat.id).length;
  const ok = await choose({
    title: 'حذف التصنيف',
    message: used
      ? `«${cat.name}» مستخدم في ${used} ${used === 1 ? 'مهمة' : 'مهام'}. المهام تبقى، لكن بدون تصنيف.`
      : `متأكد تبغى تحذف تصنيف «${cat.name}»؟`,
    options: [{ label: 'حذف', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
  });
  if (ok) { store.deleteCategory(cat.id); toast('تم حذف التصنيف'); }
}

// حجم الجدول وحجم صحتي، كل واحد لحاله
const sizeField = (tab, s) => {
  const key = tab === 'health' ? 'healthSize' : 'tableSize';
  return field(tab === 'health' ? 'حجم صحتي' : 'حجم الجدول',
    segmented(TABLE_SIZES.map((x) => ({ value: x.v, label: x.label })), s[key], (v) => store.setSetting(key, v)),
    tab === 'health' ? 'الأدوية والقياسات والمواعيد في تبويب «صحتي».' : 'الأيام والمهام في تبويب «الجدول»، بكل طرق العرض.');
};

// زر الحجم فوق الصفحة نفسها، عشان تشوف التغيير قدامك
export function sizeButton(tab) {
  return h('button', {
    type: 'button', class: 'icon-btn head-size', 'aria-label': tab === 'health' ? 'حجم صحتي' : 'حجم الجدول',
    onclick: () => {
      let unsub = null;
      const sheet = openSheet({ title: 'تغيير الحجم', size: 'small', body: h('div'), onClose: () => unsub() });
      const draw = () => sheet.setBody(h('div', { class: 'form' }, sizeField(tab, store.getState().settings)));
      unsub = store.subscribe(draw);
      draw();
    },
  }, icon('textsize'));
}

export function openSettings() {
  let unsub = null;
  const sheet = openSheet({ title: 'الإعدادات', size: 'tall', body: h('div'), onClose: () => { unsub(); removeEventListener('jadwali:reminders', render); } });
  unsub = store.subscribe(render);
  addEventListener('jadwali:reminders', render);

  function render() {
    if (sheet.closed) return;
    const { settings: s, categories } = store.getState();
    const set = (k) => (v) => store.setSetting(k, v);
    const top = sheet.body.scrollTop;
    const original = s.design === 'original';
    // مع رمل وزجاج المعاينة تاخذ لون التصميم نفسه
    const accent = original ? s.accent : 'var(--accent)';
    const fontKey = original ? 'font' : 'designFont';
    const fonts = FONTS.filter((f) => isNative || !f.native);
    const fontChoices = original ? fonts : [{ id: 'auto', name: 'خط التصميم', family: 'inherit' }, ...fonts];

    sheet.setBody(h('div', { class: 'form settings' },
      h('div', { class: 'preview' },
        h('div', { class: 'preview-label' }, 'معاينة'),
        h('div', { class: 'task-card', style: `--c:${accent}` },
          h('div', { class: 'task-top' }, h('h3', { class: 'task-title' }, 'اجتماع الفريق'), h('span', { class: 'pill pill-now' }, 'الآن')),
          h('div', { class: 'task-meta' }, h('span', { class: 'meta-time' }, icon('clock'), '9:30 صباحاً – 10:30 صباحاً'),
            h('span', { class: 'cat-tag', style: `--c:${accent}` }, 'عمل')),
          h('p', { class: 'task-note' }, 'مراجعة خطة الأسبوع'))),

      h('h3', { class: 'section-title' }, 'المظهر'),
      field('التصميم', segmented(DESIGNS.map((d) => ({ value: d.id, label: d.name })), s.design, set('design')),
        original ? null : 'كل تصميم له نهاري وليلي. «اللون الأساسي» يظهر مع «الأصلي».'),
      field('الوضع', segmented([
        { value: 'auto', label: 'تلقائي' },
        { value: 'light', label: 'نهاري', icon: 'sun' },
        { value: 'dark', label: 'ليلي', icon: 'moon' },
      ], s.theme, set('theme'))),
      original ? field('اللون الأساسي', swatches(ACCENTS, s.accent, set('accent'))) : null,

      h('h3', { class: 'section-title' }, 'الخط والمقاسات'),
      sizeField('schedule', s),
      sizeField('health', s),
      field('نوع الخط', h('div', { class: 'font-options', role: 'radiogroup' }, fontChoices.map((f) => h('button', {
        type: 'button', role: 'radio', class: 'font-option', 'aria-checked': String(s[fontKey] === f.id),
        style: `font-family:${f.family}`, onclick: () => set(fontKey)(f.id),
      }, h('span', { class: 'font-sample' }, 'جدولي'), h('span', { class: 'font-name' }, f.name))))),
      field('حجم الخط', segmented(SCALES.map((x) => ({ value: x.v, label: x.label })), s.scale, set('scale'))),
      field('حجم البطاقات', segmented([
        { value: 'comfy', label: 'مريح' },
        { value: 'compact', label: 'مضغوط' },
      ], s.density, set('density'))),

      prayerSection(s.prayer),

      remindersSection(),
      privacySection(),

      widgetSection(),

      h('h3', { class: 'section-title' }, 'التصنيفات'),
      h('ul', { class: 'cat-list' }, categories.map((c) => h('li', { class: 'cat-row', style: `--c:${c.color}` },
        h('span', { class: 'dot dot-lg' }), h('span', { class: 'cat-name' }, c.name),
        h('button', { type: 'button', class: 'icon-btn', 'aria-label': `تعديل ${c.name}`, onclick: () => categoryEditor(c) }, icon('edit')),
        h('button', { type: 'button', class: 'icon-btn danger', 'aria-label': `حذف ${c.name}`, onclick: () => removeCategory(c) }, icon('trash')),
      ))),
      h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: () => categoryEditor(null) }, icon('plus'), 'إضافة تصنيف'),

      h('h3', { class: 'section-title' }, 'بيانات تجريبية'),
      h('p', { class: 'field-hint' }, isDemo() ? 'تشوف الحين بيانات تجريبية. امسحها ترجع بياناتك.' : 'جدول وأدوية وقياسات لسنتين، تجرّب عليها كل الخصائص وتمسحها بعدين.'),
      isDemo()
        ? h('button', { type: 'button', class: 'btn btn-ghost btn-block danger', onclick: clearDemo }, icon('trash'), 'مسح البيانات التجريبية')
        : h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: loadDemo }, icon('layers'), 'تحميل بيانات تجريبية'),

      h('h3', { class: 'section-title' }, 'النسخ الاحتياطي'),
      h('p', { class: 'field-hint' }, 'بياناتك محفوظة في جهازك فقط. احفظ نسخة قبل ما تغيّر جوالك أو تحذف التطبيق.'),
      h('div', { class: 'foot-row' },
        h('button', { type: 'button', class: 'btn btn-ghost', onclick: exportBackup }, icon('download'), 'حفظ نسخة'),
        h('button', { type: 'button', class: 'btn btn-ghost', onclick: importBackup }, icon('undo'), 'استرجاع')),

      h('h3', { class: 'section-title' }, 'رأيك في جدولي'),
      h('p', { class: 'field-hint' }, 'اقتراح، شكوى، أو شي عجبك؟ رسالتك توصل للمبرمج مباشرة.'),
      h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: openFeedback }, icon('note'), 'راسل المبرمج'),
    ));
    sheet.body.scrollTop = top;
  }
  render();
}
