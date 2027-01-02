"""KTV 伴唱製作機：處理影片與去人聲（不含畫面）"""
import os,re,subprocess,sys,time,tempfile,shutil,threading
import numpy as np
SR=44100
N,H,DF,DT,COMP=6144,1024,3072,256,1.022
W=np.hanning(N+1)[:-1].astype('f4');CH=H*(DT-1);TR=N//2;GEN=CH-2*TR
EXT=('.mp4','.m4v','.mkv','.webm','.mov','.ts','.mpg','.mpeg','.avi','.flv','.wmv')
class Stop(Exception):pass
class Bad(Exception):pass
def res(n):return os.path.join(getattr(sys,'_MEIPASS',os.path.dirname(os.path.abspath(__file__))),n)
def ffmpeg():
    p=res('ffmpeg.exe')
    return p if os.path.exists(p) else shutil.which('ffmpeg')
NOWIN={'creationflags':0x08000000} if os.name=='nt' else {}

def probe(f):
    t=subprocess.run([ffmpeg(),'-hide_banner','-i',f],capture_output=True,stdin=subprocess.DEVNULL,**NOWIN).stderr.decode('utf-8','replace')
    d=re.search(r'Duration: (\d+):(\d+):([\d.]+)',t);dur=int(d[1])*3600+int(d[2])*60+float(d[3]) if d else 0
    v=None
    for l in t.splitlines():
        if 'Video:' in l and 'attached pic' not in l:
            s=re.search(r'\b(\d{2,5})x(\d{2,5})\b',l);v={'codec':re.search(r'Video: (\w+)',l)[1],'ok8':'yuv420p' in l and '10le' not in l,'w':int(s[1]) if s else 0,'h':int(s[2]) if s else 0};q=re.search(r'SAR (\d+):(\d+)',l);v['sar']=int(q[1])/int(q[2]) if q and int(q[1]) and int(q[2]) else 1;break
    a=[re.search(r'Audio: (\w+)',l)[1] for l in t.splitlines() if 'Audio:' in l]
    return {'dur':dur,'video':v,'audio':a,'two':len(a)>1 and '伴唱' in t}

