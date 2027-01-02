"""KTV 字幕：排版、倒數圓點、逐字變色、黑底、片頭歌名。座標都以 1280x720 為準，輸出時再放大縮小。微調畫面（ui.html）用同一套規則。"""
import os,re
import numpy as np
from PIL import Image,ImageDraw,ImageFont
import align as A
DF={'of':.3,'cd':True,'cn':4,'bt':.8,'gp':4.5,'fs':56,'yy':0,'col':'#0014b4','ow':7,'tt':True,'bx':False,'btp':68,'bw':'all'}
FONTS=['Huninn-Regular.ttf','ZenMaruGothic-Medium.ttf','Jua-Regular.ttf'];SYS=['C:/Windows/Fonts/msjh.ttc','C:/Windows/Fonts/malgun.ttf','C:/Windows/Fonts/segoeui.ttf']
MAXW=1126;_has={};_font={}
def has(f,c):
    if f not in _has:
        from fontTools.ttLib import TTFont
        _has[f]=set(TTFont(f,fontNumber=0,lazy=True).getBestCmap())
    return ord(c) in _has[f]
def files():return [p for p in [A.res(f) for f in FONTS]+SYS if os.path.exists(p)]
def font(c,px):
    F=files();f=next((f for f in F if has(f,c)),F[0]);k=(f,px)
    if k not in _font:_font[k]=ImageFont.truetype(f,px)
    return _font[k]
def measure(s,px,gap):
    """每個字的左邊位置，最後一個是總寬"""
    x=[0.]
    for c in s:x.append(x[-1]+font(c,px).getlength(c)+gap)
    if len(x)>1:x[-1]-=gap
    return x
def lim(vw):
    """字幕最寬多少：vw＝影片真正有畫面的寬度（1280 是全寬）"""
    return MAXW*vw/1280
def split(lines,fs=56,vw=1280):
    """太長的一句從空格處分成兩句，字才不會縮太小"""
    out=[];M=lim(vw)
    for l in lines:
        if not l['s'] or measure(l['t'],fs,2)[-1]<=M:out.append(l);continue
        sp=[m.start() for m in re.finditer(' ',l['t'])];x=measure(l['t'],fs,2);sp=[p for p in sp if any(u[1]<=p for u in l['u']) and any(u[0]>p for u in l['u'])]
        if not sp:out.append(l);continue
        p=min(sp,key=lambda p:abs(x[p]-x[-1]/2));a=[u for u in l['u'] if u[1]<=p];b=[[u[0]-p-1,u[1]-p-1,u[2],u[3]] for u in l['u'] if u[0]>p]
        out+=split([{**l,'t':l['t'][:p],'u':a,'b':a[-1][3]},{**l,'t':l['t'][p+1:],'u':b,'a':b[0][2]}],fs,vw)
    return out
def spread(t,a,b):
    """沒有對時資料的句子：平均分配"""
    u=A.units(t);n=max(1,len(u));return [[i,j,round(a+(b-a)*k/n,3),round(a+(b-a)*(k+1)/n,3)] for k,(i,j,_) in enumerate(u)]
def retext(l,t):
    """改字：字數一樣就保留每個字的時間"""
    u=A.units(t)
    if len(u)==len(l.get('u') or []):return [[i,j,o[2],o[3]] for (i,j,_),o in zip(u,l['u'])]
    return spread(t,l['a'],l['b'])

def chorus(T):
    """哪幾句是副歌（重複段落）的第一句：這句和下一句在別的地方也連著出現，而前一句不一樣"""
    K=[re.sub(r'\s','',x) for x in T];n=len(K);r=set()
    for i in range(1,n-1):
        if any(j!=i and K[j]==K[i] and K[j+1]==K[i+1] and (j==0 or K[j-1]!=K[i-1]) for j in range(n-1)):r.add(i)
    return r
def plan(lines,o):
    L=[]
    for l in lines:
        if not l.get('s',True) or not l['t'].strip() or not l.get('u'):continue
        z=l.get('d',0)-o['of'];L.append({'t':l['t'],'s':max(0,l['a']+z),'e':max(.05,l['b']+z),'u':[[i,j,a+z,b+z] for i,j,a,b in l['u']]})
    L.sort(key=lambda x:x['s']);pe=-99;sl=0;b0=0;f=False;D=[];C=chorus([x['t'] for x in L]);top=-9
    for i,x in enumerate(L):
        nb=x['s']-pe>o['gp']
        if nb:
            sl=0;b0=max(x['s']-(o['bt']*o['cn']+1.2 if o['cd'] else 2),pe+.6,0);x['on']=b0
            if o['cd']:D+=[(k,b0,x['s']-o['bt']*k,i) for k in range(int(o['cn'])) if x['s']-o['bt']*k>b0+.1]
        else:x['on']=b0 if f else L[i-1]['s']+.4
        x['top']=False
        if nb:top=i
        elif i in C and i-top>=4:top=i;x['top']=sl==1;sl=0 # 副歌第一句一定從上面開始
        f=nb;x['sl']=sl;sl^=1;x['off']=x['e']+.6
        if i+1<len(L) and L[i+1]['s']-x['e']<o['gp']:x['off']=max(x['off'],L[i+1]['s']+.35)
        if i+2<len(L):x['off']=max(x['e']+.1,min(x['off'],L[i+2]['s']-.35))
        pe=x['e']
    last={}
    g=None
    for x in L: # 同一行：上一句完全消失，下一句才出現
        if g and g['top']:x['on']=min(x['on'],g['on'])
        g=x;y=last.get(x['sl']);last[x['sl']]=x
        if not y or x['on']>=y['off']+.1:continue
        x['on']=y['off']+.1
        if x['on']>x['s']-.6:y['off']=min(y['off'],max(y['e'],x['s']-.7));x['on']=y['off']+.1
    return L,D
