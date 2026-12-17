// نقطة البداية: الحالة، التبويبات، أزرار الأيام، تبديل العروض، والرسم
import * as store from './store.js';
import { h, icon, toast, closeTopSheet } from './ui.js';
import { isNative, setupBack } from './native.js';
import { exportBackup } from './export/backup.js';
import { applySettings, isDark, openSettings, sizeButton } from './settings.js';
import { openTaskForm, openTaskActions } from './form.js';
import { renderTimeline } from './views/timeline.js';
import { renderCards } from './views/cards.js';
import { renderList } from './views/list.js';
import { renderGrid } from './views/grid.js';
import { renderToday } from './views/today.js';
import { renderHealth, healthTab } from './health/index.js';
import { openDoseSheet, quickLog, medActions } from './health/meds.js';
import { openMeasureForm } from './health/measures.js';
import { setupReminders } from './reminders.js';
import { setupWidget } from './widget.js';
import { setupWatch } from './health/connect.js';
import { transition } from './motion.js';
import { openAppointmentActions } from './health/appointments.js';
import { openSearch } from './search.js';
import { isDemo, loadDemo, clearDemo } from './demo.js';
import { openSchedules, scheduleLabeler, schedulesTitle } from './schedules.js';
import { openExport } from './export/sheet.js';
import { fmtHijri } from './prayer.js';
import { itemsForDay, isDoneOn, toggleItem, progress, prayersFor } from './schedule.js';
import { DAY_NAMES, DAY_SHORT, WEEK, today, nowMin, dateOf, fmtDate, endMin, iso, fromIso, toMin } from './time.js';

// wide: العرض يغطي الأسبوع كامل (ما نحتاج أزرار الأيام)
const VIEWS = [
  { id: 'timeline', label: 'خط زمني', icon: 'timeline', render: renderTimeline },
  { id: 'cards', label: 'بطاقات', icon: 'cards', render: renderCards },
  { id: 'grid', label: 'أسبوعي', icon: 'grid', render: renderGrid, wide: true },
  { id: 'list', label: 'قائمة', icon: 'list', render: renderList },
  { id: 'today', label: 'اليوم', icon: 'today', render: renderToday, wide: true },
];

const TABS = [
  { id: 'schedule', label: 'الجدول', icon: 'calendar' },
  { id: 'health', label: 'صحتي', icon: 'heart' },
];

// يفتح على اليوم الحالي، وإذا خلص كل شي فيه يفتح على اليوم التالي
function initialDay() {
  const d = today();
  const timed = itemsForDay(d).filter((t) => t.start);
  if (!timed.length) return d;
  return nowMin() >= Math.max(...timed.map(endMin)) ? (d + 1) % 7 : d;
}

const ui = { day: initialDay() };

const $days = document.getElementById('days');
const $viewbar = document.getElementById('viewbar');
const $view = document.getElementById('view');
const $chrome = document.getElementById('schedule-chrome');
const $tabbar = document.getElementById('tabbar');
const $fab = document.getElementById('fab');

function renderDays() {
  const t = today();
  $days.replaceChildren(...WEEK.map((d) => {
    const count = itemsForDay(d).length;
    return h('button', {
      type: 'button', class: `day-btn${d === ui.day ? ' on' : ''}${d === t ? ' is-today' : ''}`,
      'aria-pressed': String(d === ui.day), 'aria-label': `${DAY_NAMES[d]}${d === t ? '، اليوم' : ''}`,
      onclick: () => goDay(d),
    },
      h('span', { class: 'day-name' }, DAY_SHORT[d]),
      h('span', { class: 'day-num' }, dateOf(d).getDate()),
      h('span', { class: `day-dot${count ? ' has' : ''}` }));
  }));
}

// تغيير اليوم بحركة باتجاهه (الأيام بترتيب شريط الأيام)
function goDay(d) {
  if (d === ui.day) return;
  const dir = d > ui.day ? 'next' : 'prev';
  transition(() => { ui.day = d; window.scrollTo({ top: 0 }); render(); }, dir);
}

