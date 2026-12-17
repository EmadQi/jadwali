// شاشة تصوير علبة الدواء ومراجعة النتيجة قبل تعبئة النموذج.
// ما نحفظ شي تلقائياً: المستخدم يراجع ويعدّل، ثم نعبّي نموذج الدواء.
import * as store from '../store.js';
import { h, icon, openSheet, toast, field } from '../ui.js';
import { pickImage, analyzeImage, capabilities } from './engine.js';
import { parseBarcode, parseText, matchKnown, mergeResults } from './parse.js';
import { FORMS } from '../health/meds.js';
import { isNative } from '../native.js';
import { fromIso, fmtDateLong, daysUntil, relDays } from '../time.js';

// أسماء معروفة نصحح عليها القراءة: أدويتك + قائمة الأدوية (data/drugs.json) لو موجودة
let drugList = null;
async function knownNames() {
  if (drugList === null) {
    try {
      const r = await fetch('data/drugs.json');
      drugList = r.ok ? await r.json() : [];
    } catch { drugList = []; }
  }
  return [...new Set([...store.getState().meds.map((m) => m.name), ...drugList])];
}

const EMPTY = { names: [], strengths: [], form: null, expiry: null, batch: null, gtin: null };

export function openScan({ onApply }) {
  const caps = capabilities();
  let result = { ...EMPTY };
  const pick = { name: '', dose: '', expiry: '', batch: '' };
  let shots = 0, busy = false, thumb = null, message = '';

  const applyBtn = h('button', { class: 'btn btn-primary btn-block', type: 'button', disabled: true, onclick: apply }, icon('check'), 'استخدم هذه المعلومات');
  const sheet = openSheet({
    title: 'تصوير علبة الدواء', size: 'tall', body: h('div'), footer: applyBtn,
    onClose: () => thumb && URL.revokeObjectURL(thumb),
  });

  // يستقبل ناتج المحرك ويدمجه مع الصور السابقة
  async function feed(raw) {
    const codes = raw.barcodes.map((b) => parseBarcode(b.raw)).filter(Boolean);
    const fromCode = Object.assign({}, ...codes.map((c) => Object.fromEntries(Object.entries(c).filter(([, v]) => v))));
    const text = raw.blocks.length ? parseText(raw.blocks) : { ...EMPTY };
    const matched = matchKnown(text.names, await knownNames());
    const names = [...matched.filter((m) => m.known), ...matched.filter((m) => !m.known)].map((m) => m.name);
    result = mergeResults(result, {
      ...text, names,
      gtin: fromCode.gtin || null,
      expiry: fromCode.expiry || text.expiry,
      batch: fromCode.batch || text.batch,
    });
    shots++;
    pick.name ||= result.names[0] || '';
    pick.dose ||= result.strengths[0] || '';
    if (result.expiry) pick.expiry = result.expiry;
    pick.batch ||= result.batch || '';
    const got = codes.length || text.names.length || text.strengths.length || text.expiry;
    message = got ? '' : 'تعذّرت قراءة شيء واضح من الصورة. قرّب الكاميرا، واجعل الإضاءة قوية، وصوّر الوجه الذي فيه الاسم.';
    render();
  }

  async function shoot(camera) {
    const file = await pickImage({ camera });
    if (!file) return;
    if (thumb) URL.revokeObjectURL(thumb);
    thumb = URL.createObjectURL(file);
    busy = true; message = ''; render();
    try {
      await feed(await analyzeImage(file));
    } catch (e) {
      console.error(e);
      message = e?.code === 'NOT_READY' ? 'القارئ قيد التجهيز أول مرة (يُحمَّل من خدمات قوقل). حاول بعد دقيقة.' : 'حدث خطأ في قراءة الصورة. حاول مرة أخرى.';
    }
    busy = false; render();
  }

  function apply() {
    onApply({
      name: pick.name.trim(), dose: pick.dose.trim(), form: result.form,
      expiryDate: pick.expiry || '', batch: pick.batch.trim(), gtin: result.gtin || '',
    });
    sheet.close();
  }

  function updateExpiryOnly(med) {
    store.saveMed({ ...med, expiryDate: pick.expiry, batch: pick.batch || med.batch || '' });
    sheet.close();
    toast(`تم تحديث صلاحية ${med.name}`);
  }

  function render() {
    applyBtn.disabled = !shots || busy || !pick.name.trim();
    const existing = result.gtin ? store.getState().meds.find((m) => m.gtin === result.gtin) : null;

    const nameInput = h('input', { class: 'input input-lg', type: 'text', value: pick.name, maxlength: '60', placeholder: 'اسم الدواء', dir: 'auto' });
    nameInput.addEventListener('input', () => { pick.name = nameInput.value; applyBtn.disabled = !pick.name.trim(); });
    const doseInput = h('input', { class: 'input', type: 'text', value: pick.dose, maxlength: '40', placeholder: 'مثال: 500 mg', dir: 'auto' });
    doseInput.addEventListener('input', () => { pick.dose = doseInput.value; });
    const expInput = h('input', { class: 'input', type: 'date', value: pick.expiry });
    expInput.addEventListener('change', () => { pick.expiry = expInput.value; render(); });
    const batchInput = h('input', { class: 'input', type: 'text', value: pick.batch, maxlength: '20', dir: 'ltr' });
    batchInput.addEventListener('input', () => { pick.batch = batchInput.value; });

    const chips = (list, current, onPick) => (list.length > 1 ? h('div', { class: 'cat-chips scan-chips' }, list.map((v) => h('button', {
      type: 'button', class: 'chip chip-sm', 'aria-pressed': String(v === current), onclick: () => onPick(v),
    }, v))) : null);

    const expDays = pick.expiry ? daysUntil(pick.expiry) : null;

    sheet.setBody(h('div', { class: 'form' },
      !caps.barcode && !caps.text ? h('p', { class: 'info-note' }, icon('bell'),
        isNative ? 'قراءة الصور غير متوفرة في هذه النسخة، وستُضاف في تحديث قادم. يمكنك تجربة الشاشة.'
          : 'قراءة الصور تعمل في تطبيق أندرويد. هذا المتصفح لا يدعمها، لكن يمكنك تجربة الشاشة.') : null,

      !shots ? h('ul', { class: 'scan-tips' },
        h('li', null, 'صوّر الوجه الذي فيه ', h('b', null, 'اسم الدواء'), ' بخط كبير.'),
        h('li', null, 'صوّر ', h('b', null, 'الرمز المربع'), ' على جنب العلبة لقراءة تاريخ الانتهاء ورقم التشغيلة.'),
        h('li', null, 'يمكنك التقاط أكثر من صورة، وتُجمع النتائج.')) : null,

      h('div', { class: 'scan-buttons' },
        h('button', { type: 'button', class: 'btn btn-primary', disabled: busy, onclick: () => shoot(true) }, icon('camera'), shots ? 'صورة أخرى' : 'الكاميرا'),
        h('button', { type: 'button', class: 'btn btn-ghost', disabled: busy, onclick: () => shoot(false) }, icon('image'), 'من الصور')),

      busy ? h('div', { class: 'scan-busy', role: 'status' }, h('span', { class: 'spinner' }), 'جاري قراءة الصورة…') : null,
      thumb ? h('img', { class: 'scan-thumb', src: thumb, alt: 'صورة العلبة' }) : null,
      message ? h('div', { class: 'form-error', role: 'alert' }, message) : null,

      existing && pick.expiry ? h('div', { class: 'panel scan-existing' },
        h('p', null, h('b', null, `هذا الدواء موجود لديك: ${existing.name}`), h('br'), 'هل تريد تحديث تاريخ الصلاحية فقط؟'),
        h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: () => updateExpiryOnly(existing) }, icon('check'), 'تحديث الصلاحية فقط')) : null,

      shots ? h('div', { class: 'form' },
        field('اسم الدواء', h('div', null, nameInput, chips(result.names, pick.name, (v) => { pick.name = v; render(); }))),
        field('الجرعة / التركيز', h('div', null, doseInput, chips(result.strengths, pick.dose, (v) => { pick.dose = v; render(); }))),
        result.form ? field('الشكل', h('div', { class: 'scan-value' }, icon('pill'), FORMS.find((f) => f[0] === result.form)?.[1] || '')) : null,
        h('div', { class: 'time-row' },
          h('label', { class: 'time-field' }, h('span', null, 'انتهاء الصلاحية'), expInput),
          h('label', { class: 'time-field' }, h('span', null, 'رقم التشغيلة'), batchInput)),
        expDays !== null && expDays < 0 ? h('div', { class: 'form-error' }, `⚠️ هذا الدواء منتهي الصلاحية منذ ${fmtDateLong(fromIso(pick.expiry))}.`) : null,
        expDays !== null && expDays >= 0 && expDays <= 30 ? h('p', { class: 'field-hint warn-text' }, `ينتهي ${relDays(expDays)}.`) : null,
        h('p', { class: 'info-note' }, icon('note'), 'راجع المعلومات قبل الحفظ، فالقراءة الآلية قد تخطئ. بعدها أكمل الأوقات في نموذج الدواء.'),
      ) : null,
    ));
  }

  render();
  // للتجربة: نقدر نمرر نتيجة محرك جاهزة بدون كاميرا
  sheet.panel.scanFeed = feed;
  return { feed, sheet };
}
