"""假的雲端＋假的原廠：第一首是正在播的，沒下載的歌排隊時在背景「下載」。每次換到不是無聲的歌就記一筆「出聲」。"""
import http.server, json, subprocess, threading, time, urllib.parse
Q, LOG = [], []; mode = {'dl': True, 'lose': 0}
S = '/mnt/justlinkMedia/.jlinksrc/song'
def note(s): LOG.append(s); print(s, flush=True)
def dl(no):
    time.sleep(2); t = '/data/local/tmp/x' + no
    subprocess.run(['adb', 'shell', f'mkdir -p {S}/cloud; cp {S}/900/9000001.jlv {S}/cloud/{no}.jlv; chmod 666 {S}/cloud/{no}.jlv']); note('下載完 ' + no)
def now(why):
    if Q: note(f'原廠播 {Q[0]}（{why}）')
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def out(self, o):
        b = json.dumps(o).encode(); self.send_response(200); self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_GET(self):
        p = urllib.parse.urlparse(self.path)
        if p.path == '/log': return self.out(LOG)
        if p.path == '/mode': mode['dl'] = 'dl=1' in p.query; Q.clear(); LOG.clear(); return self.out(1)
        if p.path == '/lose': mode['lose'] = int(p.query); return self.out(1)
        self.out({'status': 200, 'result': {'items': {'song_list': [{'song_no': n} for n in Q], 'sung_list': []}}})
    def do_POST(self):
        d = json.loads(self.rfile.read(int(self.headers['Content-Length']))); p = self.path
        if p.endswith('send_song'):
            n = d['songid']
            if n.startswith('777') and mode['lose'] > 0: mode['lose'] -= 1; note('弄丟 ' + n); return self.out({'status': 200, 'message': 'ok'})
            Q.append(n); note('點 ' + n)
            if len(Q) == 1: now('沒有別的歌')
            if n.startswith('777') and mode['dl']: threading.Thread(target=dl, args=(n,)).start()
        elif p.endswith('send_remote'):
            note('遙控 ' + d['number'])
            if d['number'] == '1' and Q: Q.pop(0); now('切歌')
        elif d.get('msgtype') == 'order_del':
            note('取消 ' + d['songid']); first = Q[:1] == [d['songid']]
            if d['songid'] in Q: Q.remove(d['songid'])
            if first: now('取消')
        self.out({'status': 200, 'message': 'ok'})
http.server.ThreadingHTTPServer(('0.0.0.0', 9000), H).serve_forever()
