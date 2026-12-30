"""測試用：假裝是主機上的播放器"""
import json,time,urllib.parse
from http.server import ThreadingHTTPServer,BaseHTTPRequestHandler
S=[]
class A(BaseHTTPRequestHandler):
    def out(s,j):
        b=json.dumps(j).encode();s.send_response(200);s.send_header('Content-Length',str(len(b)));s.end_headers();s.wfile.write(b)
    def log_message(s,*a):pass
    def do_GET(s):s.out({'status':200,'ver':1,'ok':True,'free':35<<30,'songs':S})
    def do_POST(s):
        u=urllib.parse.urlparse(s.path);n=int(s.headers['Content-Length'])
        if u.path=='/mine_up':
            q=dict(urllib.parse.parse_qsl(u.query));d=0
            while d<n:d+=len(s.rfile.read(min(65536,n-d)));time.sleep(.1)
            k=q['kind'];w=next((x for x in S if x['name'].lower()==q['name'].lower() and x['singer'].lower()==q.get('singer','').lower() and not x[k]),None) # 跟主機一樣：同名又還沒有這一種的，合成一首
            if w:w[k]=True;w['size']+=n
            else:S.append({'no':f'my{int(time.time()*1000)}','name':q['name'],'singer':q.get('singer',''),'lang':q['lang'],'py':q['py'],'size':n,'t':time.time()*1000,'a':k=='a','b':k=='b','lr':False,'warn':''})
            return s.out({'status':200,'message':'ok','warn':''})
        p=json.loads(s.rfile.read(n))
        if u.path=='/mine_set':
            for x in S:
                if x['no']==p['no']:x.update(name=p['name'],singer=p['singer'],lang=p['lang'],py=p['py'],lr=bool(p.get('lr')))
        else:S[:]=[x for x in S if x['no']!=p['songid']]
        s.out({'status':200,'message':'ok'})
ThreadingHTTPServer(('127.0.0.1',8898),A).serve_forever()
