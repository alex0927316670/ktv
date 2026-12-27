package tw.home.ktvremote;

import android.app.Service;
import android.content.*;
import android.os.*;
import android.widget.Toast;

public class SeekService extends Service {
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent it, int flags, final int id) {
        final int s = it == null ? 0 : it.getIntExtra("s", 0);
        if (s == 0 || !Link.lock()) { stopSelf(id); return START_NOT_STICKY; }
        final SharedPreferences sp = getSharedPreferences("ktv", MODE_PRIVATE);
        MainActivity.defaults(this, sp);
        final String ip = sp.getString("ip", ""), code = sp.getString("code", "");
        final boolean steady = sp.getBoolean("steady", false);
        new Thread(() -> {
            try {
                if (ip.isEmpty() || code.isEmpty()) say("請先打開「KTV 快進遙控」設定連線");
                else Link.seek(ip, code, s > 0, Math.abs(s) / 10, steady);
            } catch (Exception e) { say("送不出去，請確認 WiFi"); }
            finally { Link.seeking = false; stopSelf(id); }
        }).start();
        return START_NOT_STICKY;
    }

    void say(final String m) { new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show()); }
}
