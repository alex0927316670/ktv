import shutil
shutil.copy('test/tone/Tone.java','src/tw/home/ktvplayer/Tone.java')
p='AndroidManifest.xml';t=open(p,encoding='utf-8').read();a='  <uses-permission android:name="android.permission.INTERNET"/>';assert a in t
open(p,'w',encoding='utf-8').write(t.replace(a,a+'<uses-permission android:name="android.permission.RECORD_AUDIO"/><uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS"/>',1))
p='src/tw/home/ktvplayer/PlayerService.java';t=open(p,encoding='utf-8').read();a='new Thread(stall, "stall").start();';assert a in t
open(p,'w',encoding='utf-8').write(t.replace(a,a+' new Thread() { public void run() { try { File g = new File("/data/local/tmp/listen"); while (!g.exists()) Thread.sleep(300); Tone.P = PlayerService.this; Tone.run(); } catch (Throwable e) { log("【聽】失敗 " + e); } } }.start();',1))
