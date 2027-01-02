"""歌詞對時：把已知的歌詞對到人聲上，算出每個字開始唱的時間（不含畫面）"""
import os,re,sys,unicodedata
import numpy as np
SR=16000;HOP=.03 # 每 0.03 秒一格
FLOOR,STAR,SK0,SK1,TAIL=-5.,-3.,8.,5.,20. # TAIL 太小的話，後半首會整段被丟掉
def res(n):return os.path.join(getattr(sys,'_MEIPASS',os.path.dirname(os.path.abspath(__file__))),n)

# ---- 歌詞檔 ----
def text(b):
    """歌詞檔可能是 UTF-8、Big5、簡體或日文編碼"""
    if b[:2] in(b'\xff\xfe',b'\xfe\xff'):return b.decode('utf-16')
    try:return b.decode('utf-8-sig')
    except UnicodeDecodeError:pass
    best=None
    for e in('cp950','gb18030','cp932'):
        try:t=b.decode(e)
        except UnicodeDecodeError:continue
        n=sum(1 for c in t if '\u4e00'<=c<='\u9fff');common=sum(c in COMMON for c in t);kana=sum('\u3041'<=c<='\u30fa' for c in t);odd=sum('\ue000'<=c<='\uf8ff' or '\uff61'<=c<='\uff9f' for c in t)
        s=(common*4+kana*2-odd*5)/max(1,n+kana)
        if best is None or s>best[0]:best=(s,t)
    return best[1] if best else b.decode('utf-8','replace')
COMMON=set('的一是不了在人有我他這这個个們们你來来到時时大地為为子中說说生國国年就那和要她出也得裡里後后自以會会家可下過过天去能對对小多然於于心學学麼么都好看起發发當当沒没成只如事把還还用第樣样道想作種种美總总從从無无情己面最女但現现前些所同日手又行意動动方期它頭头經经長长兒儿回位分愛爱老因很給给名法間间斯知世什兩两次使身者被高已親亲其進进此話话常與与活正感情再唱歌讓让夜夢梦')
TAG=re.compile(r'\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]')
INFO=re.compile(r'^\s*(歌手|歌名|曲名|演唱|主唱|原唱|詞|曲|词|作詞|作词|作曲|編曲|编曲|製作人?|制作人?|監製|监制|專輯|专辑|混音|錄音|录音|和聲|和声|OP|SP|Lyrics?|Lyricist|Composer|Arranger|Produce[rd]?|Artist|Title|Album)\s*(by)?\s*[：:]',re.I)
ROLE=r'(?:作|填|曲|编|編|改)?[詞词](?:人|曲)?|(?:作|譜|谱)?曲(?:人|者)?|編曲|编曲|.{0,8}(?:導演|导演|製作|制作|監製|监制|統籌|统筹|企劃|企划|錄音|录音|混音|母帶|母带|後期|后期|和聲|和声|合聲|合声|和音|吉他|貝斯|贝斯|鋼琴|钢琴|鍵盤|键盘|弦樂|弦乐|二胡|古箏|古筝|笛|鼓|配樂|配乐|演奏|工程|錄音室|录音室|攝影|摄影|剪輯|剪辑|燈光|灯光|美術|美术|造型|化妝|化妆|編舞|编舞|演員|演员|主演|出品|發行|发行|版權|版权|公司|廠牌|厂牌|專輯|专辑|唱片|原唱|翻唱|演唱|主唱|歌手|歌名|曲名|語言|语言).{0,8}|OP|SP|ISRC|(?:MV|Music Video|Written|Composed|Arranged|Produced|Directed|Mixed|Mastered|Recorded|Lyrics?|Lyricist|Composer|Arranger|Producer|Director|Mixing|Mastering|Recording|Executive|Vocal|Backing|Guitars?|Bass|Drums?|Piano|Keyboards?|Strings?|Artist|Singer|Title|Album|Label)[\w .&/]{0,24}'
CRED=re.compile(r'^\s*((?:%s)(?:\s*[/／&＆、+]\s*(?:%s))*)\s*[：:]\s*(\S.*)$'%(ROLE,ROLE),re.I)
CRED0=re.compile(r'^\s*((?:作|填)?[詞词]|(?:作|譜|谱)?曲|編曲|编曲|監製|监制|製作人?|制作人?|(?:MV)?\s?(?:導演|导演))[ \u3000]+(\S.*)$',re.I)
SING=re.compile(r'^\s*(男|女|合|合唱|男女|齊|齐|all|both|rap|[a-z])\s*[：:]',re.I)
def clean(l):return re.sub(r'\s+',' ',unicodedata.normalize('NFC',re.sub(r'<\d+:\d+(?:[.:]\d+)?>','',TAG.sub('',l)).replace('\u3000',' '))).strip()
def credits(t):
    """歌詞檔裡的作詞、作曲、導演等資訊。回傳 (這些行的編號, [(項目, 內容)])。第一句歌詞之前，只要是「項目：內容」都算"""
    no=set();out=[];head=True
    for i,l in enumerate(t.replace('\r','\n').split('\n')):
        s=clean(l)
        if not s or re.match(r'^\[\w+:.*\]$',s):continue
        m=CRED.match(s) or (CRED0.match(s) or (None if SING.match(s) else re.match(r'^([^：:，,。！？!?]{1,24})\s*[：:]\s*(\S.*)$',s)) if head else None)
        if not m:
            if not INFO.match(s):head=False
            continue
        no.add(i);k=(m[1].strip(),m[2].strip())
        if k not in out:out.append(k)
    return no,out
