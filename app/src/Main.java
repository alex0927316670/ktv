package tw.home.ktvmute;

import android.app.*;
import android.content.Context;
import android.content.pm.*;
import android.os.Bundle;
import android.util.Log;
import android.view.*;
import android.widget.*;

/** 只關掉原廠程式的聲音：改的是 Android 給每個程式各自的「播放聲音」開關，不動主機音量，也不動別的程式。 */
public class Main extends Activity {
    static final String VENDOR = "com.player.boxplayer.karaok";
    static final int PLAY_AUDIO = 28; // AppOpsManager.OP_PLAY_AUDIO
    TextView state, note;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); v.setGravity(Gravity.CENTER); v.setBackgroundColor(0xff120a22); v.setPadding(40, 20, 40, 20);
        state = text(v, 26, 0xffffffff);
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER); v.addView(row);
        button(row, "原廠靜音", 0xffe0348a, true); button(row, "恢復聲音", 0xff2e8b57, false);
        note = text(v, 16, 0xffd0c8e0);
        text(v, 16, 0xffffd35a).setText("移除這個程式之前，一定要先按「恢復聲音」，不然原廠會一直沒聲音。");
        setContentView(v);
    }
    @Override protected void onResume() { super.onResume(); show(""); }

    TextView text(LinearLayout v, int sp, int color) { TextView t = new TextView(this); t.setTextSize(sp); t.setTextColor(color); t.setGravity(Gravity.CENTER); t.setPadding(0, 6, 0, 6); v.addView(t); return t; }
    void button(LinearLayout row, String s, int color, final boolean mute) {
        Button x = new Button(this); x.setText(s); x.setTextSize(26); x.setTextColor(0xffffffff); x.setBackgroundColor(color); x.setPadding(50, 30, 50, 30);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.setMargins(24, 10, 24, 10); row.addView(x, p);
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View w) { set(mute); } });
    }

    int uid() throws Exception { return getPackageManager().getApplicationInfo(VENDOR, 0).uid; }
    /** 0＝有聲音，1＝靜音。 */
    int mode() throws Exception { return (Integer) AppOpsManager.class.getMethod("checkOpNoThrow", int.class, int.class, String.class).invoke(getSystemService(Context.APP_OPS_SERVICE), PLAY_AUDIO, uid(), VENDOR); }

    void set(boolean mute) {
        String err = "";
        try {
            AppOpsManager.class.getMethod("setMode", int.class, int.class, String.class, int.class).invoke(getSystemService(Context.APP_OPS_SERVICE), PLAY_AUDIO, uid(), VENDOR, mute ? AppOpsManager.MODE_IGNORED : AppOpsManager.MODE_ALLOWED);
            if ((mode() != AppOpsManager.MODE_ALLOWED) != mute) err = "主機沒有接受，設定沒有改變。";
        } catch (Exception e) { Throwable c = e.getCause() == null ? e : e.getCause(); err = "沒有成功：" + c; }
        show(err);
    }

    void show(String err) {
        String s, n = "";
        try { s = mode() == AppOpsManager.MODE_ALLOWED ? "現在：原廠有聲音" : "現在：原廠已靜音"; } catch (PackageManager.NameNotFoundException e) { s = "這台主機找不到原廠程式"; } catch (Exception e) { s = "讀不到目前的狀態"; }
        if (checkCallingOrSelfPermission("android.permission.UPDATE_APP_OPS_STATS") != PackageManager.PERMISSION_GRANTED) n = "這台主機沒有給這個程式權限，按鈕不會有作用。請拍照給 Claude。";
        state.setText(s); note.setText(err.isEmpty() ? n : err + (n.isEmpty() ? "" : "\n" + n)); note.setVisibility(note.length() == 0 ? View.GONE : View.VISIBLE); Log.i("KTVMUTE", s + " " + err + " " + n);
    }
}
