// نموذج المهمة + قائمة إجراءات المهمة (تعديل، نسخ، حذف)
import * as store from './store.js';
import { h, icon, openSheet, choose, toast, swatches, field } from './ui.js';
import { TASK_COLORS } from './constants.js';
import { isNative } from './native.js';
import { DAY_NAMES, DAY_SHORT, WEEK, WORK_DAYS, fmtRange, crossesMidnight } from './time.js';

/* ---------- اختيار الأيام ---------- */

export function dayPicker(selected, onChange, { disabled = [] } = {}) {
  const toggle = (d) => onChange(selected.includes(d) ? selected.filter((x) => x !== d) : [...selected, d]);
  return h('div', null,
    h('div', { class: 'day-chips' }, WEEK.map((d) => h('button', {
      type: 'button', class: 'chip day-chip', 'aria-pressed': String(selected.includes(d)),
      disabled: disabled.includes(d), onclick: () => toggle(d),
    }, DAY_SHORT[d]))),
    h('div', { class: 'quick' },
      h('button', { type: 'button', class: 'link-btn', onclick: () => onChange(WEEK.filter((d) => !disabled.includes(d))) }, 'كل الأيام'),
      h('button', { type: 'button', class: 'link-btn', onclick: () => onChange(WORK_DAYS.filter((d) => !disabled.includes(d))) }, 'الأحد – الخميس'),
      h('button', { type: 'button', class: 'link-btn', onclick: () => onChange([]) }, 'مسح'),
    ));
}

/* ---------- نموذج إضافة / تعديل ---------- */

const REMIND_OPTIONS = [[0, 'في وقتها'], [5, 'قبل 5 دقائق'], [10, 'قبل 10 دقائق'], [15, 'قبل ربع ساعة'], [30, 'قبل نصف ساعة'], [60, 'قبل ساعة']];

