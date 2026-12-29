import os,sys,threading,queue,time,tempfile,re,traceback
import json
import engine as E
import host as H
VER='1.1'
CONF=os.path.join(os.environ.get('APPDATA') or os.path.expanduser('~'),'KTVMaker.json')
def conf():
    try:
        with open(CONF,encoding='utf-8') as f:return json.load(f)
    except (OSError,ValueError):return {}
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
if len(sys.argv)>1 and sys.argv[1]=='--cli':
    t=time.time();r=[];cpu='--cpu' in sys.argv
    def rm():
        if not r:r.append(E.Remover(log,cpu))
        return r[0]
    try:
        E.make(sys.argv[2],sys.argv[3],'--plain' not in sys.argv,rm,lambda p,s:None,lambda:False,sys.argv[3]+'.wav');log(f'CLI 完成 {time.time()-t:.0f} 秒 {r[0].dev if r else ""}');sys.exit(0)
    except Exception:log(traceback.format_exc());sys.exit(1)
import tkinter as tk
from tkinter import filedialog,messagebox,simpledialog
from tkinterdnd2 import TkinterDnD,DND_FILES
if os.name=='nt':
    import ctypes
    try:ctypes.windll.shcore.SetProcessDpiAwareness(1)
    except Exception:pass
BG,CARD,LINE,INK,MUTE,ACC,YEL,OK,BAD,DARK='#16081f','#241133','#4a2d66','#f6eefc','#c3b2d3','#ff3d8b','#ffd23f','#3ddc97','#ff8a8a','#12061a'
FN='Microsoft JhengHei UI' if os.name=='nt' else 'Noto Sans CJK TC'
def F(n,b=False):return (FN,n,'bold') if b else (FN,n)
def btn(p,t,c,bg='#3a2150',fg=INK,n=11,**k):
    b=tk.Button(p,text=t,command=c,bg=bg,fg=fg,activebackground=LINE,activeforeground=INK,disabledforeground='#8d7a9e',relief='flat',bd=0,font=F(n,True),cursor='hand2',padx=12,pady=5,**k);return b
def parse(f):
    b=os.path.splitext(os.path.basename(f))[0];p=[x.strip() for x in re.sub(r'[－–—＿_]','-',b).split('-') if x.strip()]
    return (p[0],'-'.join(p[1:])) if p else (b,'')
ENT=dict(bg=DARK,fg=INK,insertbackground=INK,disabledbackground=CARD,disabledforeground=MUTE,relief='flat',highlightthickness=1,highlightbackground=LINE,highlightcolor=YEL)
def lang(p,v):
    m=tk.OptionMenu(p,v,*[n for _,n in H.LANG]);m.config(bg=DARK,fg=INK,activebackground=LINE,activeforeground=INK,disabledforeground=MUTE,relief='flat',bd=0,highlightthickness=1,highlightbackground=LINE,font=F(11),cursor='hand2',width=4);m['menu'].config(bg=CARD,fg=INK,activebackground=ACC,font=F(11));return m
