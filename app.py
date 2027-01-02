"""KTV 伴唱製作機 1.9：視窗用 Windows 內建的網頁元件畫（ui.html），這裡負責做事"""
import os,sys,threading,queue,time,tempfile,re,traceback,json,hashlib,shutil,secrets,urllib.parse,mimetypes
from http.server import ThreadingHTTPServer,BaseHTTPRequestHandler
import engine as E
import host as H
import align as A
import subs as S
import lyrics as Y
import tube as U
VER='1.9'
JOB={'ks':'去人聲＋加字幕','k':'只去人聲','s':'只加字幕','a':'不用製作（已經做好的影片）','b':'不用製作（這是伴唱版）'}
HOME=os.environ.get('APPDATA') or os.path.expanduser('~');CONF=os.path.join(HOME,'KTVMaker.json')
CACHE=os.path.join(os.environ.get('LOCALAPPDATA') or tempfile.gettempdir(),'KTVMaker','work')
LN=dict(H.LANG);LK={v:k for k,v in H.LANG}
LOGF=os.path.join(tempfile.gettempdir(),'ktvmaker.log')
if getattr(sys,'frozen',False):  # 紀錄放在程式旁邊，寫不進去才放暫存區
    try:
        _p=os.path.join(os.path.dirname(sys.executable),'KTV伴唱製作機-紀錄.txt');open(_p,'a',encoding='utf-8').close();LOGF=_p
    except OSError:pass
def log(s):
    try:
        with open(LOGF,'a',encoding='utf-8') as f:f.write(time.strftime('%m/%d %H:%M:%S ')+str(s)+'\n')
    except OSError:pass
def conf():
    try:
        with open(CONF,encoding='utf-8') as f:return json.load(f)
    except (OSError,ValueError):return {}
def parse(f):
    """檔名「歌名-歌手-伴唱」→ 歌名、歌手、是不是伴唱版"""
    b=os.path.splitext(os.path.basename(f))[0];p=[x.strip() for x in re.sub(r'[－–—＿_]','-',b).split('-') if x.strip()];k=False
    if len(p)>1 and re.fullmatch(r'伴唱|伴奏|卡拉OK|KTV|karaoke|off ?vocal|instrumental',p[-1],re.I):k=True;p.pop()
    elif len(p)>1 and re.fullmatch(r'原唱|MV',p[-1],re.I):p.pop()
    return (p[0],'-'.join(p[1:]),k) if p else (b,'',k)
def guess(t):
    """依歌詞或歌名猜語言"""
    k=sum(A.kana(c) for c in t);h=sum('\uac00'<=c<='\ud7a3' for c in t);z=sum(A.cjk(c) for c in t);e=sum(c.isascii() and c.isalpha() for c in t)
    if k>2 and k>=z*.1:return '日語'
    if h>2 and h>=z:return '韓語'
    return '英語' if e and not z and not k else '國語'
LEXT=('.lrc','.txt')
def key(t):
    '''配對用：「歌手-歌名」和「歌名 - 歌手」、有沒有加[動態歌詞]都算同一首'''
    t=re.sub(r'動態歌詞|动态歌词|歌詞|歌词|lyrics?','',os.path.splitext(os.path.basename(t))[0],flags=re.I);t=re.sub(r'[\[\(（【「]\s*[\]\)）】」]','',t);t=re.sub(r'[－–—＿_]','-',t).replace(' ','').lower()
    return tuple(sorted(x for x in t.split('-') if x))

class Row:
    n=0
    def __init__(s,app,f,name=None):
        Row.n+=1;s.i=Row.n;s.f=f;s.src=name or f;a,b,k=parse(s.src);s.name=a;s.singer=b;s.job='b' if k else app.d['job'];s.at=0;s.touch=False;s.lang=guess(a);s.langset=False
        s.raw='';s.cred=[];s.kind='';s.st='wait';s.p=0;s.txt='等待';s.out='';s.sent=False;s.up=None;s.lines=None;s.o=dict(app.d['o']);s.box=None;s.vw=None;s.note='';s.dirty=False;s.ver=0
        try:st=os.stat(f);s.sz=st.st_size;k=f'{os.path.abspath(f)}|{st.st_size}|{st.st_mtime_ns}'
        except OSError:k=f;s.sz=0
        s.w=os.path.join(CACHE,hashlib.sha1(k.encode('utf-8','replace')).hexdigest()[:20])
    k=property(lambda s:s.job in('ks','k'));s=property(lambda s:s.job in('ks','s'))
    make=property(lambda s:s.k or s.s or os.path.splitext(s.f)[1].lower() not in H.EXT) # 主機收不下的格式要先轉檔
    ready=property(lambda s:s.st=='ok' or not s.make)
    file=property(lambda s:s.out if s.make else s.f)
    def sing(s):
        if s.job=='k':s.job='ks' # 放了歌詞就是要加字幕
    def lyr(s,raw):
        L=A.lrc(raw)
        if not L:raise E.Bad('這個檔案裡沒有歌詞')
        s.note='';s.raw=raw;s.cred=A.credits(raw)[1] or s.cred;s.kind='動態歌詞' if L[0][0] is not None else '純文字歌詞';s.lines=None
        if not s.langset:s.lang=guess(raw if any(units for units in L) else s.name)
        if s.st in('ok','bad'):s.st='wait';s.txt='等待'
    def view(s):return {'i':s.i,'n':s.name,'g':s.singer,'l':s.lang,'job':s.job,'sub':s.s,'mk':s.make,'sz':s.sz,'two':s.k and s.st=='ok','at':s.at,'ly':s.kind,'cr':s.cred,'nt':s.note,'st':s.st,'p':s.p,'txt':s.txt,'sent':s.sent,'up':s.up is not None,'pv':s.st=='ok' and os.path.exists(os.path.join(s.w,'p.wav')),'ed':bool(s.lines),'dirty':s.dirty,'ver':s.ver}