export function openTaskForm({ task = null, day }) {
  const { categories } = store.getState();
  const firstCat = categories[0] || null;
  const d = task ? structuredClone(task) : {
    title: '', days: [day], start: '', end: '', note: '',
    categoryId: firstCat?.id ?? null, color: firstCat?.color ?? TASK_COLORS[0],
    scheduleId: store.visibleIds().includes(store.getState().activeSchedule) ? store.getState().activeSchedule : store.visibleIds()[0],
    remind: 10,
  };
  // remind: كم دقيقة قبل البداية ينبّه (0 = وقتها). بدون قيمة = بدون تنبيه (المهام القديمة كذا)
  if (!Number.isInteger(d.remind)) d.remind = null;
  let lastRemind = d.remind ?? 10;
  d.start ||= ''; d.end ||= ''; d.note ||= '';
  let noTime = !!task && !task.start;
  let colorTouched = !!task && store.categoryById(task.categoryId)?.color !== task.color;
  let newCat = null; // { name, color } أثناء إضافة تصنيف من النموذج
  let error = '';

  const save = h('button', { class: 'btn btn-primary btn-block', type: 'button', onclick: submit }, icon('check'), task ? 'حفظ التعديل' : 'إضافة المهمة');
  const sheet = openSheet({ title: task ? 'تعديل المهمة' : 'مهمة جديدة', size: 'tall', body: h('div'), footer: save });

  function render() {
    const cats = store.getState().categories;

    const title = h('input', { class: 'input input-lg', type: 'text', value: d.title, maxlength: '80', placeholder: 'مثال: اجتماع الفريق', enterkeyhint: 'done' });
    title.addEventListener('input', () => { d.title = title.value; });

    const start = h('input', { class: 'input', type: 'time', value: d.start, 'aria-label': 'وقت البداية' });
    start.addEventListener('change', () => { d.start = start.value; render(); });
    const end = h('input', { class: 'input', type: 'time', value: d.end, 'aria-label': 'وقت النهاية' });
    end.addEventListener('change', () => { d.end = end.value; render(); });

    const note = h('textarea', { class: 'input', rows: '3', maxlength: '500', placeholder: 'اختياري' }, d.note);
    note.addEventListener('input', () => { d.note = note.value; });

    const catChips = h('div', { class: 'cat-chips' },
      h('button', {
        type: 'button', class: 'chip', 'aria-pressed': String(!d.categoryId),
        onclick: () => { d.categoryId = null; render(); },
      }, 'بدون'),
      cats.map((c) => h('button', {
        type: 'button', class: 'chip cat-chip', style: `--c:${c.color}`, 'aria-pressed': String(d.categoryId === c.id),
        onclick: () => { d.categoryId = c.id; if (!colorTouched) d.color = c.color; render(); },
      }, h('span', { class: 'dot' }), c.name)),
      newCat ? null : h('button', { type: 'button', class: 'chip chip-add', onclick: () => { newCat = { name: '', color: TASK_COLORS[(cats.length + 2) % TASK_COLORS.length] }; render(); } }, icon('plus'), 'تصنيف جديد'),
    );

    let catCreator = null;
    if (newCat) {
      const name = h('input', { class: 'input', type: 'text', value: newCat.name, maxlength: '24', placeholder: 'اسم التصنيف' });
      name.addEventListener('input', () => { newCat.name = name.value; });
      catCreator = h('div', { class: 'inline-card' },
        name,
        swatches(TASK_COLORS, newCat.color, (c) => { newCat.color = c; newCat.name = name.value; render(); }, { custom: false }),
        h('div', { class: 'row-btns' },
          h('button', { type: 'button', class: 'btn btn-primary', onclick: () => {
            newCat.name = name.value.trim();
            if (!newCat.name) { name.focus(); return; }
            const id = store.uid();
            store.saveCategory({ id, name: newCat.name, color: newCat.color });
            d.categoryId = id; if (!colorTouched) d.color = newCat.color;
            newCat = null; render();
          } }, 'إضافة'),
          h('button', { type: 'button', class: 'btn btn-ghost', onclick: () => { newCat = null; render(); } }, 'إلغاء')),
      );
      setTimeout(() => name.focus(), 30);
    }

    const multi = task && task.days.length > 1;

    sheet.setBody(h('div', { class: 'form' },
      field('العنوان', title),
      field('الأيام', dayPicker(d.days, (days) => { d.days = days; render(); }),
        multi ? `هذه المهمة في ${task.days.length} أيام، والتعديل يشمل كل أيامها.` : null),
      field('الوقت', h('div', null,
        h('label', { class: 'switch-row' },
          h('span', null, 'بدون وقت محدد', h('small', null, 'تظهر «خلال اليوم»')),
          h('input', { type: 'checkbox', class: 'switch', checked: noTime, onchange: (e) => { noTime = e.target.checked; render(); } })),
        noTime ? null : h('div', { class: 'time-row' },
          h('label', { class: 'time-field' }, h('span', null, 'البداية'), start),
          h('label', { class: 'time-field' }, h('span', null, 'النهاية (اختياري)'),
            h('div', { class: 'with-clear' }, end,
              d.end ? h('button', { type: 'button', class: 'icon-btn icon-btn-sm', 'aria-label': 'مسح وقت النهاية', onclick: () => { d.end = ''; render(); } }, icon('x')) : null))),
        !noTime && crossesMidnight(d) ? h('div', { class: 'field-hint' }, 'تنتهي في اليوم التالي.') : null,
      )),
      isNative && !noTime ? field('التنبيه', h('div', null,
        h('label', { class: 'switch-row' },
          h('span', null, 'نبّهني', h('small', null, 'تنبيه على الجوال حتى لو كان التطبيق مغلقًا')),
          h('input', { type: 'checkbox', class: 'switch', checked: d.remind !== null, onchange: (e) => { d.remind = e.target.checked ? lastRemind : null; render(); } })),
        d.remind === null ? null : h('div', { class: 'cat-chips remind-chips' }, REMIND_OPTIONS.map(([min, label]) => h('button', {
          type: 'button', class: 'chip', 'aria-pressed': String(d.remind === min), onclick: () => { d.remind = lastRemind = min; render(); },
        }, label))),
      )) : null,
      store.getState().schedules.length > 1 ? field('الجدول', h('div', { class: 'cat-chips' }, store.getState().schedules.map((x) => h('button', {
        type: 'button', class: 'chip', 'aria-pressed': String(d.scheduleId === x.id), onclick: () => { d.scheduleId = x.id; render(); },
      }, x.name)))) : null,
      field('التصنيف', h('div', null, catChips, catCreator)),
      field('اللون', swatches(TASK_COLORS, d.color, (c) => { d.color = c; colorTouched = true; render(); })),
      field('ملاحظة', note),
      error ? h('div', { class: 'form-error', role: 'alert' }, error) : null,
    ));
  }

  function submit() {
    error = '';
    if (!d.title.trim()) error = 'اكتب عنوان المهمة.';
    else if (!d.days.length) error = 'اختر يوماً واحداً على الأقل.';
    else if (!noTime && !d.start) error = 'حدّد وقت البداية، أو اختر «بدون وقت محدد».';
    else if (!noTime && d.end && d.end === d.start) error = 'يجب أن يختلف وقت النهاية عن وقت البداية.';
    if (error) { render(); sheet.body.scrollTo({ top: sheet.body.scrollHeight, behavior: 'smooth' }); return; }

    store.saveTask({
      id: task?.id, title: d.title.trim(), days: d.days,
      start: noTime ? null : d.start, end: noTime ? null : (d.end || null),
      categoryId: d.categoryId, color: d.color, note: d.note.trim(), scheduleId: d.scheduleId,
      remind: noTime ? null : d.remind,
    });
    sheet.close();
    const hidden = !store.visibleIds().includes(d.scheduleId);
    toast(`${task ? 'تم حفظ التعديل' : 'تمت إضافة المهمة'}${hidden ? '، لكن جدولها مخفي حالياً' : ''}`);
  }

  render();
}

