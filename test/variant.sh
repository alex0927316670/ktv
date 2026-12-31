# 分析用：在 3.2 上一次拿掉一個嫌疑。只給模擬機比較，不會交付。
set -e
S=src/tw/home/ktvplayer/PlayerService.java
nocheck() { python3 - "$S" <<'P'
import sys
f=sys.argv[1];s=open(f,encoding='utf8').read()
a='@Override public File done(String no) {';b='@Override public File temp(String no) {'
assert a in s and b in s
s=s.replace(a,'''volatile File dnF; volatile long tpL; volatile String ckNo = ""; volatile boolean ckBusy;
    void ck(final String no) { if (ckBusy) return; ckBusy = true; files.execute(new Runnable() { public void run() { long l = temp0(no).length(); File d = done0(no); tpL = l; dnF = d; ckNo = no; ckBusy = false; } }); }
    @Override public File done(String no) { ck(no); return no.equals(ckNo) ? dnF : null; }
    @Override public File temp(final String no) { return new File(temp0(no).getPath()) { @Override public long length() { return no.equals(ckNo) ? tpL : 0; } }; }
    File done0(String no) {''',1).replace(b,'File temp0(String no) {',1).replace('{ File t = temp(no);','{ File t = temp0(no);',1)
open(f,'w',encoding='utf8').write(s)
P
}
nosort() { python3 - "$S" <<'P'
import sys
f=sys.argv[1];s=open(f,encoding='utf8').read();assert '    void newest() {\n' in s
open(f,'w',encoding='utf8').write(s.replace('    void newest() {\n','    void newest() {\n        if (true) return;\n',1))
P
}
noguard() { python3 - "$S" src/tw/home/ktvplayer/Hold.java <<'P'
import sys
f=sys.argv[1];s=open(f,encoding='utf8').read();a='void guard() { startService(new Intent(this, Guard.class)); bindService(new Intent(this, Guard.class), guardLink, BIND_AUTO_CREATE); }';assert a in s
open(f,'w',encoding='utf8').write(s.replace(a,'void guard() { }',1))
f=sys.argv[2];s=open(f,encoding='utf8').read();a='static void set(Context c, boolean on) {';assert a in s
open(f,'w',encoding='utf8').write(s.replace(a,a+' if (true) return;',1))
P
}
case "$1" in asis) ;; nocheck) nocheck ;; nosort) nosort ;; noguard) noguard ;; fix) nocheck; nosort ;; *) exit 1 ;; esac
