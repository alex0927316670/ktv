package tw.home.ktvremote;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** 點歌網頁用 ktvremote://seek/10 或 ktvremote://seek/-30 叫出來；畫面透明，交給背景做完就立刻關閉。 */
public class SeekActivity extends Activity {
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Uri u = getIntent().getData();
            int s = u == null ? 0 : Integer.parseInt(String.valueOf(u.getLastPathSegment()));
            int a = Math.abs(s);
            if (a == 10 || a == 30 || a == 60) startService(new Intent(this, SeekService.class).putExtra("s", s));
        } catch (Exception ignored) { }
        finish();
        overridePendingTransition(0, 0);
    }
}
