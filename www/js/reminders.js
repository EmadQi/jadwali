// التنبيهات (تطبيق أندرويد): نحوّل الأدوية والمواعيد والقياسات إلى «قواعد» ونرسلها لمحرّك
// التنبيهات في Reminders.kt. هو اللي يحسب المواعيد وينبّه والتطبيق مقفل.
import * as store from './store.js';
import { h, icon, choose, toast } from './ui.js';
import { isNative, Reminders } from './native.js';
import { isDemo, realData } from './demo.js';
import { MEASURES, reminderTimes } from './health/measures.js';
import { medSubtitle } from './health/meds.js';
import { WEEK, fmt, fmtRange, todayIso, addDays, toMin, fromIso, fmtDateLong, daysUntil, relDays } from './time.js';

const ASKED = 'jadwali:notif-asked';
const doseId = (medId, date, time) => `med:${medId}|${date}|${time}`;
const two = (n) => String(n).padStart(2, '0');
const clock = (min) => `${two(Math.floor(min / 60))}:${two(min % 60)}`;

// القواعد من بيانات المستخدم. اللي انتهى من قبل أمس ما نرسله
export function buildRules(s) {
  const yesterday = addDays(todayIso(), -1);
  const rules = [];
  for (const m of s.meds) {
    const times = [...new Set((m.times || []).filter(Boolean))];
    if (m.past || !m.remind || !times.length || !m.days?.length) continue;
    // الموقوف: جرعاته تختفي من يوم الإيقاف نفسه
    const end = m.stopped && m.endDate ? addDays(m.endDate, -1) : m.endDate || '';
    if (end && end < yesterday) continue;
    rules.push({
      key: `med:${m.id}`, kind: 'dose', title: `وقت الجرعة: ${m.name}`, body: [medSubtitle(m), m.note].filter(Boolean).join(' · '),
      name: m.name, dose: m.dose || '', times, days: m.days, start: m.startDate || '', end,
    });
  }
  for (const a of s.appointments) {
    if (a.date < yesterday) continue;
    const body = [a.time ? fmt(a.time) : '', a.place, a.note].filter(Boolean).join(' · ');
    if (a.remindDay) rules.push({ key: `appt:${a.id}:day`, kind: 'appt', title: `بكرة: ${a.title}`, body: body || fmtDateLong(fromIso(a.date)), at: `${addDays(a.date, -1)}T20:00` });
    if (a.remindHour && a.time) {
      const min = toMin(a.time) - 60;
      rules.push({ key: `appt:${a.id}:hour`, kind: 'appt', title: `بعد ساعة: ${a.title}`, body, at: min < 0 ? `${addDays(a.date, -1)}T${clock(min + 1440)}` : `${a.date}T${clock(min)}` });
    }
  }
  // المهام اللي فيها «نبّهني»، في الجداول الظاهرة بس (لو رمضان يحل محل الباقي، ننبّه على مهامه هو)
  const on = s.schedules.filter((x) => x.visible !== false);
  const shown = (on.some((x) => x.replace) ? on.filter((x) => x.replace) : on).map((x) => x.id);
  if (!shown.length) shown.push(s.activeSchedule);
  for (const t of s.tasks) {
    if (!Number.isInteger(t.remind) || !t.start || !t.days?.length || !shown.includes(t.scheduleId)) continue;
    const min = toMin(t.start) - t.remind;
    // لو التنبيه قبل نص الليل، يصير في اليوم اللي قبله
    const days = min < 0 ? t.days.map((d) => (d + 6) % 7) : t.days;
    const when = { 0: 'الحين', 15: 'بعد ربع ساعة', 30: 'بعد نص ساعة', 60: 'بعد ساعة' }[t.remind] || `بعد ${t.remind} دقايق`;
    rules.push({
      key: `task:${t.id}`, kind: 'task', title: `${when}: ${t.title}`, body: [fmtRange(t), t.note].filter(Boolean).join(' · '),
      times: [clock((min + 1440) % 1440)], days,
    });
  }
  for (const [type, cfg] of Object.entries(s.measureReminders)) {
    const times = [...new Set(reminderTimes(cfg))].map(clock);
    if (MEASURES[type] && times.length) rules.push({ key: `measure:${type}`, kind: 'measure', title: `وقت قياس ${MEASURES[type].name}`, body: 'اضغط هنا لتسجيل القراءة', times, days: [...WEEK] });
  }
  return rules;
}

