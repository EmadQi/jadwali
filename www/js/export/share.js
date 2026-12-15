// مشاركة الملف من الجوال، أو حفظه لو المشاركة غير متاحة
import { isNative, nativeSave, nativeShare } from '../native.js';

// يرجع: 'saved' أو 'shared' (جوال أقدم من أندرويد 10) أو 'cancelled'، ويرمي خطأ لو ما انحفظ
export async function download(blob, name) {
  if (isNative) {
    try {
      await nativeSave(blob, name);
      return 'saved';
    } catch (e) {
      console.warn('تعذّر الحفظ في التنزيلات، نجرّب المشاركة', e);
      return nativeShare(blob, name, name);
    }
  }
  const url = URL.createObjectURL(blob);
  const a = Object.assign(document.createElement('a'), { href: url, download: name });
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 30_000);
  return 'saved';
}

// يرجع: 'shared' أو 'saved' أو 'cancelled'، ويرمي خطأ لو ما قدر بأي طريقة
export async function shareFile(blob, name, title) {
  if (isNative) {
    try { return await nativeShare(blob, name, title); }
    catch (e) {
      console.warn('تعذّرت المشاركة، نحفظ الملف', e);
      await nativeSave(blob, name);
      return 'saved';
    }
  }
  const file = new File([blob], name, { type: blob.type });
  if (navigator.canShare?.({ files: [file] })) {
    try {
      await navigator.share({ files: [file], title });
      return 'shared';
    } catch (e) {
      if (e.name === 'AbortError') return 'cancelled';
    }
  }
  return download(blob, name);
}
