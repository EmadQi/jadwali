// عرض «اليوم»: الآن والتالي، نسبة إنجاز اليوم، والصلاة القادمة، ثم الباقي
import { h, icon } from '../ui.js';
import { toMin, endMin, sortTasks } from '../time.js';
import { cardFor, statusMap } from './timeline.js';

// «بعد ساعة و10 دقائق»
export function inText(mins) {
  if (mins < 1) return 'الآن';
  const hh = Math.floor(mins / 60), mm = mins % 60;
  const hs = hh === 0 ? '' : hh === 1 ? 'ساعة' : hh === 2 ? 'ساعتين' : hh <= 10 ? `${hh} ساعات` : `${hh} ساعة`;
  const ms = mm === 0 ? '' : mm === 1 ? 'دقيقة' : mm === 2 ? 'دقيقتين' : mm <= 10 ? `${mm} دقائق` : `${mm} دقيقة`;
  return `بعد ${[hs, ms].filter(Boolean).join(' و')}`;
}

export function renderToday(ctx) {
  const { items, now, prayers } = ctx;
  const status = statusMap(items.filter((i) => !ctx.isDone(i)), true, now);
  const checkable = items.filter((i) => i.kind !== 'appt');
  const done = checkable.filter((i) => ctx.isDone(i)).length;
  const pct = checkable.length ? Math.round((done / checkable.length) * 100) : 0;

  const sorted = sortTasks(items);
  const nowItems = sorted.filter((i) => status.get(i.key) === 'now');
  const next = sorted.find((i) => status.get(i.key) === 'next');
  const rest = sorted.filter((i) => !ctx.isDone(i) && !nowItems.includes(i) && i !== next && !(i.start && now >= endMin(i)));
  const past = (i) => i.start && now >= endMin(i) && !nowItems.includes(i);
  // جرعة فات وقتها وما انسجلت: تظهر بوضوح بدل ما تختفي في «خلصت»
  const missed = sorted.filter((i) => i.kind === 'dose' && !i.ref.log && past(i));
  const finished = sorted.filter((i) => !missed.includes(i) && (ctx.isDone(i) || past(i)));
  const nextPrayer = (prayers || []).find((p) => p.id !== 'sunrise' && toMin(p.time) > now);

  const R = 34, C = 2 * Math.PI * R;
  const ring = h('div', { class: 'ring', role: 'img', 'aria-label': `أنجزت ${pct}% من اليوم` },
    h('span', { class: 'ring-svg', html: `<svg viewBox="0 0 80 80" aria-hidden="true"><circle cx="40" cy="40" r="${R}" class="ring-bg"/><circle cx="40" cy="40" r="${R}" class="ring-fg" stroke-dasharray="${((C * pct) / 100).toFixed(1)} ${C.toFixed(1)}"/></svg>` }),
    h('b', null, `${pct}%`));

  const block = (title, list, cls = '') => (list.length ? h('section', { class: `today-block ${cls}` },
    h('h3', { class: 'period-title' }, title, h('span', { class: 'period-count' }, list.length)),
    h('div', { class: 'today-list' }, list.map((it) => cardFor(it, { ...ctx, status: status.get(it.key) })))) : null);

  return h('div', { class: 'today-view' },
    h('div', { class: 'today-hero' }, ring,
      h('div', { class: 'hero-text' },
        h('b', null, checkable.length ? `أنجزت ${done} من ${checkable.length}` : 'يومك فارغ'),
        h('span', null, !checkable.length ? 'أضف مهمة من زر +' : done === checkable.length ? 'أنجزت كل شيء، أحسنت 🎉' : next ? `التالي ${inText(toMin(next.start) - now)}` : 'لم يبقَ شيء بوقت محدد'),
        nextPrayer ? h('span', { class: 'hero-prayer' }, icon('mosque'), `${nextPrayer.name} ${inText(toMin(nextPrayer.time) - now)}`) : null)),
    block('فاتتك', missed, 'is-missed'),
    block('الآن', nowItems, 'is-now'),
    block('التالي', next ? [next] : []),
    block('الباقي', rest),
    finished.length ? h('details', { class: 'today-done' },
      h('summary', null, `المنجزة (${finished.length})`),
      h('div', { class: 'today-list' }, finished.map((it) => cardFor(it, { ...ctx, status: '' })))) : null,
  );
}