/* ---------- المزامنة ---------- */

let status = null; // { enabled, next }
let hasRules = false;
let failed = false;
let timer = null;

const changed = () => dispatchEvent(new CustomEvent('jadwali:reminders'));

async function sync() {
  clearTimeout(timer);
  timer = null;
  try {
    const s = realData();
    const rules = buildRules(s);
    const from = addDays(todayIso(), -1);
    const logged = s.medLog.filter((l) => l.date >= from).map((l) => doseId(l.medId, l.date, l.time));
    hasRules = rules.length > 0;
    status = await Reminders.sync({ rules, logged });
    failed = false;
  } catch (e) {
    console.error('تعذّرت جدولة التنبيهات', e);
    failed = true;
  }
  changed();
  if (hasRules && status && !status.enabled && !localStorage.getItem(ASKED)) setTimeout(ask, 700);
}

// الجرعات اللي انضغط عليها «أخذتها» من التنبيه. ما نمسحها من أندرويد إلا بعد ما نتأكد إنها انحفظت هنا.
// localStorage في WebView يكتب على القرص بعد ثواني، فلو انقتل التطبيق بعد الحفظ مباشرة يضيع آخر تعديل.
// عشان كذا: ما نمسح الجرعة إلا لو لقيناها في البيانات اللي انقرت من القرص وقت فتح التطبيق (durable).
// اللي نضيفها الحين تبقى معلّقة لين الفتحة الجاية. ولو شالها المستخدم بنفسه نمسحها على طول.
// وقت البيانات التجريبية تنتظر لين ترجع بيانات المستخدم
let durable = null;
const imported = new Set();
async function drain() {
  if (isDemo()) return;
  const { items } = await Reminders.getPending();
  if (!items.length) return;
  const done = [];
  for (const r of items) {
    const id = r.key.slice(4);
    const did = doseId(id, r.date, r.time);
    if (durable?.has(did)) { done.push(r.id); continue; }
    if (imported.has(did)) { if (!store.findLog(id, r.date, r.time)) done.push(r.id); continue; }
    if (!store.findLog(id, r.date, r.time)) store.logDose({ id, name: r.name, dose: r.dose }, r.date, r.time, 'taken', '', r.takenAt);
    imported.add(did);
  }
  if (!store.flush()) return;
  await sync();
  if (done.length) await Reminders.ackPending({ ids: done });
}
const refresh = () => drain().catch((e) => console.error('تعذّرت قراءة الجرعات من التنبيهات', e)).then(sync);

// نشرح قبل ما يطلع طلب أندرويد، مرة وحدة فقط
let asking = false;
async function ask() {
  if (asking || document.hidden || localStorage.getItem(ASKED)) return;
  asking = true;
  const ok = await choose({
    title: 'تبغى جدولي ينبّهك؟',
    message: 'ينبّهك وقت الجرعات والمواعيد والقياسات والمهام حتى والتطبيق مقفل. بعدها يطلع لك طلب من الجوال، اضغط «سماح».',
    options: [{ label: 'نعم، نبّهني', value: true, kind: 'primary' }, { label: 'مو الحين', value: false }],
  });
  localStorage.setItem(ASKED, '1');
  asking = false;
  if (ok) enable();
}

async function enable() {
  try { status = await Reminders.enable(); } catch (e) { console.error(e); toast('ما قدرت أفتح إعدادات التنبيهات', { error: true }); }
  changed();
}

// onOpen: لما يضغط المستخدم على التنبيه نفسه
export function setupReminders(onOpen) {
  if (!isNative) return;
  durable = new Set(realData().medLog.map((l) => doseId(l.medId, l.date, l.time)));
  Reminders.addListener('open', (r) => { if (!isDemo()) onOpen(r); });
  Reminders.addListener('pending', refresh);
  sendPrivacy();
  store.subscribe(() => { clearTimeout(timer); timer = setTimeout(sync, 400); });
  document.addEventListener('visibilitychange', () => {
    // وقت الخروج كمان: عشان لو شال المستخدم جرعة جت من التنبيه، ما ترجع الفتحة الجاية
    refresh();
  });
  refresh();
}

