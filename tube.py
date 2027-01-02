"""貼 YouTube 網址抓影片：用官方的 yt-dlp（加 deno），第一次用時自動下載，之後自己更新。不用帳號，也不讀瀏覽器的登入資料。"""
import os,sys,re,json,time,hashlib,shutil,subprocess,tempfile,zipfile,threading,urllib.request,urllib.parse,urllib.error
import engine as E
import lyrics as Y
WIN=os.name=='nt'
DIR=os.path.join(os.environ.get('LOCALAPPDATA') or tempfile.gettempdir(),'KTVMaker','yt')
YT=os.path.join(DIR,'yt-dlp.exe' if WIN else 'yt-dlp');DENO=os.path.join(DIR,'deno.exe' if WIN else 'deno')
U1='https://github.com/yt-dlp/yt-dlp/releases/latest/download/';U2='https://github.com/denoland/deno/releases/latest/download/deno-x86_64-'+('pc-windows-msvc' if WIN else 'unknown-linux-gnu')+'.zip'
MAXS=1800;_lock=threading.Lock()
class Err(Exception):pass
class Stop(Exception):pass
def ids(t):
    """從貼上的文字找出 YouTube 影片編號；別的網站不收"""
    out=[]
    for w in re.findall(r'(?:https?://)?[\w.-]+\.(?:com|be)/\S+',t or ''):
        u=urllib.parse.urlsplit(w if '://' in w else 'https://'+w);h=(u.hostname or '').lower();v=''
        if h=='youtu.be':v=u.path[1:].split('/')[0]
        elif h in('youtube.com','www.youtube.com','m.youtube.com','music.youtube.com'):
            m=re.match(r'/(?:shorts|embed|live|v)/([^/]+)',u.path);v=m[1] if m else (urllib.parse.parse_qs(u.query).get('v') or [''])[0] if u.path=='/watch' else ''
        if re.fullmatch(r'[\w-]{11}',v) and v not in out:out.append(v)
    return out
def down(u,f,cb,stop):
    h=hashlib.sha256()
    try:
        with urllib.request.urlopen(urllib.request.Request(u,headers={'User-Agent':Y.UA}),timeout=30) as r,open(f,'wb') as o:
            n=int(r.headers.get('Content-Length') or 0);k=0
            while True:
                b=r.read(1<<18)
                if not b:break
                if stop():raise Stop()
                o.write(b);h.update(b);k+=len(b);cb(k/n if n else 0)
            if n and k!=n:raise OSError('短少')
    except OSError as e:raise Err('下載工具沒抓成，請確認電腦有上網') from e
    return h.hexdigest()
def text(u):
    try:
        with urllib.request.urlopen(urllib.request.Request(u,headers={'User-Agent':Y.UA}),timeout=30) as r:
            b=r.read(200000);return b.decode('utf-16' if b[:2] in(b'\xff\xfe',b'\xfe\xff') else 'utf-8-sig','replace')
    except OSError as e:raise Err('下載工具沒抓成，請確認電腦有上網') from e
def tools(cb,stop):
    """第一次用：從官方 GitHub 下載，核對檔案指紋才使用"""
    os.makedirs(DIR,exist_ok=True)
    if not os.path.exists(YT):
        n='yt-dlp.exe' if WIN else 'yt-dlp_linux';m=re.search(r'(?m)^([0-9a-fA-F]{64})\s+\*?'+re.escape(n)+r'\s*$',text(U1+'SHA2-256SUMS'));t=YT+'.tmp'
        if not m or down(U1+n,t,lambda p:cb(p*.35,'第一次使用，正在準備下載工具'),stop)!=m[1].lower():raise Err('下載工具的檔案不完整，請再試一次')
        os.chmod(t,0o755);os.replace(t,YT);open(os.path.join(DIR,'checked'),'w').close()
    if not os.path.exists(DENO):
        m=re.search(r'\b[0-9a-fA-F]{64}\b',text(U2+'.sha256sum'));t=os.path.join(DIR,'deno.zip')
        if not m or down(U2,t,lambda p:cb(.35+p*.65,'第一次使用，正在準備下載工具'),stop)!=m[0].lower():raise Err('下載工具的檔案不完整，請再試一次')
        with zipfile.ZipFile(t) as z,z.open(os.path.basename(DENO)) as a,open(DENO+'.tmp','wb') as b:shutil.copyfileobj(a,b)
        os.chmod(DENO+'.tmp',0o755);os.replace(DENO+'.tmp',DENO);os.remove(t)
