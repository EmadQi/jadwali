// عرض الخط الزمني: الوقت على جنب، خط عمودي بدوائر، وبطاقة لكل عنصر
// العناصر ثلاثة أنواع: مهمة (task)، جرعة دواء (dose)، موعد (appt)
import { h, icon } from '../ui.js';
import { parts, fmt, hhmm, toMin, endMin, sortTasks } from '../time.js';
import { medSubtitle } from '../health/meds.js';

// حالة كل عنصر بالنسبة للوقت الحالي (لليوم الحالي فقط)
export function statusMap(items, isToday, now) {
  const map = new Map();
  if (!isToday) return map;
  let nextFound = false;
  for (const t of sortTasks(items)) {
    if (!t.start) continue;
    const s = toMin(t.start), e = endMin(t);
    if (now >= e) map.set(t.key, 'past');
    else if (now >= s) map.set(t.key, 'now');
    else if (!nextFound) { map.set(t.key, 'next'); nextFound = true; }
  }
  return map;
}

// كل وقت كتلة واحدة ما تنكسر، والسطر ينكسر عند الشرطة فقط
export function timeRange(t, extra) {
  const segs = !t.start ? [h('span', { class: 'nb' }, 'خلال اليوم')]
    : [h('span', { class: 'nb' }, fmt(t.start)), t.end ? [' – ', h('span', { class: 'nb' }, fmt(t.end))] : null];
  return h('span', { class: 'meta-time' }, icon('clock'), h('span', { class: 'meta-range' }, segs, extra ? ` · ${extra}` : null));
}

const statusPill = (status) => (status === 'now' ? h('span', { class: 'pill pill-now' }, 'الآن')
  : status === 'next' ? h('span', { class: 'pill' }, 'التالي') : null);

export function taskCard(t, { cat, status, onOpen, cls = '' }) {
  return h('button', { type: 'button', class: `task-card ${cls} ${status || ''}`, style: `--c:${t.color}`, onclick: onOpen },
    h('div', { class: 'task-top' }, h('h3', { class: 'task-title' }, t.title), statusPill(status)),
    h('div', { class: 'task-meta' }, timeRange(t), cat ? h('span', { class: 'cat-tag', style: `--c:${cat.color}` }, cat.name) : null),
    t.note ? h('p', { class: 'task-note' }, t.note) : null,
  );
}

function doseCard(dose, { status, onOpen }) {
  const { med, log } = dose;
  const st = log ? '' : status;
  return h('button', { type: 'button', class: `task-card kind-dose ${st || ''}${log ? ` is-${log.status}` : ''}`, style: `--c:${med.color}`, onclick: onOpen },
    h('div', { class: 'task-top' },
      h('h3', { class: 'task-title' }, h('span', { class: 'kind-ic' }, icon('pill')), med.name),
      log ? h('span', { class: `pill log-pill ${log.status}` }, log.status === 'taken' ? `✓ ${parts(hhmm(new Date(log.at))).time}` : 'تخطيت') : statusPill(st)),
    h('div', { class: 'task-meta' }, timeRange({ start: dose.time }, medSubtitle(med))),
  );
}

function apptCard(a, { status, onOpen }) {
  return h('button', { type: 'button', class: `task-card kind-appt ${status || ''}`, style: `--c:${a.color}`, onclick: onOpen },
    h('div', { class: 'task-top' },
      h('h3', { class: 'task-title' }, h('span', { class: 'kind-ic' }, icon('calendar')), a.title),
      statusPill(status) || h('span', { class: 'pill' }, 'موعد')),
    h('div', { class: 'task-meta' }, timeRange({ start: a.time }), a.place ? h('span', { class: 'meta-time' }, icon('pin'), a.place) : null),
    a.note ? h('p', { class: 'task-note' }, a.note) : null,
  );
}

export function cardFor(item, { status, catOf, onOpen }) {
  const open = () => onOpen(item);
  if (item.kind === 'dose') return doseCard(item.ref, { status, onOpen: open });
  if (item.kind === 'appt') return apptCard(item.ref, { status, onOpen: open });
  return taskCard(item.ref, { cat: catOf(item.ref), status, onOpen: open });
}

export function renderTimeline({ items, catOf, isToday, now, onOpen }) {
  const status = statusMap(items, isToday, now);
  const list = h('ol', { class: 'tl' });

  for (const it of sortTasks(items)) {
    const st = status.get(it.key);
    const p = parts(it.start);
    list.append(h('li', { class: `tl-row ${st || ''} kind-${it.kind}` },
      h('div', { class: 'tl-time' }, p
        ? [h('span', { class: 'tl-clock' }, p.time), h('span', { class: 'tl-period' }, p.period)]
        : h('span', { class: 'tl-anytime' }, 'خلال اليوم')),
      h('div', { class: 'tl-rail' }, h('span', { class: 'tl-dot', style: `--c:${it.color}` })),
      h('div', { class: 'tl-cell' }, cardFor(it, { status: st, catOf, onOpen })),
    ));
  }
  return list;
}
