// القائمة المختصرة: سطر واحد لكل عنصر، مناسبة للأيام المزدحمة
import { h, icon } from '../ui.js';
import { parts, toMin } from '../time.js';
import { checkButton, statusMap, withPrayers } from './timeline.js';
import { medSubtitle } from '../health/meds.js';

function info(it, catOf, schedOf) {
  if (it.kind === 'dose') return { title: it.ref.med.name, sub: medSubtitle(it.ref.med), ic: 'pill' };
  if (it.kind === 'appt') return { title: it.ref.title, sub: it.ref.place || 'موعد', ic: 'calendar' };
  return { title: it.ref.title, sub: [catOf(it.ref)?.name, schedOf?.(it.ref)].filter(Boolean).join(' · '), ic: null };
}

export function renderList(ctx) {
  const { items, isToday, now, prayers, catOf, onOpen } = ctx;
  const status = statusMap(items.filter((i) => !ctx.isDone(i)), isToday, now);

  return h('ul', { class: 'clist' }, withPrayers(items, prayers).map((it) => {
    const p = parts(it.start);
    const time = h('span', { class: 'clist-time' }, p ? [h('b', null, p.time), h('small', null, p.period)] : h('small', null, 'خلال اليوم'));
    if (it.kind === 'prayer') {
      const past = isToday && now >= toMin(it.start);
      return h('li', { class: `clist-prayer${past ? ' past' : ''}` }, time, h('span', { class: 'clist-pname' }, icon('mosque'), it.ref.name));
    }
    const done = ctx.isDone(it);
    const st = done ? '' : status.get(it.key) || '';
    const { title, sub, ic } = info(it, catOf, ctx.schedOf);
    return h('li', { class: `clist-row ${st}${done ? ' done' : ''}`, style: `--c:${it.color}` },
      h('button', { type: 'button', class: 'clist-main', onclick: () => onOpen(it) },
        time, h('span', { class: 'clist-bar' }),
        h('span', { class: 'clist-text' },
          h('span', { class: 'clist-title' }, ic ? icon(ic) : null, title),
          sub ? h('span', { class: 'clist-sub' }, sub) : null),
        st === 'now' ? h('span', { class: 'pill pill-now' }, 'الآن') : null),
      checkButton(it, ctx));
  }));
}
