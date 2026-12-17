// «راسل المبرمج»: يفتح نموذج قوقل «رأيك في جدولي» والنوع ونسخة التطبيق معبّيين.
// ما ينرسل أي شي من بيانات المستخدم.
import { h, icon, openSheet, toast } from './ui.js';
import { appVersion } from './native.js';

// رابط النموذج وأرقام خاناته (من «الحصول على رابط معبّأ مسبقاً» في نماذج قوقل)
const FORM = {
  url: 'https://docs.google.com/forms/d/e/1FAIpQLSfglYDCrQIMyGv_fLbGaSbCPzuNQ4GAp3U-v_tekp1D1auUiQ/viewform',
  type: 'entry.1682421979',
  version: 'entry.1775886025',
};

const TYPES = [
  { id: 'اقتراح', label: 'عندي اقتراح', icon: 'note' },
  { id: 'شكوى', label: 'عندي شكوى أو مشكلة', icon: 'warn' },
  { id: 'إعجاب', label: 'أعجبني التطبيق', icon: 'heart' },
];

export const formUrl = (type, version) =>
  `${FORM.url}?${new URLSearchParams({ usp: 'pp_url', hl: 'ar', [FORM.type]: type, [FORM.version]: version })}`;

export async function openFeedback() {
  const version = await appVersion();
  const pick = (t) => {
    if (!navigator.onLine) { toast('يلزم الاتصال بالإنترنت. حاول بعد الاتصال.', { error: true }); return; }
    // رابط عادي: في أندرويد يفتح في متصفح الجوال، والتطبيق يبقى مكانه
    h('a', { href: formUrl(t.id, version), target: '_blank', rel: 'noopener noreferrer' }).click();
    sheet.close();
  };
  const sheet = openSheet({
    title: 'راسل المبرمج', size: 'small',
    body: h('div', null,
      h('p', { class: 'dialog-msg' }, 'اختر نوع رسالتك، وسيُفتح لك نموذج قصير لكتابتها. لا يُرسل معها أي شيء من أدويتك أو جدولك.'),
      h('div', { class: 'actions' }, TYPES.map((t) => h('button', { type: 'button', class: 'action', onclick: () => pick(t) }, icon(t.icon), t.label)))),
  });
}