class Row:
    n=0
    def __init__(s,app,f):
        Row.n+=1;s.i=Row.n;s.app=app;s.f=f;s.st='wait';s.p=0;s.txt='等待';s.out='';s.pv=os.path.join(app.tmp,f'{s.i}.wav')
        a,b=parse(f);s.name=tk.StringVar(value=a);s.singer=tk.StringVar(value=b);s.k=tk.BooleanVar(value=app.all.get());s.lang=tk.StringVar(value='國語');s.sent=False;s.up=None
        r=s.w=tk.Frame(app.body,bg=CARD);app.cols(r)
        e=dict(ENT,font=F(12))
        s.e1=tk.Entry(r,textvariable=s.name,**e);s.e1.grid(row=0,column=0,sticky='ew',padx=(10,4),pady=9,ipady=4)
        s.sw=btn(r,'⇄ 對調',s.swap,n=10);s.sw.grid(row=0,column=1,padx=2)
        s.e2=tk.Entry(r,textvariable=s.singer,**e);s.e2.grid(row=0,column=2,sticky='ew',padx=4,ipady=4)
        s.cb=tk.Checkbutton(r,text='製作伴唱',variable=s.k,bg=CARD,fg=INK,selectcolor=DARK,activebackground=CARD,activeforeground=INK,disabledforeground=MUTE,font=F(12,True),cursor='hand2');s.cb.grid(row=0,column=4,padx=4);s.lm=lang(r,s.lang);s.lm.grid(row=0,column=3,sticky='ew',padx=4)
        s.sf=tk.Frame(r,bg=CARD);s.sf.grid(row=0,column=5,sticky='ew',padx=6);s.lb=tk.Label(s.sf,text='等待',bg=CARD,fg=MUTE,font=F(11),anchor='w',justify='left',wraplength=int(190*app.sc));s.lb.pack(fill='x')
        s.bar=tk.Canvas(s.sf,height=6,width=10,bg=DARK,highlightthickness=0)
        s.b1=btn(r,'試聽伴唱',s.listen,n=10);s.b3=btn(r,'傳到主機',lambda:app.send([s]),bg=ACC,fg='#fff',n=10);s.b2=btn(r,'移除',s.rm,n=10);s.b2.grid(row=0,column=8,padx=(2,10))
    def swap(s):a=s.name.get();s.name.set(s.singer.get());s.singer.set(a)
    def rm(s):
        if s.st=='run' or s.up is not None:return
        s.app.quiet();s.w.destroy();s.app.rows.remove(s);s.app.paint()
    def listen(s):s.app.play(s)
    def paint(s):
        lock='normal' if s.st in('wait','bad') or s.st=='ok' and not s.sent and s.up is None else 'disabled' # 做好還沒傳之前，歌名歌手都還能改
        for x in(s.e1,s.e2,s.sw,s.lm):x.config(state=lock)
        s.cb.config(state='normal' if s.st in('wait','bad') else 'disabled');busy=s.st=='run' or s.up is not None
        s.b2.config(state='disabled' if busy else 'normal')
        s.lb.config(text=s.txt,fg=YEL if busy else {'ok':OK,'bad':BAD}.get(s.st,MUTE) if not s.txt.startswith('沒傳成') else BAD)
        if s.st=='ok' and not s.sent and s.up is None:s.b3.grid(row=0,column=7,padx=2)
        else:s.b3.grid_forget()
        if busy:s.bar.pack(fill='x',pady=(3,0));s.bar.delete('all');s.bar.create_rectangle(0,0,max(1,s.bar.winfo_width())*s.p,6,fill=ACC,width=0)
        else:s.bar.pack_forget()
        if s.st=='ok' and os.path.exists(s.pv):s.b1.grid(row=0,column=6,padx=2);s.b1.config(text='■ 停止' if s.app.playing is s else '▶ 試聽')
        else:s.b1.grid_forget()
