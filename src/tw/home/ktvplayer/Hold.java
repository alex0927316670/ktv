package tw.home.ktvplayer;

import android.app.Service;
import android.content.*;
import android.os.*;

/**
 * 讓主機把播放器當成「正在使用的程式」。主機記憶體少的時候，前景服務（等級 200）會先被關；正在處理工作的程式是等級 0，最後才關。
 * 這個小程序隨時都有一件工作在處理，所以它是 0；再用「重要」的方式連著播放器和守門程式，它們就跟著變成 0。
 * 不能寫在播放器裡面：系統規定，有常駐通知的程式固定是 200。只在播放器開著的時候才開。
 */
public class Hold extends Service {
    static final long STEP = 4000;
    volatile boolean run;
    final ServiceConnection a = link(), b = link();
    static ServiceConnection link() { return new ServiceConnection() { public void onServiceConnected(ComponentName n, IBinder i) { } public void onServiceDisconnected(ComponentName n) { } }; }

    static void set(Context c, boolean on) { try { c.startService(new Intent(c, Hold.class).putExtra("on", on)); } catch (Exception ignored) { } }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) {
        boolean beat = i != null && i.getBooleanExtra("beat", false), on = i != null && i.getBooleanExtra("on", false);
        if (beat) { if (run) { next(); SystemClock.sleep(STEP); } return START_NOT_STICKY; } // 先排好下一件，這一件才慢慢做完，中間不會空下來
        if (on && !run) {
            run = true; int k = BIND_AUTO_CREATE | BIND_IMPORTANT;
            bindService(new Intent(this, PlayerService.class), a, k); bindService(new Intent(this, Guard.class), b, k); next();
        } else if (!on) { if (run) { run = false; unbindService(a); unbindService(b); } stopSelf(); }
        return START_NOT_STICKY;
    }
    void next() { startService(new Intent(this, Hold.class).putExtra("beat", true)); }
}
