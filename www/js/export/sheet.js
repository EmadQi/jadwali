// شاشة التصدير: اليوم أو الأسبوع، صورة أو PDF، مع معاينة، ثم مشاركة أو حفظ
import * as store from '../store.js';
import { h, icon, openSheet, segmented, toast, field } from '../ui.js';
import { DAY_NAMES, WEEK, dateOf, fmtDate, iso, nowMin, today } from '../time.js';
import { fmtHijri } from '../prayer.js';
import { itemsForDay, isDoneOn, progress, prayersFor } from '../schedule.js';
import { renderTimeline } from '../views/timeline.js';
import { renderCards } from '../views/cards.js';
import { renderList } from '../views/list.js';
import { renderGrid } from '../views/grid.js';
import { renderToday } from '../views/today.js';
import { makeHost, capture, toBlob } from './capture.js';
import { scheduleLabeler, schedulesTitle } from '../schedules.js';
import { canvasToPdf } from './pdf.js';
import { shareFile, download } from './share.js';
import { isNative } from '../native.js';

const RENDER = { timeline: renderTimeline, cards: renderCards, list: renderList, today: renderToday, grid: renderGrid };
const VIEW_NAMES = { timeline: 'خط زمني', cards: 'بطاقات', list: 'قائمة', today: 'اليوم', grid: 'أسبوعي' };

function ctxFor(day, { prayers = true } = {}) {
  const { categories } = store.getState();
  const catMap = new Map(categories.map((c) => [c.id, c]));
  const items = itemsForDay(day);
  return {
    day, items, isToday: day === today(), now: day === today() ? nowMin() : -1, prayers: prayers ? prayersFor(day) : [], today: today(),
    catOf: (t) => catMap.get(t.categoryId) || null, schedOf: scheduleLabeler(),
    onOpen: () => {}, isDone: (it) => isDoneOn(day, it), onCheck: () => {},
    itemsFor: itemsForDay, isDoneOn, onOpenDay: () => {},
  };
}

const brand = (title, sub) => {
  const t = schedulesTitle();
  return h('header', { class: 'x-head' },
    h('div', { class: 'x-brand' }, h('span', { class: 'brand-mark' }), 'جدولي', t !== 'جدولي' ? h('span', { class: 'x-sched' }, t) : null),
    h('h1', { class: 'x-title' }, title),
    h('div', { class: 'x-sub' }, sub));
};

const foot = () => h('footer', { class: 'x-foot' }, `جدولي · ${fmtDate(new Date())}`);

const empty = (day) => h('p', { class: 'x-empty' }, `لا يوجد شيء يوم ${DAY_NAMES[day]}.`);

// يبني محتوى التصدير داخل الحاوية
function build(host, opts) {
  const { scope, view, day } = opts;
  if (scope === 'day') {
    const ctx = ctxFor(day);
    const p = progress([day]);
    const r = view === 'grid' ? renderTimeline : RENDER[view];
    host.append(
      brand(DAY_NAMES[day], `${fmtDate(dateOf(day))} · ${fmtHijri(dateOf(day))}${p.total ? ` · أنجزت ${p.done} من ${p.total}` : ''}`),
      ctx.items.length ? r(ctx) : empty(day), foot());
    return;
  }
  const p = progress(WEEK);
  host.append(brand('جدول الأسبوع', `${fmtDate(dateOf(0))} – ${fmtDate(dateOf(6))}${p.total ? ` · الإنجاز ${p.pct}%` : ''}`));
  if (view === 'grid') {
    host.append(renderGrid(ctxFor(today())));
  } else {
    const r = view === 'today' ? renderTimeline : RENDER[view];
    // الأسبوع كامل بدون فواصل الصلاة (تتكرر 7 مرات)، وفي PDF يومين بكل صف
    const days = h('div', { class: `x-days${opts.format === 'pdf' ? ' two' : ''}` });
    for (const d of WEEK) {
      const ctx = ctxFor(d, { prayers: false });
      days.append(h('section', { class: 'x-day' },
        h('h2', { class: 'x-day-title' }, DAY_NAMES[d], h('small', null, fmtDate(dateOf(d)))),
        ctx.items.length ? r(ctx) : empty(d)));
    }
    host.append(days);
  }
  host.append(foot());
}