class App:
    def __init__(s):
        s.r=r=TkinterDnD.Tk();r.title('KTV 伴唱製作機');r.configure(bg=BG);sc=r.winfo_fpixels('1i')/96;r.tk.call('tk','scaling',sc*96/72)
        s.sc=sc;w,h=min(int(1280*sc),r.winfo_screenwidth()-40),min(int(720*sc),r.winfo_screenheight()-90);r.geometry(f'{w}x{h}+{(r.winfo_screenwidth()-w)//2}+10');r.minsize(int(980*sc),int(480*sc))
        try:r.iconbitmap(E.res('icon.ico'))
        except Exception:pass
        s.tmp=tempfile.mkdtemp(prefix='ktvmaker_ui_');s.rows=[];s.q=queue.Queue();s.busy=False;s.cancel=False;s.rem=None;s.playing=None;s.timer=None;s.sort=('i',1);s.all=tk.BooleanVar(value=True);s.out=tk.StringVar(value='')
        top=tk.Frame(r,bg=BG);top.pack(fill='x',padx=18,pady=(14,0))
        tk.Label(top,text='KTV 伴唱製作機',bg=BG,fg=INK,font=F(20,True)).pack(side='left');s.t1=btn(top,'製作伴唱',lambda:s.tab(1),n=12);s.t1.pack(side='left',padx=(24,6));s.t2=btn(top,'主機上的歌',lambda:s.tab(2),n=12);s.t2.pack(side='left')
        s.hs=btn(top,'主機：檢查中…',s.setip,bg=BG,fg=MUTE,n=11);s.hs.pack(side='right');s.dev=tk.Label(top,text='',bg=BG,fg=MUTE,font=F(11));s.dev.pack(side='right',padx=8)
        s.ip=conf().get('ip') or '192.168.10.124';s.host=H.Host(s.ip);s.link=None;s.songs=[];s.free=0;s.edit='';s.hsort=('t',-1);s.sendq=queue.Queue();s.main=r=tk.Frame(s.r,bg=BG);r.pack(fill='both',expand=True)
        s.drop=tk.Label(r,text='把影片拖到這裡，或按一下選檔案（可以一次多個）',bg=CARD,fg=INK,font=F(15,True),pady=26,cursor='hand2',highlightthickness=2,highlightbackground=LINE);s.drop.pack(fill='x',padx=18,pady=12);s.drop.bind('<Button-1>',lambda e:s.pick())
        o=tk.Frame(r,bg=BG);o.pack(fill='x',padx=18)
        tk.Checkbutton(o,text='全部製作伴唱',variable=s.all,command=s.setall,bg=BG,fg=INK,selectcolor=DARK,activebackground=BG,activeforeground=INK,font=F(12,True),cursor='hand2').pack(side='left')
        btn(o,'換資料夾',s.folder,n=10).pack(side='right');s.ol=tk.Label(o,bg=BG,fg=MUTE,font=F(11),text='成品存到：影片旁邊的「KTV成品」資料夾');s.ol.pack(side='right',padx=8)
        bt=tk.Frame(r,bg=BG);bt.pack(side='bottom',fill='x',padx=18,pady=12);s.au=tk.BooleanVar(value=bool(conf().get('auto')))
        s.go=btn(bt,'開始',s.start,bg=ACC,fg='#fff',n=15);s.go.pack(side='left');btn(bt,'打開成品資料夾',s.openout).pack(side='left',padx=10);btn(bt,'清掉已完成',s.clear).pack(side='left');s.sa=btn(bt,'全部傳到主機',lambda:s.send([x for x in s.rows if x.st=='ok' and not x.sent and x.up is None]),n=11);s.sa.pack(side='left',padx=10);tk.Checkbutton(bt,text='做完自動傳到主機',variable=s.au,command=s.save,bg=BG,fg=INK,selectcolor=DARK,activebackground=BG,activeforeground=INK,font=F(11),cursor='hand2').pack(side='left');s.sm=tk.Label(bt,bg=BG,fg=MUTE,font=F(11));s.sm.pack(side='right')
        s.hd=tk.Frame(r,bg=BG);s.hd.pack(fill='x',padx=18,pady=(10,0));s.cols(s.hd);s.hb={}
        for c,k,t in((0,'name','歌名'),(2,'singer','歌手'),(3,'lang','語言'),(4,'k','製作伴唱'),(5,'st','狀態')):
            b=tk.Button(s.hd,text=t,command=lambda k=k:s.sortby(k),bg=BG,fg=MUTE,activebackground=BG,activeforeground=INK,relief='flat',bd=0,font=F(11,True),anchor='w',cursor='hand2');b.grid(row=0,column=c,sticky='ew',padx=(10,4));s.hb[k]=(b,t)
        m=tk.Frame(r,bg=BG);m.pack(fill='both',expand=True,padx=(18,4));s.cv=tk.Canvas(m,bg=BG,highlightthickness=0);sb=tk.Scrollbar(m,command=s.cv.yview);sb.pack(side='right',fill='y');s.cv.pack(side='left',fill='both',expand=True);s.cv.config(yscrollcommand=sb.set)
        s.body=tk.Frame(s.cv,bg=BG);s.bi=s.cv.create_window(0,0,anchor='nw',window=s.body);s.body.bind('<Configure>',lambda e:s.cv.config(scrollregion=s.cv.bbox('all')));s.cv.bind('<Configure>',lambda e:s.cv.itemconfig(s.bi,width=e.width))
        s.build2();r=s.r
        def wh(e):
            c,b=(s.cv,s.body) if s.cur==1 else (s.cv2,s.body2)
            if b.winfo_height()>c.winfo_height():c.yview_scroll(-1*(e.delta//120),'units')
        r.bind_all('<MouseWheel>',wh)
        r.drop_target_register(DND_FILES);r.dnd_bind('<<Drop>>',lambda e:(s.tab(1),s.add(r.tk.splitlist(e.data))));r.dnd_bind('<<DropEnter>>',lambda e:s.drop.config(highlightbackground=YEL));r.dnd_bind('<<DropLeave>>',lambda e:s.drop.config(highlightbackground=LINE))
        r.protocol('WM_DELETE_WINDOW',s.close);s.tab(1);s.paint();s.tick();threading.Thread(target=s.sender,daemon=True).start();s.poll()
    def cols(s,f):
        z=s.sc if hasattr(s,'sc') else 1
        for c,(w,g) in enumerate(((110,3),(74,0),(90,2),(80,0),(104,0),(150,1),(70,0),(88,0),(66,0))):f.grid_columnconfigure(c,minsize=int(w*z),weight=g,uniform='')
    def pick(s):s.add(filedialog.askopenfilenames(title='選影片',filetypes=[('影片',' '.join('*'+e for e in E.EXT)),('所有檔案','*.*')]))
    def add(s,fs):
        s.drop.config(highlightbackground=LINE);bad=0
        L=[]
        for f in fs:L+=[os.path.join(f,x) for x in sorted(os.listdir(f))] if os.path.isdir(f) else [f]
        for f in L:
            if not f.lower().endswith(E.EXT):bad+=1;continue
            if any(x.f==f and x.st!='ok' for x in s.rows):continue
            s.rows.append(Row(s,f))
        s.paint()
        if bad and len(L)==bad:messagebox.showinfo('KTV 伴唱製作機','這些檔案不是影片，沒有加入。')
    def setall(s):
        for x in s.rows:
            if x.st in('wait','bad'):x.k.set(s.all.get())
    def sortby(s,k):s.sort=(k,-s.sort[1] if s.sort[0]==k else 1);s.paint()
    def folder(s):
        d=filedialog.askdirectory(title='成品要存到哪裡')
        if d:s.out.set(d);s.ol.config(text='成品存到：'+(d if len(d)<46 else '…'+d[-44:]))
    def dest(s,x):return s.out.get() or os.path.join(os.path.dirname(x.f),'KTV成品')
    def openout(s):
        d=[s.dest(x) for x in s.rows if x.st=='ok'] or ([s.out.get()] if s.out.get() else [])
        if d and os.path.isdir(d[-1]):os.startfile(d[-1])
        else:messagebox.showinfo('KTV 伴唱製作機','還沒有做好的影片。')
    def clear(s):
        s.quiet();k=[x for x in s.rows if x.st=='ok' and x.up is None]
        if any(not x.sent for x in k) and s.link and not messagebox.askyesno('KTV 伴唱製作機','有些歌還沒傳到主機。要從清單清掉嗎？（成品檔案會留在資料夾裡）'):return
        for x in k:x.w.destroy();s.rows.remove(x)
        s.paint()
    def paint(s):
        k,d=s.sort;v={'i':lambda x:x.i,'name':lambda x:x.name.get(),'singer':lambda x:x.singer.get(),'k':lambda x:not x.k.get(),'lang':lambda x:x.lang.get(),'st':lambda x:x.st}[k]
        for n,x in enumerate(sorted(s.rows,key=v,reverse=d<0)):x.w.pack_forget();x.w.pack(fill='x',pady=(0,6));x.paint()
        for n,(b,t) in s.hb.items():b.config(text=t+(' ▲' if d>0 else ' ▼') if n==k else t,fg=YEL if n==k else MUTE)
        s.foot()
    def foot(s):
        w=sum(x.st in('wait','bad') for x in s.rows);s.go.config(text='停止' if s.busy else f'開始（{w}）' if w else '開始',state='normal' if s.busy or w else 'disabled',bg='#6b4a86' if s.busy else ACC)
        n=sum(x.st=='ok' and not x.sent and x.up is None for x in s.rows);s.sa.config(text=f'全部傳到主機（{n}）' if n else '全部傳到主機',state='normal' if n else 'disabled')
        o=sum(x.st=='ok' for x in s.rows);s.sm.config(text=f'共 {len(s.rows)} 個，完成 {o} 個' if s.rows else '')
    def start(s):
        if s.busy:s.cancel=True;s.go.config(text='正在停止…',state='disabled');return
        J=[x for x in s.rows if x.st in('wait','bad')]
        if any(not E.clean(x.name.get()) for x in J):messagebox.showinfo('KTV 伴唱製作機','有歌名是空白的，請先填好。');return
        s.busy=True;s.cancel=False;T=[]
        for x in J:x.st='queue';x.txt='排隊中';x.paint();T.append((x,x.f,x.name.get(),x.singer.get(),x.k.get(),s.dest(x)))
        s.foot();threading.Thread(target=s.work,args=(T,),daemon=True).start()
    def remover(s):
        if s.rem is None:s.q.put(('dev','正在準備…'));s.rem=E.Remover(log)
        s.q.put(('dev','使用'+('顯示卡加速' if s.rem.dev=='顯示卡' else ' CPU（沒有可用的顯示卡加速）')));return s.rem
    def work(s,T):
        for x,f,n,g,k,d in T:
            if s.cancel:s.q.put(('set',x,'wait',0,'等待'));continue
            t=time.time();s.q.put(('set',x,'run',0,'準備中'))
            def cb(p,m,x=x,t=t):
                left='';e=time.time()-t
                if p>.12 and e>4:z=int(e/p*(1-p));left=f'，剩 {z//60} 分 {z%60} 秒' if z>=60 else f'，剩 {z} 秒'
                s.q.put(('set',x,'run',p,f'{m} {p*100:.0f}%{left}'))
            try:
                os.makedirs(d,exist_ok=True);o=E.outname(d,n,g,f);E.make(f,o,k,s.remover,cb,lambda:s.cancel,x.pv);x.out=o
                e=int(time.time()-t);log(f'{f} -> {o} {e} 秒');s.q.put(('set',x,'ok',1,f'完成，花了 {e//60} 分 {e%60} 秒' if e>59 else f'完成，花了 {e} 秒'))
            except E.Stop:s.q.put(('set',x,'wait',0,'已停止'))
            except E.Bad as e:log(f'{f} {e}');s.q.put(('set',x,'bad',0,str(e)))
            except Exception as e:log(traceback.format_exc());s.q.put(('set',x,'bad',0,('空間不夠' if getattr(e,'errno',0)==28 else '出錯了：'+str(e)[:80])))
        s.q.put(('end',))
    # ---- 主機 ----
    def save(s):
        try:
            with open(CONF,'w',encoding='utf-8') as f:json.dump({'ip':s.ip,'auto':s.au.get()},f)
        except OSError as e:log(e)
    def tab(s,n):
        s.cur=n;s.main.pack_forget();s.p2.pack_forget();(s.main if n==1 else s.p2).pack(fill='both',expand=True)
        for b,k in((s.t1,1),(s.t2,2)):b.config(bg=ACC if k==n else '#3a2150')
        if n==2:s.load()
    def setip(s):
        a=simpledialog.askstring('主機位址','主機畫面上顯示的位址：',initialvalue=s.ip,parent=s.r)
        if a is None:return
        a=re.sub(r'^https?://','',a.strip()).split('/')[0].split(':')[0]
        if not H.okip(a):messagebox.showinfo('KTV 伴唱製作機','位址不對，要像 192.168.10.124');return
        s.ip=a;s.host=H.Host(a);s.save();s.hs.config(text='主機：連接中…',fg=MUTE);s.load()
    def poll(s):
        if s.edit=='' and not s.saving:s.load()
        s.r.after(15000,s.poll)
    saving=False
    def load(s):
        h=s.host
        def go():
            try:s.q.put(('host',h,h.songs(),''))
            except H.Err as e:s.q.put(('host',h,None,str(e)))
            except Exception as e:log(traceback.format_exc());s.q.put(('host',h,None,str(e)))
        threading.Thread(target=go,daemon=True).start()
    def send(s,L):
        L=[x for x in L if x.st=='ok' and not x.sent and x.up is None]
        if any(not E.clean(x.name.get()) for x in L):messagebox.showinfo('KTV 伴唱製作機','有歌名是空白的，請先填好。');return
        have={(y['name'].lower(),y['singer'].lower()) for y in s.songs};D=[x for x in L if (x.name.get().strip().lower(),x.singer.get().strip().lower()) in have]
        if D and not messagebox.askyesno('KTV 伴唱製作機','主機上已經有：\n\n'+'\n'.join('・'+x.name.get()+'　'+x.singer.get() for x in D[:8])+'\n\n還要再傳一份嗎？'):L=[x for x in L if x not in D]
        for x in L:x.up=0;x.p=0;x.txt='等待傳到主機';x.paint();s.sendq.put((x,x.out,x.name.get().strip(),x.singer.get().strip(),LK[x.lang.get()]))
        s.foot()
    def sender(s):
        while True:
            x,f,n,g,l=s.sendq.get();s.q.put(('up',x,0,'傳到主機 0%'));last=[0]
            def cb(p):
                if p-last[0]>=.01 or p==1:last[0]=p;s.q.put(('up',x,p,f'傳到主機 {p*100:.0f}%' if p<1 else '主機存檔中…'))
            try:
                if not os.path.exists(f):raise H.Err('成品檔案不見了')
                j=s.host.send(f,n,g,l,cb,lambda:s.closing)
                if j:log(f'傳到主機 {n} {g}');s.q.put(('sent',x,j.get('warn') or ''))
            except H.Err as e:log(f'傳到主機失敗 {n} {e}');s.q.put(('nosend',x,str(e)))
            except Exception as e:log(traceback.format_exc());s.q.put(('nosend',x,str(e)[:80]))
    closing=False
    def cols2(s,f):
        for c,(w,g) in enumerate(((190,3),(74,0),(150,2),(90,0),(90,0),(110,0),(150,0))):f.grid_columnconfigure(c,minsize=int(w*s.sc),weight=g)
    def build2(s):
        s.p2=p=tk.Frame(s.r,bg=BG);o=tk.Frame(p,bg=BG);o.pack(fill='x',padx=18,pady=(16,0));s.hi=tk.Label(o,bg=BG,fg=MUTE,font=F(12),anchor='w',justify='left');s.hi.pack(side='left');btn(o,'重新整理',s.load,n=10).pack(side='right')
        s.hd2=tk.Frame(p,bg=BG);s.hd2.pack(fill='x',padx=18,pady=(10,0));s.cols2(s.hd2);s.hb2={}
        for c,k,t in((0,'name','歌名'),(2,'singer','歌手'),(3,'lang','語言'),(4,'size','大小'),(5,'t','加入日期')):
            b=tk.Button(s.hd2,text=t,command=lambda k=k:s.hsortby(k),bg=BG,fg=MUTE,activebackground=BG,activeforeground=INK,relief='flat',bd=0,font=F(11,True),anchor='w',cursor='hand2');b.grid(row=0,column=c,sticky='ew',padx=(10,4));s.hb2[k]=(b,t)
        m=tk.Frame(p,bg=BG);m.pack(fill='both',expand=True,padx=(18,4),pady=(0,12));s.cv2=tk.Canvas(m,bg=BG,highlightthickness=0);sb=tk.Scrollbar(m,command=s.cv2.yview);sb.pack(side='right',fill='y');s.cv2.pack(side='left',fill='both',expand=True);s.cv2.config(yscrollcommand=sb.set)
        s.body2=tk.Frame(s.cv2,bg=BG);b2=s.cv2.create_window(0,0,anchor='nw',window=s.body2);s.body2.bind('<Configure>',lambda e:s.cv2.config(scrollregion=s.cv2.bbox('all')));s.cv2.bind('<Configure>',lambda e:s.cv2.itemconfig(b2,width=e.width))
    def hsortby(s,k):s.hsort=(k,-s.hsort[1] if s.hsort[0]==k else 1);s.draw2()
    def draw2(s):
        for w in s.body2.winfo_children():w.destroy()
        k,d=s.hsort
        for n,(b,t) in s.hb2.items():b.config(text=t+(' ▲' if d>0 else ' ▼') if n==k else t,fg=YEL if n==k else MUTE)
        s.hi.config(text=s.herr if not s.link else f'共 {len(s.songs)} 首，還可以放約 {s.free/1073741824:.1f} GB。在點歌 APP 用歌名或歌手就搜尋得到。',fg=MUTE if s.link else BAD)
        for y in sorted(s.songs,key=lambda y:LN.get(y['lang'],'') if k=='lang' else y.get(k) or (0 if k in('t','size') else ''),reverse=d<0) if s.link else []:s.song(y)
    herr=''
    def song(s,y):
        r=tk.Frame(s.body2,bg=CARD);r.pack(fill='x',pady=(0,6));s.cols2(r);no=y['no'];L=lambda t,c,**k:tk.Label(r,text=t,bg=CARD,fg=k.get('fg',INK),font=F(12,k.get('b',False)),anchor='w').grid(row=0,column=c,sticky='ew',padx=(10,4),pady=11)
        if s.edit==no:
            n=tk.StringVar(value=y['name']);g=tk.StringVar(value=y['singer']);l=tk.StringVar(value=LN.get(y['lang'],'國語'));e=dict(ENT,font=F(12))
            a=tk.Entry(r,textvariable=n,**e);a.grid(row=0,column=0,sticky='ew',padx=(10,4),pady=9,ipady=4);a.focus_set()
            def sw():a=n.get();n.set(g.get());g.set(a)
            btn(r,'⇄ 對調',sw,n=10).grid(row=0,column=1,padx=2);tk.Entry(r,textvariable=g,**e).grid(row=0,column=2,sticky='ew',padx=4,ipady=4);lang(r,l).grid(row=0,column=3,padx=4)
            def ok():
                if not E.clean(n.get()):messagebox.showinfo('KTV 伴唱製作機','歌名不能空白。');return
                s.ask(lambda:s.host.set(y,n.get().strip(),g.get().strip(),LK[l.get()]))
            f=tk.Frame(r,bg=CARD);f.grid(row=0,column=4,columnspan=3,sticky='e',padx=(2,10));btn(f,'儲存',ok,bg=ACC,fg='#fff',n=10).pack(side='left',padx=4);btn(f,'取消',lambda:s.setedit(''),n=10).pack(side='left')
            return
        L(y['name'],0,b=True);L(y['singer'] or '沒填',2,fg=INK if y['singer'] else MUTE);L(LN.get(y['lang'],''),3);L(f"{y.get('size',0)/1048576:.0f} MB",4);L(time.strftime('%Y/%m/%d',time.localtime(y.get('t',0)/1000)),5)
        f=tk.Frame(r,bg=CARD);f.grid(row=0,column=6,sticky='e',padx=(2,10));btn(f,'修改',lambda:s.setedit(no),n=10).pack(side='left',padx=4)
        def rm():
            if messagebox.askyesno('KTV 伴唱製作機',f"要從主機刪除「{y['name']}」嗎？\n\n主機上的影片會一起刪掉，不能復原。電腦裡的檔案不受影響。",icon='warning',default='no'):s.ask(lambda:s.host.delete(no))
        btn(f,'刪除',rm,n=10).pack(side='left')
        if y.get('warn'):tk.Label(r,text=y['warn'],bg=CARD,fg=BAD,font=F(10),anchor='w').grid(row=1,column=0,columnspan=7,sticky='w',padx=10,pady=(0,8))
    def setedit(s,no):s.edit=no;s.draw2()
    def ask(s,fn):
        if s.saving:return
        s.saving=True
        def go():
            try:fn();s.q.put(('done',''))
            except H.Err as e:s.q.put(('done',str(e)))
            except Exception as e:log(traceback.format_exc());s.q.put(('done',str(e)))
        threading.Thread(target=go,daemon=True).start()
    def onhost(s,h,j,err):
        if h is not s.host:return
        was=(s.link,s.songs,s.free,s.herr);s.link=j is not None;s.herr=err
        if j:s.songs=j['songs'];s.free=j.get('free',0)
        s.hs.config(text=f'主機：已連上（{s.ip}）' if s.link else f'主機：連不到（{s.ip}），按這裡改位址',fg=OK if s.link else BAD)
        if (s.link,s.songs,s.free,s.herr)!=was and s.edit=='' or not s.body2.winfo_children():s.draw2()
    def tick(s):
        try:
            while True:
                m=s.q.get_nowait()
                if m[0]=='set':
                    _,x,x.st,x.p,x.txt=m;x.paint()
                    if x.st=='ok' and s.au.get():s.send([x])
                elif m[0]=='up':_,x,x.p,x.txt=m;x.up=x.p;x.paint()
                elif m[0]=='sent':_,x,w=m;x.up=None;x.sent=True;x.txt='已傳到主機'+('，但'+w if w else '');x.paint();s.load()
                elif m[0]=='nosend':_,x,w=m;x.up=None;x.txt='沒傳成：'+w;x.paint()
                elif m[0]=='host':s.onhost(*m[1:])
                elif m[0]=='done':
                    s.saving=False
                    if m[1]:messagebox.showinfo('KTV 伴唱製作機',m[1])
                    else:s.edit=''
                    s.load()
                elif m[0]=='dev':s.dev.config(text=m[1])
                elif m[0]=='end':s.busy=False;s.r.bell()
                s.foot()
        except queue.Empty:pass
        s.r.after(120,s.tick)
    def quiet(s):
        if s.timer:s.r.after_cancel(s.timer);s.timer=None
        x,s.playing=s.playing,None
        if os.name=='nt':
            import winsound;winsound.PlaySound(None,0)
        if x and x in s.rows:x.paint()
    def play(s,x):
        was=s.playing;s.quiet()
        if was is x:return
        if os.name=='nt':
            import winsound;winsound.PlaySound(x.pv,winsound.SND_FILENAME|winsound.SND_ASYNC)
        s.playing=x;x.paint();s.timer=s.r.after(60500,s.quiet)
    def close(s):
        if s.busy and not messagebox.askyesno('KTV 伴唱製作機','還在製作中，要停止並關閉嗎？'):return
        if any(x.up is not None for x in s.rows) and not messagebox.askyesno('KTV 伴唱製作機','還有歌正在傳到主機，要停止並關閉嗎？'):return
        s.closing=True;s.cancel=True;s.quiet();t=time.time()
        while s.busy and time.time()-t<8:
            s.r.update();time.sleep(.05)
        import shutil;shutil.rmtree(s.tmp,ignore_errors=True);s.r.destroy();os._exit(0)
def main():
    log('啟動 '+VER);a=App()
    try:
        import pyi_splash;pyi_splash.close()
    except Exception:pass
    if len(sys.argv)>2 and sys.argv[1]=='--shot':  # 自動測試：真的跑一輪再截圖
        from PIL import ImageGrab
        d=sys.argv[2];G=lambda n:(a.r.update(),ImageGrab.grab().save(os.path.join(d,n+'.png')));a.add(sys.argv[3:]);a.rows[0].swap();messagebox.askyesno=lambda *x,**k:True;messagebox.showinfo=lambda *x,**k:log('訊息 '+x[1])
        def flow():
            yield 2500;G('1');a.start()
            while a.busy:yield 500
            yield 500;G('2');a.send(list(a.rows));yield 250;G('3')
            while any(x.up is not None for x in a.rows):yield 300
            yield 1500;G('4');a.tab(2);yield 1500;G('5');y=a.songs[0];a.setedit(y['no']);yield 600;G('6')
            a.ask(lambda:a.host.set(y,y['singer'],y['name'],'3'));yield 2000;log('改名後 '+json.dumps(a.songs,ensure_ascii=False));a.ask(lambda:a.host.delete(y['no']));yield 2000;log(f'刪除後 {len(a.songs)} 首');G('7')
        g=flow()
        def step():
            try:a.r.after(next(g),step)
            except StopIteration:os._exit(0)
            except Exception:log(traceback.format_exc());os._exit(1)
        step()
    a.r.mainloop()
if __name__=='__main__':main()
