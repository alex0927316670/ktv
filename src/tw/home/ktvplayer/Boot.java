package tw.home.ktvplayer;

import android.content.*;

/** 開機後，如果設定裡有打開「開機自動啟動」，就把播放器帶起來。 */
public class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        if (c.getSharedPreferences(PlayerService.PREF, Context.MODE_PRIVATE).getBoolean("boot", false)) c.startService(new Intent(c, PlayerService.class).putExtra("boot", true));
    }
}
