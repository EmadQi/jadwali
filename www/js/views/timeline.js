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

export function taskCard(t, { cat, sched, status, onOpen, cls = '' }) {
  return h('button', { type: 'button', class: `task-card ${cls} ${status || ''}`, style: `--c:${t.color}`, onclick: onOpen },
    h('div', { class: 'task-top' }, h('h3', { class: 'task-title' }, t.title), statusPill(status)),
    h('div', { class: 'task-meta' }, timeRange(t), cat ? h('span', { class: 'cat-tag', style: `--c:${cat.color}` }, cat.name) : null,
      sched ? h('span', { class: 'sched-tag' }, icon('layers'), sched) : null),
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

// زر «تم» بجانب البطاقة: للمهام والجرعات فقط
export function checkButton(item, { isDone, onCheck }) {
  if (item.kind === 'appt') return null;
  const done = isDone(item);
  // الوقت في الاسم عشان القارئ الصوتي يفرّق بين المتكرر في نفس اليوم (جرعة الصبح والمسا)
  const name = (item.kind === 'dose' ? item.ref.med.name : item.ref.title) + (item.start ? ` ${fmt(item.start)}` : '');
  return h('button', {
    type: 'button', class: `check-btn${done ? ' on' : ''}`, style: `--c:${item.color}`,
    'aria-pressed': String(done), 'aria-label': done ? `إلغاء إنجاز ${name}` : `تم: ${name}`,
    onclick: (e) => { e.stopPropagation(); onCheck(item); },
  }, icon('check'));
}

export function cardFor(item, ctx) {
  const { status, catOf, onOpen } = ctx;
  const open = () => onOpen(item);
  const done = ctx.isDone?.(item);
  let card;
  if (item.kind === 'dose') card = doseCard(item.ref, { status, onOpen: open });
  else if (item.kind === 'appt') card = apptCard(item.ref, { status, onOpen: open });
  else card = taskCard(item.ref, { cat: catOf(item.ref), sched: ctx.schedOf?.(item.ref), status: done ? '' : status, onOpen: open, cls: done ? 'is-done' : '' });
  if (!ctx.onCheck) return card;
  return h('div', { class: `card-wrap${done ? ' done' : ''}` }, card, checkButton(item, ctx));
}

// صف فاصل لوقت الصلاة
export const prayerItems = (prayers) => (prayers || []).map((p) => ({ kind: 'prayer', key: `p:${p.id}`, start: p.time, end: null, ref: p }));

// يدمج العناصر مع الصلوات ويرتبها بالوقت (الصلاة قبل العنصر اللي بنفس الوقت)
export function withPrayers(items, prayers) {
  return sortTasks([...prayerItems(prayers), ...items]);
}

export function renderTimeline(ctx) {
  const { items, isToday, now, prayers } = ctx;
  const status = statusMap(items.filter((i) => !ctx.isDone(i)), isToday, now);
  const list = h('ol', { class: 'tl' });

  for (const it of withPrayers(items, prayers)) {
    const p = parts(it.start);
    if (it.kind === 'prayer') {
      const past = isToday && now >= toMin(it.start);
      list.append(h('li', { class: `tl-row tl-prayer${past ? ' past' : ''}` },
        h('div', { class: 'tl-time' }, h('span', { class: 'tl-clock' }, p.time), h('span', { class: 'tl-period' }, p.period)),
        h('div', { class: 'tl-rail' }, h('span', { class: 'tl-mark' })),
        h('div', { class: 'tl-cell' }, h('div', { class: 'prayer-line' }, icon('mosque'), it.ref.name))));
      continue;
    }
    const st = status.get(it.key);
    list.append(h('li', { class: `tl-row ${st || ''} kind-${it.kind}` },
      h('div', { class: 'tl-time' }, p
        ? [h('span', { class: 'tl-clock' }, p.time), h('span', { class: 'tl-period' }, p.period)]
        : h('span', { class: 'tl-anytime' }, 'خلال اليوم')),
      h('div', { class: 'tl-rail' }, h('span', { class: 'tl-dot', style: `--c:${it.color}` })),
      h('div', { class: 'tl-cell' }, cardFor(it, { ...ctx, status: st })),
    ));
  }
  return list;
}