def lrc(t):
    """回傳 [(時間或 None, 這一句)]，時間照順序"""
    out=[];off=0;m=re.search(r'\[offset:\s*([+-]?\d+)\]',t,re.I)
    if m:off=int(m[1])/1000
    cr=credits(t)[0]
    for i,l in enumerate(t.replace('\r','\n').split('\n')):
        if i in cr:continue
        g=TAG.findall(l);s=clean(l)
        if re.match(r'^\[\w+:.*\]$',s) or not s or INFO.match(s) or re.fullmatch(r'[\[(（【]?\s*(music|instrumental|intro|outro|間奏|间奏|前奏|尾奏|純音樂|纯音乐)\s*[\])）】]?',s,re.I) or not any(units(s)):continue
        if not g:out.append((None,s))
        for a,b,c in g:out.append((int(a)*60+int(b)+(int(c)/10**len(c) if c else 0)-off,s))
    timed=[x for x in out if x[0] is not None]
    return sorted(timed,key=lambda x:x[0]) if len(timed)>len(out)/2 else [(None,s) for _,s in out]

# ---- 一句歌詞切成要對時的單位：中日韓一個字一個，英文一個單字一個 ----
KSMALL=set('ぁぃぅぇぉゃゅょゎァィゥェォャュョヮ')
def cjk(c):return '\u3400'<=c<='\u9fff' or c in'々〆'
def kana(c):return '\u3041'<=c<='\u3096' or '\u30a1'<=c<='\u30fa' or c=='ー'
def units(s):
    """[(開始位置, 結束位置, 字)]；標點和空白不算"""
    out=[];i=0
    while i<len(s):
        c=s[i]
        if cjk(c) or kana(c) or '\uac00'<=c<='\ud7a3':
            j=i+1
            while j<len(s) and s[j] in KSMALL and kana(c):j+=1
            out.append((i,j,s[i:j]));i=j
        elif c.isalnum():
            j=i+1
            while j<len(s) and (s[j].isalnum() and not cjk(s[j]) and not kana(s[j]) and not '\uac00'<=s[j]<='\ud7a3' or s[j] in"'’" and j+1<len(s) and s[j+1].isalpha()):j+=1
            out.append((i,j,s[i:j]));i=j
        else:i+=1
    return out

# ---- 聲音特徵（跟模型訓練時一樣的算法） ----
def mel():
    f=lambda x:1127*np.log(1+x/700);lo,hi=f(20.),f(8000.);d=(hi-lo)/81;m=f(np.arange(257)*SR/512);b=np.zeros((80,257),'f4')
    for k in range(80):l=lo+k*d;b[k]=np.maximum(0,np.minimum((m-l)/d,(l+2*d-m)/d))
    b[:,256]=0;return b
