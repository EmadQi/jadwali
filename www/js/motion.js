// حركة خفيفة بين الشاشات (View Transitions API) بدون مكتبات.
// لو الجهاز ما يدعمها أو المستخدم مفعّل «تقليل الحركة»: التغيير فوري.
// dir: 'next' اليوم اللي بعده، 'prev' اللي قبله، أو 'fade' (طريقة العرض، القسم)
const reduce = matchMedia('(prefers-reduced-motion: reduce)');

// للاختبار: كم مرة مشت الحركة وكم مرة انتغيّر فوري
export const motionStats = { animated: 0, instant: 0 };

export const canAnimate = () => typeof document.startViewTransition === 'function' && !reduce.matches && !document.hidden;

let running = null;
export function transition(change, dir = 'fade') {
  if (!canAnimate()) { motionStats.instant++; change(); return; }
  // لو فيه حركة شغّالة نخلّصها على طول ونبدأ الجديدة
  running?.skipTransition();
  motionStats.animated++;
  const root = document.documentElement;
  root.dataset.vt = dir;
  const vt = document.startViewTransition(change);
  running = vt;
  vt.finished.finally(() => { if (running === vt) { running = null; delete root.dataset.vt; } });
}
