package tw.home.ktvplayer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

/** 墊在底下的空白畫面：讓原廠桌面不要跑出來，並通知播放器顯示或收起。放在獨立的程序。 */
public class Screen extends Activity {
    @Override public void onCreate(Bundle b) { super.onCreate(b); View v = new View(this); v.setBackgroundColor(0xff000000); setContentView(v); }
    void tell(boolean show) { startService(new Intent(this, PlayerService.class).putExtra("show", show)); }
    @Override protected void onStart() { super.onStart(); tell(true); }
    @Override protected void onStop() { tell(false); super.onStop(); }
}
