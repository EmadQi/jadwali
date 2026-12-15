// النسخ الاحتياطي: كل البيانات في ملف JSON، والاسترجاع منه
import * as store from '../store.js';
import { choose, toast } from '../ui.js';
import { todayIso } from '../time.js';
import { shareFile } from './share.js';
import { isNative } from '../native.js';

export async function exportBackup() {
  const data = { app: 'jadwali', exportedAt: new Date().toISOString(), ...store.getState() };
  const blob = new Blob([JSON.stringify(data, null, 1)], { type: 'application/json' });
  let r;
  try { r = await shareFile(blob, `jadwali-backup-${todayIso()}.json`, 'نسخة احتياطية من جدولي'); }
  catch (e) { console.error(e); toast('ما قدرت أحفظ النسخة الاحتياطية', { error: true }); return; }
  if (r !== 'cancelled') toast(r === 'shared' ? 'تمت مشاركة النسخة' : 'تم حفظ النسخة في التنزيلات');
}

// في أندرويد نعرض كل الملفات: بعض التطبيقات (واتساب مثلاً) تغيّر نوع ملف JSON فيطلع باهت. المحتوى يتفحّص بعدها
const pickJson = () => new Promise((ok) => {
  const input = Object.assign(document.createElement('input'), { type: 'file', accept: isNative ? '*/*' : 'application/json,.json' });
  input.addEventListener('change', () => ok(input.files[0] || null));
  input.click();
});

const count = (d) => `${d.tasks?.length || 0} مهام، ${d.meds?.length || 0} أدوية، ${d.appointments?.length || 0} مواعيد، ${d.measures?.length || 0} قراءات`;

export async function importBackup() {
  const file = await pickJson();
  if (!file) return;
  let data;
  try {
    data = JSON.parse(await file.text());
    if (!data || typeof data !== 'object' || !Array.isArray(data.tasks)) throw new Error('bad');
  } catch {
    toast('الملف هذا مو نسخة احتياطية من جدولي');
    return;
  }
  const ok = await choose({
    title: 'استرجاع النسخة',
    message: `النسخة فيها: ${count(data)}.\nبتستبدل كل بياناتك الحالية (${count(store.getState())}).`,
    options: [{ label: 'استرجاع', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
  });
  if (!ok) return;
  // نحتفظ بالبيانات الحالية احتياطاً قبل الاستبدال
  try { localStorage.setItem('jadwali:before-import', JSON.stringify(store.getState())); }
  catch { toast('ما قدرت أحفظ نسخة من بياناتك الحالية قبل الاسترجاع، فوقفت. ما تغيّر شي.', { error: true }); return; }
  store.replaceAll(data);
  toast('تم استرجاع النسخة');
}