function renderViewbar(current) {
  $viewbar.replaceChildren(...VIEWS.map((v) => h('button', {
    type: 'button', class: `view-btn${v.id === current ? ' on' : ''}`, 'aria-pressed': String(v.id === current),
    onclick: () => { if (v.id !== current) transition(() => store.setSetting('view', v.id)); },
  }, icon(v.icon), h('span', null, v.label))));
}

const countText = (n) => (n === 0 ? 'لا يوجد شيء' : n === 1 ? 'عنصر واحد' : n === 2 ? 'عنصران' : n <= 10 ? `${n} عناصر` : `${n} عنصراً`);

function openItem(item, day = ui.day) {
  if (item.kind === 'dose') openDoseSheet(item.ref);
  else if (item.kind === 'appt') openAppointmentActions(item.ref);
  else openTaskActions(item.ref, day, { done: isDoneOn(day, item), onToggle: () => toggleItem(day, item) });
}

const meter = (label, p) => h('div', { class: 'meter' },
  h('div', { class: 'meter-top' }, h('span', null, label), h('b', null, p.total ? `${p.pct}%` : '—')),
  h('div', { class: 'meter-track', role: 'progressbar', 'aria-label': label, 'aria-valuenow': p.pct, 'aria-valuemin': 0, 'aria-valuemax': 100 },
    h('span', { class: 'meter-fill', style: `width:${p.pct}%` })));

function renderSchedule(viewId) {
  const { categories } = store.getState();
  const view = VIEWS.find((v) => v.id === viewId) || VIEWS[0];
  const day = view.id === 'today' ? today() : ui.day;
  const items = itemsForDay(day);
  const isToday = day === today();
  const week = progress(WEEK);
  const catMap = new Map(categories.map((c) => [c.id, c]));

  let head;
  if (view.id === 'grid') {
    head = h('div', { class: 'day-head' },
      h('h2', { class: 'day-title' }, 'الأسبوع'),
      h('div', { class: 'day-sub' }, `${fmtDate(dateOf(0))} – ${fmtDate(dateOf(6))}`),
      h('div', { class: 'meters' }, meter('إنجاز الأسبوع', week)));
  } else {
    head = h('div', { class: 'day-head' },
      h('h2', { class: 'day-title' }, view.id === 'today' ? 'اليوم' : DAY_NAMES[day],
        isToday && view.id !== 'today' ? h('span', { class: 'pill pill-today' }, 'اليوم') : null),
      h('div', { class: 'day-sub' }, view.id === 'today' ? `${DAY_NAMES[day]} ` : '', fmtDate(dateOf(day)), ' · ', fmtHijri(dateOf(day))),
      h('div', { class: 'meters' }, view.id === 'today' ? null : meter(isToday ? 'إنجاز اليوم' : `إنجاز ${DAY_NAMES[day]}`, progress([day])), meter('إنجاز الأسبوع', week)));
  }

  head.prepend(h('button', {
    type: 'button', class: 'icon-btn head-share', 'aria-label': 'تصدير ومشاركة',
    onclick: () => openExport({ day, view: view.id }),
  }, icon('share')), sizeButton('schedule'));

  const ctx = {
    day, items, isToday, now: nowMin(), prayers: prayersFor(day), today: today(),
    catOf: (t) => catMap.get(t.categoryId) || null, schedOf: scheduleLabeler(),
    onOpen: (it) => openItem(it, day), isDone: (it) => isDoneOn(day, it), onCheck: (it) => toggleItem(day, it),
    itemsFor: itemsForDay, isDoneOn, onOpenDay: (it, d) => openItem(it, d),
  };

  let body;
  if (!items.length && view.id !== 'grid') {
    body = h('div', { class: 'empty' }, icon('calendar', 'empty-ic'),
      h('p', null, `لا يوجد شيء ${isToday ? 'اليوم' : `يوم ${DAY_NAMES[day]}`}.`),
      !store.getState().tasks.length && !isDemo() ? h('button', { type: 'button', class: 'link-btn', onclick: loadDemo }, 'جرّب ببيانات تجريبية') : null,
      h('button', { type: 'button', class: 'btn btn-primary', onclick: () => openTaskForm({ day }) }, icon('plus'), 'أضف مهمة'));
  } else {
    body = view.render(ctx);
  }
  const oldScroll = $view.querySelector('.wgrid-scroll')?.scrollLeft;
  $view.replaceChildren(head, body);
  // الشبكة: أول مرة نمرر لعمود اليوم، وبعدها نحافظ على مكان التمرير
  if (view.id === 'grid') {
    const scroller = $view.querySelector('.wgrid-scroll');
    if (oldScroll !== undefined) scroller.scrollLeft = oldScroll;
    else setTimeout(() => {
      const col = $view.querySelector('.wcol.is-today');
      if (col) scroller.scrollLeft += col.getBoundingClientRect().right - scroller.getBoundingClientRect().right + 16;
    }, 0);
  }
  ui.lastView = view.id;
}