/* ---------- نسخ لأيام أخرى ---------- */

export function openCopy(task) {
  let days = [];
  const btn = h('button', { class: 'btn btn-primary btn-block', type: 'button' }, icon('copy'), 'نسخ');
  const sheet = openSheet({ title: 'نسخ إلى أيام أخرى', body: h('div'), footer: btn });
  const render = () => {
    btn.disabled = !days.length;
    sheet.setBody(h('div', { class: 'form' },
      h('p', { class: 'dialog-msg' }, `«${task.title}» — تُنسخ نسخة مستقلة لكل يوم تختاره.`),
      dayPicker(days, (v) => { days = v; render(); }, { disabled: task.days }),
    ));
  };
  btn.addEventListener('click', () => {
    if (!days.length) return;
    store.copyTask(task.id, days);
    sheet.close();
    toast(days.length === 1 ? `تم النسخ إلى ${DAY_NAMES[days[0]]}` : `تم النسخ إلى ${days.length} أيام`);
  });
  render();
}

/* ---------- الحذف مع التأكيد ---------- */

export async function confirmDelete(task, day) {
  let result;
  if (task.days.length > 1) {
    result = await choose({
      title: 'حذف المهمة',
      message: `«${task.title}» موجودة في ${task.days.length} أيام. من أين تريد حذفها؟`,
      options: [
        { label: `من ${DAY_NAMES[day]} فقط`, value: 'one', kind: 'danger' },
        { label: 'من كل الأيام', value: 'all', kind: 'danger-soft' },
        { label: 'إلغاء', value: null },
      ],
    });
  } else {
    result = await choose({
      title: 'حذف المهمة',
      message: `هل تريد حذف «${task.title}»؟ لا يمكن التراجع بعد الحذف.`,
      options: [{ label: 'حذف', value: 'all', kind: 'danger' }, { label: 'إلغاء', value: null }],
    });
  }
  if (!result) return;
  store.deleteTask(task.id, result === 'one' ? day : null);
  toast('تم الحذف');
}

/* ---------- قائمة الإجراءات عند الضغط على مهمة ---------- */

export function openTaskActions(task, day, { done = false, onToggle = null } = {}) {
  const cat = store.categoryById(task.categoryId);
  const act = (ic, label, fn, kind = '') => h('button', {
    type: 'button', class: `action ${kind}`, onclick: () => { sheet.close(); setTimeout(fn, 180); },
  }, icon(ic), label);

  const sheet = openSheet({
    title: task.title, size: 'small',
    body: h('div', null,
      h('div', { class: 'action-summary', style: `--c:${task.color}` },
        h('div', null, icon('clock'), fmtRange(task)),
        h('div', null, icon('calendar'), task.days.length === 7 ? 'كل الأيام' : task.days.map((x) => DAY_NAMES[x]).join('، ')),
        cat ? h('div', null, icon('tag'), cat.name) : null,
        task.note ? h('div', { class: 'action-note' }, icon('note'), task.note) : null,
      ),
      h('div', { class: 'actions' },
        onToggle ? act(done ? 'undo' : 'check', done ? 'إلغاء «تم»' : 'تم ✓', onToggle, done ? '' : 'primary') : null,
        act('edit', 'تعديل', () => openTaskForm({ task, day })),
        act('copy', 'نسخ لأيام أخرى', () => openCopy(task)),
        act('trash', 'حذف', () => confirmDelete(task, day), 'danger'),
      ),
    ),
  });
}
