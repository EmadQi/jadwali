// النسخ الاحتياطي: كل البيانات في ملف JSON، والاسترجاع منه
import * as store from '../store.js';
import { choose, toast, openSheet, h } from '../ui.js';
import { todayIso } from '../time.js';
import { shareFile } from './share.js';
import { isNative } from '../native.js';

/* ---------- التشفير بكلمة سر (اختياري) ----------
   AES-GCM بمفتاح من كلمة السر (PBKDF2-SHA256). كلمة السر ما تنحفظ في أي مكان */
const ITER = 250000;
// على دفعات: String.fromCharCode(...كل البايتات) يطيّح مع البيانات الكبيرة (Maximum call stack)
function b64(buf) {
  const a = new Uint8Array(buf);
  let s = '';
  for (let i = 0; i < a.length; i += 0x8000) s += String.fromCharCode.apply(null, a.subarray(i, i + 0x8000));
  return btoa(s);
}
const unb64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
async function keyFrom(pass, salt, iter) {
  const base = await crypto.subtle.importKey('raw', new TextEncoder().encode(pass), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey({ name: 'PBKDF2', salt, iterations: iter, hash: 'SHA-256' }, base,
    { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
}
export async function encrypt(text, pass) {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await keyFrom(pass, salt, ITER);
  const data = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, new TextEncoder().encode(text));
  return { app: 'jadwali', enc: 'aes-gcm', kdf: { name: 'pbkdf2-sha256', salt: b64(salt), iter: ITER }, iv: b64(iv), data: b64(data) };
}
// ترجع النص، أو null لو كلمة السر غلط
export async function decrypt(box, pass) {
  try {
    const key = await keyFrom(pass, unb64(box.kdf.salt), box.kdf.iter || ITER);
    const out = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: unb64(box.iv) }, key, unb64(box.data));
    return new TextDecoder().decode(out);
  } catch { return null; }
}

// نافذة كلمة السر: ترجع النص أو null لو ألغى
function askPassword({ title, message, confirm = false }) {
  return new Promise((resolve) => {
    let done = false;
    const inp = (ph) => h('input', { type: 'password', class: 'input', placeholder: ph, autocomplete: 'new-password', dir: 'auto' });
    const p1 = inp('كلمة السر');
    const p2 = confirm ? inp('أعد كتابة كلمة السر') : null;
    const err = h('p', { class: 'dialog-msg', style: 'color:var(--danger,#c0392b);min-height:1.2em' });
    const ok = () => {
      const v = p1.value;
      if (v.length < 4) { err.textContent = 'يجب أن تكون كلمة السر 4 خانات أو أكثر'; return; }
      if (p2 && p2.value !== v) { err.textContent = 'كلمتا السر غير متطابقتين'; return; }
      done = true; sheet.close(); resolve(v);
    };
    const sheet = openSheet({
      title, size: 'small',
      body: h('div', { class: 'pass-form' }, h('p', { class: 'dialog-msg' }, message), p1, p2, err,
        h('div', { class: 'dialog-actions' },
          h('button', { type: 'button', class: 'btn btn-primary', onclick: ok }, 'موافق'),
          h('button', { type: 'button', class: 'btn btn-ghost', onclick: () => sheet.close() }, 'إلغاء'))),
      onClose: () => { if (!done) resolve(null); },
    });
    setTimeout(() => p1.focus(), 50);
  });
}

export async function exportBackup() {
  const data = { app: 'jadwali', exportedAt: new Date().toISOString(), ...store.getState() };
  const mode = await choose({
    title: 'حفظ نسخة',
    message: 'هل تريد قفل الملف بكلمة سر؟ إذا قُفل فلن يستطيع أحد قراءة بياناتك الصحية من الملف بدونها.\nإذا نسيت كلمة السر فلا يمكن استرجاع الملف.',
    options: [{ label: 'بكلمة سر', value: 'pass', kind: 'primary' }, { label: 'بدون كلمة سر', value: 'plain' }],
  });
  if (!mode) return;
  let text = JSON.stringify(data, null, 1);
  if (mode === 'pass') {
    const pass = await askPassword({ title: 'كلمة سر النسخة', message: 'اكتب كلمة سر واحفظها لديك. ستحتاجها عند الاسترجاع.', confirm: true });
    if (!pass) return;
    try { text = JSON.stringify(await encrypt(text, pass)); }
    catch (e) { console.error(e); toast('تعذّر قفل الملف بكلمة السر', { error: true }); return; }
  }
  const blob = new Blob([text], { type: 'application/json' });
  let r;
  try { r = await shareFile(blob, `jadwali-backup-${todayIso()}.json`, 'نسخة احتياطية من جدولي'); }
  catch (e) { console.error(e); toast('تعذّر حفظ النسخة الاحتياطية', { error: true }); return; }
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
  try { data = JSON.parse(await file.text()); } catch { data = null; }
  if (data && data.enc === 'aes-gcm') {
    let text = null;
    while (text === null) {
      const pass = await askPassword({ title: 'الملف مقفل', message: 'هذه النسخة مقفلة بكلمة سر. اكتبها لفتحها.' });
      if (!pass) return;
      text = await decrypt(data, pass);
      if (text === null) toast('كلمة السر غير صحيحة', { error: true });
    }
    try { data = JSON.parse(text); } catch { data = null; }
  }
  try {
    if (!data || typeof data !== 'object' || !Array.isArray(data.tasks)) throw new Error('bad');
  } catch {
    toast('هذا الملف ليس نسخة احتياطية من جدولي');
    return;
  }
  const ok = await choose({
    title: 'استرجاع النسخة',
    message: `النسخة فيها: ${count(data)}.\nستحل محل كل بياناتك الحالية (${count(store.getState())}).`,
    options: [{ label: 'استرجاع', value: true, kind: 'danger' }, { label: 'إلغاء', value: false }],
  });
  if (!ok) return;
  // نحتفظ بالبيانات الحالية احتياطاً قبل الاستبدال
  try { localStorage.setItem('jadwali:before-import', JSON.stringify(store.getState())); }
  catch { toast('تعذّر حفظ نسخة من بياناتك الحالية قبل الاسترجاع، فتوقّف الاسترجاع. لم يتغيّر شيء.', { error: true }); return; }
  store.replaceAll(data);
  toast('تم استرجاع النسخة');
}
