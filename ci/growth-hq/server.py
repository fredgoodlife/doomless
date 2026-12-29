"""Pretend Growth HQ and Prasanna Control Center for the automatic checks: made-up numbers in the real app's exact format. Also serves a few test web pages."""
import json, os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
HERE = os.path.dirname(os.path.abspath(__file__))
read = lambda n: open(os.path.join(HERE, n), 'rb').read()
import datetime
seen, swiped, decided = [], set(), set()
ORIGIN = 'http://localhost:8787'
day = lambda n: (datetime.date.today() - datetime.timedelta(days=n)).isoformat()
DAYS = [{'date': day(n), 'currency': 'EUR', 'sales': 200 + n, 'orders': 2, 'new_customers': 1, 'visits': 40, 'email_subs': 3000 - n, 'ig_followers': 4210 - n, 'ig_reach': None} for n in range(60, 0, -1)]
def task(i, title, agent, status='needs_fred', **k): return {'id': i, 'code': None, 'title': title, 'status': status, 'agent_id': agent, 'type': 'creative', 'description': '**Hook:** the empty shelf', 'assets': [], 'links': [], 'caption': None, 'publish_at': None, 'snoozed_until': None, 'score': 92, 'created_by': 'agent', **k}
TASKS = [task(1, 'Sauna blanket carousel', 'organic-social', assets=[{'url': ORIGIN + '/thumb.jpg', 'kind': 'image', 'label': 'Slide 1'}], caption='Start with one room.', publish_at='2027-01-05T07:00:00Z'),
  task(2, 'Shower filter static', 'designer', assets=[{'url': ORIGIN + '/thumb.jpg', 'kind': 'image', 'label': 'V1 4:5'}]),
  task(3, 'Top up the image credits', 'fred', type='setup'), task(4, 'Snoozed thing', 'designer', snoozed_until='2099-01-01T00:00:00Z')]
UPDATES = [{'id': 2, 'title': 'Shower filter static', 'comments': [{'id': 1, 'author': 'designer', 'body': 'Swapped the photo you asked for.', 'created_at': day(0)}]}]
BRAND = [{'key': 'voice', 'title': 'Voice and tone', 'body': '## Voice\n- Calm and plain', 'files': []}, {'key': 'assets', 'title': 'Assets', 'body': '', 'files': [{'url': ORIGIN + '/thumb.jpg', 'kind': 'image', 'label': 'logo.jpg'}]}]
idea = lambda i, hook, brand='prasanna': {'id': i, 'brand': brand, 'title': 'Idea %d' % i, 'hook': hook, 'body': 'People on Reddit keep asking this.', 'channel': 'paid', 'compliance': 'clean', 'confidence': 80, 'source_name': 'r/Biohackers', 'source_label': None, 'source_url': ORIGIN + '/page/first', 'status': 'new'}
IDEAS = [idea(1, 'Is your bathroom light the reason you are awake?'), idea(2, 'I tested my shower water.'), idea(3, 'Not on the phone', 'agency')]
SOURCES = []
IG = {'on': False}
finding = lambda i, kind, product, title, **k: {'id': i, 'product': product, 'kind': kind, 'title': title, 'detail': 'Seen again and again in reviews of other brands.', 'quote': None, 'evidence': None, 'source_label': 'Trustpilot', 'source_url': ORIGIN + '/page/first', 'use_it': None, 'status': 'new', **k}
ISSUES = [{'week': '2026-12-28', 'headline': 'Blanket buyers fear it breaks within weeks', 'summary': 'People want proof it lasts before they pay more.', 'checked': [{'source': 'Reviews', 'read': True}, {'source': 'Reddit', 'read': False}],
  'findings': [finding(1, 'pain', 'Sauna blanket', 'Stops working after a few uses', quote='It gave up on me after four evenings', evidence='11 of 40 reviews', use_it='Show how we test it.'), finding(2, 'objection', 'Sauna blanket', 'Never hot enough'), finding(3, 'science', 'Red light', 'A small effect on sleep scores', evidence='5 trials, 240 people')]},
  {'week': '2026-12-21', 'headline': 'An older headline', 'summary': 'Older.', 'checked': [], 'findings': []}]
NOTES = []
SOCIAL = {'username': 'prasanna.health', 'followers': 4210, 'posts': [{'id': '1', 'caption': 'Start with one room.', 'kind': 'image', 'image': ORIGIN + '/thumb.jpg', 'permalink': '', 'at': '2026-12-20T09:00', 'likes': 42, 'comments': 2, 'reach': 900, 'saved': None}],
  'comments': [{'id': '17900000000000001', 'text': 'Does the blanket fit a tall person?', 'username': 'lena.home', 'at': '', 'post_id': '1', 'post': 'Start with one room.', 'answered': False}]}
PAGE = '<html><body style="font-size:28px;padding:40px"><h1>%s</h1><p><a href="/page/second">Same site</a></p><p><a href="http://example.org/">Somewhere else</a></p><p><a href="https://accounts.google.com/o/oauth2/auth">Sign in with Google</a></p></body></html>'