def spawn(a):
    """製作機是單一執行檔，它的環境不能傳給 yt-dlp，不然會載到錯的元件"""
    env={k:v for k,v in os.environ.items() if not k.startswith(('_PYI','_MEI'))};env['PYINSTALLER_RESET_ENVIRONMENT']='1';me=getattr(sys,'_MEIPASS',None)
    if me:env['PATH']=os.pathsep.join(p for p in env.get('PATH','').split(os.pathsep) if os.path.normcase(p)!=os.path.normcase(me))
    fix=WIN and me
    if fix:
        import ctypes;ctypes.windll.kernel32.SetDllDirectoryW(None)
    try:return subprocess.Popen([YT]+a,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,stdin=subprocess.DEVNULL,env=env,cwd=DIR,**E.NOWIN)
    finally:
        if fix:ctypes.windll.kernel32.SetDllDirectoryW(me)
def kill(p):
    if p.poll() is None:
        if WIN:subprocess.run(['taskkill','/T','/F','/PID',str(p.pid)],capture_output=True,stdin=subprocess.DEVNULL,**E.NOWIN)
        else:p.kill()
def run(a,line,stop,limit=1800):
    p=spawn(a);end=time.time()+limit;cut=[False]
    def watch():
        while p.poll() is None:
            if stop() or time.time()>end:cut[0]=True;kill(p);return
            time.sleep(.3)
    threading.Thread(target=watch,daemon=True).start()
    for b in p.stdout:line(b.decode('utf-8','replace').rstrip())
    c=p.wait()
    if stop():raise Stop()
    if cut[0]:raise Err('等太久了，先停掉。請再試一次')
    return c
def update(force,stop,log):
    f=os.path.join(DIR,'checked')
    try:old=time.time()-os.path.getmtime(f)
    except OSError:old=1e9
    if not force and old<86400:return
    L=[]
    try:run(['--ignore-config','-U'],L.append,stop,180)
    except Err:pass
    open(f,'w').close();log('yt-dlp 更新：'+' '.join(L[-2:])[:200])
WHY=[(r'not a bot','YouTube 要求登入確認，現在抓不到。過一陣子再試，或自己準備影片檔加進來'),(r'confirm your age|age.restricted|inappropriate for some','這支影片有年齡限制，要登入才能看，抓不到'),(r'Private video|members-only|join this channel|Premium|purchase|\brent\b','這支影片不是公開的，抓不到'),
 (r'country|region','這支影片在這個地區不能看，抓不到'),(r'Premieres in|live event|is_live','直播或還沒首播的影片不能抓'),(r'unavailable|removed|terminated|does not exist|not available','這支影片已經不在了，或不能看'),(r'DRM','這支影片有保護，抓不到'),(r'getaddrinfo|timed out|Connection|resolve|Network','連不到 YouTube，請確認電腦有上網'),(r'No space|Errno 28','空間不夠')]
