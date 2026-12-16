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
  // native: في تطبيق أندرويد بس (ملفه ينزل وقت البناء)
  { id: 'thmanyah', name: 'ثمانية', family: "'Thmanyah Sans'", native: true },
];

// تصاميم الواجهة: id يروح لـ data-design (الأصلي بدون)، bar = لون شريط المتصفح نهاري/ليلي
export const DESIGNS = [
  { id: 'raml', name: 'رمل', bar: ['#B9532C', '#3A2418'] },
  { id: 'zujaj', name: 'زجاج', bar: ['#EEF2FA', '#0B1020'] },
  { id: 'original', name: 'الأصلي', bar: ['#F6F5F1', '#121418'] },
];

export const SCALES = [
  { v: 0.9, label: 'صغير' },
  { v: 1, label: 'متوسط' },
  { v: 1.12, label: 'كبير' },
  { v: 1.25, label: 'كبير جداً' },
];

// حجم الجدول: يكبّر أو يصغّر تبويب «الجدول» كامل (الأيام والعروض والبطاقات)
// «كبير» هو الحجم القديم قبل ما نضيف الخيار
export const TABLE_SIZES = [
  { v: 'sm', label: 'صغير', zoom: 0.8 },
  { v: 'md', label: 'متوسط', zoom: 0.9 },
  { v: 'lg', label: 'كبير', zoom: 1 },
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
  design: 'raml',       // raml | zujaj | original (انظر DESIGNS)
  accent: '#0F9D8A',    // يطبّق مع «الأصلي» فقط
  font: 'ibm',          // خط «الأصلي»
  designFont: 'auto',   // خط رمل وزجاج: auto = خط التصميم، أو id من FONTS
  scale: 1,
  density: 'comfy',     // comfy | compact
  tableSize: 'md',      // sm | md | lg (انظر TABLE_SIZES)
  healthSize: 'lg',     // نفس الخيارات لصفحة «صحتي» (كبير = حجمها الأصلي)
  view: 'timeline',     // timeline | cards | grid | list | today
  tab: 'schedule',      // schedule | health
  healthTab: 'meds',    // meds | measures | appts
  // الساعة الذكية (Health Connect): on = السحب شغّال، at = آخر مزامنة
  watch: { on: false, at: null },
  // الخصوصية: تفاصيل التنبيه على شاشة القفل، واسم الدواء في الودجت
  privacy: { lockDetails: false, widgetMedName: true },
  // أوقات الصلاة: city = مدينة من القائمة، gps = موقع الجهاز
  prayer: { on: true, mode: 'city', city: 'riyadh', lat: null, lng: null, tz: null, label: '' },
};

// المدن: خط العرض والطول وفرق التوقيت عن قرينتش
export const CITIES = [
  { id: 'riyadh', name: 'الرياض', lat: 24.7136, lng: 46.6753, tz: 3 },
  { id: 'makkah', name: 'مكة المكرمة', lat: 21.4225, lng: 39.8262, tz: 3 },
  { id: 'madinah', name: 'المدينة المنورة', lat: 24.4672, lng: 39.6111, tz: 3 },
  { id: 'jeddah', name: 'جدة', lat: 21.4858, lng: 39.1925, tz: 3 },
  { id: 'dammam', name: 'الدمام', lat: 26.4207, lng: 50.0888, tz: 3 },
  { id: 'khobar', name: 'الخبر', lat: 26.2172, lng: 50.1971, tz: 3 },
  { id: 'taif', name: 'الطائف', lat: 21.2703, lng: 40.4158, tz: 3 },
  { id: 'buraidah', name: 'بريدة', lat: 26.3592, lng: 43.9818, tz: 3 },
  { id: 'abha', name: 'أبها', lat: 18.2164, lng: 42.5053, tz: 3 },
  { id: 'khamis', name: 'خميس مشيط', lat: 18.3, lng: 42.7333, tz: 3 },
  { id: 'tabuk', name: 'تبوك', lat: 28.3835, lng: 36.5662, tz: 3 },
  { id: 'hail', name: 'حائل', lat: 27.5114, lng: 41.7208, tz: 3 },
  { id: 'jazan', name: 'جازان', lat: 16.8892, lng: 42.5511, tz: 3 },
  { id: 'najran', name: 'نجران', lat: 17.4924, lng: 44.1277, tz: 3 },
  { id: 'jubail', name: 'الجبيل', lat: 27.0046, lng: 49.646, tz: 3 },
  { id: 'hofuf', name: 'الأحساء', lat: 25.3833, lng: 49.5833, tz: 3 },
  { id: 'yanbu', name: 'ينبع', lat: 24.0895, lng: 38.0618, tz: 3 },
  { id: 'arar', name: 'عرعر', lat: 30.9753, lng: 41.0381, tz: 3 },
  { id: 'sakaka', name: 'سكاكا', lat: 29.9697, lng: 40.2064, tz: 3 },
  { id: 'baha', name: 'الباحة', lat: 20.0129, lng: 41.4677, tz: 3 },
  { id: 'kuwait', name: 'الكويت', lat: 29.3759, lng: 47.9774, tz: 3 },
  { id: 'manama', name: 'المنامة', lat: 26.2285, lng: 50.586, tz: 3 },
  { id: 'doha', name: 'الدوحة', lat: 25.2854, lng: 51.531, tz: 3 },
  { id: 'abudhabi', name: 'أبوظبي', lat: 24.4539, lng: 54.3773, tz: 4 },
  { id: 'dubai', name: 'دبي', lat: 25.2048, lng: 55.2708, tz: 4 },
  { id: 'muscat', name: 'مسقط', lat: 23.588, lng: 58.3829, tz: 4 },
];
