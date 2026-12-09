// الإعدادات: المظهر، اللون، الخط، المقاسات، التصنيفات
import * as store from './store.js';
import { h, icon, openSheet, choose, toast, segmented, swatches, field } from './ui.js';
import { ACCENTS, FONTS, SCALES, TASK_COLORS } from './constants.js';

// تطبيق الإعدادات على الصفحة كلها
export function applySettings(s) {
  const root = document.documentElement;
  const dark = s.theme === 'dark' || (s.theme === 'auto' && matchMedia('(prefers-color-scheme: dark)').matches);
  root.dataset.theme = dark ? 'dark' : 'light';
  root.dataset.density = s.density;
  root.style.setProperty('--accent', s.accent);
  root.style.setProperty('--scale', s.scale);
  root.style.setProperty('--font', (FONTS.find((f) => f.id === s.font) || FONTS[0]).family);
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.content = dark ? '#121418' : '#F6F5F1';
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

export function openSettings() {
  let unsub = null;
  const sheet = openSheet({ title: 'الإعدادات', size: 'tall', body: h('div'), onClose: () => unsub && unsub() });
  unsub = store.subscribe(render);

  function render() {
    if (sheet.closed) return;
    const { settings: s, categories } = store.getState();
    const set = (k) => (v) => store.setSetting(k, v);
    const top = sheet.body.scrollTop;

    sheet.setBody(h('div', { class: 'form settings' },
      h('div', { class: 'preview' },
        h('div', { class: 'preview-label' }, 'معاينة'),
        h('div', { class: 'task-card', style: `--c:${s.accent}` },
          h('div', { class: 'task-top' }, h('h3', { class: 'task-title' }, 'اجتماع الفريق'), h('span', { class: 'pill pill-now' }, 'الآن')),
          h('div', { class: 'task-meta' }, h('span', { class: 'meta-time' }, icon('clock'), '9:30 صباحاً – 10:30 صباحاً'),
            h('span', { class: 'cat-tag', style: `--c:${s.accent}` }, 'عمل')),
          h('p', { class: 'task-note' }, 'مراجعة خطة الأسبوع'))),

      h('h3', { class: 'section-title' }, 'المظهر'),
      field('الوضع', segmented([
        { value: 'auto', label: 'تلقائي' },
        { value: 'light', label: 'نهاري', icon: 'sun' },
        { value: 'dark', label: 'ليلي', icon: 'moon' },
      ], s.theme, set('theme'))),
      field('اللون الأساسي', swatches(ACCENTS, s.accent, set('accent'))),

      h('h3', { class: 'section-title' }, 'الخط والمقاسات'),
      field('نوع الخط', h('div', { class: 'font-options', role: 'radiogroup' }, FONTS.map((f) => h('button', {
        type: 'button', role: 'radio', class: 'font-option', 'aria-checked': String(s.font === f.id),
        style: `font-family:${f.family}`, onclick: () => set('font')(f.id),
      }, h('span', { class: 'font-sample' }, 'جدولي'), h('span', { class: 'font-name' }, f.name))))),
      field('حجم الخط', segmented(SCALES.map((x) => ({ value: x.v, label: x.label })), s.scale, set('scale'))),
      field('حجم البطاقات', segmented([
        { value: 'comfy', label: 'مريح' },
        { value: 'compact', label: 'مضغوط' },
      ], s.density, set('density'))),

      h('h3', { class: 'section-title' }, 'التصنيفات'),
      h('ul', { class: 'cat-list' }, categories.map((c) => h('li', { class: 'cat-row', style: `--c:${c.color}` },
        h('span', { class: 'dot dot-lg' }), h('span', { class: 'cat-name' }, c.name),
        h('button', { type: 'button', class: 'icon-btn', 'aria-label': `تعديل ${c.name}`, onclick: () => categoryEditor(c) }, icon('edit')),
        h('button', { type: 'button', class: 'icon-btn danger', 'aria-label': `حذف ${c.name}`, onclick: () => removeCategory(c) }, icon('trash')),
      ))),
      h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: () => categoryEditor(null) }, icon('plus'), 'إضافة تصنيف'),
    ));
    sheet.body.scrollTop = top;
  }
  render();
}