// الانتقال لنتيجة بحث
function goTo(r) {
  const s = store.getState();
  if (r.kind === 'task') {
    const t = r.ref;
    if (!store.visibleIds().includes(t.scheduleId)) store.showSchedule(t.scheduleId);
    ui.day = t.days.includes(today()) ? today() : t.days[0];
    if (s.settings.tab !== 'schedule') store.setSetting('tab', 'schedule');
    if (VIEWS.find((v) => v.id === s.settings.view)?.wide) store.setSetting('view', 'timeline');
    render();
    openItem({ kind: 'task', ref: t }, ui.day);
  } else if (r.kind === 'med') {
    store.update((x) => { x.settings.tab = 'health'; x.settings.healthTab = 'meds'; });
    medActions(r.ref);
  } else {
    openAppointmentActions(r.ref);
  }
}

function renderMain() {
  const { settings } = store.getState();
  // السحب بين الأيام: نقول للمتصفح إن السحب الأفقي لنا (وإلا يلغي اللمس ويعتبره تمرير). الشبكة لا، فيها تمرير أفقي
  $view.classList.toggle('swipe-days', settings.tab !== 'health' && settings.view !== 'grid' && settings.view !== 'today');
  if (settings.tab === 'health') {
    $view.replaceChildren(renderHealth(settings.healthTab, (v) => store.setSetting('healthTab', v)));
  } else {
    renderSchedule(settings.view);
  }
  // شريط يذكّر إن البيانات تجريبية، مع زر المسح
  if (isDemo()) $view.prepend(h('div', { class: 'demo-bar' }, h('span', null, 'بيانات تجريبية'),
    h('button', { type: 'button', class: 'link-btn', onclick: clearDemo }, 'امسحها')));
}

function render() {
  const { settings } = store.getState();
  const tab = settings.tab === 'health' ? 'health' : 'schedule';
  applySettings(settings);
  document.getElementById('btn-theme').replaceChildren(icon(isDark() ? 'sun' : 'moon'));

  $tabbar.replaceChildren(...TABS.map((t) => h('button', {
    type: 'button', class: `tab-btn${t.id === tab ? ' on' : ''}`, 'aria-pressed': String(t.id === tab),
    onclick: () => { if (t.id !== tab) transition(() => { store.setSetting('tab', t.id); window.scrollTo({ top: 0 }); }); },
  }, icon(t.icon), h('span', null, t.label))));

  const wide = VIEWS.find((v) => v.id === settings.view)?.wide;
  $chrome.hidden = tab !== 'schedule';
  $days.hidden = !!wide;
  $days.nextElementSibling.hidden = !!wide;
  if (tab === 'schedule') { renderDays(); renderViewbar(settings.view); }
  document.getElementById('btn-schedule').replaceChildren(
    h('span', { class: 'brand-mark' }), h('span', { class: 'brand-name' }, schedulesTitle()), icon('down', 'brand-down'));
  $fab.setAttribute('aria-label', tab === 'schedule' ? 'إضافة مهمة' : healthTab(settings.healthTab).addLabel);
  renderMain();
}

$fab.append(icon('plus'));
$fab.addEventListener('click', () => {
  const { settings } = store.getState();
  if (settings.tab === 'health') healthTab(settings.healthTab).add();
  else openTaskForm({ day: ui.day });
});
document.getElementById('btn-settings').append(icon('settings'));
document.getElementById('btn-search').append(icon('search'));
document.getElementById('btn-search').addEventListener('click', () => openSearch({ onPick: goTo }));
document.getElementById('btn-schedule').addEventListener('click', openSchedules);
document.getElementById('btn-settings').addEventListener('click', openSettings);
document.getElementById('btn-theme').addEventListener('click', () => store.setSetting('theme', isDark() ? 'light' : 'dark'));

