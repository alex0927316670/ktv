import os,sys,threading,queue,time,tempfile,re,traceback
import engine as E
VER='1.0'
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
from tkinter import filedialog,messagebox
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
class Row:
    n=0
    def __init__(s,app,f):
        Row.n+=1;s.i=Row.n;s.app=app;s.f=f;s.st='wait';s.p=0;s.txt='等待';s.out='';s.pv=os.path.join(app.tmp,f'{s.i}.wav')
        a,b=parse(f);s.name=tk.StringVar(value=a);s.singer=tk.StringVar(value=b);s.k=tk.BooleanVar(value=app.all.get())
        r=s.w=tk.Frame(app.body,bg=CARD);app.cols(r)
        e=dict(bg=DARK,fg=INK,insertbackground=INK,disabledbackground=CARD,disabledforeground=MUTE,relief='flat',font=F(12),highlightthickness=1,highlightbackground=LINE,highlightcolor=YEL)
        s.e1=tk.Entry(r,textvariable=s.name,**e);s.e1.grid(row=0,column=0,sticky='ew',padx=(10,4),pady=9,ipady=4)
        s.sw=btn(r,'⇄ 對調',s.swap,n=10);s.sw.grid(row=0,column=1,padx=2)
        s.e2=tk.Entry(r,textvariable=s.singer,**e);s.e2.grid(row=0,column=2,sticky='ew',padx=4,ipady=4)
        s.cb=tk.Checkbutton(r,text='製作伴唱',variable=s.k,bg=CARD,fg=INK,selectcolor=DARK,activebackground=CARD,activeforeground=INK,disabledforeground=MUTE,font=F(12,True),cursor='hand2');s.cb.grid(row=0,column=3,padx=4)
        s.sf=tk.Frame(r,bg=CARD);s.sf.grid(row=0,column=4,sticky='ew',padx=6);s.lb=tk.Label(s.sf,text='等待',bg=CARD,fg=MUTE,font=F(11),anchor='w',justify='left',wraplength=190);s.lb.pack(fill='x')
        s.bar=tk.Canvas(s.sf,height=6,width=10,bg=DARK,highlightthickness=0)
        s.b1=btn(r,'試聽伴唱',s.listen,n=10);s.b2=btn(r,'移除',s.rm,n=10);s.b2.grid(row=0,column=6,padx=(2,10))
    def swap(s):a=s.name.get();s.name.set(s.singer.get());s.singer.set(a)
    def rm(s):
        if s.st=='run':return
        s.app.quiet();s.w.destroy();s.app.rows.remove(s);s.app.paint()
    def listen(s):s.app.play(s)
    def paint(s):
        lock='normal' if s.st in('wait','bad') else 'disabled'
        for x in(s.e1,s.e2,s.sw,s.cb):x.config(state=lock)
        s.b2.config(state='disabled' if s.st=='run' else 'normal')
        s.lb.config(text=s.txt,fg={'ok':OK,'bad':BAD,'run':YEL}.get(s.st,MUTE))
        if s.st=='run':s.bar.pack(fill='x',pady=(3,0));s.bar.delete('all');s.bar.create_rectangle(0,0,max(1,s.bar.winfo_width())*s.p,6,fill=ACC,width=0)
        else:s.bar.pack_forget()
        if s.st=='ok' and os.path.exists(s.pv):s.b1.grid(row=0,column=5,padx=2);s.b1.config(text='■ 停止' if s.app.playing is s else '▶ 試聽伴唱')
        else:s.b1.grid_forget()
