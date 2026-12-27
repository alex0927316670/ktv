package tw.home.ktvremote;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.wifi.WifiManager;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    SharedPreferences sp;
    final ExecutorService ex = Executors.newSingleThreadExecutor();
    final Handler ui = new Handler(Looper.getMainLooper());
    TextView status, gapText;
    volatile boolean busy;

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    String code() { return sp.getString("code", ""); }
    String ip() { return sp.getString("ip", ""); }
    int gap() { return sp.getInt("gap", 1); }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("ktv", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setFitsSystemWindows(true);
        sv.setBackgroundColor(0xff160d20);
        LinearLayout root = col();
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(20));
        sv.addView(root);

        LinearLayout top = row();
        status = text("", 15, 0xffcbbfd8);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(btn("連線設定", 0xff3a2a4a, 16, v -> setup()), lp(dp(120), dp(48)));
        root.addView(top, lp(-1, -2));

        root.addView(text("先把主機上的黃框移到 ▷▷，再用下面的按鈕", 15, 0xffffd166), lp(-1, -2));
        LinearLayout f = row(), r = row();
        for (final int n : new int[]{1, 3, 6}) {
            f.addView(btn("快進 " + n * 10 + " 秒", 0xffff3d8b, 19, v -> run(Link.forward(n))), cell(64));
            r.addView(btn("快退 " + n * 10 + " 秒", 0xff7b5cff, 19, v -> run(Link.back(n, gap()))), cell(64));
        }
        root.addView(f, lp(-1, -2));
        root.addView(r, lp(-1, -2));

        root.addView(text("移動黃框", 15, 0xffcbbfd8), lp(-1, -2));
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        String[] t = {"", "▲", "", "◀", "確認", "▶", "", "▼", ""};
        int[] k = {0, Link.UP, 0, Link.LEFT, Link.OK, Link.RIGHT, 0, Link.DOWN, 0};
        for (int i = 0; i < 9; i++) {
            final int key = k[i];
            View v = key == 0 ? new View(this) : btn(t[i], key == Link.OK ? 0xff1f8a5b : 0xff2a1c38, 22, x -> run(new int[]{key}));
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = dp(96); p.height = dp(72); p.setMargins(dp(4), dp(4), dp(4), dp(4));
            g.addView(v, p);
        }
        root.addView(g, lp(-2, -2));

        LinearLayout q = row();
        gapText = text("", 14, 0xffcbbfd8);
        q.addView(gapText, new LinearLayout.LayoutParams(0, -2, 1));
        q.addView(btn("更改", 0xff3a2a4a, 15, v -> { sp.edit().putInt("gap", gap() % 4 + 1).apply(); paint(); }), lp(dp(84), dp(48)));
        root.addView(q, lp(-1, -2));
        setContentView(sv);
        paint();
        if (code().isEmpty()) setup();
    }

    void paint() {
        status.setText(ip().isEmpty() ? "尚未連線" : "主機 " + ip());
        gapText.setText("從 ▷▷ 到 ◁◁ 要按 " + gap() + " 次左鍵（快退沒作用時才改）");
    }

    void run(final int[] keys) {
        if (ip().isEmpty() || code().isEmpty()) { setup(); return; }
        if (busy) return;
        busy = true;
        final String i = ip(), c = code();
        ex.execute(() -> {
            try {
                for (int n = 0; n < keys.length; n++) { if (n > 0) Thread.sleep(350); Link.key(i, c, keys[n]); }
            } catch (Exception e) { say("送不出去，請確認 WiFi"); }
            finally { busy = false; }
        });
    }

    void say(final String m) { ui.post(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show()); }

    void setup() {
        LinearLayout l = col();
        l.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText c = new EditText(this), a = new EditText(this);
        c.setHint("8 碼連線碼");
        c.setText(code());
        c.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        a.setHint("主機 IP，例如 192.168.x.x");
        a.setText(sp.getString("manual", ""));
        l.addView(c); l.addView(a);
        new AlertDialog.Builder(this).setTitle("連線到點歌機").setView(l).setNegativeButton("取消", null)
            .setPositiveButton("連線", (d, w) -> pair(c.getText().toString().trim(), a.getText().toString().trim())).show();
    }

    void pair(final String c, final String a) {
        if (c.length() != 8) { say("連線碼要 8 碼"); return; }
        sp.edit().putString("code", c).putString("manual", a).apply();
        status.setText("尋找主機中…");
        ex.execute(() -> {
            WifiManager.MulticastLock lock = null;
            String r = null, err = "主機沒有回應";
            try {
                lock = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createMulticastLock("ktv");
                lock.acquire();
                r = Link.pair(c, a, 6000);
            } catch (Exception e) { err = "連線失敗：" + e.getMessage(); }
            finally { if (lock != null && lock.isHeld()) lock.release(); }
            // 有填 IP 時，就算沒收到回覆也直接用那個 IP（按鍵指令本來就不需要回覆）
            final boolean ok = r != null;
            final String host = ok ? r : a, m = err + (Link.log.isEmpty() ? "" : "\n\n收到的內容：\n" + Link.log);
            ui.post(() -> {
                if (!host.isEmpty()) sp.edit().putString("ip", host).apply();
                paint();
                if (ok) { say("已連上主機"); return; }
                new AlertDialog.Builder(this).setTitle(host.isEmpty() ? "找不到主機" : "沒收到回覆，先用你填的 IP")
                    .setMessage(m + (host.isEmpty() ? "\n\n請在連線設定填入主機 IP 再試一次。" : "\n\n請直接按方向鍵，看主機的黃框會不會動。"))
                    .setPositiveButton("知道了", null).show();
            });
        });
    }

    LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    LinearLayout.LayoutParams lp(int w, int h) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h); p.setMargins(0, dp(6), 0, dp(6)); return p; }
    LinearLayout.LayoutParams cell(int h) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(h), 1); p.setMargins(dp(4), 0, dp(4), 0); return p; }
    TextView text(String s, int size, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t; }

    Button btn(String s, int color, int size, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(size); b.setTextColor(Color.WHITE); b.setAllCaps(false); b.setPadding(0, 0, 0, 0);
        b.setTypeface(Typeface.DEFAULT_BOLD); b.setStateListAnimator(null);
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(14));
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x55ffffff), d, null));
        b.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); c.onClick(v); });
        return b;
    }
}