store.subscribe(render);

/* ---------- السحب بين الأيام ----------
   سحب أفقي على الجدول: لليمين = اليوم اللي بعده، لليسار = اللي قبله (RTL، نفس ترتيب شريط الأيام).
   ما يشتغل في الشبكة (فيها تمرير أفقي) ولا «اليوم»، ولا والنوافذ مفتوحة، ولا من حافة الشاشة (سحب الرجوع)،
   ولا لو بدأ على شي يتمرر أفقياً. السحب العمودي يبقى تمرير عادي. */
const EDGE = 28, MIN_DX = 60;
let swipe = null;
const scrollsX = (el) => {
  for (; el && el !== $view; el = el.parentElement) {
    if (el.scrollWidth > el.clientWidth + 2 && /auto|scroll/.test(getComputedStyle(el).overflowX)) return true;
  }
  return false;
};
// السحب بأحداث المؤشر (pointer): في WebView ممكن يضيع touchend بس pointerup يوصل دايماً
const fingers = new Set();
const swipeAllowed = (e) => {
  const { settings } = store.getState();
  if (settings.tab === 'health' || settings.view === 'grid' || settings.view === 'today') return false;
  if (document.querySelector('.sheet-wrap.open, .dialog-wrap.open, dialog[open]')) return false;
  return fingers.size === 1 && e.clientX > EDGE && e.clientX < innerWidth - EDGE && !scrollsX(e.target);
};
// آخر نتيجة للسحب وأثر الأحداث (تساعد في الاختبار): start, y, slow, short, edge-day, go, off, cancel
const swipeState = (v) => { $view.dataset.swipe = v; };
const trail = [];
const mark = (c) => { trail.push(c); if (trail.length > 30) trail.shift(); $view.dataset.swipeTrail = trail.join(''); };
const isTouch = (e) => e.pointerType === 'touch' || e.pointerType === 'pen';
$view.addEventListener('pointerdown', (e) => {
  if (!isTouch(e)) return;
  if (e.isPrimary) fingers.clear(); // إصبع أول في لمسة جديدة: ننسى أي إصبع ضاع رفعه
  fingers.add(e.pointerId);
  if (fingers.size === 1) trail.length = 0;
  mark('d');
  swipe = swipeAllowed(e) ? { id: e.pointerId, x: e.clientX, y: e.clientY, t: Date.now(), axis: null } : null;
  swipeState(swipe ? 'start' : 'off');
}, { passive: true });
addEventListener('pointermove', (e) => {
  if (!swipe || e.pointerId !== swipe.id) return;
  mark('m');
  if (fingers.size > 1) { swipe = null; return swipeState('off'); }
  if (swipe.axis) return;
  const dx = e.clientX - swipe.x, dy = e.clientY - swipe.y;
  if (Math.abs(dx) > 10 || Math.abs(dy) > 10) swipe.axis = Math.abs(dx) > Math.abs(dy) * 1.5 ? 'x' : 'y';
}, { passive: true, capture: true });
addEventListener('pointerup', (e) => {
  if (!isTouch(e)) return;
  fingers.delete(e.pointerId); mark('u');
  const s = swipe;
  if (!s || e.pointerId !== s.id) return;
  swipe = null;
  if (s.axis !== 'x') return swipeState('y');
  if (Date.now() - s.t > 700) return swipeState('slow');
  const dx = e.clientX - s.x, dy = e.clientY - s.y;
  if (Math.abs(dx) < MIN_DX || Math.abs(dx) < Math.abs(dy) * 1.5) return swipeState('short');
  const d = ui.day + (dx > 0 ? 1 : -1);
  swipeState(d >= 0 && d <= 6 ? 'go' : 'edge-day');
  if (d >= 0 && d <= 6) goDay(d);
}, { passive: true, capture: true });
addEventListener('pointercancel', (e) => {
  if (!isTouch(e)) return;
  fingers.delete(e.pointerId); mark('c');
  if (swipe && e.pointerId === swipe.id) { swipeState(swipe.axis === 'y' ? 'y' : 'cancel'); swipe = null; }
}, { passive: true, capture: true });

