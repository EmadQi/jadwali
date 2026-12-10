// نقطة البداية: الحالة، التبويبات، أزرار الأيام، تبديل العروض، والرسم
import * as store from './store.js';
import { h, icon } from './ui.js';
import { applySettings, isDark, openSettings } from './settings.js';
import { openTaskForm, openTaskActions } from './form.js';
import { renderTimeline } from './views/timeline.js';
import { renderCards } from './views/cards.js';
import { renderList } from './views/list.js';
import { renderGrid } from './views/grid.js';
import { renderToday } from './views/today.js';
import { renderHealth, healthTab } from './health/index.js';
import { openDoseSheet, quickLog, medActions } from './health/meds.js';
import { openAppointmentActions } from './health/appointments.js';
import { openSearch } from './search.js';
import { openSchedules } from './schedules.js';
import { prayerTimes, locationOf, fmtHijri } from './prayer.js';
import { DAY_NAMES, DAY_SHORT, WEEK, today, nowMin, dateOf, fmtDate, endMin, iso, fromIso } from './time.js';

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

// كل اللي يظهر في يوم معيّن: المهام + جرعات الأدوية + المواعيد في تاريخه هذا الأسبوع
function itemsForDay(day) {
  const date = dateOf(day);
  return [
    ...store.tasksForDay(day).map((t) => ({ kind: 'task', key: `t:${t.id}`, start: t.start, end: t.end, color: t.color, ref: t })),
    ...store.dosesForDate(date).map((d) => ({ kind: 'dose', key: `d:${d.med.id}@${d.time}`, start: d.time, end: null, color: d.med.color, ref: d })),
    ...store.appointmentsOn(iso(date)).map((a) => ({ kind: 'appt', key: `a:${a.id}`, start: a.time, end: null, color: a.color, ref: a })),
  ];
}

// «تم»: المهمة لها علامة في تاريخها، والجرعة تُعتبر منجزة إذا انسجلت «أخذتها»
function isDoneOn(day, item) {
  if (item.kind === 'task') return store.isDone(iso(dateOf(day)), item.ref.id);
  if (item.kind === 'dose') return item.ref.log?.status === 'taken';
  return false;
}

function toggleItem(day, item) {
  if (item.kind === 'task') store.toggleDone(iso(dateOf(day)), item.ref.id);
  else if (item.kind === 'dose') quickLog(item.ref, item.ref.log?.status === 'taken' ? null : 'taken');
}

// نسبة الإنجاز: المهام والجرعات (المواعيد ما لها علامة)
function progress(days) {
  let total = 0, done = 0;
  for (const d of days) {
    for (const it of itemsForDay(d)) {
      if (it.kind === 'appt') continue;
      total++;
      if (isDoneOn(d, it)) done++;
    }
  }
  return { total, done, pct: total ? Math.round((done / total) * 100) : 0 };
}

function prayersFor(day) {
  const cfg = store.getState().settings.prayer;
  return cfg?.on ? prayerTimes(dateOf(day), locationOf(cfg)) : [];
}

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
      onclick: () => { ui.day = d; window.scrollTo({ top: 0 }); render(); },
    },
      h('span', { class: 'day-name' }, DAY_SHORT[d]),
      h('span', { class: 'day-num' }, dateOf(d).getDate()),
      h('span', { class: `day-dot${count ? ' has' : ''}` }));
  }));
}

function renderViewbar(current) {
  $viewbar.replaceChildren(...VIEWS.map((v) => h('button', {
    type: 'button', class: `view-btn${v.id === current ? ' on' : ''}`, 'aria-pressed': String(v.id === current),
    onclick: () => store.setSetting('view', v.id),
  }, icon(v.icon), h('span', null, v.label))));
}

const countText = (n) => (n === 0 ? 'لا يوجد شي' : n === 1 ? 'عنصر واحد' : n === 2 ? 'عنصران' : n <= 10 ? `${n} عناصر` : `${n} عنصراً`);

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

  const ctx = {
    day, items, isToday, now: nowMin(), prayers: prayersFor(day), today: today(),
    catOf: (t) => catMap.get(t.categoryId) || null,
    onOpen: (it) => openItem(it, day), isDone: (it) => isDoneOn(day, it), onCheck: (it) => toggleItem(day, it),
    itemsFor: itemsForDay, isDoneOn, onOpenDay: (it, d) => openItem(it, d),
  };

  let body;
  if (!items.length && view.id !== 'grid') {
    body = h('div', { class: 'empty' }, icon('calendar', 'empty-ic'),
      h('p', null, `ما فيه شي ${isToday ? 'اليوم' : `يوم ${DAY_NAMES[day]}`}.`),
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
    if (t.scheduleId !== s.activeSchedule) store.setActiveSchedule(t.scheduleId);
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
  if (settings.tab === 'health') {
    $view.replaceChildren(renderHealth(settings.healthTab, (v) => store.setSetting('healthTab', v)));
  } else {
    renderSchedule(settings.view);
  }
}

function render() {
  const { settings } = store.getState();
  const tab = settings.tab === 'health' ? 'health' : 'schedule';
  applySettings(settings);
  document.getElementById('btn-theme').replaceChildren(icon(isDark() ? 'sun' : 'moon'));

  $tabbar.replaceChildren(...TABS.map((t) => h('button', {
    type: 'button', class: `tab-btn${t.id === tab ? ' on' : ''}`, 'aria-pressed': String(t.id === tab),
    onclick: () => { if (t.id !== tab) { store.setSetting('tab', t.id); window.scrollTo({ top: 0 }); } },
  }, icon(t.icon), h('span', null, t.label))));

  const wide = VIEWS.find((v) => v.id === settings.view)?.wide;
  $chrome.hidden = tab !== 'schedule';
  $days.hidden = !!wide;
  $days.nextElementSibling.hidden = !!wide;
  if (tab === 'schedule') { renderDays(); renderViewbar(settings.view); }
  const sched = store.activeSchedule();
  const many = store.getState().schedules.length > 1;
  document.getElementById('btn-schedule').replaceChildren(
    h('span', { class: 'brand-mark' }), h('span', { class: 'brand-name' }, many ? sched.name : 'جدولي'), icon('down', 'brand-down'));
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
matchMedia('(prefers-color-scheme: dark)').addEventListener('change', render);
// تحديث «الآن» و«التالي» والجرعات المتأخرة كل دقيقة
setInterval(renderMain, 60_000);
document.addEventListener('visibilitychange', () => { if (!document.hidden) render(); });

render();
// عند الفتح: ننزل للعنصر الحالي لو موجود
document.fonts.ready.then(() => setTimeout(() =>
  document.querySelector('.tl-row.now, .tl-row.next')?.scrollIntoView({ block: 'center', behavior: 'smooth' }), 150));
