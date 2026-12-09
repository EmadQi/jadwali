// نقطة البداية: الحالة، التبويبات، أزرار الأيام، تبديل العروض، والرسم
import * as store from './store.js';
import { h, icon } from './ui.js';
import { applySettings, isDark, openSettings } from './settings.js';
import { openTaskForm, openTaskActions } from './form.js';
import { renderTimeline } from './views/timeline.js';
import { renderHealth, healthTab } from './health/index.js';
import { openDoseSheet } from './health/meds.js';
import { openAppointmentActions } from './health/appointments.js';
import { DAY_NAMES, DAY_SHORT, WEEK, today, nowMin, dateOf, fmtDate, endMin, iso } from './time.js';

const VIEWS = [
  { id: 'timeline', label: 'خط زمني', icon: 'timeline', render: renderTimeline },
  { id: 'cards', label: 'بطاقات', icon: 'cards' },
  { id: 'grid', label: 'أسبوعي', icon: 'grid' },
  { id: 'list', label: 'قائمة', icon: 'list' },
  { id: 'today', label: 'اليوم', icon: 'today' },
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

function openItem(item) {
  if (item.kind === 'dose') openDoseSheet(item.ref);
  else if (item.kind === 'appt') openAppointmentActions(item.ref);
  else openTaskActions(item.ref, ui.day);
}

function renderSchedule(viewId) {
  const { categories } = store.getState();
  const items = itemsForDay(ui.day);
  const isToday = ui.day === today();
  const view = VIEWS.find((v) => v.id === viewId) || VIEWS[0];

  const head = h('div', { class: 'day-head' },
    h('h2', { class: 'day-title' }, DAY_NAMES[ui.day], isToday ? h('span', { class: 'pill pill-today' }, 'اليوم') : null),
    h('div', { class: 'day-sub' }, fmtDate(dateOf(ui.day)), ' · ', countText(items.length)));

  let body;
  if (!view.render) {
    body = h('div', { class: 'empty' }, icon(view.icon, 'empty-ic'), h('p', null, `عرض «${view.label}» يجي في المرحلة القادمة.`));
  } else if (!items.length) {
    body = h('div', { class: 'empty' }, icon('calendar', 'empty-ic'),
      h('p', null, `ما فيه مهام يوم ${DAY_NAMES[ui.day]}.`),
      h('button', { type: 'button', class: 'btn btn-primary', onclick: () => openTaskForm({ day: ui.day }) }, icon('plus'), 'أضف مهمة'));
  } else {
    const catMap = new Map(categories.map((c) => [c.id, c]));
    body = view.render({ day: ui.day, items, isToday, now: nowMin(), catOf: (t) => catMap.get(t.categoryId) || null, onOpen: openItem });
  }
  $view.replaceChildren(head, body);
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

  $chrome.hidden = tab !== 'schedule';
  if (tab === 'schedule') { renderDays(); renderViewbar(settings.view); }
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
