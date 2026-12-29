"""KTV 伴唱製作機：處理影片與去人聲（不含畫面）"""
import os,re,subprocess,sys,time,tempfile,shutil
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
            s=re.search(r'\b(\d{2,5})x(\d{2,5})\b',l);v={'codec':re.search(r'Video: (\w+)',l)[1],'ok8':'yuv420p' in l and '10le' not in l,'w':int(s[1]) if s else 0,'h':int(s[2]) if s else 0};break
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

def make(src,dst,karaoke,remover,cb,stop,preview=None):
    """cb(百分比 0~1, 說明)。成品：第 1 條聲音＝導唱（原唱），第 2 條＝伴唱。先寫暫存檔，做完才改名。"""
    i=probe(src)
    if not i['video'] and not i['audio']:raise Bad('打不開，檔案可能壞了')
    if not i['video']:raise Bad('這個檔案沒有畫面')
    if not i['audio']:raise Bad('這個檔案沒有聲音')
    if i['two']:karaoke=False # 本來就是做好的導唱＋伴唱，不重做
    v=i['video'];copy=v['codec']=='h264' and v['ok8'] and v['h']<=1080 and v['w']<=1920
    tmp=tempfile.mkdtemp(prefix='ktvmaker_');part=dst+'.part'
    try:
        cmd=[ffmpeg(),'-y','-v','error','-progress','pipe:1','-nostats','-i',src]
        if karaoke:
            cb(.01,'讀取聲音');x=decode(src)
            y=remover()(x,lambda p:cb(.03+.82*p,'去人聲'),stop)
            voc=x-y;pk=float(np.abs(y).max())
            if pk>.98:y=y*(.98/pk)
            f=os.path.join(tmp,'k.f32');y.T.astype('<f4').tofile(f)
            if preview:
                b=SR//2;e=np.array([np.sqrt((voc[:,k:k+b]**2).mean()) for k in range(0,voc.shape[1],b)]);on=np.nonzero(e>max(.02,e.max()*.25))[0]
                s=max(0,(int(on[0]) if len(on) else 0)*b-2*SR);wav16(preview,y[:,s:s+60*SR])
            del x,voc,y
            cmd+=['-f','f32le','-ar',str(SR),'-ac','2','-i',f]
        cmd+=['-map','0:v:0']+(['-map','0:a:0','-map','1:a:0'] if karaoke else ['-map','0:a'])
        cmd+=['-c:v','copy'] if copy else ['-c:v','libx264','-preset','veryfast','-crf','20','-pix_fmt','yuv420p','-vf',"scale='min(1920,iw)':'min(1080,ih)':force_original_aspect_ratio=decrease:force_divisible_by=2"]
        for k,z in enumerate(i['audio'][:1] if karaoke else i['audio']):cmd+=[f'-c:a:{k}','copy'] if z=='aac' else [f'-c:a:{k}','aac',f'-b:a:{k}','256k',f'-ac:a:{k}','2']
        if karaoke:cmd+=['-c:a:1','aac','-b:a:1','256k']
        if karaoke or i['two']:cmd+=['-metadata:s:a:0','handler_name=導唱','-metadata:s:a:1','handler_name=伴唱','-disposition:a:0','default','-disposition:a:1','0']
        cmd+=['-map_metadata','-1','-movflags','+faststart','-f','mp4',part]
        a0=.86 if karaoke else .02;txt='存檔' if copy else '轉換影片格式';cb(a0,txt)
        ef=open(os.path.join(tmp,'e.txt'),'w+b');p=subprocess.Popen(cmd,stdout=subprocess.PIPE,stderr=ef,stdin=subprocess.DEVNULL,**NOWIN)
        for l in p.stdout:
            if stop():p.kill();p.wait();raise Stop()
            m=re.match(rb'out_time_(?:us|ms)=(\d+)',l)
            if m and i['dur']:cb(a0+(.99-a0)*min(1,int(m[1])/1e6/i['dur']),txt)
        p.wait();ef.seek(0);er=ef.read().decode('utf-8','replace');ef.close()
        if p.returncode:raise Bad('存檔失敗：'+(er.strip().splitlines() or ['不明原因'])[-1][:160])
        os.replace(part,dst);cb(1,'完成')
    finally:
        shutil.rmtree(tmp,ignore_errors=True)
        try:os.remove(part)
        except OSError:pass