class App:
    def __init__(s):
        s.r=r=TkinterDnD.Tk();r.title('KTV 伴唱製作機');r.configure(bg=BG);sc=r.winfo_fpixels('1i')/96;r.tk.call('tk','scaling',sc*96/72)
        s.sc=sc;w,h=min(int(1120*sc),r.winfo_screenwidth()-40),min(int(720*sc),r.winfo_screenheight()-90);r.geometry(f'{w}x{h}+{(r.winfo_screenwidth()-w)//2}+10');r.minsize(int(860*sc),int(480*sc))
        try:r.iconbitmap(E.res('icon.ico'))
        except Exception:pass
        s.tmp=tempfile.mkdtemp(prefix='ktvmaker_ui_');s.rows=[];s.q=queue.Queue();s.busy=False;s.cancel=False;s.rem=None;s.playing=None;s.timer=None;s.sort=('i',1);s.all=tk.BooleanVar(value=True);s.out=tk.StringVar(value='')
        top=tk.Frame(r,bg=BG);top.pack(fill='x',padx=18,pady=(14,0))
        tk.Label(top,text='KTV 伴唱製作機',bg=BG,fg=INK,font=F(20,True)).pack(side='left');s.dev=tk.Label(top,text='完全離線，影片不會上傳',bg=BG,fg=MUTE,font=F(11));s.dev.pack(side='right')
        s.drop=tk.Label(r,text='把影片拖到這裡，或按一下選檔案（可以一次多個）',bg=CARD,fg=INK,font=F(15,True),pady=26,cursor='hand2',highlightthickness=2,highlightbackground=LINE);s.drop.pack(fill='x',padx=18,pady=12);s.drop.bind('<Button-1>',lambda e:s.pick())
        o=tk.Frame(r,bg=BG);o.pack(fill='x',padx=18)
        tk.Checkbutton(o,text='全部製作伴唱',variable=s.all,command=s.setall,bg=BG,fg=INK,selectcolor=DARK,activebackground=BG,activeforeground=INK,font=F(12,True),cursor='hand2').pack(side='left')
        btn(o,'換資料夾',s.folder,n=10).pack(side='right');s.ol=tk.Label(o,bg=BG,fg=MUTE,font=F(11),text='成品存到：影片旁邊的「KTV成品」資料夾');s.ol.pack(side='right',padx=8)
        bt=tk.Frame(r,bg=BG);bt.pack(side='bottom',fill='x',padx=18,pady=12)
        s.go=btn(bt,'開始',s.start,bg=ACC,fg='#fff',n=15);s.go.pack(side='left');btn(bt,'打開成品資料夾',s.openout).pack(side='left',padx=10);btn(bt,'清掉已完成',s.clear).pack(side='left');s.sm=tk.Label(bt,bg=BG,fg=MUTE,font=F(11));s.sm.pack(side='right')
        s.hd=tk.Frame(r,bg=BG);s.hd.pack(fill='x',padx=18,pady=(10,0));s.cols(s.hd);s.hb={}
        for c,k,t in((0,'name','歌名'),(2,'singer','歌手'),(3,'k','製作伴唱'),(4,'st','狀態')):
            b=tk.Button(s.hd,text=t,command=lambda k=k:s.sortby(k),bg=BG,fg=MUTE,activebackground=BG,activeforeground=INK,relief='flat',bd=0,font=F(11,True),anchor='w',cursor='hand2');b.grid(row=0,column=c,sticky='ew',padx=(10,4));s.hb[k]=(b,t)
        m=tk.Frame(r,bg=BG);m.pack(fill='both',expand=True,padx=(18,4));s.cv=tk.Canvas(m,bg=BG,highlightthickness=0);sb=tk.Scrollbar(m,command=s.cv.yview);sb.pack(side='right',fill='y');s.cv.pack(side='left',fill='both',expand=True);s.cv.config(yscrollcommand=sb.set)
        s.body=tk.Frame(s.cv,bg=BG);s.bi=s.cv.create_window(0,0,anchor='nw',window=s.body);s.body.bind('<Configure>',lambda e:s.cv.config(scrollregion=s.cv.bbox('all')));s.cv.bind('<Configure>',lambda e:s.cv.itemconfig(s.bi,width=e.width))
        r.bind_all('<MouseWheel>',lambda e:s.body.winfo_height()>s.cv.winfo_height() and s.cv.yview_scroll(-1*(e.delta//120),'units'))
        r.drop_target_register(DND_FILES);r.dnd_bind('<<Drop>>',lambda e:s.add(r.tk.splitlist(e.data)));r.dnd_bind('<<DropEnter>>',lambda e:s.drop.config(highlightbackground=YEL));r.dnd_bind('<<DropLeave>>',lambda e:s.drop.config(highlightbackground=LINE))
        r.protocol('WM_DELETE_WINDOW',s.close);s.paint();s.tick()
    def cols(s,f):
        z=s.sc if hasattr(s,'sc') else 1
        for c,(w,g) in enumerate(((150,3),(74,0),(120,2),(116,0),(200,1),(110,0),(66,0))):f.grid_columnconfigure(c,minsize=int(w*z),weight=g,uniform='')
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
        s.quiet()
        for x in [x for x in s.rows if x.st=='ok']:x.w.destroy();s.rows.remove(x)
        s.paint()
    def paint(s):
        k,d=s.sort;v={'i':lambda x:x.i,'name':lambda x:x.name.get(),'singer':lambda x:x.singer.get(),'k':lambda x:not x.k.get(),'st':lambda x:x.st}[k]
        for n,x in enumerate(sorted(s.rows,key=v,reverse=d<0)):x.w.pack_forget();x.w.pack(fill='x',pady=(0,6));x.paint()
        for n,(b,t) in s.hb.items():b.config(text=t+(' ▲' if d>0 else ' ▼') if n==k else t,fg=YEL if n==k else MUTE)
        s.foot()
    def foot(s):
        w=sum(x.st in('wait','bad') for x in s.rows);s.go.config(text='停止' if s.busy else f'開始（{w}）' if w else '開始',state='normal' if s.busy or w else 'disabled',bg='#6b4a86' if s.busy else ACC)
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
    def tick(s):
        try:
            while True:
                m=s.q.get_nowait()
                if m[0]=='set':_,x,x.st,x.p,x.txt=m;x.paint()
                elif m[0]=='dev':s.dev.config(text=m[1]+'　·　完全離線')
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
        s.cancel=True;s.quiet();t=time.time()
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
        d=sys.argv[2];a.add(sys.argv[3:]);a.rows[0].swap();a.r.after(1500,lambda:ImageGrab.grab().save(os.path.join(d,'1.png')));a.r.after(2500,a.start)
        def w(n=0):
            if n==8:ImageGrab.grab().save(os.path.join(d,'2.png'))
            if a.busy or n<3:a.r.after(1000,lambda:w(n+1))
            else:
                if a.rows[0].st=='ok':a.rows[0].listen()
                a.r.after(1200,lambda:(ImageGrab.grab().save(os.path.join(d,'3.png')),os._exit(0)))
        a.r.after(3000,w)
    a.r.mainloop()
if __name__=='__main__':main()