def why(t):return next((m for r,m in WHY if re.search(r,t,re.I)),None)
def fetch(url,out,cb,stop,log=print):
    """抓一支影片，回傳 (檔案, 資料)"""
    with _lock:
        tools(cb,stop);cb(0,'檢查影片');update(False,stop,log);os.makedirs(out,exist_ok=True);tmp=os.path.join(DIR,'tmp')
        a=['--ignore-config','--no-playlist','--encoding','utf-8','--newline','--progress','--windows-filenames','--no-mtime','--ffmpeg-location',E.ffmpeg(),'--js-runtimes','deno:'+DENO,'--match-filters',f'!is_live & duration<=?{MAXS}','--progress-template','download:KP %(progress.downloaded_bytes)s %(progress.total_bytes)s %(progress.total_bytes_estimate)s',
          '--print','after_move:KJ %(.{title,duration,channel,uploader,artist,track,filepath})j','-f','bv*[vcodec^=avc1][height<=1080]+ba[ext=m4a]/b[ext=mp4][height<=1080]/bv*[height<=1080]+ba/b','--merge-output-format','mp4/mkv','-P',out,'-P','temp:'+tmp,'-o','%(title).60s [%(id)s].%(ext)s','--',url]
        for turn in(0,1):
            shutil.rmtree(tmp,ignore_errors=True);T=[];J=[];st=[0,0.]
            def line(x):
                if x.startswith('KP '):
                    v=[float(y) if re.fullmatch(r'[\d.]+',y) else 0 for y in x.split()[1:]];n=(v[1] or v[2]) if len(v)>2 else 0;p=min(1,v[0]/n) if n else 0
                    if p<st[1]-.5:st[0]+=1
                    st[1]=p;cb(min(.97,.85*p if st[0]==0 else .85+.12*p),'抓影片')
                elif x.startswith('KJ '):
                    try:J.append(json.loads(x[3:]))
                    except ValueError:T.append(x)
                elif x:T.append(x)
            c=run(a,line,stop);t='\n'.join(T)
            if J and os.path.exists(J[-1].get('filepath') or ''):shutil.rmtree(tmp,ignore_errors=True);return J[-1]['filepath'],J[-1]
            log(f'yt-dlp {c} '+t[-700:])
            if 'does not pass filter' in t:raise Err(f'這支是直播，或超過 {MAXS//60} 分鐘，不能抓')
            m=why('\n'.join(x for x in T if x.startswith('ERROR')))
            if m or turn:raise Err(m or 'YouTube 可能改版了，現在抓不到。請過一兩天再試，或自己準備影片檔加進來')
            cb(0,'更新下載工具再試一次');update(True,stop,log)
JUNK=r'official|music ?video|\bm/?v\b|\bhd\b|\bhq\b|\b4k\b|1080p|lyrics?|audio|visualizer|karaoke|remaster|完整版|高清|高畫質|官方|歌詞|歌词|字幕|動態|主題曲|片尾曲|片頭曲|插曲|主题曲|首播|電影|電視劇|伴奏|伴唱|カラオケ'
def name(s,singer=False):
    s=re.sub(r'\s+',' ',s).strip(' -–—|｜/:：·,，"“”');c='\u3040-\u30ff\u4e00-\u9fff\uac00-\ud7a3'
    if re.search(f'[{c}]',s): # 「止戰之殤 Wounds of War」只留中文
        s=re.sub(rf'(?<=[{c}])\s+[A-Za-z][^{c}]*$','',s)
        if singer:s=re.sub(rf'(?<=[{c}])[A-Za-z]{{4,}}$','',s);s=re.sub(rf'^[A-Za-z][^{c}]*\s+(?=[{c}])','',s)
    return s.strip()
def title(t,d=None):
    """從影片標題猜 (歌名, 歌手)"""
    d=d or {}
    if d.get('track') and d.get('artist'):return Y.trad(name(d['track'])),Y.trad(name(re.split(r'[,，]',d['artist'])[0],True))
    bad=lambda x:bool(re.search(JUNK,x,re.I));n=g=''
    for m in re.finditer(r'[【《「『\[](.+?)[】》」』\]]',t):
        if bad(m[1]) and not re.search('[\u4e00-\u9fff]{2}',re.sub(JUNK,'',m[1],flags=re.I)):continue
        n=re.sub(r'(?:'+JUNK+r')','',m[1],flags=re.I);b=re.sub(r'[【《「『\[(（].*?[】》」』\])）]','',t[:m.start()]);P=[x for x in re.split(r'\s+[-–—|｜]\s+|[|｜]',b) if x.strip() and not bad(x)];g=P[0] if P else '';break
    if not n:
        s=re.sub(r'[【\[(（][^】\])）]*[】\])）]',lambda m:'' if bad(m[0]) else m[0],t);P=[x.strip() for x in re.split(r'\s+[-–—]\s+|\s*[|｜–—]\s*',s) if x.strip()]
        if len(P)==1 and P[0].count('-')==1:P=P[0].split('-')
        Q=[re.sub(r'(?:'+JUNK+r').*$','',x,flags=re.I).strip() for x in P];Q=[x for x in Q if x]
        if len(Q)>1:g,n=Q[0],Q[1]
        elif Q:n=Q[0]
    if not g:g=re.sub(r'\s*-\s*Topic$|官方.*$|\s*(official|vevo|channel).*$','',d.get('channel') or d.get('uploader') or '',flags=re.I)
    return Y.trad(name(n)),Y.trad(name(g,True))