def decode(f):
    """整首讀成 44.1kHz 雙聲道；開頭沒對齊的補齊，聲音和畫面才不會錯開"""
    p=subprocess.run([ffmpeg(),'-v','error','-i',f,'-map','0:a:0','-af','aresample=async=1:first_pts=0','-ac','2','-ar',str(SR),'-f','f32le','-'],capture_output=True,stdin=subprocess.DEVNULL,**NOWIN)
    x=np.frombuffer(p.stdout,'<f4')
    if x.size<SR:raise Bad('讀不到聲音')
    return x[:x.size//2*2].reshape(-1,2).T.copy()

def stft(x):
    p=np.pad(x,((0,0),(N//2,N//2)),mode='reflect')
    f=np.stack([p[:,i*H:i*H+N]*W for i in range(DT)],1)
    S=np.fft.rfft(f,axis=-1)[...,:DF].transpose(0,2,1)
    return np.stack([S[0].real,S[0].imag,S[1].real,S[1].imag]).astype('f4')
def istft(y):
    S=np.zeros((2,DT,N//2+1),'c8');S[0,:,:DF]=(y[0]+1j*y[1]).T;S[1,:,:DF]=(y[2]+1j*y[3]).T
    f=np.fft.irfft(S,n=N,axis=-1)*W;o=np.zeros((2,CH+N),'f4');w=np.zeros(CH+N,'f4')
    for i in range(DT):o[:,i*H:i*H+N]+=f[:,i];w[i*H:i*H+N]+=W*W
    return (o/np.maximum(w,1e-8))[:,N//2:N//2+CH]

class Remover:
    """先用顯示卡；不能用、或算出來的結果不對，就改用 CPU"""
    def __init__(s,log=print,force_cpu=False):
        import onnxruntime as ort
        s.ort=ort;s.log=log;s.sess=None;s.dev=''
        have=ort.get_available_providers();log('可用：'+', '.join(have))
        if not force_cpu and 'DmlExecutionProvider' in have:
            for opt in ({'performance_preference':'high_performance','device_filter':'gpu'},{'device_id':'0'}):
                try:
                    a=s.make([('DmlExecutionProvider',opt)])
                    if a.get_providers()[0]!='DmlExecutionProvider':raise RuntimeError('沒有用到顯示卡')
                    x=(np.random.default_rng(1).standard_normal((1,4,DF,DT))*.5).astype('f4')
                    y=a.run(None,{'input':x})[0];t=time.time();a.run(None,{'input':x});t=time.time()-t
                    if not np.isfinite(y).all() or abs(y).max()<1e-6:raise RuntimeError('顯示卡算出來的結果不對')
                    log(f'顯示卡每段 {t:.2f} 秒')
                    if t>12:raise RuntimeError('顯示卡比 CPU 還慢')
                    s.sess=a;s.dev='顯示卡';break
                except Exception as e:log(f'顯示卡不能用 {opt}：{e}')
        if s.sess is None:s.cpu()
    def make(s,prov):
        o=s.ort.SessionOptions();o.log_severity_level=3;o.add_free_dimension_override_by_name('batch_size',1)
        if prov[0]!='CPUExecutionProvider':o.enable_mem_pattern=False;o.execution_mode=s.ort.ExecutionMode.ORT_SEQUENTIAL
        else:o.intra_op_num_threads=max(1,(os.cpu_count() or 2)//2)
        return s.ort.InferenceSession(res('model.onnx'),o,providers=prov)
    def cpu(s):s.sess=s.make(['CPUExecutionProvider']);s.dev='CPU'
    def one(s,X):
        try:
            y=s.sess.run(None,{'input':X})[0]
            if np.isfinite(y).all():return y
            raise RuntimeError('結果不對')
        except Exception as e:
            if s.dev=='CPU':raise
            s.log(f'顯示卡中途出錯，改用 CPU：{e}');s.cpu();return s.sess.run(None,{'input':X})[0]
    def __call__(s,x,cb,stop,ov=.25):
        n=x.shape[1];step=int(GEN*(1-ov));pk=max(1e-6,float(np.abs(x).max()));p=np.pad(x/pk,((0,0),(TR,CH+TR)))
        out=np.zeros((2,n+CH+GEN),'f4');wt=np.zeros(n+CH+GEN,'f4');r=GEN-step
        win=np.ones(GEN,'f4');win[:r]=np.linspace(0,1,r+2)[1:-1];win[-r:]=win[:r][::-1]
        st=list(range(0,n,step))
        for k,a in enumerate(st):
            if stop():raise Stop()
            c=p[:,a:a+CH]
            if c.shape[1]<CH:c=np.pad(c,((0,0),(0,CH-c.shape[1])))
            X=stft(c);X[:,:3]=0
            y=istft(s.one(X[None])[0])[:,TR:TR+GEN]
            out[:,a:a+GEN]+=y*win;wt[a:a+GEN]+=win;cb((k+1)/len(st))
        return (out/np.maximum(wt,1e-8))[:,:n]*pk*COMP

def wav16(path,x):
    import wave
    with wave.open(path,'wb') as w:
        w.setnchannels(2);w.setsampwidth(2);w.setframerate(SR);w.writeframes((np.clip(x.T,-1,1)*32767).astype('<i2').tobytes())

def clean(s):return re.sub(r'\s+',' ',re.sub(r'[\\/:*?"<>|\x00-\x1f]',' ',s)).strip(' .')
def outname(folder,name,singer,src):
    b=clean(name)+('-'+clean(singer) if clean(singer) else '');p=os.path.join(folder,b+'.mp4');k=2
    while os.path.exists(p):p=os.path.join(folder,f'{b} ({k}).mp4');k+=1
    return p

def to16k(x):
    """人聲轉成 16k 單聲道，給對時用"""
    p=subprocess.run([ffmpeg(),'-v','error','-f','f32le','-ar',str(SR),'-ac','2','-i','pipe:0','-ac','1','-ar','16000','-f','f32le','-'],input=x.T.astype('<f4').tobytes(),capture_output=True,**NOWIN);return np.frombuffer(p.stdout,'<f4').copy()
def track(f,k):
    p=subprocess.run([ffmpeg(),'-v','error','-i',f,'-map',f'0:a:{k}','-af','aresample=async=1:first_pts=0','-ac','2','-ar',str(SR),'-f','f32le','-'],capture_output=True,stdin=subprocess.DEVNULL,**NOWIN).stdout;x=np.frombuffer(p,'<f4');return x[:x.size//2*2].reshape(-1,2).T.copy()
def check(src):
    i=probe(src)
    if not i['video'] and not i['audio']:raise Bad('打不開，檔案可能壞了')
    if not i['video']:raise Bad('這個檔案沒有畫面')
    if not i['audio']:raise Bad('這個檔案沒有聲音')
    return i
def oldsub(src):
    """影片原有字幕的位置（上緣百分比），沒有就 None"""
    import subs
    i=check(src);d=max(4,i['dur']);p=subprocess.run([ffmpeg(),'-v','error','-skip_frame','nokey','-i',src,'-an','-vf',f'fps=1/{max(1,d/90):.3f},scale=640:360:force_original_aspect_ratio=decrease,pad=640:360:(ow-iw)/2:(oh-ih)/2','-f','rawvideo','-pix_fmt','gray','-'],capture_output=True,stdin=subprocess.DEVNULL,**NOWIN).stdout
    a=np.frombuffer(p,'u1');a=a[:a.size//230400*230400].reshape(-1,360,640);n=len(a);a=a[int(n*.08):max(1,int(n*.92))]
    r=subs.oldtext(a) if len(a)>=8 else None
    return None if r is None else r[0]

def area(src,i):
    """影片真正有畫面的寬度，以 1280 為全寬：扣掉 4:3 補上的黑邊和影片自己帶的左右黑邊"""
    v=i['video'];full=min(1280.,720*v['w']*v.get('sar',1)/max(1,v['h']));d=max(4,i['dur'])
    try:
        p=subprocess.run([ffmpeg(),'-v','error','-skip_frame','nokey','-i',src,'-an','-vf',f'fps=1/{max(1,d/60):.3f},scale=320:180','-f','rawvideo','-pix_fmt','gray','-'],capture_output=True,stdin=subprocess.DEVNULL,**NOWIN).stdout
        a=np.frombuffer(p,'u1');a=a[:a.size//57600*57600].reshape(-1,320)
        if len(a)<180*8:return round(full)
        on=np.nonzero(np.percentile(a,99.5,axis=0)>32)[0]
        if not len(on):return round(full)
        m=min(on[0],319-on[-1]) # 左右一樣寬的才算黑邊
        if m<4 or m>110:m=0
        return round(full*(320-2*m)/320)
    except (OSError,ValueError):return round(full)
def grab(args,o):
    """用 ffmpeg 做一個小檔（縮圖、試聽），做完才改名"""
    t=o+'.t';r=subprocess.run([ffmpeg(),'-y','-v','error']+args+[t],capture_output=True,stdin=subprocess.DEVNULL,**NOWIN)
    if r.returncode or not os.path.exists(t) or not os.path.getsize(t):raise Bad('讀不到這支影片')
    os.replace(t,o);return o

def split(src,i,karaoke,voice,work,remover,cb,stop,log=print):
    """去人聲。結果留在 work，重新輸出時直接拿來用：k.f32＝伴奏、v.npy＝人聲 16k、p.wav＝試聽"""
    kf,vf,pv=(os.path.join(work,n) for n in('k.f32','v.npy','p.wav'))
    if (not karaoke or os.path.exists(kf)) and (not voice or os.path.exists(vf)):return
    cb(.01,'讀取聲音')
    if i['two']:x=track(src,0);y=track(src,1);n=min(x.shape[1],y.shape[1]);x=x[:,:n];y=y[:,:n]
    else:x=decode(src);y=remover()(x,lambda p:cb(.03+.95*p,'去人聲'),stop)
    voc=x-y;np.save(vf+'.tmp.npy',to16k(voc));os.replace(vf+'.tmp.npy',vf)
    b=SR//2;e=np.array([np.sqrt((voc[:,k:k+b]**2).mean()) for k in range(0,voc.shape[1],b)]);on=np.nonzero(e>max(.02,e.max()*.25))[0]
    s=max(0,(int(on[0]) if len(on) else 0)*b-2*SR);wav16(pv,y[:,s:s+60*SR])
    pk=float(np.abs(y).max())
    if pk>.98:y=y*(.98/pk)
    y.T.astype('<f4').tofile(kf+'.tmp');os.replace(kf+'.tmp',kf)

def write(src,dst,i,karaoke,work,cb,stop,sub=None):
    """存檔。sub={'lines','o','name','singer'}：要加的字幕。成品：第 1 條聲音＝導唱（原唱），第 2 條＝伴唱。先寫暫存檔，做完才改名。"""
    v=i['video'];two=i['two'];karaoke=karaoke and not two;tmp=tempfile.mkdtemp(prefix='ktvmaker_');part=dst+'.part'
    copy=not sub and v['codec']=='h264' and v['ok8'] and v['h']<=1080 and v['w']<=1920;p=None
    try:
        cmd=[ffmpeg(),'-y','-v','error','-progress','pipe:1','-nostats','-i',src];n=1;ks=None
        if karaoke:ks=n;n+=1;cmd+=['-f','f32le','-ar',str(SR),'-ac','2','-i',os.path.join(work,'k.f32')]
        band=None
        if sub:
            import subs
            H=max(360,min(1080,v['h']));sar=v.get('sar',1);wide=v['w']*sar/max(1,v['h'])>16/9+.01
            if wide:H=max(360,min(1080,int(v['w']*sar*9/16)))
            H=H//2*2;W=int(round(H*16/9/2))*2;vw=sub.get('vw') or area(src,i);band=subs.Band(sub['lines'],sub['o'],H,vw);W=band.W
            g=f"[0:v:0]scale={W}:{H}:force_original_aspect_ratio=decrease:force_divisible_by=2,setsar=1,pad={W}:{H}:(ow-iw)/2:(oh-ih)/2"
            z=subs.boxes(sub['lines'],sub['o'])
            if z:y=int(H*sub['o']['btp']/100);g+=f",drawbox=x=0:y={y}:w=iw:h={H-y}:color=black:t=fill:enable='"+'+'.join(f'between(t,{a:.2f},{b:.2f})' for a,b in z)+"'"
            g+='[a]';cur='a'
            if sub['o']['tt']:tf=os.path.join(tmp,'t.png');tr=subs.card(sub['name'],sub['singer'],sub.get('cred'));subs.title(tr,H,tf,vw);te=subs.titleend(sub['lines'],sub['o'],len(tr));cmd+=['-i',tf];g+=f";[{cur}][{n}:v]overlay=0:0:enable='lt(t,{te})'[b]";cur='b';n+=1
            cmd+=['-f','rawvideo','-pix_fmt','rgba','-s',f'{band.W}x{band.h}','-r','30','-thread_queue_size','16','-i','pipe:0'];g+=f";[{cur}][{n}:v]overlay=0:{band.top}:eof_action=pass,format=yuv420p[v]"
            cmd+=['-filter_complex',g,'-map','[v]']
        else:cmd+=['-map','0:v:0']
        cmd+=['-map','0:a:0','-map',f'{ks}:a:0'] if karaoke else ['-map','0:a']
        cmd+=['-c:v','copy'] if copy else ['-c:v','libx264','-preset','veryfast','-crf','20','-pix_fmt','yuv420p','-g','60']+([] if sub else ['-vf',"scale='min(1920,iw)':'min(1080,ih)':force_original_aspect_ratio=decrease:force_divisible_by=2"])
        for k,z in enumerate(i['audio'][:1] if karaoke else i['audio']):cmd+=[f'-c:a:{k}','copy'] if z=='aac' else [f'-c:a:{k}','aac',f'-b:a:{k}','256k',f'-ac:a:{k}','2']
        if karaoke:cmd+=['-c:a:1','aac','-b:a:1','256k']
        if karaoke or two:cmd+=['-metadata:s:a:0','handler_name=導唱','-metadata:s:a:1','handler_name=伴唱','-disposition:a:0','default','-disposition:a:1','0']
        cmd+=['-map_metadata','-1','-movflags','+faststart']+(['-t',f"{i['dur']:.3f}"] if sub and i['dur'] else [])+['-f','mp4',part]
        txt='加字幕' if sub else '存檔' if copy else '轉換影片格式';cb(0,txt)
        ef=open(os.path.join(tmp,'e.txt'),'w+b');p=subprocess.Popen(cmd,stdout=subprocess.PIPE,stderr=ef,stdin=subprocess.PIPE if band else subprocess.DEVNULL,**NOWIN)
        bad=[]
        if band:
            def feed():
                try:
                    for k in range(int(i['dur']*30)+30):p.stdin.write(band.frame(k/30))
                except (OSError,ValueError):pass # 影片先結束，或按了停止
                except Exception as e:bad.append(e)
                finally:
                    try:p.stdin.close()
                    except OSError:pass
            threading.Thread(target=feed,daemon=True).start()
        for l in p.stdout:
            if stop():p.kill();p.wait();raise Stop()
            m=re.match(rb'out_time_(?:us|ms)=(\d+)',l)
            if m and i['dur']:cb(.99*min(1,int(m[1])/1e6/i['dur']),txt)
        p.wait();ef.seek(0);er=ef.read().decode('utf-8','replace');ef.close()
        if bad:raise bad[0]
        if p.returncode:raise Bad('存檔失敗：'+(er.strip().splitlines() or ['不明原因'])[-1][:160])
        os.replace(part,dst);cb(1,'完成')
    finally:
        if p and p.poll() is None:p.kill();p.wait()
        shutil.rmtree(tmp,ignore_errors=True)
        try:os.remove(part)
        except OSError:pass

def make(src,dst,karaoke,remover,cb,stop,preview=None):
    """只去人聲、不加字幕（命令列測試用）"""
    i=check(src);w=tempfile.mkdtemp(prefix='ktvmaker_w')
    try:
        karaoke=karaoke and not i['two']
        if karaoke:split(src,i,True,False,w,remover,lambda p,m:cb(.85*p,m),stop)
        write(src,dst,i,karaoke,w,lambda p,m:cb((.85+.15*p) if karaoke else p,m),stop)
        if preview and karaoke:shutil.copy(os.path.join(w,'p.wav'),preview)
    finally:shutil.rmtree(w,ignore_errors=True)
