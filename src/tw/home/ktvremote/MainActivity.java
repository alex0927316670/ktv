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

    boolean learning;

    int[] spots() {
        String v = sp.getString("spots", "");
        if (v.isEmpty()) return null;
        String[] t = v.split(",");
        int[] r = new int[8];
        for (int i = 0; i < 8; i++) r[i] = Integer.parseInt(t[i]);
        return r;
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("ktv", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        home();
        if (code().isEmpty()) setup();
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
        final boolean auto = spots() != null;
        LinearLayout root = page(true);
        LinearLayout top = row();
        status = text("", 15, 0xffcbbfd8);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(btn("連線設定", 0xff3a2a4a, 16, v -> setup()), lp(dp(120), dp(48)));
        root.addView(top, lp(-1, -2));

        root.addView(text(auto ? "主機停在原本的點歌畫面就好，按了會自動切過去再切回來" : "先按「設定自動快進」，主機就不用一直停在影片畫面", 15, 0xffffd166), lp(-1, -2));
        LinearLayout f = row(), r = row();
        for (final int n : new int[]{1, 3, 6}) {
            f.addView(btn("快進 " + n * 10 + " 秒", 0xffff3d8b, 19, v -> jump(true, n)), cell(72));
            r.addView(btn("快退 " + n * 10 + " 秒", 0xff7b5cff, 19, v -> jump(false, n)), cell(72));
        }
        root.addView(f, lp(-1, -2));
        root.addView(r, lp(-1, -2));
        root.addView(btn(auto ? "重新設定自動快進" : "設定自動快進", auto ? 0xff3a2a4a : 0xff1f8a5b, 18, v -> {
            if (ip().isEmpty()) setup(); else learn(0, new int[8]);
        }), lp(-1, dp(56)));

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

        LinearLayout q = row();
        gapText = text("", 14, 0xffcbbfd8);
        q.addView(gapText, new LinearLayout.LayoutParams(0, -2, 1));
        q.addView(btn("更改", 0xff3a2a4a, 15, v -> { sp.edit().putInt("gap", gap() % 4 + 1).apply(); paint(); }), lp(dp(84), dp(48)));
        q.setVisibility(auto ? View.GONE : View.VISIBLE);
        root.addView(q, lp(-1, -2));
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

    void jump(boolean fwd, int n) {
        int[] p = spots();
        if (p == null) { run(fwd ? Link.forward(n) : Link.back(n, gap())); return; }
        work(true, (i, c) -> Link.seek(i, c, p, fwd, n, 1200, 600));
    }

    static final String[] TARGET = {"下方的小影片", "快進 ▷▷", "快退 ◁◁", "縮小（離開影片畫面）"};
    volatile int cx, cy;

    /** 教 App 四個位置：拖曳觸控板，把主機上的游標移到目標，再按「記住」。 */
    void learn(int step, int[] p) {
        learning = true;
        LinearLayout root = page(false);
        root.addView(text("第 " + (step + 1) + " 步，共 4 步", 15, 0xffcbbfd8), lp(-1, -2));
        root.addView(text("把主機上的游標移到「" + TARGET[step] + "」", 21, 0xffffd166), lp(-1, -2));
        TextView pad = text("在這裡滑動手指\n主機的游標會跟著動", 17, 0xff9b8bb0);
        pad.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xff2a1c38); d.setCornerRadius(dp(18));
        pad.setBackground(d);
        float[] last = new float[2]; int[] acc = new int[2]; long[] at = new long[1];
        pad.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { last[0] = e.getX(); last[1] = e.getY(); acc[0] = acc[1] = 0; return true; }
            if (a == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1) {
                float k = 1.6f / getResources().getDisplayMetrics().density;
                int dx = Math.round((e.getX() - last[0]) * k), dy = Math.round((e.getY() - last[1]) * k);
                if ((dx != 0 || dy != 0) && e.getEventTime() - at[0] >= 20) {
                    at[0] = e.getEventTime(); last[0] = e.getX(); last[1] = e.getY();
                    nudge(dx, dy);
                }
            }
            if (a == MotionEvent.ACTION_UP) settle();
            return true;
        });
        root.addView(pad, weight());
        LinearLayout n = row();
        String[] t = {"◀", "▲", "▼", "▶"};
        int[][] m = {{-6, 0}, {0, -6}, {0, 6}, {6, 0}};
        for (int i = 0; i < 4; i++) { final int[] q = m[i]; n.addView(btn(t[i], 0xff3a2a4a, 20, v -> { nudge(q[0], q[1]); settle(); }), cell(56)); }
        root.addView(text("微調", 14, 0xffcbbfd8), lp(-1, -2));
        root.addView(n, lp(-1, -2));
        LinearLayout r = row();
        r.addView(btn("取消", 0xff3a2a4a, 18, v -> home()), cell(60));
        r.addView(btn("對準了，記住", 0xffff3d8b, 18, v -> {
            p[step * 2] = cx; p[step * 2 + 1] = cy;
            final int x = cx, y = cy;
            // 第 1 步記住後順便點開影片；第 4 步記住後順便縮回去
            if (step == 0 || step == 3) work(false, (i, c) -> { Link.place(i, c, x, y); Link.click(i, c); });
            if (step < 3) { learn(step + 1, p); return; }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) sb.append(i > 0 ? "," : "").append(p[i]);
            sp.edit().putString("spots", sb.toString()).apply();
            say("設定好了，試試看快進 10 秒");
            home();
        }), cell(60));
        root.addView(r, lp(-1, -2));
        if (step == 0) { cx = 300; cy = 300; settle(); }
    }

    void nudge(int dx, int dy) {
        final int nx = Math.max(0, cx + dx), ny = Math.max(0, cy + dy), mx = nx - cx, my = ny - cy;
        cx = nx; cy = ny;
        if (mx != 0 || my != 0) work(false, (i, c) -> Link.move(i, c, mx, my));
    }

    /** 放開手指後，用正式快進時的走法重走一次，確認看到的位置就是之後會點的位置。 */
    void settle() {
        final int x = cx, y = cy;
        work(false, (i, c) -> { if (x == cx && y == cy) Link.place(i, c, x, y); });
    }

    void paint() {
        status.setText(ip().isEmpty() ? "尚未連線" : "主機 " + ip());
        gapText.setText("從 ▷▷ 到 ◁◁ 要按 " + gap() + " 次左鍵（快退沒作用時才改）");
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
