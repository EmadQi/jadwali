// الشبكة الأسبوعية: عمود لكل يوم، تتمرر أفقياً على الجوال
import { h } from '../ui.js';
import { DAY_NAMES, WEEK, parts, dateOf, sortTasks } from '../time.js';

export function renderGrid(ctx) {
  const { itemsFor, isDoneOn, today, onOpenDay } = ctx;
  return h('div', { class: 'wgrid-scroll' }, h('div', { class: 'wgrid' }, WEEK.map((d) => {
    const items = sortTasks(itemsFor(d));
    const checkable = items.filter((i) => i.kind !== 'appt');
    const done = checkable.filter((i) => isDoneOn(d, i)).length;
    return h('section', { class: `wcol${d === today ? ' is-today' : ''}`, 'aria-label': DAY_NAMES[d] },
      h('header', { class: 'wcol-head' },
        h('b', null, DAY_NAMES[d]), h('span', null, dateOf(d).getDate()),
        checkable.length ? h('small', null, `${done}/${checkable.length}`) : null),
      items.length ? items.map((it) => {
        const p = parts(it.start);
        const title = it.kind === 'dose' ? it.ref.med.name : it.ref.title;
        return h('button', {
          type: 'button', class: `wchip kind-${it.kind}${isDoneOn(d, it) ? ' done' : ''}`, style: `--c:${it.color}`,
          onclick: () => onOpenDay(it, d),
        }, h('span', { class: 'wchip-time' }, p ? `${p.time} ${p.period}` : 'خلال اليوم'), h('span', { class: 'wchip-title' }, title));
      }) : h('p', { class: 'wcol-empty' }, 'فاضي'));
  })));
}
