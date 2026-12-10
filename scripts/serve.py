# خادم تطوير بسيط بدون تخزين مؤقت، عشان كل تعديل يظهر مباشرة بعد التحديث
# التشغيل: python3 scripts/serve.py  ثم افتح http://localhost:5173
import functools, http.server, os, sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'www')
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 5173

class NoCache(http.server.SimpleHTTPRequestHandler):
    def end_headers(self):
        self.send_header('Cache-Control', 'no-store')
        super().end_headers()

http.server.ThreadingHTTPServer(('127.0.0.1', PORT), functools.partial(NoCache, directory=ROOT)).serve_forever()
