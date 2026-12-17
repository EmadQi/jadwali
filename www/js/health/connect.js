// قراءات الساعة الذكية من Health Connect (أندرويد بس، HealthPlugin.kt).
// نقرأ بس، والقراءات تنحفظ في «القياسات» بمصدر watch («من الساعة»). المعرّف ثابت (hc-…)
// فالمزامنة مرة ثانية تحدّث نفس القراءة وما تكررها.
import * as store from '../store.js';
import { h, icon, toast } from '../ui.js';
import { isNative } from '../native.js';
import { isDemo } from '../demo.js';
import { iso, fmtDate, fmt, hhmm } from '../time.js';

const plugin = isNative ? window.Capacitor?.Plugins?.Health : null;
export const healthSupported = !!plugin;
const DAY = 86_400_000;
let status = null, syncing = null;

export const watchSettings = () => ({ on: false, at: null, ...(store.getState().settings.watch || {}) });
const setWatch = (patch) => store.setSetting('watch', { ...watchSettings(), ...patch });

export async function refreshStatus() {
  if (!plugin) return null;
  try { status = await plugin.status(); } catch (e) { console.warn('Health', e); status = { available: 'none', granted: [] }; }
  return status;
}

// قراءة الساعة → قياس جدولي
function toMeasures(r) {
  const out = [];
  const add = (id, type, value, at, context) => out.push({ id, type, value, at, context, note: '', source: 'watch' });
  for (const x of r.bp || []) add(`hc-${x.id}`, 'bp', { sys: x.sys, dia: x.dia }, x.at, '');
  for (const x of r.glucose || []) add(`hc-${x.id}`, 'glucose', { v: x.v }, x.at, 'عشوائي');
  for (const x of r.weight || []) add(`hc-${x.id}`, 'weight', { v: x.v }, x.at, '');
  for (const x of r.temp || []) add(`hc-${x.id}`, 'temp', { v: x.v }, x.at, '');
  // الأكسجين والنبض: الساعة تكتب كثير، فقراءة وحدة لكل يوم
  const spo2 = {};
  for (const x of r.spo2 || []) (spo2[iso(new Date(x.at))] ||= []).push(x.v);
  for (const [day, vs] of Object.entries(spo2)) add(`hc-spo2-${day}`, 'spo2', { v: Math.round(vs.reduce((a, b) => a + b, 0) / vs.length) }, new Date(`${day}T12:00`).toISOString(), 'متوسط اليوم');
  for (const d of r.hrDays || []) {
    if (d.rest != null) add(`hc-rest-${d.day}`, 'hr', { v: Math.round(d.rest) }, new Date(`${d.day}T07:00`).toISOString(), 'وقت الراحة');
    if (d.avg != null) add(`hc-hr-${d.day}`, 'hr', { v: Math.round(d.avg) }, new Date(`${d.day}T12:00`).toISOString(), 'متوسط اليوم');
  }
  return out;
}

// يسحب الجديد من آخر مزامنة (أول مرة: آخر 30 يوم) ويحفظه. يرجّع عدد القراءات
export function syncWatch() {
  if (!plugin || !watchSettings().on || isDemo()) return Promise.resolve(0);
  syncing ||= (async () => {
    const st = await refreshStatus();
    if (st?.available !== 'ok' || !st.granted.length) return 0;
    const last = watchSettings().at;
    const since = last ? Math.max(Date.parse(last) - 2 * DAY, Date.now() - 30 * DAY) : Date.now() - 30 * DAY;
    const list = toMeasures(await plugin.read({ since }));
    if (list.length) {
      store.update((s) => {
        for (const m of list) {
          const i = s.measures.findIndex((x) => x.id === m.id);
          if (i >= 0) s.measures[i] = m; else s.measures.push(m);
        }
      });
    }
    setWatch({ at: new Date().toISOString() });
    if (!store.flush()) throw new Error('save');
    return list.length;
  })().finally(() => { syncing = null; });
  return syncing;
}

// نزامن وقت فتح التطبيق ورجوعه للواجهة (Health Connect يقرأ بس والتطبيق ظاهر)
export function setupWatch() {
  if (!plugin) return;
  const go = () => syncWatch().catch((e) => console.warn('Health sync', e));
  go();
  document.addEventListener('visibilitychange', () => { if (!document.hidden) go(); });
}

async function connect(rerender) {
  const st = await refreshStatus();
  if (st?.available !== 'ok') { await plugin.openSettings(); return; }
  const after = await plugin.request();
  status = after;
  if (!after.granted.length) { toast('لم يُسمح لجدولي بالقراءة من Health Connect'); rerender(); return; }
  setWatch({ on: true });
  try {
    const n = await syncWatch();
    toast(n ? `تم جلب ${n} قراءة من الساعة` : 'تم الربط. لا توجد قراءات حتى الآن');
  } catch { toast('تم الربط، لكن تعذّر جلب القراءات. جرّب «مزامنة الآن»'); }
  rerender();
}

// بطاقة «الساعة الذكية» في صفحة القياسات
export function watchCard(rerender) {
  if (!plugin) return h('p', { class: 'info-note' }, icon('pulse'), 'قراءات الساعة الذكية تُجلب في تطبيق أندرويد.');
  if (!status) { refreshStatus().then(rerender); }
  const w = watchSettings();
  const st = status || { available: 'ok', granted: [] };
  const linked = w.on && st.granted.length > 0;
  const btn = (label, ic, onclick, cls = 'btn btn-ghost') => h('button', { type: 'button', class: cls, onclick }, icon(ic), label);
  return h('div', { class: 'panel watch-card' },
    h('p', null, h('b', null, 'الساعة الذكية'), h('br'),
      linked ? h('small', { class: 'muted' }, `مربوطة عن طريق Health Connect${w.at ? ` · آخر مزامنة ${iso(new Date(w.at)) === iso(new Date()) ? 'اليوم' : fmtDate(new Date(w.at))} ${fmt(hhmm(new Date(w.at)))}` : ''}`)
        : h('small', { class: 'muted' }, st.available === 'ok'
          ? 'اربطها لتُجلب قراءات الضغط والسكر والوزن والحرارة والأكسجين والنبض تلقائيًا. تعمل مع سامسونج وقوقل وأي ساعة يكتب تطبيقها في Health Connect.'
          : 'تحتاج إلى تطبيق Health Connect من قوقل. اضغط لفتحه في المتجر.')),
    linked
      ? h('div', { class: 'row-btns' },
        btn('مزامنة الآن', 'history', async () => {
          try { const n = await syncWatch(); toast(n ? `تم جلب ${n} قراءة` : 'لا توجد قراءات جديدة'); } catch { toast('تعذّر جلب القراءات'); }
          rerender();
        }),
        btn('إيقاف الربط', 'x', () => { setWatch({ on: false }); plugin.openSettings(); toast('تم إيقاف الجلب. يمكنك إزالة الإذن من Health Connect'); rerender(); }))
      : btn(st.available === 'ok' ? 'اربط الساعة' : 'تثبيت Health Connect', 'pulse', () => connect(rerender), 'btn btn-primary btn-block'));
}
