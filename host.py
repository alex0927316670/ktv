"""和主機上的 KTV 播放器說話：看歌單、傳歌、改名、刪除（只走家裡的網路）"""
import http.client,json,os,re,urllib.parse
PORT=int(os.environ.get('KTVM_PORT','8898'))
EXT=('.mp4','.m4v','.mkv','.webm','.mov','.ts','.mpg','.mpeg','.avi') # 主機收得下的檔案
LANG=[('1','國語'),('3','台語'),('2','粵語'),('4','英語'),('5','日語'),('6','韓語')]
class Err(Exception):pass
OFF='連不到主機，請確認主機開著、KTV 播放器在執行'
def okip(s):
    m=re.fullmatch(r'(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})',s or '')
    if not m:return False
    a=[int(x) for x in m.groups()]
    return max(a)<256 and (a[0]==10 or a[:2]==[192,168] or a[0]==172 and 16<=a[1]<32 or a[0]==127)
def initials(n):
    try:from pypinyin import lazy_pinyin,Style
    except ImportError:return ''
    r=''
    for w in re.findall(r'[A-Za-z0-9]+|[\u3400-\u9fff]',re.sub(r'\(.*?\)|（.*?）','',n)):r+=''.join(lazy_pinyin(w,style=Style.FIRST_LETTER)) if '\u3400'<=w[0]<='\u9fff' else w[0]
    return r.lower()
class Host:
    def __init__(s,ip):s.ip=ip
    def con(s,t):return http.client.HTTPConnection(s.ip,PORT,timeout=t)
    def out(s,r):
        t=r.read()
        try:j=json.loads(t.decode('utf-8'))
        except ValueError:raise Err('主機的播放器版本太舊，請更新到 2.7 以上')
        if j.get('status')!=200:raise Err(j.get('message') or '主機沒有答應')
        return j
    def songs(s):
        c=s.con(6)
        try:c.request('GET','/mine');return s.out(c.getresponse())
        except (OSError,http.client.HTTPException):raise Err(OFF)
        finally:c.close()
    def cmd(s,name,body):
        c=s.con(15)
        try:c.request('POST','/'+name,json.dumps(body).encode(),{'Content-Type':'application/json','Origin':f'http://{s.ip}:{PORT}'});return s.out(c.getresponse())
        except (OSError,http.client.HTTPException):raise Err(OFF)
        finally:c.close()
    def set(s,x,name,singer,lang):return s.cmd('mine_set',{'no':x['no'],'name':name,'singer':singer,'lang':lang,'lr':1 if x.get('lr') else 0,'py':initials(name)})
    def delete(s,no):return s.cmd('mine_del',{'songid':no})
    def send(s,f,name,singer,lang,cb,stop,kind='a'):
        n=os.path.getsize(f);q=urllib.parse.urlencode({'name':name,'singer':singer,'lang':lang,'kind':kind,'ext':os.path.splitext(f)[1][1:].lower(),'py':initials(name)});c=s.con(60);d=0
        try:
            c.putrequest('POST','/mine_up?'+q);c.putheader('Origin',f'http://{s.ip}:{PORT}');c.putheader('Content-Type','application/octet-stream');c.putheader('Content-Length',str(n));c.endheaders()
            with open(f,'rb') as h:
                while True:
                    if stop():return None
                    b=h.read(1<<18)
                    if not b:break
                    c.send(b);d+=len(b);cb(d/n)
            return s.out(c.getresponse())
        except (OSError,http.client.HTTPException):raise Err('傳到一半中斷了，請再傳一次' if d else OFF)
        finally:c.close()