class H(BaseHTTPRequestHandler):
    def out(self, code, body, kind='application/json', extra=()):
        if not isinstance(body, bytes): body = json.dumps(body).encode()
        self.send_response(code); self.send_header('Content-Type', kind); self.send_header('Content-Length', str(len(body)))
        for k, v in extra: self.send_header(k, v)
        self.end_headers(); self.wfile.write(body)
    def signed(self):
        ok = any(k in (self.headers.get('Cookie') or '') for k in ('glg_session=s%3Aadmin.check', 'ph_session=s%3Afred.check'))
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
        if p == '/thumb.jpg': return self.out(200, read('thumb.jpg'), 'image/jpeg')
        if p == '/ig': IG['on'] = True; return self.out(200, {})
        if p == '/seen': return self.out(200, seen)
        if p.startswith('/page/'): return self.out(200, (PAGE % ('Second page' if 'second' in p else 'First page')).encode(), 'text/html')
        if p == '/favicon.ico': return self.out(404, b'')
        if not self.signed(): return
        if p == '/api/state': return self.out(200, {'agents': [], 'tasks': TASKS, 'updates': UPDATES, 'new_ideas': sum(i['status'] == 'new' for i in IDEAS), 'events': [], 'lessons': []})
        if p == '/api/phone/numbers': return self.out(200, {'days': DAYS, 'updated_at': None})
        if p == '/api/brand': return self.out(200, {'sections': BRAND})
        if p == '/api/ideas': return self.out(200, {'ideas': IDEAS, 'sources': SOURCES})
        if p == '/api/research': return self.out(200, {'issues': ISSUES, 'notes': NOTES})
        if p == '/api/runs': return self.out(200, [{'key': 'studio', 'configured': True}, {'key': 'scout', 'configured': False}])
        if p == '/api/phone/social': return self.out(200, SOCIAL) if IG['on'] else self.out(503, {'error': "Instagram isn't connected yet"})
        if p.endswith('/swipes'):
            d = json.loads(read('swipes.json')); d['cards'] = [c for c in d['cards'] if c['id'] not in swiped]; return self.out(200, d)
        if p.endswith('/thumb'): return self.out(200, read('thumb.jpg'), 'image/jpeg')
        self.out(404, b'')
    def body(self):
        n = self.headers.get('Content-Length')
        if n: return self.rfile.read(int(n))
        out = b''
        if self.headers.get('Transfer-Encoding') == 'chunked':
            while size := int(self.rfile.readline().strip() or b'0', 16): out += self.rfile.read(size); self.rfile.readline()
            self.rfile.readline()
        return out
    def do_PUT(self): self.do_POST()
    def do_PATCH(self): self.do_POST()
    def do_DELETE(self): self.do_POST()
    def do_POST(self):
        raw = self.body(); p = self.path
        if p == '/api/uploads':
            if not self.signed(): return
            seen.append([p, {'type': self.headers.get('Content-Type'), 'size': len(raw), 'name': self.headers.get('X-Filename')}])
            return self.out(200, {'url': ORIGIN + '/thumb.jpg?' + str(len(seen)), 'kind': 'image', 'filename': self.headers.get('X-Filename')})
        b = json.loads(raw or b'{}')
        if p == '/api/login':
            if b.get('password') != 'check': return self.out(401, {'error': 'Wrong password'})
            return self.out(200, {'ok': True}, extra=[('Set-Cookie', 'glg_session=s%3Aadmin.check; Max-Age=5184000; Path=/; HttpOnly; SameSite=Lax'), ('Set-Cookie', 'ph_session=s%3Afred.check; Path=/; HttpOnly')])
        if not self.signed(): return
        seen.append([self.command + ' ' + p, b])
        if p.startswith('/api/swipes/'):
            i = int(p.split('/')[3]); swiped.discard(i) if b['verdict'] == 'undo' else swiped.add(i)
            return self.out(200, {'ok': True, 'briefed': 2} if b['verdict'] == 'like' else {'ok': True})
        parts = p.split('/')
        if p.startswith('/api/research/findings/'):
            for f in ISSUES[0]['findings']:
                if f['id'] == int(parts[4]): f['status'] = {'use': 'used', 'hide': 'hidden'}[parts[5]]
            return self.out(200, {'ok': True})
        if p == '/api/research/notes': NOTES.append({'id': len(NOTES) + 1, 'body': b['body']}); return self.out(200, NOTES[-1])
        if p.startswith('/api/research/notes/'): NOTES.clear(); return self.out(200, {'ok': True})
        if p.startswith('/api/ideas/'):
            for i in IDEAS:
                if i['id'] == int(parts[3]): i['status'] = {'approve': 'approved', 'save': 'saved', 'kill': 'killed'}[b['verdict']]
            return self.out(200, {})
        if p.startswith('/api/tasks/'):
            for t in TASKS:
                if t['id'] == int(parts[3]) and parts[4] in ('verdict', 'done'): t['status'] = {'approve': 'approved', 'edit': 'in_progress', 'kill': 'killed'}.get(b.get('verdict'), 'done')
            if parts[4] == 'seen': UPDATES.clear()
            return self.out(200, {'ok': True})
        if p == '/api/tasks': TASKS.insert(0, task(900 + len(TASKS), b['title'], b['agent_id'], 'inbox')); return self.out(200, TASKS[0])
        if p == '/api/sources': SOURCES.append({'id': len(SOURCES) + 1, 'active': True, 'ideas': 0, 'approved': 0, 'last_checked_at': None, **b}); return self.out(200, SOURCES[-1])
        if p.startswith('/api/sources/'):
            for x in SOURCES:
                if x['id'] == int(parts[3]): x.update(b)
            return self.out(200, {})
        if p.startswith('/api/brand/'):
            for x in BRAND:
                if x['key'] == parts[3]: x.update(b)
            return self.out(200, {})
        if p.startswith('/api/runs/') or p.startswith('/api/phone/social/'): return self.out(200, {'ok': True, 'id': '1'})
        if p == '/api/phone/vision-board': return self.out(200, read('thumb.jpg'), 'image/jpeg')
        self.out(404, b'')
    def log_message(self, *a): pass
ThreadingHTTPServer(('127.0.0.1', 8787), H).serve_forever()
