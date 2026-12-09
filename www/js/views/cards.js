// عرض البطاقات: العناصر مجمّعة حسب فترات اليوم، وبطاقتين في كل صف
import { h, icon } from '../ui.js';
import { toMin, sortTasks } from '../time.js';
import { cardFor, statusMap } from './timeline.js';

const PERIODS = [
  { name: 'خلال اليوم', icon: 'clock', test: (m) => m === null },
  { name: 'الصباح', icon: 'sun', test: (m) => m < 720 },
  { name: 'الظهر والعصر', icon: 'sun', test: (m) => m < 1020 },
  { name: 'المساء', icon: 'moon', test: (m) => m < 1260 },
  { name: 'الليل', icon: 'moon', test: () => true },
];

export function renderCards(ctx) {
  const { items, isToday, now } = ctx;
  const status = statusMap(items.filter((i) => !ctx.isDone(i)), isToday, now);
  const groups = PERIODS.map((p) => ({ ...p, items: [] }));
  for (const it of sortTasks(items)) groups.find((g) => g.test(toMin(it.start))).items.push(it);

  return h('div', { class: 'cards-view' }, groups.filter((g) => g.items.length).map((g) => h('section', { class: 'period' },
    h('h3', { class: 'period-title' }, icon(g.icon), g.name, h('span', { class: 'period-count' }, g.items.length)),
    h('div', { class: 'cards-grid' }, g.items.map((it) => cardFor(it, { ...ctx, status: status.get(it.key) }))),
  )));
}