/* ---------- الواجهة ---------- */

// شريط في «صحتي» لو فيه تذكيرات والتنبيهات مقفلة (أو ما قدرنا نجدولها)
export function remindersBar() {
  if (!isNative || !hasRules || (!failed && status?.enabled !== false)) return null;
  return h('div', { class: 'demo-bar', id: 'reminders-bar' },
    h('span', null, failed ? 'ما قدرت أجدول التنبيهات' : 'التنبيهات مقفلة، ما راح يوصلك تذكير'),
    h('button', { type: 'button', class: 'link-btn', onclick: failed ? refresh : enable }, failed ? 'حاول مرة ثانية' : 'تشغيل'));
}

function nextText(n) {
  const d = new Date(n.due);
  const date = `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())}`;
  return `الجاي: ${n.title}، ${relDays(daysUntil(date))} ${fmt(clock(d.getHours() * 60 + d.getMinutes()))}`;
}

async function test() {
  try {
    await Reminders.test({ title: 'تنبيه تجريبي من جدولي', body: 'التنبيهات شغّالة على جوالك' });
    toast('اقفل الشاشة، يوصلك تنبيه بعد 10 ثواني');
  } catch (e) { console.error(e); toast('ما قدرت أرسل التنبيه', { error: true }); }
}

// خيارات الخصوصية تنحفظ في الإعدادات، وأندرويد ياخذ نسخة (التنبيهات والودجت تشتغل والتطبيق مقفل)
const privacy = () => ({ lockDetails: false, widgetMedName: true, ...(store.getState().settings.privacy || {}) });
function sendPrivacy() {
  const p = privacy();
  Reminders.setPrivacy({ lock: p.lockDetails, widget: p.widgetMedName }).catch((e) => console.warn('privacy', e));
}
export function setPrivacy(patch) {
  store.setSetting('privacy', { ...privacy(), ...patch });
  sendPrivacy();
}

export function privacySection() {
  if (!isNative) return null;
  const p = privacy();
  return [
    h('h3', { class: 'section-title' }, 'الخصوصية'),
    h('label', { class: 'switch-row' },
      h('span', null, 'تفاصيل التنبيه على شاشة القفل', h('small', null, p.lockDetails ? 'اسم الدواء والموعد يطلع والجوال مقفل' : 'مقفلة: يطلع «تذكير جرعة» بس، والتفاصيل بعد فتح القفل')),
      h('input', { type: 'checkbox', class: 'switch', checked: p.lockDetails, onchange: (e) => setPrivacy({ lockDetails: e.target.checked }) })),
    h('label', { class: 'switch-row' },
      h('span', null, 'اسم الدواء في الودجت', h('small', null, p.widgetMedName ? 'يطلع اسم الدواء وجرعته' : 'يطلع «جرعة» ووقتها بس')),
      h('input', { type: 'checkbox', class: 'switch', checked: p.widgetMedName, onchange: (e) => setPrivacy({ widgetMedName: e.target.checked }) })),
  ];
}

export function remindersSection() {
  if (!isNative) return null;
  const on = status?.enabled;
  return [
    h('h3', { class: 'section-title' }, 'التنبيهات'),
    h('p', { class: 'field-hint' }, failed ? 'ما قدرت أجدول التنبيهات. اقفل التطبيق وافتحه مرة ثانية.'
      : !on ? 'مقفلة. شغّلها عشان ينبهك وقت الجرعات والمواعيد والقياسات والمهام.'
        : status.next ? nextText(status.next) : 'شغّالة، وما فيه تذكيرات جاية.'),
    isDemo() ? h('p', { class: 'field-hint' }, 'البيانات التجريبية ما لها تنبيهات. تنبيهات بياناتك الأصلية مستمرة.') : null,
    h('button', { type: 'button', class: 'btn btn-ghost btn-block', onclick: on ? test : enable }, icon('bell'), on ? 'جرّب تنبيه' : 'تشغيل التنبيهات'),
    on ? h('p', { class: 'field-hint' }, 'لو تأخرت التنبيهات: من إعدادات الجوال > البطارية، خل «جدولي» بدون قيود. و«إيقاف إجباري» للتطبيق يوقفها لين تفتحه.') : null,
  ];
}
