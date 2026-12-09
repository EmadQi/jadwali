// ثوابت التطبيق: الألوان والخطوط والمقاسات والتصنيفات الافتراضية

export const TASK_COLORS = [
  '#0F9D8A', '#2563EB', '#7C3AED', '#DB2777', '#DC2626',
  '#EA580C', '#CA8A04', '#16A34A', '#0891B2', '#475569',
];

export const ACCENTS = [
  '#0F9D8A', '#2563EB', '#7C3AED', '#DB2777',
  '#EA580C', '#16A34A', '#B45309', '#334155',
];

export const FONTS = [
  { id: 'ibm', name: 'آي بي إم بلكس', family: "'IBM Plex Sans Arabic'" },
  { id: 'tajawal', name: 'تجوّل', family: "'Tajawal'" },
  { id: 'cairo', name: 'القاهرة', family: "'Cairo'" },
  { id: 'kufi', name: 'نوتو كوفي', family: "'Noto Kufi Arabic'" },
];

export const SCALES = [
  { v: 0.9, label: 'صغير' },
  { v: 1, label: 'متوسط' },
  { v: 1.12, label: 'كبير' },
  { v: 1.25, label: 'كبير جداً' },
];

export const DEFAULT_CATEGORIES = [
  { id: 'c-work', name: 'عمل', color: '#2563EB' },
  { id: 'c-study', name: 'دراسة', color: '#7C3AED' },
  { id: 'c-personal', name: 'شخصي', color: '#0F9D8A' },
  { id: 'c-sport', name: 'رياضة', color: '#16A34A' },
  { id: 'c-family', name: 'عائلة', color: '#EA580C' },
];

export const DEFAULT_SETTINGS = {
  theme: 'auto',        // auto | light | dark
  accent: '#0F9D8A',
  font: 'ibm',
  scale: 1,
  density: 'comfy',     // comfy | compact
  view: 'timeline',     // timeline | cards | grid | list | today
  tab: 'schedule',      // schedule | health
  healthTab: 'meds',    // meds | measures | appts
};