def place(w,sl,vw=1280):
    """原版 KTV 的排法：上句從畫面左邊一成開始，下句在右邊一成結束；太長的才往外借一點"""
    x0=(1280-vw)/2;return x0+max(.06*vw,min(.105*vw,.94*vw-w)) if sl==0 else x0+min(.94*vw,max(.895*vw,.06*vw+w))-w
def rgb(h):return tuple(int(h[i:i+2],16) for i in(1,3,5))
class Band:
    """畫面下方那一條：每格算一張透明圖"""
    def __init__(s,lines,o,H,vw=1280):
        s.vw=vw;s.M=lim(vw);s.L,s.D=plan(lines,o);s.K=K=H/720;s.o=o;s.W=int(round(1280*K/2))*2;Y=[576+o['yy'],659+o['yy']];s.Y=Y
        s.top=max(0,int((Y[0]-o['fs']*1.08-18)*K)//2*2);s.h=max(2,(min(H,int((Y[1]+o['fs']*.75+o['ow'])*K)+2)-s.top)//2*2);s.cache={};s.last=None
        r=12*K;q=int(r*2+8*K);im=Image.new('RGBA',(q*4,q*4));d=ImageDraw.Draw(im);c=q*2;d.ellipse([c-(r+1.5*K)*4,c-(r+1.5*K)*4,c+(r+1.5*K)*4,c+(r+1.5*K)*4],fill=(255,255,255,255));d.ellipse([c-(r-1.5*K)*4,c-(r-1.5*K)*4,c+(r-1.5*K)*4,c+(r-1.5*K)*4],fill=rgb(o['col'])+(255,));s.dot=np.array(im.resize((q,q),Image.LANCZOS))
    def left(s,i):
        """這一句的左邊位置（以 1280 為準）"""
        x=s.L[i];return place(min(s.M,measure(x['t'],s.o['fs']*s.K,2*s.K)[-1]/s.K),x['sl'],s.vw)
    def art(s,i):
        if i in s.cache:return s.cache[i]
        x=s.L[i];K=s.K;fs=s.o['fs'];w=measure(x['t'],fs*K,2*K)[-1];z=min(1,s.M*K/w);px=fs*K*z;X=measure(x['t'],px,2*K*z);sw=max(1,round(s.o['ow']*K/2));m=sw+4
        im=[]
        for fill,line in(((255,255,255),(0,0,0)),(rgb(s.o['col']),(255,255,255))):
            g=Image.new('RGBA',(int(X[-1])+2*m+4,s.h),line+(0,));d=ImageDraw.Draw(g);y=(s.Y[x['sl']]+fs*.34)*K-s.top
            for stroke in(True,False): # 先畫全部外框再畫字，外框才不會壓到隔壁的字
                for c,p in zip(x['t'],X):
                    if c!=' ':d.text((m+p,y),c,font=font(c,px),anchor='ls',fill=(line if stroke else fill)+(255,),stroke_width=sw if stroke else 0,stroke_fill=line+(255,))
            im.append(np.array(g))
        left=int(round(s.left(i)*K))-m;s.cache={k:v for k,v in s.cache.items() if k>i-4};s.cache[i]=(im[0],im[1],left,[m+p for p in X],m);return s.cache[i]
    def cut(s,i,t):
        """唱到第幾個像素"""
        x=s.L[i];_,_,_,X,m=s.art(i);p=0
        for a,b,ts,te in x['u']:
            if t<ts:break
            p=X[a]+(X[b]-X[a])*min(1,(t-ts)/max(.03,te-ts))
            if t>=x['u'][-1][3]:p=X[-1]+m
        return int(round(p))
    def frame(s,t):
        now=[(i,s.cut(i,t)) for i,x in enumerate(s.L) if x['on']<=t<=x['off']];dots=tuple((k,i) for k,a,b,i in s.D if a<=t<b);key=(tuple(now),dots)
        if s.last and s.last[0]==key:return s.last[1]
        f=np.zeros((s.h,s.W,4),'u1')
        for i,c in now:
            a,b,l,_,_=s.art(i);w=a.shape[1];q0=max(0,-l);q1=min(w,s.W-l);c=max(q0,min(q1,c))
            for g,u,v in((b,q0,c),(a,c,q1)):
                if v>u:d=f[:,l+u:l+v];n=g[:,u:v];k=n[...,3:]>=d[...,3:];np.copyto(d,n,where=k)
        for k,i in dots:
            q=len(s.dot);x=int(round((s.left(i)+18+k*45)*s.K-q/2));y=int(round((s.Y[0]-s.o['fs']*1.08)*s.K-s.top-q/2));y0=max(0,-y);d=f[y+y0:y+q,x:x+q];np.copyto(d,s.dot[y0:y0+len(d)],where=s.dot[y0:y0+len(d),:,3:]>0)
        b=f.tobytes();s.last=(key,b);return b
def boxes(lines,o):
    """黑底出現的時間"""
    L,_=plan(lines,o)
    if not o['bx'] or not L:return []
    if o['bw']=='all':return [(L[0]['on'],max(x['off'] for x in L)+.5)]
    r=[]
    for a,b in sorted((min(x['on'],x['s']),x['off']) for x in L):
        if r and a<=r[-1][1]+.5:r[-1][1]=max(r[-1][1],b)
        else:r.append([a,b])
    return [tuple(x) for x in r]
def card(name,singer,cred):
    """片頭：歌名一行，其他每項一行；項目多就兩項排一行。回傳 [(字, 高度, 字級)]，第一個是歌名"""
    R=[(k,v) for k,v in ([('主唱',singer)] if singer else [])+[tuple(c) for c in cred or [] if not (re.fullmatch('主唱|演唱|歌手|原唱|Artist|Singer',c[0],re.I) and singer) and not re.fullmatch('歌名|曲名|Title',c[0],re.I)]];R=[f'{k}：{v}' for k,v in R]
    if len(R)>6:R=['　　'.join(R[i:i+2]) for i in range(0,len(R),2)]
    n=len(R);g=min(62,350/max(1,n));y=394-(20+g*n+.1*min(46,g*.74) if n else 8)/2;return [(name,y,78)]+[(s,y+20+g*(i+1),min(46,g*.74)) for i,s in enumerate(R)]
def titleend(lines,o,n):
    """片頭顯示到幾秒：項目多就久一點，第一句歌詞出現前收掉"""
    L,_=plan(lines,o);t=min(10,5+.6*max(0,n-2));return round(max(3,min(t,L[0]['on']-.3)) if L else t,2)
def title(rows,H,path,vw=1280):
    K=H/720;im=Image.new('RGBA',(int(round(1280*K/2))*2,H));d=ImageDraw.Draw(im)
    for i,(s,y,px) in enumerate(rows):
        fill,line,sw=((0,20,180),(255,255,255),4.5) if i==0 else ((255,255,255),(0,0,0),3.5*px/46+.5)
        if not s:continue
        w=measure(s,px*K,0)[-1];z=min(1,1180*vw/1280*K/w);X=measure(s,px*K*z,0);x0=640*K-X[-1]/2
        for st in(True,False):
            for c,p in zip(s,X):d.text((x0+p,y*K),c,font=font(c,px*K*z),anchor='ls',fill=(line if st else fill)+(255,),stroke_width=max(1,round(sw*K)) if st else 0,stroke_fill=line+(255,))
    im.save(path)

def oldtext(frames):
    """找影片原有的字幕：很多張畫面裡，同一條高度一直有「亮字配暗邊」的細筆畫。frames：灰階圖 (張,高,寬)。回傳 (上,下) 百分比或 None"""
    f=frames.astype('i2');H=f.shape[1];W=f.shape[2];d=np.abs(np.diff(f[:,:,W//10:W*9//10],axis=2));hi=(d>70).sum(2) # 每列有幾個強烈的明暗交界
    sharp=np.median(hi,0).astype(float);many=(hi>=max(8,W*.018)).mean(0);still=(np.abs(np.diff(f,axis=0))>40).mean((0,2)) # 字幕會換，背景固定的圖案不會
    ok=(many>.45)&(still>.012);ok[:int(H*.5)]=False;rows=np.nonzero(ok)[0]
    if len(rows)<H*.025:return None
    r=[[rows[0],rows[0]]]
    for y in rows[1:]:
        if y-r[-1][1]<=H*.05:r[-1][1]=y
        else:r.append([y,y])
    r=[a for a in r if H*.02<=a[1]-a[0]<=H*.3]
    if not r:return None
    top=min(a[0] for a in r);bot=max(a[1] for a in r)
    return (100*top/H,100*bot/H) if bot-top<=H*.35 else None
