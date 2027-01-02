"""上網找歌詞：LRCLIB（免費、不用帳號）。只送出歌名和歌手。"""
import json,re,time,difflib,unicodedata,urllib.request,urllib.parse,urllib.error
URL='https://lrclib.net/api/search?';UA='KTVMaker/1.5'
class Err(Exception):pass
_cc={};_last=[0.,0.]
def cc(k,s):
    from opencc import OpenCC
    if k not in _cc:_cc[k]=OpenCC(k)
    return _cc[k].convert(s)
def simp(t):
    """是不是簡體：只在簡體出現的字比只在繁體出現的多"""
    if re.search('[\u3041-\u30fa\uac00-\ud7a3]',t):return False
    h=''.join(c for c in t if '\u4e00'<=c<='\u9fff');a=sum(x!=y for x,y in zip(h,cc('s2t',h)));b=sum(x!=y for x,y in zip(h,cc('t2s',h)));return a>b
def trad(t):return cc('s2tw',t) if simp(t) else t
def norm(s):
    s=re.sub(r'[\(（\[【「].*?[\)）\]】」]','',unicodedata.normalize('NFKC',s));return re.sub(r'[\W_]+','',cc('t2s',s)).lower()
def get(q):
    if time.time()<_last[1]:raise Err(f'歌詞庫太忙，請等 {int(_last[1]-time.time())+1} 秒再試')
    time.sleep(max(0,_last[0]+.35-time.time()))
    try:
        with urllib.request.urlopen(urllib.request.Request(URL+urllib.parse.urlencode(q),headers={'User-Agent':UA,'Lrclib-Client':UA}),timeout=15) as r:j=json.loads(r.read(20000000))
    except urllib.error.HTTPError as e:
        if e.code in(429,503):
            try:w=int(e.headers.get('Retry-After') or 5)
            except ValueError:w=30
            _last[1]=time.time()+w+1;raise Err(f'歌詞庫太忙，請等 {w+1} 秒再試')
        raise Err(f'歌詞庫現在不能用（{e.code}），請晚點再試')
    except (OSError,ValueError):raise Err('連不到歌詞庫，請確認電腦有上網')
    finally:_last[0]=time.time()
    return j if isinstance(j,list) else []
def search(name,singer,dur=0):
    """回傳 [{n,g,dur,timed,conv,text}]，最合適的在前面"""
    name=re.sub(r'\s+',' ',name).strip();singer=re.sub(r'\s+',' ',singer).strip()
    if not name:raise Err('請先填歌名')
    N=norm(name);G=[x for x in(norm(p) for p in re.split(r'[,，、/&＆+]| feat\.? | ft\.? ',singer)) if x];seen={};Q=[]
    for q in([{'q':name+' '+singer}] if singer else [])+([{'track_name':cc('t2s',name),'artist_name':cc('t2s',singer)}] if singer else [])+[{'track_name':name},{'track_name':cc('t2s',name)}]:
        if q not in Q:Q.append(q)
    def good():return sum(1 for x in seen.values() if x['s']>=3 and x['timed'])
    for q in Q:
        for x in get(q):
            t=x.get('syncedLyrics') or x.get('plainLyrics') or ''
            if not t.strip() or x.get('id') in seen:continue
            a=norm(x.get('trackName') or '');g=norm(x.get('artistName') or '');full=norm((x.get('trackName') or '').replace('(',' ').replace(')',' '))
            s=2 if a==N else 1.2 if N and (N in a or N in full) else 0
            if not s and difflib.SequenceMatcher(None,a,N).ratio()<.75:continue
            if G:s+=1 if any(p in g or p in full or (g and g in p) for p in G) else 0
            d=float(x.get('duration') or 0);timed=bool(x.get('syncedLyrics'));seen[x['id']]={'n':trad(x.get('trackName') or ''),'g':trad(x.get('artistName') or ''),'dur':d,'timed':timed,'conv':simp(t),'text':trad(t),'s':s,'r':s+.8*timed-(min(1.5,abs(d-dur)/12) if dur and d else .5)}
        if good()>=3:break
    L=sorted(seen.values(),key=lambda x:-x['r']);out=[];had=set()
    for x in L:
        k=re.sub(r'\s','',x['text'])
        if k in had:continue
        had.add(k);out.append({k:x[k] for k in('n','g','dur','timed','conv','text')})
    return out[:12]
