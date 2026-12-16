// محرك قراءة الصورة: يرجّع الباركودات والنص الموجود في صورة العلبة.
//  - في تطبيق أندرويد (المرحلة الخامسة): Google ML Kit داخل الجوال، بدون إنترنت.
//  - في المتصفح: BarcodeDetector و TextDetector لو المتصفح يدعمهم (للتجربة فقط).
// النتيجة دائماً بنفس الشكل: { barcodes: [{ raw, format }], blocks: [{ text, height }] }

let nativeEngine = null;

// نسخة أندرويد تسجّل محركها هنا (ML Kit)
export function registerNativeEngine(fn) { nativeEngine = fn; }

// نصغّر الصورة (أطول ضلع 2000) ونرسلها JPEG: صورة الكاميرا كاملة ثقيلة على الوصلة مع أندرويد
async function toJpeg(file, max = 2000) {
  const bmp = await createImageBitmap(file);
  const k = Math.min(1, max / Math.max(bmp.width, bmp.height));
  const c = document.createElement('canvas');
  c.width = Math.round(bmp.width * k); c.height = Math.round(bmp.height * k);
  c.getContext('2d').drawImage(bmp, 0, 0, c.width, c.height);
  bmp.close?.();
  return c.toDataURL('image/jpeg', 0.92);
}

// في تطبيق أندرويد: إضافة Scan (ScanPlugin.kt)
const scanPlugin = window.Capacitor?.isNativePlatform?.() && window.Capacitor.Plugins?.Scan;
if (scanPlugin) registerNativeEngine(async (file) => scanPlugin.analyze({ data: await toJpeg(file) }));

export function capabilities() {
  return {
    native: !!nativeEngine,
    barcode: !!nativeEngine || 'BarcodeDetector' in window,
    text: !!nativeEngine || 'TextDetector' in window,
  };
}

// اختيار صورة: من الكاميرا مباشرة أو من الصور
export function pickImage({ camera = true } = {}) {
  return new Promise((resolve) => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = 'image/*';
    if (camera) input.capture = 'environment';
    input.addEventListener('change', () => resolve(input.files?.[0] || null), { once: true });
    input.addEventListener('cancel', () => resolve(null), { once: true });
    input.click();
  });
}

export async function analyzeImage(file) {
  if (nativeEngine) return nativeEngine(file);

  const out = { barcodes: [], blocks: [] };
  const bitmap = await createImageBitmap(file);
  if ('BarcodeDetector' in window) {
    try {
      const supported = await window.BarcodeDetector.getSupportedFormats();
      const formats = ['data_matrix', 'ean_13', 'ean_8', 'qr_code', 'code_128'].filter((f) => supported.includes(f));
      if (formats.length) {
        const found = await new window.BarcodeDetector({ formats }).detect(bitmap);
        out.barcodes = found.map((b) => ({ raw: b.rawValue, format: b.format }));
      }
    } catch (e) { console.warn('BarcodeDetector', e); }
  }
  if ('TextDetector' in window) {
    try {
      const found = await new window.TextDetector().detect(bitmap);
      out.blocks = found.map((t) => ({ text: t.rawValue, height: t.boundingBox?.height || 0 }));
    } catch (e) { console.warn('TextDetector', e); }
  }
  return out;
}