def fbank(x):
    n=max(1,1+(len(x)-400)//160);i=np.arange(400)[None]+160*np.arange(n)[:,None];f=(x[np.minimum(i,len(x)-1)]*32768).astype('f4');f-=f.mean(1,keepdims=True)
    f=np.concatenate([f[:,:1]*.03,f[:,1:]-.97*f[:,:-1]],1)*(0.54-0.46*np.cos(2*np.pi*np.arange(400)/399)).astype('f4')
    p=np.abs(np.fft.rfft(f,512))**2;return np.log(np.maximum(p@mel().T,1.1920929e-07)).astype('f4')
LANGS={'國語':'zh','台語':'zh','粵語':'yue','英語':'en','日語':'ja','韓語':'ko'}
class Model:
    def __init__(s,path=None):
        import onnxruntime as ort
        o=ort.SessionOptions();o.log_severity_level=3;o.intra_op_num_threads=max(1,(os.cpu_count() or 2)//2)
        s.s=ort.InferenceSession(path or res('voice.onnx'),o,providers=['CPUExecutionProvider']);m=s.s.get_modelmeta().custom_metadata_map;s.m=m
        s.mean=np.array(m['neg_mean'].split(','),'f4');s.std=np.array(m['inv_stddev'].split(','),'f4')
        s.tok={}
        with open(os.path.join(os.path.dirname(path),'tokens.txt') if path else res('tokens.txt'),encoding='utf-8') as f:
            for l in f:
                w,i=l.rstrip('\n').rsplit(' ',1);s.tok.setdefault(w,int(i))
    def run(s,x,lang,ids):
        """回傳 (每格×每個 id 的分數, 空白分數, 每格最高分)；分段算，避免整首太長"""
        f=fbank(x);n=(len(f)+5)//6;p=np.concatenate([np.repeat(f[:1],3,0),f,np.repeat(f[-1:],9,0)]);F=np.stack([p[i*6:i*6+7].reshape(-1) for i in range(n)]);F=(F+s.mean)*s.std
        C,O=500,50;A=np.zeros((n,len(ids)),'f4');B=np.zeros(n,'f4');M=np.zeros(n,'f4');T=np.zeros(n,'i4')
        for a in range(0,n,C-2*O):
            b=min(n,a+C);z=F[a:b][None].astype('f4')
            y=s.s.run(None,{'x':z,'x_length':np.array([b-a],'i4'),'language':np.array([int(s.m['lang_'+lang])],'i4'),'text_norm':np.array([int(s.m['without_itn'])],'i4')})[0][0][4:]
            y=y-y.max(1,keepdims=True);y=y-np.log(np.exp(y).sum(1,keepdims=True));l=a+(O if a else 0);k=l-a;q=y[k:]
            A[l:b]=q[:,ids];B[l:b]=q[:,0];M[l:b]=q.max(1);T[l:b]=q.argmax(1)
            if b==n:break
        return A,B,M,T

def groups(m,words):
    """每個字可以對應到模型的哪些字：同音字都算（歌詞是繁體、模型聽成別的同音字也沒關係）"""
    from pypinyin import pinyin,Style
    from opencc import OpenCC
    t2s=OpenCC('t2s');by={};kr={}
    for w,i in m.tok.items():
        if len(w)==1 and cjk(w):
            for p in set(pinyin(w,style=Style.NORMAL,heteronym=True)[0]):by.setdefault(p,[]).append(i)
    import json
    with open(res('kanji.json'),encoding='utf-8') as f:rd=json.load(f)
    head={};out={} # 模型聽到「君」、歌詞寫「きみ」：第一個音對得上也算
    for h,ks in rd.items():head.setdefault(h[0],[]).extend(m.tok[k] for k in ks if k in m.tok)
    def one(w,ja):
        if cjk(w):
            c=t2s.convert(w);g=[m.tok[x] for x in{w,c} if x in m.tok]
            if ja:return [sorted(set(g+sum(([m.tok[x] for x in ks if x in m.tok]+([m.tok[h[0]]] if h[0] in m.tok else []) for h,ks in rd.items() if w in ks),[])))]
            return [sorted(set(g+sum((by.get(p,[]) for p in pinyin(c,style=Style.NORMAL,heteronym=True)[0]),[])))]
        if kana(w[0]):
            r=[]
            for c in w:
                h=chr(ord(c)-96) if '\u30a1'<=c<='\u30f6' else c;k=chr(ord(h)+96) if '\u3041'<=h<='\u3096' else h;big=lambda z:z.translate(str.maketrans('ぁぃぅぇぉゃゅょゎァィゥェォャュョヮっッ','あいうえおやゆよわアイウエオヤユヨワつツ'))
                r.append(sorted({m.tok[x] for x in(h,k,big(h),big(k)) if x in m.tok}|set(head.get(h,[]))))
            return r
        if '\uac00'<=w<='\ud7a3':return [[m.tok[x] for x in(w,'▁'+w) if x in m.tok]]
        w=w.lower().replace('’',"'");r=[];i=0;p='▁'+w # 英文：由長到短切成模型的字塊
        while i<len(p):
            for j in range(len(p),i,-1):
                if p[i:j] in m.tok:r.append([m.tok[p[i:j]]]+([m.tok[p[1:j]]] if i==0 and p[1:j] in m.tok else []));i=j;break
            else:i+=1
        return r or [[]]
    for w,ja in words:out[w,ja]=one(w,ja)
    return out

def viterbi(E,blank,star,lines,same,lo,hi,skip,tl=0):
    """lines：每句的 token 編號清單（E 的欄）。每句可以整句跳過（沒唱到）；句子之間可以有歌詞沒寫的人聲。
    回傳每句每個 token 的 (開始格, 結束格)，跳過的句子是 None"""
    T=len(blank);L=len(lines);st=[0];col=[-1];ln=[0];k0=[];S=1
    for i,l in enumerate(lines):
        k0.append(S)
        for j,c in enumerate(l):
            col.append(c);ln.append(i)
            if j<len(l)-1:col.append(-2);ln.append(i)
        S=len(col);st.append(S);col.append(-1);ln.append(i+1);S+=1
    col=np.array(col);S=len(col);st=np.array(st);tk=col>=0;bl=col==-2;tc=np.where(tk,col,0)
    can=np.zeros(S,bool) # token 可以不經過空白直接接前一個 token
    for i,l in enumerate(lines):
        for j in range(1,len(l)):can[k0[i]+2*j]=not same(l[j-1],l[j])
    direct=np.zeros(S,bool);direct[[k0[i] for i in range(1,L)]]=True # 上一句最後一個字直接接下一句
    f0=np.full(S,0);f1=np.full(S,T)
    for i in range(L):f0[k0[i]:st[i+1]]=lo[i];f1[k0[i]:st[i+1]]=hi[i]
    cum=np.concatenate([[0],np.cumsum(skip)]);D=np.full(S,-1e9,'f4');D[0]=0;P=np.zeros((T,S),'i1');Q=np.zeros((T,L+1),'i2')
    D[st]=-cum
    Q[0]=0
    for t in range(T):
        a=D;b=np.concatenate([[-1e9],D[:-1]]);c=np.concatenate([[-1e9,-1e9],D[:-2]]);c=np.where(can|direct,c,-1e9)
        n=a;p=np.zeros(S,'i1');u=b>n;n=np.where(u,b,n);p[u]=1;u=c>n;n=np.where(u,c,n);p[u]=2
        e=np.where(tk,E[t,tc],np.where(bl,blank[t],star[t]));e=np.where((t<f0)|(t>=f1),-60,e);n=n+e
        z=n[st]+cum;m=np.maximum.accumulate(z);w=np.where(z>=m,np.arange(L+1),0);w=np.maximum.accumulate(w);n[st]=m-cum;Q[t]=w;P[t]=p;D=n
    end=D[st].copy();end[1:]=np.maximum(end[1:],D[st[1:]-1]);n=np.array([len(l) for l in lines]);tail=np.concatenate([np.cumsum((4+(tl or TAIL)*n)[::-1])[::-1],[0]]) # 影片比歌詞短：後面沒唱到的整段不要
    q=int(np.argmax(end-tail));s=int(st[q]) if q==0 or D[st[q]]>=D[st[q]-1] else int(st[q]-1);path=np.zeros(T,'i4');pos={int(x):i for i,x in enumerate(st)}
    for t in range(T-1,-1,-1):
        if s in pos:s=int(st[Q[t][pos[s]]])
        path[t]=s;s-=int(P[t][s])
        if s<0:s=0
    out=[]
    for i,l in enumerate(lines):
        r=[]
        for j in range(len(l)):
            w=np.nonzero(path==k0[i]+2*j)[0]
            if len(w)==0:r=None;break
            r.append((int(w[0]),int(w[-1])+1))
        out.append(r)
    return out

def refill(go,R,flat,on,weak):
    """聽不清楚而被跳過的句子：前後有空檔、空檔裡又有人聲，就放回去。沒有空檔的（影片裡真的沒唱）維持跳過"""
    N=len(R);n=len(on);ok=[k for k in range(N) if R[k] and not weak[k]]
    if not ok or all(R):return R
    rate=float(np.median([(R[k][-1][0]-R[k][0][0])/max(1,len(flat[k])-1) for k in ok]));need=lambda k:max(.1/HOP,rate*.75)*len(flat[k]) # 照這首歌自己的速度估一句要多久
    def span(r):
        s=0;e=len(r)-1;g=2.5/HOP # 頭尾有字被拉到很遠的地方，不算
        for k in range(1,len(r)):
            if r[k][0]-r[k-1][0]>g and not on[r[k-1][0]+int(1/HOP):r[k][0]].mean()>.5:
                if k<=len(r)/2:s=k
                elif e==len(r)-1:e=k-1
        return r[s][0],r[e][0],r[e][1]
    P=[span(r) if r else None for r in R];pick={};i=0
    while i<N:
        if R[i]:i+=1;continue
        j=i
        while j<N and not R[j]:j+=1
        s0=i;e0=j # 旁邊沒把握的句子常常是被擠歪的，一起重排
        while s0>0 and R[s0-1] and weak[s0-1]:s0-=1
        while e0<N and R[e0] and weak[e0]:e0+=1
        p=P[s0-1] if s0 else None;q=P[e0] if e0<N else None
        a=min(p[2],p[1]+int(.6/HOP)) if p else 0;b=q[0] if q else n;v=int(on[a:b].sum());near=[k for k in range(s0,e0) if R[k]];best=None
        for s in range(i,j):
            for e in range(s+1,j+1):
                K=near+list(range(s,e))
                if sum(map(need,K))>v:continue
                d=abs(sum(rate*len(flat[k]) for k in K)/v-1)-(.1 if e==j else 0) # 唱的時間最接近這段空檔的；差不多就選靠後面的，才接得上下一句
                if best is None or d<best[0]:best=(d,s,e)
        if best:
            for k in range(s0,e0):
                if R[k] or best[1]<=k<best[2]:pick[k]=(a,b)
        i=max(j,e0)
    if not pick:return R
    lo=[n]*N;hi=[n]*N;sk=np.zeros(N);w=int(1.5/HOP);z=int(.3/HOP)
    for k in range(N):
        if k in pick:lo[k]=max(0,pick[k][0]-z);hi[k]=min(n,pick[k][1]+z);sk[k]=900
        elif R[k]:lo[k]=max(0,P[k][0]-w);hi[k]=min(n,P[k][2]+w);sk[k]=900
    Q=go(lo,hi,sk,900.);return Q if all(Q[k] for k in range(N) if k in pick or R[k]) else R
def level(x):
    """每格的人聲大小（分貝）"""
    h=int(SR*HOP);n=len(x)//h;return 20*np.log10(np.sqrt((x[:n*h].reshape(n,h)**2).mean(1))+1e-6)
def finish(s,u,l,r,nx,on,score,shift,e0=None):
    """一句的格數 → 每個字的時間"""
    st=[];k=0;sc=[]
    for q in l:st.append(r[k][0]);sc+=[score(k+z,a,b) for z,(a,b) in enumerate(r[k:k+len(q)])];k+=len(q)
    e=r[-1][1];q=0 # 最後一個字：人聲停了才算唱完
    while e<nx and q<8:q=0 if on[min(e,len(on)-1)] else q+1;e+=1
    e=max(r[-1][1],min(e-q,st[-1]+int(6/HOP)))
    if len(st)>1 and st[1]-st[0]>.5/HOP: # 第一個字和第二個字中間有停頓：第一個字抓太早了，移到停頓之後
        z=[k for k in range(st[0]+1,st[1]) if not on[k:k+5].any()]
        if z:st[0]=max(st[0],min(st[1]-3,next((k for k in range(z[-1]+1,st[1]) if on[k]),st[1]-7)))
    T=[z*HOP+shift for z in st]+[max(e*HOP+shift,st[-1]*HOP+shift+.2)]
    for z in range(len(T)-2,-1,-1):T[z]=min(T[z],T[z+1]-.03)
    return {'t':s,'u':[[a,b,round(T[z],3),round(T[z+1],3)] for z,(a,b,_) in enumerate(u)],'a':round(T[0],3),'b':round(T[-1],3),'w':bool(np.mean(np.array(sc)<-4)>.45),'s':True,'q':round(float(np.mean(sc)),2)}
def trim(L):
    """上一句的尾音拖到下一句開口之後：收在下一句開口的時候"""
    p=None
    for l in L:
        if not l['s'] or not l['u']:continue
        if p and p['u'][-1][2]+.1<l['a']<p['b']:p['b']=p['u'][-1][3]=l['a']
        p=l
SLOW=(1,.84,.75,.67,.6)
def chant(m,x,lyr,lang,win,shift=.06,cb=lambda p:None):
    """RAP、唸白、唱腔：已經知道這幾句大概在哪裡，只在那裡聽。放慢又降低音調多聽幾次，取最清楚的那次。
    lyr：這幾句的字。win：每句 (最早幾秒, 最晚幾秒)。一定每句都會排進去"""
    a0=max(0,min(a for a,_ in win)-.3);b0=min(len(x)/SR,max(b for _,b in win)+.3);n=int((b0-a0)/HOP);U=[units(s) for s in lyr]
    if n<sum(map(len,U))*2:return None
    ja=lang=='日語' or sum(kana(c) for s in lyr for c in s)>20;G=groups(m,{(w,ja) for u in U for *_,w in u});gid={};L=[]
    for u in U:
        l=[]
        for *_,w in u:
            q=[]
            for g in G[w,ja]:k=tuple(g);gid.setdefault(k,len(gid));q.append(gid[k])
            l.append(q)
        L.append(l)
    allid=sorted({i for k in gid for i in k});at={i:k for k,i in enumerate(allid)};code='ja' if ja else LANGS.get(lang,'auto');en=code!='en' and any(w[0].isascii() for u in U for *_,w in u)
    E=np.full((n,len(gid)),-12.,'f4');B=np.full(n,-12.,'f4');P=1.5;y=x[int(max(0,a0-P)*SR):int((b0+P)*SR)];p=min(a0,P);J=[(s,c) for s in SLOW for c in([code,'en'] if en else [code])]
    for z,(sp,cd) in enumerate(J):
        w=np.interp(np.arange(int(len(y)/sp))*sp,np.arange(len(y)),y).astype('f4') # 放慢，音調也跟著降
        A_,B_,M_,_=m.run(w,cd,allid);tt=(np.arange(len(B_))*.06+.03)*sp-p;i=np.clip(np.searchsorted(tt,(np.arange(n)+.5)*HOP),0,len(B_)-1);cb((z+1)/len(J))
        for g,c in gid.items():
            if g:E[:,c]=np.maximum(E[:,c],A_[i][:,[at[q] for q in g]].max(1)-M_[i])
        B=np.maximum(B,B_[i]-M_[i])
    E[:,[c for g,c in gid.items() if not g]]=-3;flat=[[c for q in l for c in q] for l in L];N=len(L);f=lambda s:int(round((s-a0)/HOP))
    R=viterbi(E,B,np.maximum(B,STAR),flat,lambda a,b:a==b,[max(0,f(a)) for a,_ in win],[min(n,f(b)) for _,b in win],np.full(N,900.),900.)
    lv=level(x);on=(lv>np.percentile(lv,90)-24)[int(round(a0/HOP)):][:n];out=[]
    if len(on)<n:on=np.concatenate([on,np.zeros(n-len(on),bool)])
    for i,(s,u,l,r) in enumerate(zip(lyr,U,L,R)):
        nx=min(n,next((z[0][0] for z in R[i+1:] if z),f(win[i][1])))
        if not r or r[-1][0]-r[0][0]<len(u)*.07/HOP: # 擠在一起，表示還是聽不出來：在它的時間裡平均分配
            a=r[0][0] if r and r[0][0]+len(u)*3<nx else max(0,min(f(win[i][0])+10,nx-len(u)*3));a=max(0,a);b=max(a+len(u)*3,min(nx,a+int(len(u)*.45/HOP)));st=np.linspace(a,b,len(u)+1)*HOP+a0+shift
            out.append({'t':s,'u':[[p0,p1,round(float(st[k]),3),round(float(st[k+1]),3)] for k,(p0,p1,_) in enumerate(u)],'a':round(float(st[0]),3),'b':round(float(st[-1]),3),'w':True,'s':True,'q':-12.});continue
        q=finish(s,u,l,r,nx,on,lambda z,a,b:float(E[a:b,flat[i][z]].max()),shift)
        for k in q['u']:k[2]=round(k[2]+a0,3);k[3]=round(k[3]+a0,3)
        q['a']=round(q['a']+a0,3);q['b']=round(q['b']+a0,3);out.append(q)
    return out
def align(m,x,lyr,lang,cb=lambda p:None,shift=.06):
    """x：16k 單聲道人聲。lyr：lrc() 的結果。回傳 [{t:歌詞, u:[[開始位置,結束位置,開始秒,結束秒]...], a, b, w:沒把握, s:有沒有唱到}]"""
    U=[units(s) for _,s in lyr];ja=lang=='日語' or sum(kana(c) for _,s in lyr for c in s)>20;G=groups(m,{(w,ja) for u in U for *_,w in u})
    gid={};ids=[];cols=[];L=[]
    for u in U:
        l=[]
        for *_,w in u:
            q=[]
            for g in G[w,ja]:
                k=tuple(g);gid.setdefault(k,len(gid));q.append(gid[k])
            l.append(q)
        L.append(l)
    allid=sorted({i for k in gid for i in k});at={i:n for n,i in enumerate(allid)};code='ja' if ja else LANGS.get(lang,'auto');en=[c for w,q in((w,q) for u,l in zip(U,L) for (*_,w),q in zip(u,l)) if w[0].isascii() for c in q]
    n=len(x)//int(SR*HOP);E=np.full((n,len(gid)),-9.,'f4');B=np.zeros(n,'f4');M=np.zeros(n,'f4')
    mix=code!='en' and len(en)>0;en=set(en);run=[(h,code) for h in(0,1)]+([(0,'en')] if mix else []) # 錯開半格再算一次，時間解析度加倍；夾英文的歌再用英文聽一次
    for z,(h,cd) in enumerate(run):
        a,b,mx,_=m.run(np.concatenate([x[h*int(SR*HOP):],np.zeros(800,'f4')]),cd,allid);cb(.9*(z+1)/len(run));k=min(len(b),len(range(h,n,2)));d=slice(h,h+2*k,2)
        if z<2:B[d]=np.maximum(b[:k]-mx[:k],-12);M[d]=mx[:k]
        for g,c in gid.items():
            if not g:continue
            v=np.maximum(a[:k,[at[i] for i in g]].max(1)-mx[:k],-12)
            if z<2:E[d,c]=v
            elif c in en:E[d,c]=np.maximum(E[d,c],v);k2=min(k,len(range(1,n,2)));E[1:1+2*k2:2,c]=np.maximum(E[1:1+2*k2:2,c],v[:k2]-.3)
    E[:,[c for g,c in gid.items() if not g]]=-3
    if ja:E=np.maximum(E,FLOOR)
    star=np.maximum(B,STAR);flat=[[c for q in l for c in q] for l in L];skip=np.array([SK0+SK1*len(l) for l in flat]);same=lambda a,b:a==b
    go=lambda lo,hi,sk,tl=0:viterbi(E,B,star,flat,same,lo,hi,sk,tl);N=len(L);R=go([0]*N,[n]*N,skip);off=None
    lv=level(x);on=lv>np.percentile(lv,90)-24;le=max([z[-1][1] for z in R if z] or [0])
    if any(z is None for z in R[-2:]) and on[le+100:].sum()*HOP>25:R=go([0]*N,[n]*N,skip,6.) # 後面明明還在唱，歌詞不該提早結束
    tm=[t for t,_ in lyr]
    if tm and tm[0] is not None: # 動態歌詞：版本不同會整首差幾秒，先抓出差多少，再用它的時間限制每一句
        d=[r[0][0]*HOP-t for r,t in zip(R,tm) if r]
        if len(d)>=max(3,N*.3):
            off=float(np.median(d));near=np.mean(np.abs(np.array(d)-off)<1.5)
            if near>=.5:R=go([max(0,int((t+off-2)/HOP)) for t in tm],[min(n,int((tm[i+1]+off+2.5)/HOP)) if i+1<N else n for i in range(N)],skip*1.6)
            else:off=None
    weak=[bool(r) and np.mean([E[a:b,flat[i][k]].max()<-4 for k,(a,b) in enumerate(r)])>.45 for i,r in enumerate(R)];R=refill(go,R,flat,on,weak) if off is None else R
    cb(.95);out=[]
    for i,((_,s),u,l,r) in enumerate(zip(lyr,U,L,R)):
        if r is None:out.append({'t':s,'u':[],'a':0,'b':0,'w':True,'s':False});continue
        nx=next((z[0][0] for z in R[i+1:] if z),n);out.append(finish(s,u,l,r,nx,on,lambda z,a,b:float(E[a:b,flat[i][z]].max()),shift))
    if off is not None: # 動態歌詞：聽不出來、或離歌詞寫的時間太遠的句子，照歌詞的時間再仔細聽一次
        good=[i for i in range(N) if R[i] and not weak[i] and abs(out[i]['a']-shift-tm[i]-off)<1.2];bad=[i for i in range(N) if i not in set(good)];T0=[0.]*N
        for i in range(N):near=sorted(good,key=lambda k:abs(k-i))[:5];T0[i]=tm[i]+(float(np.median([out[k]['a']-shift-tm[k] for k in near])) if near else off)
        end=lambda i:min(T0[i+1] if i+1<N else len(x)/SR,T0[i]+10)
        i=0
        while i<len(bad):
            j=i
            while j+1<len(bad) and bad[j+1]==bad[j]+1 and T0[bad[j+1]]-T0[bad[j]]<12:j+=1
            K=[k for k in bad[i:j+1] if T0[k]>-.5 and on[max(0,int(T0[k]/HOP)):int(end(k)/HOP)].sum()*HOP>.3] # 影片沒有這段就不放
            for k in bad[i:j+1]:
                if k not in K:out[k]={'t':lyr[k][1],'u':[],'a':0,'b':0,'w':True,'s':False}
            if K:
                win=[(max(0,T0[k]-.9,out[k-1]['u'][-1][2]+.3 if k-1 in good else 0),max(end(k)+.9 if k+1<N and k+1 not in good else min(end(k)+.3,out[k+1]['a'] if k+1<N else 1e9),T0[k]+1)) for k in K];C=chant(m,x,[lyr[k][1] for k in K],lang,win,shift)
                for k,c in zip(K,C or []):out[k]=c
            i=j+1
        trim(out)
    cb(1);return out,off
