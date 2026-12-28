"""Pretend Growth HQ for the automatic checks: made-up numbers in the real app's exact format. Also serves a few test web pages."""
import json, os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
HERE = os.path.dirname(os.path.abspath(__file__))
read = lambda n: open(os.path.join(HERE, n), 'rb').read()
seen, swiped, decided = [], set(), set()
PAGE = '<html><body style="font-size:28px;padding:40px"><h1>%s</h1><p><a href="/page/second">Same site</a></p><p><a href="http://example.org/">Somewhere else</a></p><p><a href="https://accounts.google.com/o/oauth2/auth">Sign in with Google</a></p></body></html>'

class H(BaseHTTPRequestHandler):
    def out(self, code, body, kind='application/json', extra=()):
        if not isinstance(body, bytes): body = json.dumps(body).encode()
        self.send_response(code); self.send_header('Content-Type', kind); self.send_header('Content-Length', str(len(body)))
        for k, v in extra: self.send_header(k, v)
        self.end_headers(); self.wfile.write(body)
    def signed(self):
        ok = 'glg_session=s%3Aadmin.check' in (self.headers.get('Cookie') or '')
        if not ok: self.out(401, {'error': 'Sign in'})
        return ok
    def do_GET(self):
        p = self.path
        if p == '/latest.json':
            import hashlib, subprocess, glob
            b = open('next/next.apk', 'rb').read(); tool = sorted(glob.glob(os.environ.get('ANDROID_HOME', '') + '/build-tools/*/aapt2'))[-1]
            v = subprocess.run([tool, 'dump', 'badging', 'next/next.apk'], capture_output=True, text=True).stdout.split("versionCode='")[1].split("'")[0]
            return self.out(200, {'version': int(v), 'name': '3.1', 'notes': 'A pretend update', 'url': 'http://localhost:8787/next.apk', 'sha256': hashlib.sha256(b).hexdigest()})
        if p == '/next.apk': return self.out(200, open('next/next.apk', 'rb').read(), 'application/vnd.android.package-archive')
        if p == '/seen': return self.out(200, seen)
        if p.startswith('/page/'): return self.out(200, (PAGE % ('Second page' if 'second' in p else 'First page')).encode(), 'text/html')
        if p == '/favicon.ico': return self.out(404, b'')
        if not self.signed(): return
        if p == '/api/overview': return self.out(200, read('overview.json'))
        if p.endswith('/swipes'):
            d = json.loads(read('swipes.json')); d['cards'] = [c for c in d['cards'] if c['id'] not in swiped]; return self.out(200, d)
        if p.endswith('/thumb'): return self.out(200, read('thumb.jpg'), 'image/jpeg')
        if p == '/api/approvals':
            d = json.loads(read('approvals.json')); d['approvals'] = [t for t in d['approvals'] if t['id'] not in decided]; return self.out(200, d)
        self.out(404, b'')
    def do_POST(self):
        b = json.loads(self.rfile.read(int(self.headers.get('Content-Length') or 0)) or b'{}'); p = self.path
        if p == '/api/login':
            if b.get('password') != 'check': return self.out(401, {'error': 'Wrong password'})
            return self.out(200, {'ok': True}, extra=[('Set-Cookie', 'glg_session=s%3Aadmin.check; Max-Age=5184000; Path=/; HttpOnly; SameSite=Lax')])
        if not self.signed(): return
        seen.append([p, b])
        if p.startswith('/api/swipes/'):
            i = int(p.split('/')[3]); swiped.discard(i) if b['verdict'] == 'undo' else swiped.add(i)
            return self.out(200, {'ok': True, 'briefed': 2} if b['verdict'] == 'like' else {'ok': True})
        if p.endswith('/verdict'): decided.add(int(p.split('/')[3])); return self.out(200, {'ok': True, 'status': 'done', 'handoff': None})
        if p == '/api/tasks': return self.out(200, {'tasks': [{'id': 900 + i} for i, r in enumerate(b['agent_roles'])]})
        if p == '/api/phone/vision-board': return self.out(200, read('thumb.jpg'), 'image/jpeg')
        self.out(404, b'')
    def log_message(self, *a): pass
ThreadingHTTPServer(('127.0.0.1', 8787), H).serve_forever()