// زر الرجوع في أندرويد: يقفل اللوحة المفتوحة، ثم يرجع للجدول، ثم يطلع من التطبيق
setupBack(() => {
  if (closeTopSheet()) return true;
  if (store.getState().settings.tab !== 'health') return false;
  store.setSetting('tab', 'schedule');
  return true;
});

// ضغط على تنبيه: نفتح الجرعة أو الموعد أو القياس أو المهمة
setupReminders((r) => {
  const [kind, id] = r.key.split(':');
  if (kind === 'med') {
    const med = store.getState().meds.find((m) => m.id === id);
    if (med) openDoseSheet({ med, date: r.date, time: r.time, log: store.findLog(id, r.date, r.time) });
  } else if (kind === 'appt') {
    const a = store.getState().appointments.find((x) => x.id === id);
    if (a) openAppointmentActions(a);
  } else if (kind === 'measure') openMeasureForm(id);
  else if (kind === 'task') {
    // نفتح يوم المهمة (اليوم اللي بدأت فيه، لو التنبيه كان قبل نص الليل)
    const task = store.getState().tasks.find((x) => x.id === id);
    if (!task) return;
    const d = fromIso(r.date).getDay();
    ui.day = toMin(task.start || '00:00') - (task.remind || 0) < 0 ? (d + 1) % 7 : d;
    if (store.getState().settings.tab === 'health') store.setSetting('tab', 'schedule');
    window.scrollTo({ top: 0 }); render();
    const item = itemsForDay(ui.day).find((x) => x.kind === 'task' && x.ref.id === id);
    if (item) openItem(item);
  }
});
addEventListener('jadwali:reminders', render);
setupWidget();
setupWatch();
// لو انقفل التطبيق بالقوة قبل ما يوصل آخر حفظ للقرص، نرجّعه من النسخة الفورية
store.restoreMirror().then((r) => r && render());

// تنبيه فشل الحفظ: شريط أحمر ثابت فوق يبقى لين يرجع الحفظ يشتغل
function showSaveError(e) {
  if (document.getElementById('save-alert')) return;
  const quota = e.detail?.quota;
  const bar = h('div', { class: 'save-alert', id: 'save-alert', role: 'alert' },
    icon('warn'),
    h('div', { class: 'save-alert-text' },
      h('b', null, 'لم يُحفظ آخر تعديل'),
      h('span', null, quota
        ? 'مساحة التخزين في جهازك ممتلئة. احفظ نسخة احتياطية الآن حتى لا تضيع بياناتك.'
        : `${isNative ? 'الجهاز رفض الحفظ' : 'المتصفح رفض الحفظ (ربما بسبب التصفح الخاص)'}. لا تغلق التطبيق قبل أن تحفظ نسخة.`)),
    h('div', { class: 'save-alert-actions' },
      h('button', { type: 'button', class: 'btn btn-ghost', onclick: () => { if (store.flush()) toast('تم الحفظ'); else toast('ما زال الحفظ متعذرًا', { error: true }); } }, 'حاول مرة أخرى'),
      h('button', { type: 'button', class: 'btn btn-ghost', onclick: exportBackup }, icon('download'), 'حفظ نسخة')));
  document.body.append(bar);
}
addEventListener('jadwali:save-error', showSaveError);
addEventListener('jadwali:save-ok', () => document.getElementById('save-alert')?.remove());

matchMedia('(prefers-color-scheme: dark)').addEventListener('change', render);
// تحديث «الآن» و«التالي» والجرعات المتأخرة كل دقيقة
setInterval(renderMain, 60_000);
document.addEventListener('visibilitychange', () => { if (!document.hidden) render(); });

render();
// عند الفتح: ننزل للعنصر الحالي لو موجود
document.fonts.ready.then(() => setTimeout(() =>
  document.querySelector('.tl-row.now, .tl-row.next')?.scrollIntoView({ block: 'center', behavior: 'smooth' }), 150));