class App:
    def __init__(s):
        c=conf();s.lock=threading.RLock();s.rows=[];s.busy=False;s.cancel=False;s.closing=False;s.rem=None;s.voice=None;s.dev='';s.msg=['',0];s.window=None;s.drops=0
        s.ip=c.get('ip') or '192.168.10.124';s.host=H.Host(s.ip);s.link=None;s.songs=[];s.free=0;s.herr='';s.folder=c.get('folder') or ''
        o={**S.DF,**{k:v for k,v in (c.get('o') or {}).items() if k in S.DF}};s.d={'job':c['job'] if c.get('job') in JOB else 'ks','o':o};s.jobs=queue.Queue();s.sendq=queue.Queue();s.tubes=[];s.tubeq=queue.Queue();s.tn=0
        for f in(s.worker,s.tuber,s.sender,s.poll,s.prune):threading.Thread(target=f,daemon=True).start()
    def say(s,t):s.msg=[t,s.msg[1]+1]
    def save(s):
        try:
            with open(CONF,'w',encoding='utf-8') as f:json.dump({'ip':s.ip,'folder':s.folder,**s.d},f)
        except OSError as e:log(e)
    def prune(s):
        """去人聲的結果留著，重新輸出才快；只留最近 15 首"""
        try:
            L=sorted((os.path.join(CACHE,x) for x in os.listdir(CACHE)),key=os.path.getmtime,reverse=True)
            for x in L[15:]:shutil.rmtree(x,ignore_errors=True)
        except OSError:pass
    def row(s,i):
        r=next((x for x in s.rows if x.i==int(i)),None)
        if not r:raise E.Bad('這首已經不在清單裡')
        return r
    # ---- 加檔案 ----
    def add(s,fs,names=None):
        L=[]
        for k,f in enumerate(fs):
            if os.path.isdir(f):L+=[(os.path.join(f,x),None) for x in sorted(os.listdir(f))]
            else:L.append((f,(names or {}).get(f)))
        n=0;ly=[]
        for f,nm in L:
            e=os.path.splitext(f)[1].lower()
            if e in LEXT:ly.append((f,nm))
            elif e in E.EXT and not any(x.f==f and x.st!='ok' for x in s.rows):s.rows.append(Row(s,f,nm));n+=1
        lost=[]
        ly.sort(key=lambda x:'動態' not in x[0] and '动态' not in x[0])
        done=set()
        for f,nm in ly:
            k=key(nm or f);m=[x for x in s.rows if x.i not in done and x.st!='run' and key(x.src)==k]
            if not m and len(ly)==1:m=[x for x in s.rows if not x.kind and x.st!='run'];m=m if len(m)==1 else []
            if not m and any(x.i in done and key(x.src)==k for x in s.rows):continue # 同一首有兩份歌詞，動態的優先
            if not m:lost.append(os.path.basename(nm or f));continue
            try:
                with open(f,'rb') as h:raw=A.text(h.read(2000000))
                for x in m:x.lyr(raw);x.sing();done.add(x.i)
            except (E.Bad,OSError) as e:s.say(f'{os.path.basename(nm or f)}：{e}')
        # 影片在、歌詞也在同一個資料夾：自動配對
        for x in s.rows:
            if not x.kind and x.st=='wait' and x.f==x.src:
                d=os.path.dirname(x.f)
                try:q=[y for y in os.listdir(d) if y.lower().endswith(LEXT) and key(y)==key(x.f)]
                except OSError:q=[]
                for y in sorted(q,key=lambda y:('動態' not in y and '动态' not in y,not y.lower().endswith('.lrc'))):
                    try:
                        with open(os.path.join(d,y),'rb') as h:x.lyr(A.text(h.read(2000000)))
                        break
                    except (E.Bad,OSError):pass
        if lost:s.say('找不到同檔名的影片：'+'、'.join(lost[:3])+'。請在那首歌按「選歌詞檔」')
        elif not n and not ly and L:s.say('這些檔案不是影片或歌詞，沒有加入')
    # ---- YouTube ----
    def tuber(s):
        """一支一支抓；抓好就填歌名歌手、找歌詞，等使用者確認"""
        while True:
            q=s.tubeq.get()
            if q['x'] or s.closing:continue
            q['st']='run'
            def cb(p,m):q['p']=p;q['txt']=f'{m} {p*100:.0f}%' if p else m+'…'
            stop=lambda:q['x'] or s.closing
            try:
                f,d=U.fetch('https://www.youtube.com/watch?v='+q['v'],os.path.join(os.path.expanduser('~'),'Videos','KTV原始影片'),cb,stop,log);t=str(d.get('title') or '');n,g=U.title(t,d);q['p']=.98;q['txt']='找歌詞…'
                x=Row(s,f,t or f);x.name=n or t;x.singer=g;x.lang=guess(x.name);log(f'YouTube {q["v"]} {t} -> {n} / {g}')
                if x.job=='b':x.job='ks'
                try:
                    L=Y.search(x.name,x.singer,float(d.get('duration') or 0));top=L[0] if L else None
                    if not top and x.singer:
                        L=Y.search(x.singer,x.name,float(d.get('duration') or 0));top=L[0] if L else None
                        if top and Y.norm(top['n'])==Y.norm(x.singer):x.name,x.singer=x.singer,x.name # 標題是「歌名 - 歌手」
                        else:top=None
                    if top:
                        x.lyr(top['text']);x.sing();k=abs(top['dur']-float(d.get('duration') or 0)) if top['dur'] else 0;x.note='歌詞是自動找的，請按「換一份歌詞」看內容對不對'+(f'。這份和影片長度差 {k:.0f} 秒，要特別留意' if k>4 else '')
                    else:x.note='沒找到歌詞。請確認歌名和歌手，再按「上網找歌詞」，或自己貼上'
                except (Y.Err,E.Bad) as e:x.note=f'歌詞沒找成：{e}'
                with s.lock:
                    if stop():continue
                    if not any(y.f==f and y.st!='ok' for y in s.rows):s.rows.append(x)
                    s.tubes=[y for y in s.tubes if y is not q]
                s.say(f'「{x.name}」抓好了，請確認歌名、歌手和歌詞')
            except U.Stop:q['st']='bad'
            except U.Err as e:q['st']='bad';q['txt']=str(e);log(f'YouTube {q["v"]} {e}')
            except Exception as e:log(traceback.format_exc());q['st']='bad';q['txt']='空間不夠' if getattr(e,'errno',0)==28 else '沒抓成：'+str(e)[:80]
    # ---- 製作 ----
    def dest(s,x):
        if s.folder:return s.folder
        return os.path.join(os.path.dirname(x.f),'KTV成品') if x.f==x.src else os.path.join(os.path.expanduser('~'),'Videos','KTV成品')
    def remover(s):
        if s.rem is None:s.dev='正在準備…';s.rem=E.Remover(log,'--cpu' in sys.argv)
        s.dev='使用'+('顯示卡加速' if s.rem.dev=='顯示卡' else ' CPU（沒有可用的顯示卡加速）');return s.rem
    def model(s):
        if s.voice is None:s.voice=A.Model()
        return s.voice
    def start(s,L,mode='all'):
        with s.lock:
            for x in L:x.st='queue';x.p=0;x.txt='排隊中'
            s.cancel=False
            for x in L:s.jobs.put((x,mode))
    def worker(s):
        while True:
            x,mode=s.jobs.get()
            if x not in s.rows:continue
            if s.cancel:x.st='ok' if x.out else 'wait';x.txt='已停止';continue
            s.busy=True;t=time.time();x.st='run';x.txt='準備中'
            try:s.one(x,mode,t)
            except E.Stop:x.st='ok' if x.out else 'wait';x.txt='已停止'
            except E.Bad as e:log(f'{x.f} {e}');x.st='bad';x.txt=str(e)
            except Exception as e:log(traceback.format_exc());x.st='bad';x.txt='空間不夠' if getattr(e,'errno',0)==28 else '出錯了：'+str(e)[:80]
            s.busy=False
    def wide(s,x,i=None):
        if x.vw is None:x.vw=E.area(x.f,i or E.check(x.f))
        return x.vw
    def one(s,x,mode,t):
        i=E.check(x.f);os.makedirs(x.w,exist_ok=True);os.utime(x.w);kar=x.k and not i['two'];sub=x.s and bool(x.kind);need=sub and (x.lines is None or mode=='align');stop=lambda:s.cancel or s.closing
        have=os.path.exists(os.path.join(x.w,'k.f32')) and os.path.exists(os.path.join(x.w,'v.npy'));a=0 if have or not (kar or need) else .6;b=.12 if need else 0
        def cb(lo,hi):
            def f(p,m):
                p=lo+(hi-lo)*p;e=time.time()-t;left=''
                if p>.12 and e>4:z=int(e/p*(1-p));left=f'，剩 {z//60} 分 {z%60} 秒' if z>=60 else f'，剩 {z} 秒'
                x.p=p;x.txt=f'{m} {p*100:.0f}%{left}'
            return f
        if a:E.split(x.f,i,True,True,x.w,s.remover,cb(0,a),stop)
        if need:
            import numpy as np
            f=cb(a,a+b);f(0,'對時');old=[l for l in x.lines if l.get('s',True)] if x.lines else None
            L=[(None,l['t']) for l in old] if old and mode=='align' else A.lrc(x.raw)
            r,off=A.align(s.model(),np.load(os.path.join(x.w,'v.npy')),L,x.lang,lambda p:f(p,'對時'))
            if not any(l['s'] for l in r):raise E.Bad('歌詞和這支影片對不起來，請確認是同一首歌')
            for l in r:l['d']=0
            x.lines=S.split(r,x.o['fs'],s.wide(x,i));x.ver+=1;log(f"對時 {x.name} {len(r)} 句，沒把握 {sum(l['w'] and l['s'] for l in r)}，沒唱到 {sum(not l['s'] for l in r)}，動態歌詞差 {off}")
            if x.box is None:
                f(1,'找原有字幕');q=E.oldsub(x.f);x.box=q or 0
                if q and not x.touch:x.o['bx']=True;x.o['btp']=int(max(50,min(90,q-3)))
            if stop():raise E.Stop()
        if mode=='align':x.st='ok' if x.out else 'wait';x.p=0;x.dirty=True;x.txt='已重新對時，按「重新輸出」才會存進影片' if x.out else '已重新對時';s.say('已重新對時');return
        d=s.dest(x);os.makedirs(d,exist_ok=True);o=x.out if x.out and mode=='again' and os.path.dirname(x.out)==d and os.path.basename(x.out)==(E.clean(x.name)+('-'+E.clean(x.singer) if E.clean(x.singer) else ''))+'.mp4' else E.outname(d,x.name,x.singer,x.f)
        E.write(x.f,o,i,kar,x.w,cb(a+b,1),stop,{'lines':[dict(l) for l in x.lines],'o':dict(x.o),'name':x.name,'singer':x.singer,'cred':x.cred,'vw':s.wide(x,i)} if sub else None)
        x.out=o;x.dirty=False;x.sent=False;x.at+=1;x.st='ok';x.p=1;e=int(time.time()-t);w=sum(bool(l.get('w')) and l.get('s',True) for l in x.lines or []) if sub else 0;m=[l['t'] for l in x.lines or [] if not l.get('s',True)] if sub else [];log(f'{x.f} -> {o} {e} 秒')
        x.txt=(f'完成，花了 {e//60} 分 {e%60} 秒' if e>59 else f'完成，花了 {e} 秒')+(f'。有 {w} 句沒把握，請先聽這幾句' if w else '')+(f'。有 {len(m)} 句影片裡好像沒唱，沒放進去：{"、".join(m[:2])}{"…" if len(m)>2 else ""}' if m else '')
    # ---- 主機 ----
    def load(s):
        h=s.host
        try:j=h.songs();e=''
        except H.Err as x:j=None;e=str(x)
        except Exception as x:log(traceback.format_exc());j=None;e=str(x)
        if h is s.host:
            s.link=j is not None;s.herr=e
            if j:s.songs=j['songs'];s.free=j.get('free',0)
    def poll(s):
        while True:s.load();time.sleep(15)
    def send(s,L,rep={}):
        for x in L:
            if not x.ready or x.up is not None or not x.file:continue
            x.up=0;x.p=0;x.txt='等待傳到主機';s.sendq.put((x,bool(rep.get(x.i,True))))
    def sender(s):
        while True:
            x,rep=s.sendq.get();kind='b' if x.job=='b' else 'a';n,g=x.name.strip(),x.singer.strip()
            def cb(p):x.p=p;x.txt=f'傳到主機 {p*100:.0f}%' if p<1 else '主機存檔中…'
            try:
                if not os.path.exists(x.file):raise H.Err('影片檔案不見了')
                same=lambda y:y['name'].strip().lower()==n.lower() and y['singer'].strip().lower()==g.lower()
                hs=[y for y in s.host.songs()['songs'] if same(y)];join=any(not y.get(kind) for y in hs)
                # 主機會把同名的原唱版和伴唱版合成一首，那一首不能刪
                old=[y['no'] for y in hs if y.get(kind)] if rep and not join else []
                if kind=='b' and rep and any(y.get('a') and y.get('b') for y in hs):raise H.Err('主機上那首已經有伴唱版了。要換的話，請先到「主機上的歌」刪掉它')
                j=s.host.send(x.file,n,g,LK[x.lang],cb,lambda:s.closing,kind)
                if j:
                    left=0
                    for no in old: # 新的傳好了才刪舊的
                        try:s.host.delete(no)
                        except H.Err as e:left+=1;log(f'刪舊的 {n} {e}')
                    x.sent=True;w=j.get('warn') or '';log(f'傳到主機 {n} {g}，取代 {len(old)-left}')
                    x.txt='已傳到主機'+('，和主機上同名的那首合成一首了' if join else '')+('，已取代舊的' if old and not left else '')+('，但舊的那首正在播或在已點裡，沒刪掉' if left else '')+('，但'+w if w else '')
            except H.Err as e:log(f'傳到主機失敗 {n} {e}');x.txt='沒傳成：'+str(e)
            except Exception as e:log(traceback.format_exc());x.txt='沒傳成：'+str(e)[:80]
            x.up=None;s.load()
    def sample(s,x):
        """還沒對時：先排出大概的時間，只用來看字幕的樣子"""
        if not x.raw:return []
        L=A.lrc(x.raw);out=[]
        for k,(t,w) in enumerate(L):
            a=8+k*4+(k//8)*8 if t is None else max(0,t);n=L[k+1][0] if k+1<len(L) and L[k+1][0] is not None else a+3.6
            b=a+max(.8,min(6,n-a-.1));out.append({'t':w,'a':a,'b':b,'u':S.spread(w,a,b),'w':False,'s':True,'d':0})
        return S.split(out,x.o['fs'],s.wide(x))
    # ---- 視窗送來的指令 ----
    def state(s):return {'rows':[x.view() for x in s.rows],'busy':s.busy or not s.jobs.empty(),'dev':s.dev,'msg':s.msg,'d':s.d,'folder':s.folder,'ip':s.ip,'link':s.link,'herr':s.herr,'songs':s.songs,'free':s.free,'drops':s.drops,'yt':[{k:q[k] for k in('i','v','st','p','txt')} for q in s.tubes],'langs':[n for _,n in H.LANG],'ver':VER}
    def dialog(s,kind,**k):
        import webview
        if not s.window:raise E.Bad('請把檔案拖進來')
        D=getattr(webview,'FileDialog',None);t={'open':D.OPEN if D else webview.OPEN_DIALOG,'folder':D.FOLDER if D else webview.FOLDER_DIALOG}[kind]
        return list(s.window.create_file_dialog(t,**k) or [])
    def do(s,c,p):
        if c=='state':return s.state()
        if c=='pick':s.add(s.dialog('open',allow_multiple=True,file_types=('影片和歌詞 ('+';'.join('*'+e for e in E.EXT+LEXT)+')','所有檔案 (*.*)')))
        elif c=='paths':s.add(p['f'])
        elif c=='yt':
            V=U.ids(str(p['u'])[:20000])
            if not V:raise E.Bad('這不是 YouTube 影片的網址。請貼像 https://youtu.be/… 這樣的網址')
            for v in V[:20]:
                if any(q['v']==v and q['st']!='bad' for q in s.tubes):continue
                s.tubes=[q for q in s.tubes if q['v']!=v];s.tn+=1;q={'i':s.tn,'v':v,'st':'queue','p':0,'txt':'排隊中','x':False};s.tubes.append(q);s.tubeq.put(q)
        elif c=='ytx':
            for q in s.tubes:
                if q['i']==int(p['i']):q['x']=True
            s.tubes=[q for q in s.tubes if q['i']!=int(p['i'])]
        elif c=='folder':
            f=s.dialog('folder')
            if f:s.folder=f[0];s.save()
        elif c=='opt':
            if p['k']!='job' or p['v'] not in JOB:raise E.Bad('沒有這個選項')
            s.d['job']=p['v']
            for x in s.rows:
                if x.st in('wait','bad') and x.up is None and not x.sent and x.job!='b':x.job=p['v'];x.st='wait';x.txt='等待'
            s.save()
        elif c=='set':
            x=s.row(p['i']);k={'n':'name','g':'singer','l':'lang','job':'job'}[p['k']]
            if x.st in('run','queue') or x.up is not None:raise E.Bad('這首正在處理，等一下再改')
            if k=='lang':
                if p['v'] not in LK:raise E.Bad('沒有這個語言')
                x.langset=True
            if k=='job':
                if p['v'] not in JOB:raise E.Bad('沒有這個選項')
                if x.job!=p['v']:x.st='wait';x.txt='等待';x.p=0;x.dirty=x.sent=False
            if k in('name','singer') and x.st=='ok' and x.o['tt'] and x.s and x.lines:x.dirty=True
            setattr(x,k,p['v'])
            if x.sent and k in('name','singer','lang'):x.sent=False;x.txt='改過了，要再傳一次到主機'
        elif c=='swap':
            x=s.row(p['i'])
            if x.st in('run','queue') or x.up is not None:raise E.Bad('這首正在處理，等一下再改')
            x.name,x.singer=x.singer,x.name;x.sent=False;x.dirty=x.dirty or x.st=='ok' and bool(x.lines)
        elif c=='rm':
            x=s.row(p['i'])
            if x.st=='run' or x.up is not None:raise E.Bad('這首正在處理，先按停止')
            s.rows.remove(x)
        elif c=='clear':s.rows=[x for x in s.rows if not x.sent or x.up is not None or x.dirty]
        elif c=='lyrfile':
            f=s.dialog('open',file_types=('歌詞 (*.lrc;*.txt)','所有檔案 (*.*)'))
            if f:
                with open(f[0],'rb') as h:s.row(p['i']).lyr(A.text(h.read(2000000)))
                s.row(p['i']).sing()
        elif c=='lyrtext':
            x=s.row(p['i'])
            if x.st in('run','queue'):raise E.Bad('這首正在處理，等一下再改')
            out=x.out;ed=x.lines is not None;x.lyr(p['t']);x.sing()
            if ed and p.get('go'):x.out=out;s.start([x],'align')
        elif c=='find':
            x=s.row(p['i'])
            try:d=E.probe(x.f)['dur']
            except Exception:d=0
            return {'dur':d,'L':Y.search(str(p['n']),str(p['g']),d)}
        elif c=='cred':
            x=s.row(p['i'])
            if x.st in('run','queue'):raise E.Bad('這首正在處理，等一下再改')
            x.cred=[(str(k).strip()[:40],str(v).strip()[:200]) for k,v in p['c'] if str(k).strip() and str(v).strip()][:24]
            if x.st=='ok' and x.o['tt'] and x.s and x.lines:x.dirty=True;x.sent=False
        elif c=='span':
            x=s.row(p['i']);f=os.path.join(x.w,'v.npy')
            if x.st in('run','queue') or p['ver']!=x.ver:raise E.Bad('這首正在處理，等一下再試')
            if not x.lines or not os.path.exists(f):raise E.Bad('要先製作一次，才能重新聽')
            a,b=int(p['a'])-1,int(p['b'])-1;t0,t1=float(p['t0']),float(p['t1'])
            if not 0<=a<=b<len(x.lines):raise E.Bad(f'第幾句要在 1 到 {len(x.lines)} 之間，前面的不能比後面大')
            if t1-t0<.5*(b-a+1):raise E.Bad('結束時間要比開始時間晚，而且要夠唱完這幾句')
            if t1-t0>180:raise E.Bad('一次最多重聽 3 分鐘')
            import numpy as np
            v=np.load(f)
            if t0<0 or t1>len(v)/A.SR+1:raise E.Bad('時間超過影片的長度')
            r=A.chant(s.model(),v,[l['t'] for l in x.lines[a:b+1]],x.lang,[(t0,t1)]*(b-a+1))
            if not r:raise E.Bad('這段時間太短，放不下這幾句')
            if p['ver']!=x.ver or x.st in('run','queue'):raise E.Bad('這首剛才改過了，請再試一次')
            L=[dict(l) for l in x.lines];L[a:b+1]=[{**l,'d':0} for l in r]
            for l in L[:a]+L[b+1:]: # 其他句子如果剛好落在這段裡，位置本來就是錯的
                if l['s'] and t0+.3<(l['a']+l['b'])/2<t1-.3:l.update(s=False,u=[],a=0,b=0,w=True)
            A.trim(L);x.lines=L;x.ver+=1;x.dirty=x.dirty or x.st=='ok';x.sent=x.sent and not x.dirty;log(f"重聽 {x.name} 第 {a+1} 到 {b+1} 句 {t0:.1f}-{t1:.1f}");s.say('這一段重新排好了，請從第一句播來聽聽看')
        elif c=='start':
            L=[x for x in s.rows if x.make and x.st in('wait','bad')]
            if not L:raise E.Bad('沒有要製作的歌')
            if any(not E.clean(x.name) for x in L):raise E.Bad('有歌名是空白的，請先填好')
            q=[x for x in L if x.s and not x.kind]
            if q:raise E.Bad(f'「{q[0].name}」還沒放歌詞。放好歌詞，或把「要做什麼」改成不加字幕')
            s.start(L)
        elif c=='stop':s.cancel=True
        elif c=='again':
            x=s.row(p['i'])
            if x.st in('run','queue'):raise E.Bad('這首正在處理')
            if not E.clean(x.name):raise E.Bad('歌名是空白的，請先填好')
            s.start([x],'again')
        elif c=='realign':
            x=s.row(p['i'])
            if x.st in('run','queue'):raise E.Bad('這首正在處理')
            s.start([x],'align')
        elif c=='edit':
            x=s.row(p['i']);made=x.lines is not None;return {'lines':x.lines if made else s.sample(x),'made':made,'job':x.job,'o':x.o,'n':x.name,'g':x.singer,'cr':x.cred,'ver':x.ver,'st':x.st,'raw':x.raw,'box':x.box,'vw':s.wide(x)}
        elif c=='save':
            x=s.row(p['i'])
            if x.st in('run','queue') or p['ver']!=x.ver:raise E.Bad('這首正在處理，剛才的修改沒有存到')
            if p['o'].get('bx')!=x.o['bx'] or p['o'].get('btp')!=x.o['btp']:x.touch=True
            x.o={**x.o,**{k:type(S.DF[k])(v) if not isinstance(S.DF[k],float) else float(v) for k,v in p['o'].items() if k in S.DF}}
            if x.lines is not None and p.get('lines') is not None:x.lines=[{'t':str(l['t']),'a':float(l['a']),'b':float(l['b']),'u':l['u'],'w':bool(l.get('w')),'s':bool(l.get('s',True)),'d':float(l.get('d',0))} for l in p['lines']]
            x.dirty=x.dirty or x.st=='ok';x.sent=x.sent and not x.dirty
        elif c=='all':
            x=s.row(p['i'])
            for y in s.rows:
                if y is not x and y.st not in('run','queue') and y.up is None:
                    y.o={**x.o,'bx':y.o['bx'],'btp':y.o['btp']}
                    if y.st=='ok' and y.s:y.dirty=True;y.sent=False
        elif c=='retext':l=p['l'];return {'u':S.retext(l,p['t'])}
        elif c=='default':s.d['o']={**s.d['o'],**{k:v for k,v in p['o'].items() if k in S.DF and k not in('bx','btp')}};s.save()
        elif c=='detect':
            x=s.row(p['i'])
            if p.get('auto') and x.box is not None:return {'top':x.box,'o':None}
            q=E.oldsub(x.f);x.box=q or 0
            if p.get('auto') and q and not x.touch and x.st not in('run','queue'):x.o={**x.o,'bx':True,'btp':int(max(50,min(90,q-3)))};return {'top':q,'o':{'bx':True,'btp':x.o['btp']}}
            return {'top':q,'o':None}
        elif c=='open':
            d=[s.dest(x) for x in s.rows if x.out]
            if not d or not os.path.isdir(d[-1]):raise E.Bad('還沒有做好的影片')
            os.startfile(d[-1])
        elif c=='send':
            rep={int(z['i']):bool(z['rep']) for z in p['L']};L=[s.row(i) for i in rep]
            if any(not E.clean(x.name) for x in L):raise E.Bad('有歌名是空白的，請先填好')
            if any(x.dirty for x in L):raise E.Bad('有歌改過還沒重新輸出，請先按「重新輸出」')
            L=[x for x in L if x.ready and not x.sent]
            if not L:raise E.Bad('沒有可以傳的歌')
            s.send(L,rep)
        elif c=='ip':
            a=re.sub(r'^https?://','',str(p['v']).strip()).split('/')[0].split(':')[0]
            if not H.okip(a):raise E.Bad('位址不對，要像 192.168.10.124')
            s.ip=a;s.host=H.Host(a);s.link=None;s.save();s.load()
        elif c=='hload':s.load()
        elif c=='hset':
            y=next((y for y in s.songs if y['no']==p['no']),None)
            if not y:raise E.Bad('主機上找不到這首，請重新整理')
            if not E.clean(p['n']):raise E.Bad('歌名不能空白')
            y={**y,'lr':bool(p.get('lr',y.get('lr')))};s.host.set(y,p['n'].strip(),p['g'].strip(),LK[p['l']]);s.load()
        elif c=='hdel':s.host.delete(p['no']);s.load()
        else:raise E.Bad('不認得的指令')
        return s.state()

KEY=secrets.token_urlsafe(18)
class Web(BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1';app=None
    def log_message(s,*a):pass
    def out(s,b,t='application/json; charset=utf-8',code=200,h=()):
        s.send_response(code);s.send_header('Content-Type',t);s.send_header('Content-Length',str(len(b)));s.send_header('Cache-Control','no-store')
        for k,v in h:s.send_header(k,v)
        s.end_headers()
        if s.command!='HEAD':s.wfile.write(b)
    def ok(s):
        u=urllib.parse.urlparse(s.path);s.q=dict(urllib.parse.parse_qsl(u.query));s.u=u.path
        if s.headers.get('Host','').split(':')[0]!='127.0.0.1' or not secrets.compare_digest(s.q.get('key',''),KEY):s.close_connection=True;s.out(b'{}',code=403);return False
        return True
    def do_GET(s):
        if not s.ok():return
        try:
            if s.u=='/':
                with open(A.res('ui.html'),encoding='utf-8') as f:s.out(f.read().replace('%KEY%',KEY).encode(),'text/html; charset=utf-8')
            elif s.u.startswith('/font/') and s.u[6:] in S.FONTS:s.file(A.res(s.u[6:]),'font/ttf')
            elif s.u=='/pv':s.file(os.path.join(s.app.row(s.q['i']).w,'p.wav'),'audio/wav')
            elif s.u=='/src':x=s.app.row(s.q['i']);s.file(x.f,mimetypes.guess_type(x.f)[0] or 'video/mp4')
            elif s.u=='/proxy':s.file(s.proxy(s.app.row(s.q['i'])),'video/mp4')
            elif s.u=='/out':x=s.app.row(s.q['i']);s.file(x.file,'video/mp4')
            elif s.u=='/kar':x=s.app.row(s.q['i']);s.file(s.small(x,f'kar{int(os.path.getmtime(x.out))}.m4a',['-i',x.out,'-map','0:a:1','-c','copy','-f','mp4']),'audio/mp4')
            elif s.u=='/th':
                x=s.app.row(s.q['i']);f=x.file or x.f
                try:s.file(s.small(x,f'th{int(os.path.getmtime(f))}.jpg',['-ss',f"{E.probe(f)['dur']*.3:.2f}",'-i',f,'-frames:v','1','-vf','scale=320:-2','-f','mjpeg']),'image/jpeg')
                except E.Bad:s.out(b'',code=404)
            else:s.out(b'',code=404)
        except (ConnectionError,TimeoutError):s.close_connection=True
        except Exception:log(traceback.format_exc());s.close_connection=True
    pl=threading.Lock()
    def small(s,x,n,a):
        with s.pl:
            os.makedirs(x.w,exist_ok=True);o=os.path.join(x.w,n);return o if os.path.exists(o) else E.grab(a,o)
    def proxy(s,x):
        """視窗播不了的格式：轉一份小的來預覽"""
        import subprocess
        with s.pl:
            o=os.path.join(x.w,'proxy.mp4');os.makedirs(x.w,exist_ok=True)
            if not os.path.exists(o):
                subprocess.run([E.ffmpeg(),'-y','-v','error','-i',x.f,'-map','0:v:0','-map','0:a:0','-vf','scale=-2:480','-c:v','libx264','-preset','ultrafast','-pix_fmt','yuv420p','-g','30','-c:a','aac','-ac','2','-movflags','+faststart','-f','mp4',o+'.t'],stdin=subprocess.DEVNULL,**E.NOWIN);os.replace(o+'.t',o)
            return o
    def file(s,f,t):
        n=os.path.getsize(f);a,b=0,n-1;m=re.match(r'bytes=(\d*)-(\d*)$',s.headers.get('Range',''))
        if m and (m[1] or m[2]):
            if m[1]:a=int(m[1]);b=min(n-1,int(m[2])) if m[2] else n-1
            else:a=max(0,n-int(m[2]))
        if a>b:return s.out(b'',code=416,h=[('Content-Range',f'bytes */{n}')])
        s.send_response(206 if m else 200);s.send_header('Content-Type',t);s.send_header('Accept-Ranges','bytes');s.send_header('Content-Length',str(b-a+1))
        if m:s.send_header('Content-Range',f'bytes {a}-{b}/{n}')
        s.end_headers()
        with open(f,'rb') as h:
            h.seek(a);left=b-a+1
            while left>0:
                k=h.read(min(1<<18,left))
                if not k:break
                s.wfile.write(k);left-=len(k)
    def do_POST(s):
        n=int(s.headers.get('Content-Length') or 0)
        if not s.ok():return
        try:
            if s.u=='/upload': # 拖進來卻拿不到檔案位置時，改成複製一份
                nm=re.sub(r'[\\/:*?"<>|\x00-\x1f]',' ',os.path.basename(s.q['name']));d=os.path.join(tempfile.gettempdir(),'KTVMaker-拖進來',secrets.token_hex(4));os.makedirs(d);f=os.path.join(d,nm)
                with open(f,'wb') as h:
                    while n>0:
                        k=s.rfile.read(min(1<<18,n))
                        if not k:break
                        h.write(k);n-=len(k)
                r=f
            else:
                c=s.u.rsplit('/',1)[-1];p=json.loads(s.rfile.read(n) or b'{}')
                if c=='uploaded':s.app.add(p['f'],{f:os.path.basename(f) for f in p['f']});r=s.app.state()
                else:r=s.app.do(c,p)
            b=json.dumps({'ok':True,'r':r},ensure_ascii=False).encode()
        except (E.Bad,H.Err,Y.Err) as e:b=json.dumps({'ok':False,'e':str(e)},ensure_ascii=False).encode()
        except Exception as e:log(traceback.format_exc());b=json.dumps({'ok':False,'e':'出錯了：'+str(e)[:80]},ensure_ascii=False).encode()
        try:s.out(b)
        except ConnectionError:pass
def serve():
    a=App();Web.app=a;v=ThreadingHTTPServer(('127.0.0.1',int(os.environ.get('KTVM_UI','0'))),Web);v.daemon_threads=True;threading.Thread(target=v.serve_forever,daemon=True).start();return a,f'http://127.0.0.1:{v.server_port}/?key={KEY}'

def cli():
    """--cli 影片 成品 [歌詞]：不開視窗，測試用"""
    t=time.time();r=[]
    def rm():
        if not r:r.append(E.Remover(log,'--cpu' in sys.argv))
        return r[0]
    P=[x for x in sys.argv[2:] if not x.startswith('--')];src,dst=P[:2]
    if len(P)<3:E.make(src,dst,'--plain' not in sys.argv,rm,lambda p,m:None,lambda:False,dst+'.wav')
    else:
        import numpy as np
        i=E.check(src);w=tempfile.mkdtemp()
        with open(P[2],'rb') as f:raw=A.text(f.read())
        n,g,_=parse(src);E.split(src,i,True,True,w,rm,lambda p,m:None,lambda:False);L,off=A.align(A.Model(),np.load(os.path.join(w,'v.npy')),A.lrc(raw),guess(raw));L=S.split(L);o=dict(S.DF);q=E.oldsub(src)
        if q:o['bx']=True;o['btp']=int(q-3)
        E.write(src,dst,i,True,w,lambda p,m:None,lambda:False,{'lines':L,'o':o,'name':n,'singer':g,'cred':A.credits(raw)[1]});log(f"字幕 {sum(l['s'] for l in L)} 句，沒把握 {sum(l['s'] and l['w'] for l in L)}，原字幕 {q}")
    log(f'CLI 完成 {time.time()-t:.0f} 秒 {r[0].dev if r else ""}')
def main():
    log('啟動 '+VER);a,url=serve()
    try:
        import webview
        from webview.dom import DOMEventHandler
        try:import ctypes;ctypes.windll.shcore.SetProcessDpiAwareness(1)
        except Exception:pass
        w=a.window=webview.create_window('KTV 伴唱製作機',url,width=1320,height=820,min_size=(900,560),background_color='#16081f',text_select=True)
        def drop(e):
            f=[x.get('pywebviewFullPath') for x in (e.get('dataTransfer') or {}).get('files',[])];f=[x for x in f if x and os.path.exists(x)]
            if f:a.drops+=1;a.add(f)
        def ready():
            try:w.dom.document.events.drop+=DOMEventHandler(drop,True,False)
            except Exception:log(traceback.format_exc())
        def closing():
            n='還在製作中，要停止並關閉嗎？' if a.busy else '還有歌正在傳到主機，要停止並關閉嗎？' if any(x.up is not None for x in a.rows) else ''
            if n and not a.closing and not w.create_confirmation_dialog('KTV 伴唱製作機',n):return False
            a.closing=a.cancel=True
        w.events.loaded+=ready;w.events.closing+=closing
        try:
            import pyi_splash;pyi_splash.close()
        except Exception:pass
        webview.start(lambda:shots(a,w) if '--shot' in sys.argv else None,private_mode=False,storage_path=os.path.join(os.path.dirname(CACHE),'web'))
    except Exception:
        log('視窗開不起來，改用瀏覽器：'+traceback.format_exc())
        try:
            import pyi_splash;pyi_splash.close()
        except Exception:pass
        import webbrowser;webbrowser.open(url)
        while True:time.sleep(1)
    a.closing=a.cancel=True;t=time.time()
    while (a.busy or any(q['st']=='run' for q in a.tubes)) and time.time()-t<8:time.sleep(.05)
    os._exit(0)
def shots(a,w):
    """自動測試：真的跑一輪再截圖"""
    from PIL import ImageGrab
    k=sys.argv.index('--shot');d=sys.argv[k+1];bad=[]
    def G(n):
        time.sleep(1.2)
        try:ImageGrab.grab().save(os.path.join(d,n+'.png'))
        except Exception as e:log(f'截圖 {e}')
    def ck(n,b):log(('通過：' if b else '沒過：')+n);bad.extend([] if b else [n])
    def wait(f,t=600):
        e=time.time()+t
        while time.time()<e:
            try:
                if f():return True
            except Exception as x:log(f'再等一下：{x}')
            time.sleep(.3)
        return False
    try:
        js=w.evaluate_js;R=lambda q:wait(lambda:js(q),40)
        ck('視窗有畫面',wait(lambda:js('!!window.READY'),120));a.add(sys.argv[k+2:]);x=next(x for x in a.rows if x.kind);ck('歌詞自動配對',True);time.sleep(1)
        for y in a.rows:
            if y is not x:a.do('set',{'i':y.i,'k':'job','v':'k'})
        G('1');js(f'goto(2);openEd({x.i},false)');ck('製作前預覽有畫面',R('vd.readyState>=2&&vd.videoWidth>0'));ck('製作前看得到字幕樣子',R('document.querySelectorAll("#sub text").length>0'));G('2')
        js('testSlide("fs",66)');ck('製作前調的大小會存',wait(lambda:x.o['fs']==66,10));js('flush();goto(1)')
        a.do('start',{});js('goto(3)');G('3');ck('做完',wait(lambda:not a.busy and a.jobs.empty() and all(y.st in('ok','bad') for y in a.rows)));log(' / '.join(f'{y.n} {y.st} {y.txt}' for y in a.rows))
        ck('有字幕的那首完成',x.st=='ok');ck('製作時用到剛才的大小',x.o['fs']==66);ck('沒有自己傳到主機',not any(y.sent for y in a.rows) and not a.songs);js('goto(4)');G('4')
        js(f'tune={x.i};openEd({x.i},true);show()');ck('成品播得出來',R('mode==="out"&&vd.readyState>=2&&vd.videoWidth>0'));js('seekTo(8)');G('5')
        js('vd.muted=true;vd.play();0');ck('成品真的在動',R('vd.currentTime>9'));js('sound("k")');ck('切到伴唱，聲音跟得上',R('au.readyState>=2&&!au.paused&&au.currentTime>0&&Math.abs(au.currentTime-vd.currentTime)<.4'));log(js('au.currentTime+" "+vd.currentTime'));js('vd.pause()')
        for q in('t','l','c','d'):js(f'setTab("{q}")');G('6'+q)
        js('testSlide("fs",70)');ck('做完再改會存',wait(lambda:x.o['fs']==70,10));ck('改了變成預覽',R('mode==="src"'));js('document.querySelector("[data-b=ro]").click()');ck('重新輸出',wait(lambda:x.st=='ok' and not x.dirty and not a.busy,120));ck('換回新的成品',R('mode==="out"&&vd.readyState>=2'));log(x.txt)
        js('document.querySelector("[data-b=ok]").click()');ck('勾選這首',R('tick.size===1&&!tune'));js('document.querySelector("[data-b=up]").click()');ck('傳到主機',wait(lambda:x.sent,60));n=len(a.songs);x.sent=False;a.do('send',{'L':[{'i':x.i,'rep':True}]});ck('同名取代，不會變兩首',wait(lambda:x.sent,60) and wait(lambda:len(a.songs)==n,20));G('7')
        js('document.getElementById("tB").click()');G('8');y=a.songs[0];a.do('hset',{'no':y['no'],'n':y['name'],'g':y['singer'],'l':'日語'});ck('主機語言直接改',str(a.songs[0]['lang'])==str(LK['日語']));a.do('hdel',{'no':y['no']});ck('主機刪除',wait(lambda:len(a.songs)==n-1,20))
    except Exception:log(traceback.format_exc());bad.append('例外')
    log(f'自動測試結束，沒過 {len(bad)}');open(os.path.join(d,'result.txt'),'w').write(str(len(bad)));os._exit(0)
if __name__=='__main__':
    if '--yt' in sys.argv: # 測試用：抓影片、找歌詞
        try:
            k=sys.argv.index('--yt');f,d=U.fetch(sys.argv[k+1],sys.argv[k+2],lambda p,m:None,lambda:False,log);log(f'抓好 {f} {os.path.getsize(f)} {E.probe(f)["video"]}')
            log('歌詞 '+str([(x['n'],x['dur'],x['timed']) for x in Y.search('止戰之殤','周杰倫',278)][:4]));sys.exit(0)
        except Exception:log(traceback.format_exc());sys.exit(1)
    if '--cli' in sys.argv:
        try:cli();sys.exit(0)
        except Exception:log(traceback.format_exc());sys.exit(1)
    main()
