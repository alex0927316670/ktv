package tw.home.ktvplayer;

import android.content.*;

/** 開機後，先在背後待命：原廠畫面上會有「KTV 播放器」按鈕；有打開「開機自動啟動」就直接蓋上去。 */
public class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        new Live(c.getFilesDir()).fresh(); // 重新開機：不接上次的歌
        c.startService(new Intent(c, PlayerService.class).putExtra("boot", true));
    }
}