// يرجع الملف الجاهز للمشاركة
export async function renderExport(opts) {
  const wide = opts.scope === 'week' && opts.view === 'grid';
  const pdf = opts.format === 'pdf';
  const host = makeHost(wide ? 1180 : pdf && opts.scope === 'week' ? 1000 : pdf ? 680 : 480, { theme: pdf ? 'light' : undefined });
  try {
    build(host, opts);
    host.querySelectorAll('details').forEach((d) => { d.open = true; });
    // بعمودين: القص يكون بين صفوف الأيام فقط، عشان ما ينقص كرت في العمود الثاني
    const shot = await capture(host, host.querySelector('.x-days.two') ? { breakAt: '.x-day, .x-foot' } : {});
    const blob = pdf ? await canvasToPdf(shot, { landscape: wide }) : await toBlob(shot.canvas);
    const stamp = opts.scope === 'day' ? iso(dateOf(opts.day)) : `${iso(dateOf(0))}_${iso(dateOf(6))}`;
    return { blob, name: `jadwali-${opts.scope === 'day' ? 'day' : 'week'}-${stamp}.${opts.format === 'pdf' ? 'pdf' : 'png'}`, canvas: shot.canvas };
  } finally {
    host.remove();
  }
}

export function openExport({ day, view }) {
  const opts = { scope: view === 'grid' ? 'week' : 'day', format: 'png', view, day };
  let result = null, busy = false, previewUrl = null, token = 0;

  const shareBtn = h('button', { type: 'button', class: 'btn btn-primary', onclick: () => act('share') }, icon('share'), 'مشاركة');
  const saveBtn = h('button', { type: 'button', class: 'btn btn-ghost', onclick: () => act('save') }, icon('download'), 'حفظ');
  const sheet = openSheet({
    title: 'تصدير ومشاركة', size: 'tall', body: h('div'),
    footer: h('div', { class: 'foot-row' }, shareBtn, saveBtn),
    onClose: () => previewUrl && URL.revokeObjectURL(previewUrl),
  });

  async function refresh() {
    const my = ++token;
    busy = true; result = null; render();
    try {
      const r = await renderExport(opts);
      if (my !== token) return;
      result = r;
      if (previewUrl) URL.revokeObjectURL(previewUrl);
      previewUrl = URL.createObjectURL(await toBlob(r.canvas, 'image/jpeg', 0.8));
    } catch (e) {
      console.error(e);
      toast('تعذّر تجهيز الملف');
    }
    if (my === token) { busy = false; render(); }
  }

  async function act(kind) {
    if (!result) return;
    const title = opts.scope === 'day' ? `جدول ${DAY_NAMES[opts.day]}` : 'جدول الأسبوع';
    try {
      if (kind === 'save') {
        if (await download(result.blob, result.name) === 'saved') toast(isNative ? 'تم حفظ الملف في التنزيلات' : 'تم حفظ الملف');
        return;
      }
      const r = await shareFile(result.blob, result.name, title);
      if (r === 'saved') toast('المشاركة غير متاحة هنا، فتم حفظ الملف');
    } catch (e) {
      console.error(e);
      toast('تعذّر حفظ الملف', { error: true });
    }
  }

  function render() {
    shareBtn.disabled = saveBtn.disabled = busy || !result;
    const set = (k) => (v) => { opts[k] = v; refresh(); };
    sheet.setBody(h('div', { class: 'form' },
      field('النطاق', segmented([
        { value: 'day', label: `يوم ${DAY_NAMES[opts.day]}` },
        { value: 'week', label: 'الأسبوع كامل' },
      ], opts.scope, set('scope'))),
      field('الصيغة', segmented([
        { value: 'png', label: 'صورة', icon: 'image' },
        { value: 'pdf', label: 'PDF', icon: 'note' },
      ], opts.format, set('format')), opts.format === 'pdf' ? 'ملف PDF بمقاس A4 جاهز للطباعة، بالوضع النهاري.' : `بنفس العرض الحالي (${VIEW_NAMES[opts.view]}) وألوانك.`),
      h('div', { class: 'x-preview' },
        busy ? h('div', { class: 'scan-busy' }, h('span', { class: 'spinner' }), 'جاري التجهيز…')
          : previewUrl ? h('img', { src: previewUrl, alt: 'معاينة الملف' }) : null),
      result ? h('p', { class: 'field-hint' }, `${result.name} · ${Math.max(1, Math.round(result.blob.size / 1024))} كيلوبايت`) : null,
    ));
  }
  refresh();
}
