// صفحة «صحتي»: الأدوية، القياسات، المواعيد
import { h, segmented } from '../ui.js';
import { renderMeds, openMedForm } from './meds.js';
import { renderMeasures, chooseMeasureType } from './measures.js';
import { sizeButton } from '../settings.js';
import { remindersBar } from '../reminders.js';
import { renderAppointments, openAppointmentForm } from './appointments.js';

export const HEALTH_TABS = [
  { value: 'meds', label: 'الأدوية', icon: 'pill', render: renderMeds, add: () => openMedForm(), addLabel: 'إضافة دواء' },
  { value: 'measures', label: 'القياسات', icon: 'pulse', render: renderMeasures, add: chooseMeasureType, addLabel: 'تسجيل قياس' },
  { value: 'appts', label: 'المواعيد', icon: 'calendar', render: renderAppointments, add: () => openAppointmentForm(), addLabel: 'إضافة موعد' },
];

export const healthTab = (id) => HEALTH_TABS.find((t) => t.value === id) || HEALTH_TABS[0];

export function renderHealth(tabId, onTab) {
  const tab = healthTab(tabId);
  return h('div', null,
    h('div', { class: 'day-head' }, sizeButton('health'), h('h2', { class: 'day-title' }, 'صحتي')),
    h('div', { class: 'health-tabs' }, segmented(HEALTH_TABS, tab.value, onTab)),
    remindersBar(),
    tab.render(),
  );
}
