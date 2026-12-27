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
    TextView status;
    volatile boolean busy;

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    String code() { return sp.getString("code", ""); }
    String ip() { return sp.getString("ip", ""); }

    boolean learning;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("ktv", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Link.x = cx = sp.getInt("x", 0);
        Link.y = cy = sp.getInt("y", 0);
        defaults(this, sp);
        home();
        if (code().isEmpty()) setup(); else find();
    }

    /** 第一次開啟時套用內建的連線碼與 IP。 */
    static void defaults(Context c0, SharedPreferences sp) {
        if (!sp.getString("code", "").isEmpty() && !sp.getString("ip", "").isEmpty()) return;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c0.getAssets().open("default.txt")))) {
            String c = r.readLine(), i = r.readLine();
            if (c != null && i != null) sp.edit().putString("code", c.trim()).putString("ip", i.trim()).putString("manual", i.trim()).apply();
        } catch (Exception ignored) { }
    }

    /** 開啟時在背景找主機；主機的 IP 換了就自動更新，不影響按鍵。 */
    void find() {
        final String c = code();
        new Thread(() -> {
            WifiManager.MulticastLock lock = null;
            try {
                lock = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createMulticastLock("ktv");
                lock.acquire();
                String r = Link.pair(c, "", 4000);
                if (r != null && c.equals(code()) && !r.equals(ip())) {
                    sp.edit().putString("ip", r).putString("manual", r).apply();
                    ui.post(this::paint);
                }
            } catch (Exception ignored) { }
            finally { if (lock != null && lock.isHeld()) lock.release(); }
        }).start();
    }


    @Override public void onBackPressed() { if (learning) home(); else super.onBackPressed(); }

    LinearLayout page(boolean scroll) {
        LinearLayout root = col();
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(20));
        FrameLayout box = scroll ? new ScrollView(this) : new FrameLayout(this);
        box.setFitsSystemWindows(true);
        box.setBackgroundColor(0xff160d20);
        box.addView(root, new FrameLayout.LayoutParams(-1, scroll ? -2 : -1));
        setContentView(box);
        return root;
    }

    void home() {
        learning = false;
        LinearLayout root = page(true);
        LinearLayout top = row();
        status = text("", 15, 0xffcbbfd8);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(btn("連線設定", 0xff3a2a4a, 16, v -> setup()), lp(dp(120), dp(48)));
        root.addView(top, lp(-1, -2));

        root.addView(text("主機停在點歌畫面就能按，做完會自動切回來", 15, 0xffffd166), lp(-1, -2));
        LinearLayout f = row(), r = row();
        for (final int n : new int[]{1, 3, 6}) {
            f.addView(btn("快進 " + n * 10 + " 秒", 0xffff3d8b, 19, v -> jump(true, n)), cell(72));
            r.addView(btn("快退 " + n * 10 + " 秒", 0xff7b5cff, 19, v -> jump(false, n)), cell(72));
        }
        root.addView(f, lp(-1, -2));
        root.addView(r, lp(-1, -2));
        LinearLayout o = row();
        o.addView(btn("影片沒放大？對準游標", 0xff3a2a4a, 15, v -> { if (!busy) aim(); }), cell(52));
        o.addView(btn(steady() ? "速度：穩" : "速度：快", 0xff3a2a4a, 15, v -> { sp.edit().putBoolean("steady", !steady()).apply(); home(); }), cell(52));
        root.addView(o, lp(-1, -2));

        root.addView(text("移動主機上的黃框", 15, 0xffcbbfd8), lp(-1, -2));
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        String[] t = {"", "▲", "", "◀", "確認", "▶", "", "▼", ""};
        int[] k = {0, Link.UP, 0, Link.LEFT, Link.OK, Link.RIGHT, 0, Link.DOWN, 0};
        for (int i = 0; i < 9; i++) {
            final int key = k[i];
            View v = key == 0 ? new View(this) : btn(t[i], key == Link.OK ? 0xff1f8a5b : 0xff2a1c38, 22, x -> run(new int[]{key}));
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = dp(96); p.height = dp(64); p.setMargins(dp(4), dp(4), dp(4), dp(4));
            g.addView(v, p);
        }
        root.addView(g, lp(-2, -2));

        paint();
    }

    interface Job { void go(String ip, String code) throws Exception; }

    /** 依序送出；mark 為 true 時，做完之前不接受下一次按鍵。 */
    void work(boolean mark, Job j) {
        if (ip().isEmpty() || code().isEmpty()) { setup(); return; }
        if (mark) { if (busy) return; busy = true; }
        final String i = ip(), c = code();
        ex.execute(() -> {
            try { j.go(i, c); }
            catch (Exception e) { say("送不出去，請確認 WiFi"); }
            finally { if (mark) busy = false; }
        });
    }

    boolean steady() { return sp.getBoolean("steady", false); }

    void jump(boolean fwd, int n) {
        final boolean st = steady();
        work(true, (i, c) -> { if (Link.lock()) try { Link.seek(i, c, fwd, n, st); } finally { Link.seeking = false; } });
    }

    volatile int cx, cy;

    /** 把主機游標移到小影片上，之後就一直停在那裡。 */
    void aim() {
        learning = true;
        LinearLayout root = page(true);
        root.addView(text("把主機游標移到「小影片」的左半邊", 20, 0xffffd166), lp(-1, -2));
        TextView pad = text("在這裡滑動，主機游標會跟著走\n放開後可以再滑", 16, 0xff9b8bb0);
        pad.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xff2a1c38); d.setCornerRadius(dp(14)); d.setStroke(dp(2), 0xff7b5cff);
        pad.setBackground(d);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        final int w = dm.widthPixels - dp(32), h = Math.min(w * 9 / 16, Math.round(dm.heightPixels * 0.42f));
        final float k = 1200f / w;
        final float[] from = new float[4];
        pad.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
                from[0] = e.getX(); from[1] = e.getY(); from[2] = cx; from[3] = cy;
            } else if (a == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1) {
                cx = Math.round(from[2] + (e.getX() - from[0]) * k);
                cy = Math.round(from[3] + (e.getY() - from[1]) * k);
                follow();
            }
            return true;
        });
        root.addView(pad, lp(w, h));
        LinearLayout n = row();
        String[] t = {"◀", "▲", "▼", "▶"};
        int[][] m = {{-10, 0}, {0, -10}, {0, 10}, {10, 0}};
        for (int i = 0; i < 4; i++) { final int[] q = m[i]; n.addView(btn(t[i], 0xff3a2a4a, 20, v -> { cx += q[0]; cy += q[1]; follow(); }), cell(56)); }
        root.addView(n, lp(-1, -2));
        root.addView(btn("對準了", 0xffff3d8b, 19, v -> { say("對準好了，游標請留在那裡"); home(); }), lp(-1, dp(60)));
    }

    volatile boolean walking;

    /** 游標用固定速度追上手指的位置。 */
    void follow() {
        if (walking) return;
        if (ip().isEmpty() || code().isEmpty()) { setup(); return; }
        walking = true;
        work(false, (i, c) -> {
            try { Link.walk(i, c, () -> new int[]{cx, cy}); sp.edit().putInt("x", Link.x).putInt("y", Link.y).apply(); }
            finally { walking = false; }
        });
    }

    void paint() {
        if (learning) return;
        status.setText(ip().isEmpty() ? "尚未連線" : "主機 " + ip());
    }

    void run(final int[] keys) {
        work(true, (i, c) -> { for (int n = 0; n < keys.length; n++) { if (n > 0) Thread.sleep(350); Link.key(i, c, keys[n]); } });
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
    LinearLayout.LayoutParams weight() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1); p.setMargins(0, dp(10), 0, dp(10)); return p; }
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
