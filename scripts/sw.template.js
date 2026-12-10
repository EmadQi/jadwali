// يشغّل التطبيق بدون إنترنت: نحفظ كل الملفات في الجهاز أول مرة، ونخدم منها.
// لما ينزل إصدار جديد، يتحمّل بالخلفية ويتفعّل في الفتحة اللي بعدها.
const VERSION = '__VERSION__';
const FILES = __FILES__;
const CACHE = `jadwali-${VERSION}`;

self.addEventListener('install', (e) => {
  // cache: 'reload' عشان ما ناخذ نسخة قديمة من ذاكرة المتصفح
  e.waitUntil(caches.open(CACHE)
    .then((c) => c.addAll(FILES.map((f) => new Request(f, { cache: 'reload' }))))
    .then(() => self.skipWaiting()));
});

self.addEventListener('activate', (e) => {
  e.waitUntil(caches.keys()
    .then((keys) => Promise.all(keys.filter((k) => k.startsWith('jadwali-') && k !== CACHE).map((k) => caches.delete(k))))
    .then(() => self.clients.claim()));
});

self.addEventListener('fetch', (e) => {
  if (e.request.method !== 'GET' || new URL(e.request.url).origin !== location.origin) return;
  e.respondWith(caches.match(e.request, { ignoreSearch: true })
    .then((hit) => hit || fetch(e.request).catch(() => (e.request.mode === 'navigate' ? caches.match('./') : Response.error()))));
});
