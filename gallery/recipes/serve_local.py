# Локальный просмотр галереи без хаба: site/ + api/review из review.json рядом (заплатки пишутся в review_local.json).
# Запуск: python serve_local.py [порт]
import http.server, json, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
SITE = os.path.join(HERE, 'site')
LOCAL = os.path.join(HERE, 'review_local.json')


def data():
    for p in (LOCAL, os.path.join(HERE, 'review.json')):
        if os.path.exists(p):
            return json.load(open(p, encoding='utf-8'))
    return {'items': {}}


class H(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *a, **k):
        super().__init__(*a, directory=SITE, **k)

    def _json(self, d):
        b = json.dumps(d, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        if self.path.split('?')[0].endswith('api/review'):
            return self._json(data())
        return super().do_GET()

    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers.get('Content-Length', 0))) or b'{}')
        d = data()
        for k, v in body.get('patch', {}).items():
            if v is None:
                d['items'].pop(k, None)
            else:
                d['items'][k] = v
        json.dump(d, open(LOCAL, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
        self._json(d)


http.server.ThreadingHTTPServer(('127.0.0.1', int(sys.argv[1]) if len(sys.argv) > 1 else 8797), H).serve_forever()
