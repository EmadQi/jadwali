// جسر تطبيق أندرويد (Capacitor). في المتصفح isNative = false وكل شي يمشي مثل ما هو.
// الإضافات تنادى من window.Capacitor.Plugins مباشرة، عشان ما نحتاج خطوة بناء.
const cap = window.Capacitor;
export const isNative = !!cap?.isNativePlatform?.();
const plugins = isNative ? cap.Plugins : {};

// التنبيهات تحتاج تطبيق أندرويد (المحرّك في Reminders.kt)
export const Reminders = plugins.Reminders;
export const REMIND_HINT = isNative ? 'ينبّهك حتى لو كان التطبيق مغلقًا' : 'يعمل في تطبيق أندرويد';

// اهتزاز خفيف (تأكيد) من أندرويد. hapticLog للاختبار: كل مرة انطلب
export const hapticLog = [];
export function haptic() {
  if (!isNative) return;
  hapticLog.push(Date.now());
  plugins.Jadwali.haptic().catch((e) => console.warn('تعذّر الاهتزاز', e));
}

// رقم النسخة (مثل 1.0.18)، أو «ويب» في المتصفح
export const appVersion = async () => (isNative ? (await plugins.App.getInfo()).version : 'ويب');

const toBase64 = (blob) => new Promise((ok, fail) => {
  const fr = new FileReader();
  fr.onload = () => ok(fr.result.slice(fr.result.indexOf(',') + 1));
  fr.onerror = () => fail(fr.error);
  fr.readAsDataURL(blob);
});

// يحفظ في مجلد «التنزيلات». يرمي خطأ لو ما انحفظ (أو الجهاز أقدم من أندرويد 10)
export async function nativeSave(blob, name) {
  await plugins.Jadwali.saveToDownloads({ name, mime: blob.type, data: await toBase64(blob) });
}

// يرجع 'shared' أو 'cancelled'، ويرمي خطأ لو ما قدر يفتح المشاركة
export async function nativeShare(blob, name, title) {
  const { uri } = await plugins.Filesystem.writeFile({ path: name, directory: 'CACHE', data: await toBase64(blob) });
  try {
    await plugins.Share.share({ title, dialogTitle: title, files: [uri] });
    return 'shared';
  } catch (e) {
    if (/cancel/i.test(e?.message || '')) return 'cancelled';
    throw e;
  }
}

// زر (أو سحبة) الرجوع: onBack يرجع true لو تصرّف، وإلا يطلع من التطبيق وهو شغّال بالخلفية
export function setupBack(onBack) {
  if (isNative) plugins.App.addListener('backButton', () => { if (!onBack()) plugins.App.minimizeApp(); });
}

// لون أيقونات شريط الحالة (الساعة والبطارية) وشريط التنقل حسب التصميم والوضع.
// STYLE: DARK = خلفية غامقة وأيقونات فاتحة
const isDarkColor = (hex) => {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));
  return r * 0.299 + g * 0.587 + b * 0.114 < 150;
};
// من WebView 140 الصفحة توصل لتحت شريط الحالة. قبله كاباسيتور يترك فوقها شريط بلون النافذة
const underBars = +(navigator.userAgent.match(/Chrome\/(\d+)/)?.[1] || 0) >= 140;
let lastBars = '';
export function setBars(topColor, dark) {
  if (!isNative) return;
  const page = getComputedStyle(document.documentElement).getPropertyValue('--bg').trim();
  const key = [topColor, dark, page].join();
  if (lastBars === key) return;
  lastBars = key;
  const { SystemBars, Jadwali } = plugins;
  SystemBars.setStyle({ bar: 'StatusBar', style: (underBars ? isDarkColor(topColor) : dark) ? 'DARK' : 'LIGHT' });
  SystemBars.setStyle({ bar: 'NavigationBar', style: dark ? 'DARK' : 'LIGHT' });
  // بعد setStyle، لأنه يرجّع لون الثيم
  Jadwali.setWindowColor({ color: page });
  shade.style.background = topColor;
}

// لما تنزل الصفحة يختفي الشريط العلوي، فنغطي ما تحت شريط الحالة بلونه عشان تبان الساعة والبطارية
const shade = document.createElement('div');
if (isNative) {
  shade.className = 'status-shade';
  document.body.append(shade);
  const onScroll = () => shade.classList.toggle('on', scrollY > 40);
  addEventListener('scroll', onScroll, { passive: true });
  onScroll();
}
