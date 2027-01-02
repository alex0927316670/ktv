package tw.home.ktvplayer;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.media.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** 播放器本體。做成服務＋最上層視窗：下載時原廠軟體在底下跑，畫面和播放都不中斷。 */
public class PlayerService extends Service implements Deck.Out, Http.App, Fetch.Host, Relay.Host, Lan.Host, Mine.Host {
    static final String VER = "3.6", PREF = "ktv";
    static final int BG = 0xff160d20, PINK = 0xffff3d8b, GOLD = 0xffffcf33, PANEL = 0xff2a1d38;
    final Handler ui = new Handler(Looper.getMainLooper());
    final Lib lib = new Lib();
    final Deck deck = new Deck(this);
    final ArrayDeque<String> logs = new ArrayDeque<>();
    Fetch fetch; final Relay relay = new Relay(this);
    Lan lan; boolean cloudPause; long underAt;
    boolean under; String lcd = ""; long flipAt;   // 原廠在底下跑
    final Set<String> swapped = new HashSet<>();
    Http http;
    SharedPreferences sp;
    AudioManager am;
    Core mp; final Set<String> useOld = new HashSet<>(); // 新核心播不出來的歌，改用舊核心
    boolean ready;
    int token, resumeAt;
    long resumeId;
    // 電視
    boolean built, busy; View panel; final List<View> wins = new ArrayList<>(); final List<WindowManager> wms = new ArrayList<>(); Context ui0; float den; SurfaceHolder holder; View standby; TextView banner, note, stTitle; ImageView stQr; FrameLayout inline;
    // 主機觸控畫面
    TextView title, times, info, queueT; SeekBar bar; Button playB, vocalB; boolean dragging; String shownUrl = "";

    int dp(float v) { return Math.round(v * den); }

    @Override public IBinder onBind(Intent i) { return new Binder(); }

    @Override public void onCreate() {
        super.onCreate(); live = new Live(getFilesDir());
        String api = prop("debug.ktv.api"); if (api.startsWith("http://10.0.2.2")) relay.api = api; // 只有模擬機測試會設
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() { public void uncaughtException(Thread t, Throwable e) { // 記下原因就結束，守門程式會叫回來；不跳「已停止運作」
            try { StringWriter w = new StringWriter(); e.printStackTrace(new PrintWriter(w)); String s = t.getName() + " " + w; Live.put(new File(getFilesDir(), "crash.txt"), s.substring(0, Math.min(4000, s.length()))); android.util.Log.e("ktvplayer", "當掉", e); } catch (Throwable ignored) { }
            android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10);
        } });
        ui0 = new ContextThemeWrapper(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        startForeground(1, new Notification.Builder(this).setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("KTV 播放器").build());
        sp = getSharedPreferences(PREF, 0);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        swapped.addAll(sp.getStringSet("swap", new HashSet<String>()));
        OldCore.way = sp.getInt("tw2", 1); Deck.VER = VER; deck.load(sp.getString("deck", ""));
        lan = new Lan(this, Lan.mac()); lan.start();
        fetch = new Fetch(this);
        share = new Share(new Share.Host() { public void log(String s) { PlayerService.this.log(s); } }, getFilesDir(), conf()); if (share.on()) share.start();
        mine = new Mine(this);
if (sp.contains("music")) { am.setStreamVolume(3, sp.getInt("music", 0), 0); sp.edit().remove("music").commit(); } // 只做一次：1.6、1.7 關掉的音量
        if (sp.contains("hush")) { am.setStreamVolume(3, sp.getInt("hush", 0), 0); sp.edit().remove("hush").commit(); } // 上次準備到一半就結束，音量先還原
        gainNow(); deck.vol = want;
        den = getResources().getDisplayMetrics().density;
        http = new Http(this); http.start(); guard();
        final boolean back = comeBack();
        new Thread() { public void run() {
            long t = System.currentTimeMillis(); if (back) mine.open(getExternalFilesDirs(null)); // 接著唱的可能是自己加的歌
            for (int i = 0; i < 20 && lib.map.isEmpty(); i++) { lib.scan(); if (lib.map.isEmpty()) try { Thread.sleep(3000); } catch (InterruptedException e) { return; } }
            log("歌曲檔 " + lib.map.size() + " 首，" + lib.root + "，" + (System.currentTimeMillis() - t) + "ms");
            if (mine.dir == null) mine.open(getExternalFilesDirs(null));
            if (!lib.root.isEmpty()) lib.borrow = new Borrow(lib.root); scanned = true; share.all(lib.map.keySet());
            ui.post(new Runnable() { public void run() { changed(); if (mp == null && deck.on) play(deck.now()); if (deck.on) hushVendor(); else giveBack(); } });
        } }.start();
        ((DisplayManager) getSystemService(DISPLAY_SERVICE)).registerDisplayListener(dl, ui);
        ui.post(tick); new Thread(stall, "stall").start();
    }

    /** 按鍵那條執行緒卡住超過 0.2 秒時，記下它當時在做什麼。 */
    volatile boolean gone;
    final Runnable stall = new Runnable() { public void run() {
        long told = 0; final Thread main = Looper.getMainLooper().getThread();
        while (!gone) try {
            final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1); long t = SystemClock.elapsedRealtime();
            ui.post(new Runnable() { public void run() { l.countDown(); } });
            if (!l.await(200, TimeUnit.MILLISECONDS)) {
                StringBuilder b = new StringBuilder(); int n = 0; for (StackTraceElement e : main.getStackTrace()) { boolean me = e.getClassName().startsWith("tw.home"); if (n < 3 || me) b.append(b.length() > 0 ? " < " : "").append(e.getClassName().replaceAll(".*\\.", "")).append('.').append(e.getMethodName()).append(me ? ":" + e.getLineNumber() : ""); if (++n > 40) break; }
                l.await(); long d = SystemClock.elapsedRealtime() - t; if (t - told > 5000 || d > 1000) { told = t; log("卡住 " + d + "ms：" + (b.length() > 400 ? b.substring(0, 400) : b)); }
            }
            Thread.sleep(300);
        } catch (InterruptedException e) { return; }
    } };

    // ---------------- 被關掉後自己回來 ----------------
    Live live; volatile boolean scanned;
    final ServiceConnection guardLink = new ServiceConnection() {
        public void onServiceConnected(ComponentName n, IBinder b) { }
        public void onServiceDisconnected(ComponentName n) { log("守門程式不見了，重新打開"); startService(new Intent(PlayerService.this, Guard.class)); }
    };
    void guard() { startService(new Intent(this, Guard.class)); bindService(new Intent(this, Guard.class), guardLink, BIND_AUTO_CREATE); }
    /** 上次是唱到一半不見的：照紀錄把同一首、同一個位置、原唱伴唱和音調都接回來。 */
    boolean comeBack() {
        long now = SystemClock.elapsedRealtime(); if (!live.load(now)) return false;
        int d = live.again(now); log("播放器剛才被關掉，" + (now - live.at) + "ms 前還在" + (live.no.isEmpty() ? "待機" : "播 " + live.no + " " + clock(live.pos)));
        if (d == Live.STOP) { live.clear(); log("短時間內關掉太多次，先不自動蓋上去"); return false; }
        if (live.pub && !live.no.isEmpty() && deck.list.isEmpty()) { Deck.Song s = new Deck.Song(); s.no = live.no; s.name = s.tv = live.name; s.singer = s.tvs = live.singer; s.pub = true; s.id = ++deck.next; deck.list.add(s); }
        Deck.Song s = deck.now(); muted = live.muted; deck.muted = muted;
        if (s != null && s.no.equals(live.no)) {
            if (d == Live.SKIP) { log("這首連續出問題，跳過 " + s.no); deck.list.remove(0); }
            else { resumeId = s.id; resumeAt = live.pos; deck.vocal = live.vocal; deck.tone = live.tone; deck.paused = live.paused; }
        }
        ui.post(new Runnable() { public void run() { if (deck.on) return; if (alive()) cover(true); else { show(); open(new Intent(PlayerService.this, Screen.class)); } } });
        return true;
    }
    void saveLive() {
        Deck.Song s = deck.now(); String no = s == null ? "" : s.no;
        if (mp != null && ready) live.pos = pos(); else if (!no.equals(live.no)) live.pos = 0; // 還沒開始播：同一首就保留原來的位置
        live.no = no; live.name = s == null ? "" : s.name; live.singer = s == null ? "" : s.singer; live.pub = s != null && s.pub; live.vocal = deck.vocal; live.tone = deck.tone; live.paused = deck.paused; live.muted = muted;
        live.save(SystemClock.elapsedRealtime());
    }
    @Override public void onTrimMemory(int n) { super.onTrimMemory(n); if (n >= 10 && n < 20 && System.currentTimeMillis() - trimAt > 60000) { trimAt = System.currentTimeMillis(); log("系統通知記憶體不足 " + n); } }
    long trimAt;

    final DisplayManager.DisplayListener dl = new DisplayManager.DisplayListener() {
        public void onDisplayAdded(int id) { log("接上螢幕 " + id); again(); }
        public void onDisplayRemoved(int id) { log("拔掉螢幕 " + id); again(); }
        public void onDisplayChanged(int id) { log("螢幕設定改變 " + id); }
    };

    /** 底下的空白畫面（Screen）打開時顯示，被別的程式蓋掉時收起；下載中是原廠在底下跑，不收。 */
    @Override public int onStartCommand(Intent i, int f, int id) {
        if (i == null || i.getBooleanExtra("back", false)) return START_STICKY; // 被關掉後由系統或守門程式叫回來，onCreate 已經接好
        if (i.getBooleanExtra("boot", false)) { log("開機"); if (boot(-1)) ui.postDelayed(bootGo, 8000); return START_STICKY; }
        boolean show = i.getBooleanExtra("show", false);
        if (show) {
            if (busy) { log("原廠已離開"); alone(); if (deck.on) { closeTv(); openTv(); } }
            leaving = 0; ui.removeCallbacks(late); ui.post(late);
        } else if (!busy) hide();
        return START_STICKY;
    }
    /** 從桌面圖示打開：原廠正在關閉，等它關好（螢幕換回來）再開畫面，才不會開了又重開。 */
    int leaving;
    final Runnable late = new Runnable() { public void run() {
        if (deck.on) return;
        if (alive() && leaving++ < 8) { ui.postDelayed(this, 200); return; }
        if (alive()) cover(true); else { show(); ui.postDelayed(warmUp, 1500); }
    } };
    /** 原廠還活著（它自己用這個標記告訴主機螢幕要對調）。 */
    static boolean alive() { return prop("app.ktv.lcdprimary").equals("true"); }
    /** 直接蓋在原廠上面：不啟動它、不關它、不動音量。原廠留在底下，點沒下載的歌馬上就能抓，電視不會閃。 */
    void cover(boolean quiet) {
        if (deck.on) return;
        long now = System.currentTimeMillis(); lcd = prop("app.ktv.lcdprimary");
        busy = under = true; flipAt = 0; underAt = now; fetch.upAt = now - 60000; lan.heard = false; cloudPause = quiet; odd = 0;
        log("蓋在原廠上面"); show(); hushVendor();
    }
    /** 手機或浮動按鈕叫出播放器。 */
    @Override public void bringUp() { ui.post(new Runnable() { public void run() { if (deck.on) return; if (alive()) cover(true); else open(new Intent(PlayerService.this, Screen.class)); } }); }
    int bootTry;
    final Runnable bootGo = new Runnable() { public void run() {
        if (deck.on) return;
        if (!alive() && bootTry++ < 20) { ui.postDelayed(this, 3000); return; }
        if (alive()) cover(false); else open(new Intent(PlayerService.this, Screen.class)); // 開機時沒有人按暫停，所以由我們送一次
    } };

    /** 原廠畫面上的小按鈕：按了就把播放器蓋上去。可以拖到別的位置。 */
    View chip; WindowManager chipW; WindowManager.LayoutParams chipA;
    void paintChip() {
        boolean want = !deck.on && alive();
        if (want == (chip != null)) return;
        if (!want) { try { chipW.removeViewImmediate(chip); } catch (Exception ignored) { } chip = null; return; }
        try {
            Context c = ui0; Display[] ds = ((DisplayManager) getSystemService(DISPLAY_SERVICE)).getDisplays();
            if (ds.length > 1 && !sp.getBoolean("flip", true)) c = new ContextThemeWrapper(createDisplayContext(ds[ds.length - 1]), android.R.style.Theme_Material_NoActionBar_Fullscreen);
            final float k = c.getResources().getDisplayMetrics().density;
            TextView b = tx(c, 22 * k, 0xffffffff); b.setText("KTV 播放器"); b.setGravity(Gravity.CENTER); b.setPadding(Math.round(24 * k), Math.round(18 * k), Math.round(24 * k), Math.round(18 * k)); b.setBackground(box(0xffff3d8b, 40 * k));
            chipW = (WindowManager) c.getSystemService(WINDOW_SERVICE);
            final WindowManager.LayoutParams a = chipA = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_SYSTEM_ERROR, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
            a.gravity = Gravity.TOP | Gravity.LEFT; Point z = new Point(); chipW.getDefaultDisplay().getRealSize(z);
            a.x = Math.min(sp.getInt("chipx", z.x), z.x - Math.round(200 * k)); a.y = Math.min(sp.getInt("chipy", z.y / 2), z.y - Math.round(80 * k));
            b.setOnTouchListener(new View.OnTouchListener() { float x, y; int ox, oy; boolean moved;
                public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getAction()) {
                        case MotionEvent.ACTION_DOWN: x = e.getRawX(); y = e.getRawY(); ox = a.x; oy = a.y; moved = false; break;
                        case MotionEvent.ACTION_MOVE: float dx = e.getRawX() - x, dy = e.getRawY() - y; if (moved || Math.abs(dx) + Math.abs(dy) > 40 * k) { moved = true; a.x = ox + Math.round(dx); a.y = oy + Math.round(dy); try { chipW.updateViewLayout(v, a); } catch (Exception ignored) { } } break;
                        case MotionEvent.ACTION_UP: if (moved) sp.edit().putInt("chipx", a.x).putInt("chipy", a.y).apply(); else bringUp();
                    }
                    return true;
                } });
            chipW.addView(b, a); chip = b;
        } catch (Exception e) { log("按鈕開不起來 " + e); chip = null; }
    }
    @Override public boolean boot(int set) { if (set >= 0) { sp.edit().putBoolean("boot", set == 1).commit(); log("開機自動啟動 " + (set == 1 ? "開" : "關")); } return sp.getBoolean("boot", false); }
    /** 我們沒有關機的權限：打開原廠軟體，由使用者按它的關機，硬碟才會正常停止。 */
    @Override public boolean power() { if (!deck.on) return false; log("打開原廠軟體準備關機"); ui.post(new Runnable() { public void run() { vendor(); } }); return true; }
    /** 原廠不在底下了：聲音還原、螢幕換回來。 */
    void alone() { quiet.stop(); busy = under = false; lan.on = false; cloudPause = false; flipAt = 0; fetch.upAt = 0; }
    static String prop(String k) { try { return String.valueOf(Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, k)); } catch (Throwable e) { return ""; } }
    void show() {
        if (deck.on) return;
        deck.on = true; Hold.set(this, true); am.requestAudioFocus(null, CH, AudioManager.AUDIOFOCUS_GAIN); openTv(); deck.touch();
    }
    void hide() { live.clear(); if (!deck.on) return; deck.on = false; Hold.set(this, false); closeTv(); am.abandonAudioFocus(null); }

    @Override public void onDestroy() {
        hide(); gone = true; prober.shutdown(); opener.shutdown();
        ui.removeCallbacksAndMessages(null); try { unbindService(guardLink); } catch (Exception ignored) { }
        ((DisplayManager) getSystemService(DISPLAY_SERVICE)).unregisterDisplayListener(dl);
        http.close(); super.onDestroy();
    }

    @Override public void log(final String s) {
        String l = new SimpleDateFormat("MM/dd HH:mm:ss", Locale.US).format(new Date()) + "  " + s;
        synchronized (logs) {
            logs.add(l); while (logs.size() > 300) logs.poll();
            try { File f = new File(getFilesDir(), "log.txt"); if (f.length() > 200000) f.renameTo(new File(getFilesDir(), "old.txt")); try (FileWriter w = new FileWriter(f, true)) { w.write(l + "\n"); } } catch (Exception ignored) { }
        }
        android.util.Log.i("ktvplayer", l);
    }

    // ---------------- 電視畫面 ----------------
    TextView tx(Context c, float px, int color) { TextView t = new TextView(c); t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px); t.setTextColor(color); return t; }

    static GradientDrawable box(int color, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(r); return g; }

    /** 這台主機的「第二螢幕」其實是機身的觸控螢幕，所以預設：影片放在主視窗（電視），控制列放在第二螢幕。可以按鈕對調。 */
    boolean flip() { return sp.getBoolean("flip", true) != under; } // 原廠執行時會把兩個螢幕對調

    void openTv() {
        if (built) return;
        built = true;
        Display[] ds = ((DisplayManager) getSystemService(DISPLAY_SERVICE)).getDisplays();
        if (ds.length > 1) {
            try {
                Display d = ds[ds.length - 1];
                Context c = new ContextThemeWrapper(createDisplayContext(d), android.R.style.Theme_Material_NoActionBar_Fullscreen);
                boolean f = flip();
                Point z = new Point(); (f ? ds[0] : d).getRealSize(z);
                panel = buildPanel(f ? c : ui0);
                View v = tvView(f ? ui0 : c, z.y / 720f);
                forward(v);
                window(f ? c : ui0, panel); window(f ? ui0 : c, v);
                log("兩個螢幕，影片在" + (f ? "主視窗" : "第二螢幕")); changed(); return;
            } catch (Exception e) { log("兩個螢幕輸出失敗，改用一個：" + e); drop(); }
        }
        panel = buildPanel(ui0);
        inline.setVisibility(View.VISIBLE);
        inline.addView(tvView(ui0, 0.5f));
        try { window(ui0, panel); } catch (Exception e) { log("畫面開不起來 " + e); drop(); }
        changed();
    }

    /** 最上層的全螢幕視窗，會蓋在原廠畫面上面。 */
    void window(Context c, View v) {
        WindowManager w = (WindowManager) c.getSystemService(WINDOW_SERVICE);
        WindowManager.LayoutParams a = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
        v.setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        v.setFocusableInTouchMode(true); v.setOnKeyListener(keys);
        w.addView(v, a); wins.add(v); wms.add(w); v.requestFocus();
    }
    void drop() { for (int i = 0; i < wins.size(); i++) try { wms.get(i).removeViewImmediate(wins.get(i)); } catch (Exception ignored) { } wins.clear(); wms.clear(); }

    /** 遙控器：確認＝暫停、左右＝倒退快轉、音量。 */
    final View.OnKeyListener keys = new View.OnKeyListener() { public boolean onKey(View v, int k, KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN || e.getDeviceId() <= 0) return true; // 原廠會自己送出假按鍵，不理它
        switch (k) {
            case KeyEvent.KEYCODE_VOLUME_UP: deck.key(3); break;
            case KeyEvent.KEYCODE_VOLUME_DOWN: deck.key(4); break;
            case KeyEvent.KEYCODE_VOLUME_MUTE: deck.key(5); break;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: if (e.getRepeatCount() == 0) deck.key(2); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: by(10).onClick(v); break;
            case KeyEvent.KEYCODE_DPAD_LEFT: by(-10).onClick(v); break;
            case KeyEvent.KEYCODE_MEDIA_NEXT: deck.key(1); break;
        }
        return true;
    } };

    /** 螢幕有變動時，稍等一下再重開畫面；短時間內連續變動只做一次。 */
    final Runnable reopen = new Runnable() { public void run() { if (deck.on) { closeTv(); openTv(); } } };
    void again() { ui.removeCallbacks(reopen); ui.postDelayed(reopen, 1200); }

    /** 主機會把觸控都算在主視窗：碰到影片視窗時，把同一個位置轉給控制列。 */
    void forward(View v) {
        v.setOnTouchListener(new View.OnTouchListener() { public boolean onTouch(View a, MotionEvent e) {
            View b = panel; if (b == null || a.getWidth() == 0 || a.getHeight() == 0) return true;
            MotionEvent c = MotionEvent.obtain(e);
            Matrix m = new Matrix(); m.setScale((float) b.getWidth() / a.getWidth(), (float) b.getHeight() / a.getHeight()); c.transform(m);
            b.dispatchTouchEvent(c); c.recycle(); return true;
        } });
    }

    void flipNow() { sp.edit().putBoolean("flip", !sp.getBoolean("flip", true)).apply(); closeTv(); openTv(); }

    void closeTv() {
        remember(); release(); OldCore.drop(); holder = null; token++;
        drop(); built = false;
    }

    View tvView(Context c, float k) {
        FrameLayout f = new FrameLayout(c); f.setBackgroundColor(0xff000000);
        SurfaceView v = new SurfaceView(c);
        f.addView(v, new FrameLayout.LayoutParams(-1, -1));
        final int my = ++token;
        v.getHolder().addCallback(new SurfaceHolder.Callback() {
            public void surfaceCreated(SurfaceHolder h) { if (my != token && holder != null) return; holder = h; play(deck.now()); }
            public void surfaceChanged(SurfaceHolder h, int a, int b, int d) { }
            public void surfaceDestroyed(SurfaceHolder h) { if (holder == h) { remember(); release(); OldCore.drop(); holder = null; } }
        });
        LinearLayout s = new LinearLayout(c); s.setOrientation(LinearLayout.VERTICAL); s.setGravity(Gravity.CENTER); s.setBackgroundColor(BG);
        stTitle = tx(c, 44 * k, 0xffffffff); stTitle.setGravity(Gravity.CENTER);
        stQr = new ImageView(c); stQr.setPadding(0, Math.round(24 * k), 0, 0);
        s.addView(stTitle); s.addView(stQr, new LinearLayout.LayoutParams(Math.round(380 * k), Math.round(404 * k)));
        standby = s; f.addView(s, new FrameLayout.LayoutParams(-1, -1));
        banner = tx(c, 34 * k, 0xffffffff); banner.setBackground(box(0xb0000000, 14 * k)); banner.setPadding(Math.round(22 * k), Math.round(12 * k), Math.round(22 * k), Math.round(12 * k)); banner.setVisibility(View.GONE);
        FrameLayout.LayoutParams a = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT); a.setMargins(Math.round(40 * k), Math.round(32 * k), Math.round(40 * k), 0); f.addView(banner, a);
        note = tx(c, 40 * k, GOLD); note.setBackground(box(0xb0000000, 14 * k)); note.setPadding(Math.round(26 * k), Math.round(12 * k), Math.round(26 * k), Math.round(12 * k)); note.setVisibility(View.GONE);
        FrameLayout.LayoutParams n = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT); n.setMargins(0, Math.round(32 * k), Math.round(40 * k), 0); f.addView(note, n);
        shownUrl = ""; paintQr();
        return f;
    }

    static String ip() {
        String any = "";
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address && a.isSiteLocalAddress()) { if (n.getName().startsWith("eth") || n.getName().startsWith("wlan")) return a.getHostAddress(); any = a.getHostAddress(); }
        } catch (Exception ignored) { }
        return any;
    }

    /** 掃一次就連上播放器；手機點過歌後，QR 也會帶上點歌機資料，朋友掃了就能用。 */
    /** 查網路位址在忙的時候要兩百毫秒，所以在旁邊查，這裡拿上一次的。 */
    volatile String ipIs; volatile long ipAt; volatile boolean ipBusy;
    String ipNow() {
        if (ipIs == null) { ipIs = ip(); ipAt = SystemClock.elapsedRealtime(); }
        else if (!ipBusy && SystemClock.elapsedRealtime() - ipAt > 4000) { ipBusy = true; prober.execute(new Runnable() { public void run() { String n = ip(), o = ipIs; ipIs = n; ipAt = SystemClock.elapsedRealtime(); ipBusy = false; if (!n.equals(o)) ui.post(new Runnable() { public void run() { paintQr(); } }); } }); }
        return ipIs;
    }
    void paintQr() {
        if (info == null) return;
        String ip = ipNow(), u = ip.isEmpty() ? Http.SITE + "/ktv/#" : "http://" + ip + ":8898/#";
        u += deck.mac.isEmpty() ? "box=" + ip : "cfg=mac=" + deck.mac + "&id=" + deck.room + "&model=" + deck.model + "&box=" + ip;
        info.setText((ip.isEmpty() ? "沒有連上網路" : "播放器 " + VER + "　主機位址 " + ip) + "　" + (lib.map.isEmpty() ? "讀取歌曲中…" : lib.map.size() + " 首歌") + (http == null || http.err.isEmpty() ? "" : "　連線服務錯誤：" + http.err));
        if (stTitle != null) stTitle.setText(ip.isEmpty() ? "主機沒有連上網路" : lib.map.isEmpty() ? "讀取歌曲中…" : "連同一個 WiFi，用手機相機掃描點歌");
        if (u.equals(shownUrl) || stQr == null) return;
        shownUrl = u;
        try {
            boolean[][] m = Qr.make(u.getBytes("UTF-8")); int n = m.length + 8;
            Bitmap b = Bitmap.createBitmap(n * 8, n * 8, Bitmap.Config.ARGB_8888); b.eraseColor(0xffffffff);
            Canvas c = new Canvas(b); Paint p = new Paint(); p.setColor(0xff000000);
            for (int y = 0; y < m.length; y++) for (int x = 0; x < m.length; x++) if (m[y][x]) c.drawRect((x + 4) * 8, (y + 4) * 8, (x + 5) * 8, (y + 5) * 8, p);
            stQr.setImageBitmap(b);
        } catch (Exception e) { log("QR 失敗 " + e); }
    }

    final Runnable hideBanner = new Runnable() { public void run() { if (banner != null) banner.setVisibility(View.GONE); } };
    final Runnable hideNote = new Runnable() { public void run() { if (note != null) note.setVisibility(View.GONE); } };
    @Override public void say(String s) { if (note == null) return; note.setText(s); note.setVisibility(View.VISIBLE); ui.removeCallbacks(hideNote); ui.postDelayed(hideNote, 1800); }

    // ---------------- 播放 ----------------
    void remember() { if (mp != null && ready && deck.now() != null) { resumeAt = pos(); resumeId = deck.now().id; } }

    void release() { ready = false; if (mp != null) { Core m = mp; mp = null; try { m.release(); } catch (Exception e) { log("關閉播放 " + e); } } }

    Mine mine;
    @Override public void mineChanged() { ui.post(new Runnable() { public void run() { deck.touch(); } }); }
    @Override public long mineVer() { return mine == null || mine.dir == null ? 0 : mine.ver; }
    @Override public String mine(String cmd, Map<String, String> p) { return cmd.equals("list") ? mine.json() : cmd.equals("set") ? mine.set(p) : mine.del(J.s(p, "songid")); }
    @Override public String receive(InputStream in, long len, Map<String, String> p) { return mine.receive(in, len, p); }
    /** 點歌時先在網路執行緒查好有沒有檔案（known），排到按鍵那條執行緒時就不用再碰硬碟。 */
    final Map<String, long[]> known = new java.util.concurrent.ConcurrentHashMap<>();
    boolean hasNow(String no) { return Mine.is(no) ? mine.files(no) != null : lib.find(no) != null; }
    @Override public boolean has(String no) { long[] k = known.remove(no); return k != null && SystemClock.elapsedRealtime() - k[1] < 10000 ? k[0] == 1 : hasNow(no); }

    @Override public void play(final Deck.Song s) {
        release();
        final int tk = ++token;
        if (holder == null) return;
        ui.removeCallbacks(hideBanner);
        if (s == null && deck.idle()) return;
        if (s == null) { standby.setVisibility(View.VISIBLE); banner.setVisibility(View.GONE); return; }
        final boolean my = Mine.is(s.no);
        if (my && mine.dir == null && !scanned) return; // 硬碟還沒準備好
        final int from = s.id == resumeId ? resumeAt : opening != 0 && s.id == openId ? openFrom : 0; resumeId = 0; opening = tk; openId = s.id; openFrom = from; // 還在開檔案時又被叫一次：位置不能弄丟
        ui.postDelayed(new Runnable() { public void run() { if (tk == token && !ready && (mp != null || opening == tk)) { opening = 0; later(tk, "15 秒內沒有開始播放"); } } }, 15000);
        /* 找檔案、第一次打開檔案都要等硬碟：在旁邊做好，再回來播 */
        opener.execute(new Runnable() { public void run() {
            String[] f = null; Mine.Row w = null; try { w = my ? mine.row(s.no) : null; f = my ? mine.files(s.no) : new String[]{lib.find(s.no), null}; for (String x : f == null ? new String[0] : f) if (x != null) new FileInputStream(x).close(); } catch (Exception e) { log("先打開檔案 " + e); }
            final String[] g = f; final Mine.Row mr = w; ui.post(new Runnable() { public void run() { if (tk == token && opening == tk) { opening = 0; start(s, tk, g, mr, from); } } });
        } });
    }
    int opening, openFrom; long openId; final ExecutorService opener = Executors.newCachedThreadPool();
    void start(final Deck.Song s, final int tk, String[] mf, final Mine.Row mr, final int from) {
        if (holder == null) { resumeId = s.id; resumeAt = from; return; } // 畫面剛好不見：回來時從同一個位置播
        final boolean my = Mine.is(s.no); final String path = mf == null ? null : mf[0];
        if (path == null && !my && lib.map.isEmpty()) { resumeId = s.id; resumeAt = from; return; } // 硬碟還沒準備好，掃完會再播
        if (path == null || my && mr == null) { later(tk, "找不到檔案"); return; }
        try {
            final boolean old = !(newCore() || my) || useOld.contains(s.no); final Core[] me = new Core[1];
            final int t0 = side(s.no, deck.vocal);
            final Core.Ear ear = new Core.Ear() {
                public void log(String x) { PlayerService.this.log(x); }
                public int want() { return side(s.no, deck.vocal); }
                public void done() { if (me[0] == mp && ready) deck.advance(true); }
                public void error(final String why) { ui.post(new Runnable() { public void run() {
                    if (me[0] != mp || mp == null) return;
                    if (old) { later(token, why); return; }
                    PlayerService.this.log(why + "；這首改用舊核心"); useOld.add(s.no); remember(); play(s);
                } }); }
                public void ready(int w, int h) {
                    if (me[0] != mp) return;
                    ready = true; if (!old && want() != t0) mp.vocal(want()); applyGain();
                    if (w > 0) standby.setVisibility(View.GONE);
                    if (deck.paused) mp.play(false);
                    PlayerService.this.log("播放 " + s.no + " " + s.name + "，" + dur() / 1000 + " 秒 " + w + "x" + h + (old ? "，舊核心" : "，新核心"));
                    Deck.Song nx = deck.list.size() > 1 ? deck.list.get(1) : null;
                    banner.setText((s.pub ? "公播　" : "") + s.tv + (s.tvs.isEmpty() ? "" : "　" + s.tvs) + (nx == null ? "" : "\n下一首　" + nx.tv));
                    banner.setVisibility(View.VISIBLE); ui.postDelayed(hideBanner, 7000);
                    deck.touch(); smooth(m0());
                }
                Core m0() { return me[0]; }
            };
            final Core m = old ? new OldCore(ear) : new NewCore(this, ear); me[0] = mp = m; applyGain();
            m.open(path, my ? mf[1] : null, my && !mr.lr, holder, from, t0, deck.tone);
        } catch (Exception e) { later(tk, "打不開檔案 " + e.getMessage()); }
    }

    /** 量每首歌開頭 5 秒內，畫面時間停住最久的一次，寫進紀錄。 */
    void smooth(final Core c) {
        final long t0 = System.currentTimeMillis();
        ui.postDelayed(new Runnable() { int last = -1, at; long moved = t0, worst; public void run() {
            long now = System.currentTimeMillis(); if (c != mp || deck.paused) return;
            int p = pos(); if (p != last) { if (last >= 0 && now - moved > worst) { worst = now - moved; at = p; } last = p; moved = now; }
            if (now - t0 < 5000) ui.postDelayed(this, 50); else log("開頭最長停頓 " + Math.max(worst, now - moved) + "ms，在 " + at / 1000f + " 秒");
        } }, 50);
    }

    /** 播不出來就跳下一首；延後一下，避免整串壞歌瞬間跳光。 */
    void later(final int my, final String why) {
        log("跳過 " + (deck.now() == null ? "" : deck.now().no + " " + deck.now().name) + "：" + why);
        release(); say("這首播不出來，換下一首");
        ui.postDelayed(new Runnable() { public void run() { if (my == token) deck.failed(why); } }, 1500);
    }

    @Override public void pause(boolean p) { if (mp != null && ready) try { mp.play(!p); } catch (Exception e) { log("暫停 " + e); } }
    @Override public void seekTo(int ms) { if (mp != null && ready) try { mp.seek(ms); } catch (Exception e) { log("跳轉 " + e); } }
    @Override public int pos() { try { return mp != null && ready ? mp.pos() : 0; } catch (Exception e) { return 0; } }
    @Override public int dur() { try { return mp != null && ready ? mp.dur() : 0; } catch (Exception e) { return 0; } }

    /** 兩條音軌：第 1 條原唱、第 2 條伴唱；只有一條：左右聲道分開。做相反的歌可以對調。 */
    int side(String no, int type) { return swapped.contains(no) ? 1 - type : type; }
    @Override public void vocal(int type) { if (mp != null && ready && deck.now() != null) try { mp.vocal(side(deck.now().no, type)); applyGain(); } catch (Exception e) { log("原唱伴唱 " + e); } }
    @Override public int toneWay(int set) { if (set > 0) { OldCore.way = set; sp.edit().putInt("tw2", set).commit(); log("升降調改用方式 " + set); if (deck.on && holder != null && deck.now() != null) { remember(); play(deck.now()); } } return OldCore.way; }
    boolean newCore() { return sp.getBoolean("core2", false); }
    @Override public boolean core(int set) { if (set >= 0) { sp.edit().putBoolean("core2", set == 1).commit(); useOld.clear(); log("播放核心 " + (set == 1 ? "新" : "舊")); if (deck.on && holder != null && deck.now() != null) { remember(); play(deck.now()); } } return newCore(); }
    @Override public void swap(String no) { if (!swapped.remove(no)) swapped.add(no); sp.edit().putStringSet("swap", new HashSet<>(swapped)).apply(); }

    @Override public void tone(int n) { if (mp != null && ready) try { mp.tone(n); } catch (Exception e) { log("升降調 " + e); } }

    int volNow() { return Math.round(am.getStreamVolume(3) * 20f / am.getStreamMaxVolume(3)); }
    /** 音量由播放器自己調（want 0～20）：調小只降自己的聲音；要比主機目前更大聲時，才把主機音量往上加。原廠在底下改主機音量也不影響。 */
    static final int CH = AudioManager.STREAM_MUSIC;
    boolean muted; int want = -1, lastSys = -1;
    float gainNow() { int s = lastSys = volNow(); if (want < 0) want = sp.getInt("want", s); return muted || want == 0 ? 0 : want >= s ? 1 : (float) Math.pow(10, -(s - want) / 10.0); }
    void applyGain() { float g = gainNow(); if (mp != null) try { mp.gain(g); } catch (Exception ignored) { } }
    @Override public int volume(int d) {
        gainNow(); muted = false; want = Math.max(0, Math.min(20, want + d)); sp.edit().putInt("want", want).apply();
        int max = am.getStreamMaxVolume(3);
        if (want > volNow()) try { am.setStreamVolume(3, Math.min(max, (int) Math.ceil(want * max / 20.0)), 0); } catch (Exception e) { log("音量 " + e); }
        applyGain(); return want;
    }
    @Override public boolean mute() { muted = !muted; applyGain(); return muted; }
    String me() { return "\"mac\":" + J.q(deck.mac) + ",\"roomid\":" + J.q(deck.room) + ",\"model\":" + J.q(deck.model) + ",\"set_lang\":1"; }
    @Override public String lanIp() { return ip(); }
    void remote(String raw, String n) { relay.add("/wechat_client/send_remote", "{" + raw + ",\"number\":\"" + n + "\",\"vername\":\"jlink\"}", 30000); }

    // ---------------- 手機指令 ----------------
    @Override public String handle(final String cmd, final Map<String, String> p) {
        if (cmd.equals("test_crash") && new File("/data/local/tmp/ktvmeter").exists()) ui.post(new Runnable() { public void run() { throw new IllegalStateException("測試當機"); } }); // 只有測試機有這個檔案
        FutureTask<String> f = new FutureTask<>(new Callable<String>() { public String call() { return deck.handle(cmd, p); } });
        if (cmd.equals("mine") && mine != null) return mine.json();
        String no = cmd.equals("send_song") ? J.s(p, "songid") : ""; if (no.matches("[A-Za-z0-9_]{1,24}") && scanned) known.put(no, new long[]{hasNow(no) ? 1 : 0, SystemClock.elapsedRealtime()});
        ui.post(f);
        try { return f.get(3, TimeUnit.SECONDS); } catch (Exception e) { f.cancel(false); /* 太晚的按鍵作廢，不要之後才突然補做 */ log("指令 " + cmd + " 失敗 " + e); return Deck.bad("主機忙碌中，請再試一次"); }
    }
    /** 存在檔案裡，播放器被系統關掉也看得到之前的記錄。 */
    @Override public void zip(OutputStream o) throws IOException { Diag.zip(o, log()); }
    @Override public String log() {
        synchronized (logs) { try (DataInputStream in = new DataInputStream(new FileInputStream(new File(getFilesDir(), "log.txt")))) { byte[] b = new byte[in.available()]; in.readFully(b); return "播放器 " + VER + "\n" + new String(b, "UTF-8") + "\n== 守門程式：記憶體和被關掉的原因\n" + Live.get(new File(getFilesDir(), "guard-old.txt")) + "\n" + Live.get(new File(getFilesDir(), "guard.txt")); } catch (Exception e) { return TextUtils.join("\n", logs); } }
    }

    // ---------------- 下載（由原廠軟體執行） ----------------
    String base() { return lib.root.isEmpty() ? Lib.ROOTS[0] : lib.root; }
    /* 查「下載好了沒」要翻歌曲硬碟，下載時硬碟很忙，所以在旁邊的執行緒查，這裡只拿最近一次的結果 */
    final ExecutorService prober = Executors.newSingleThreadExecutor();
    volatile boolean probing; volatile String probeNo = ""; volatile long[] probeIs; volatile long probeAt;
    @Override public long[] probe(final String no) {
        long[] r = no.equals(probeNo) && SystemClock.elapsedRealtime() - probeAt < 5000 ? probeIs : null;
        if (!probing) { probing = true; prober.execute(new Runnable() { public void run() {
            long[] v = null; try { v = look(no); } catch (Exception e) { log("查下載 " + e); }
            probeNo = ""; probeIs = v; probeAt = SystemClock.elapsedRealtime(); probeNo = no; probing = false;
        } }); }
        return r;
    }
    long[] look(String no) {
        File t = new File(base() + "/cloud/" + no + ".jlv.tmp"); long z = t.length();
        if (z > 0 && t.lastModified() > System.currentTimeMillis() - 5000) return new long[]{-1, z};
        String p = lib.find(no); long d = p == null ? 0 : new File(p).length(); return new long[]{d > 0 ? d : -1, z};
    }
    /* 共用清單：哪些歌在主機裡，送到網路上給所有手機看 */
    Share share;
    String conf() { try (DataInputStream in = new DataInputStream(getAssets().open("share.txt"))) { byte[] b = new byte[500]; int n = in.read(b); return n < 1 ? null : new String(b, 0, n, "UTF-8"); } catch (Exception e) { return null; } }
    @Override public void ready(Deck.Song s) { deck.add(s); share.add(s.no); }
    @Override public void fail(Deck.Song s, String why) { log("下載失敗 " + s.no + " " + s.name + "：" + why); say(why + "　" + s.tv); deck.err = s.tv + "：" + why; deck.touch(); }
    @Override public long used(long add) {
        String d = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        long n = d.equals(sp.getString("dlDay", "")) ? sp.getLong("dlSize", 0) : 0;
        if (add > 0) { n += add; sp.edit().putString("dlDay", d).putLong("dlSize", n).apply(); }
        return n;
    }
    @Override public String fetch(Deck.Song s) { if (!s.lib.isEmpty()) sp.edit().putString("lib", s.lib).apply(); return fetch.add(s); }
    @Override public boolean hold() { return quiet.hold(); }
    @Override public boolean quiet() { return quiet.on(); }
    @Override public void noQuiet() { boolean on = quiet.on(); quiet.bad("新歌只排隊、沒有下載"); if (on) remote(me(), "1"); }
    @Override public boolean unfetch(String no) { return fetch.remove(no); }
    @Override public String waiting() {
        StringBuilder b = new StringBuilder("[");
        for (Deck.Song s : fetch.wait) b.append(b.length() > 1 ? "," : "").append("{\"no\":").append(J.q(s.no)).append(",\"name\":").append(J.q(s.tv)).append(",\"singer\":").append(J.q(s.tvs)).append(",\"mb\":").append(s == fetch.cur ? fetch.mb() : 0).append("}");
        return b + "]";
    }

    // ---------------- 主機觸控畫面 ----------------
    Context cx;
    Button bt(String s, int color, View.OnClickListener l) {
        Button b = new Button(cx); b.setText(s); b.setTextSize(20); b.setTextColor(0xffffffff); b.setAllCaps(false); b.setBackground(box(color, dp(12))); b.setOnClickListener(l); b.setPadding(0, 0, 0, 0); b.setStateListAnimator(null); return b;
    }
    Button key(String s, int color, final int n) { return bt(s, color, new View.OnClickListener() { public void onClick(View v) { deck.key(n); } }); }
    LinearLayout row(LinearLayout to, int h, View... v) {
        LinearLayout r = new LinearLayout(cx);
        for (View x : v) { LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -1, 1); q.setMargins(dp(4), dp(4), dp(4), dp(4)); r.addView(x, q); }
        to.addView(r, new LinearLayout.LayoutParams(-1, dp(h))); return r;
    }
    View.OnClickListener by(final int s) { return new View.OnClickListener() { public void onClick(View v) { Map<String, String> m = new HashMap<>(); m.put("by", "" + s); deck.handle("seek", m); } }; }

    View buildPanel(Context c) {
        cx = c; den = c.getResources().getDisplayMetrics().density;
        LinearLayout r = new LinearLayout(c); r.setOrientation(LinearLayout.VERTICAL); r.setBackgroundColor(BG); r.setPadding(dp(14), dp(10), dp(14), dp(10));
        title = tx(cx, dp(30), 0xffffffff); title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END); r.addView(title);
        info = tx(cx, dp(16), 0xffb8a8c8); r.addView(info);
        LinearLayout mid = new LinearLayout(cx);
        inline = new FrameLayout(cx); mid.addView(inline, new LinearLayout.LayoutParams(dp(480), dp(270)));
        ScrollView sv = new ScrollView(cx); queueT = tx(cx, dp(20), 0xffeeeeee); queueT.setLineSpacing(dp(8), 1); queueT.setPadding(dp(8), dp(8), dp(8), dp(8)); sv.addView(queueT); sv.setBackground(box(PANEL, dp(12)));
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -1, 1); q.setMargins(dp(4), dp(8), dp(4), dp(4)); mid.addView(sv, q);
        r.addView(mid, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout t = new LinearLayout(cx); t.setGravity(Gravity.CENTER_VERTICAL);
        bar = new SeekBar(cx); bar.setMax(1000); times = tx(cx, dp(20), GOLD);
        t.addView(bar, new LinearLayout.LayoutParams(0, dp(44), 1)); t.addView(times); r.addView(t);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int v, boolean u) { if (u) times.setText(clock((int) ((long) dur() * v / 1000)) + " / " + clock(dur())); }
            public void onStartTrackingTouch(SeekBar b) { dragging = true; }
            public void onStopTrackingTouch(SeekBar b) { dragging = false; deck.seek((int) ((long) dur() * b.getProgress() / 1000)); }
        });
        row(r, 80, playB = key("暫停", PINK, 2), key("切歌", 0xffb3261e, 1), vocalB = key("伴唱", 0xff1f8a5b, 6), key("重唱", PANEL, 10));
        row(r, 56, key("原唱伴唱相反", PANEL, 20), bt("電視主機對調", PANEL, new View.OnClickListener() { public void onClick(View v) { ui.post(new Runnable() { public void run() { flipNow(); } }); } }),
            bt("回原廠軟體", PANEL, new View.OnClickListener() { public void onClick(View v) { vendor(); } }), bt("結束播放器", PANEL, new View.OnClickListener() { public void onClick(View v) { quit(); } }),
            bt("關機", 0xffb3261e, new View.OnClickListener() { long at; public void onClick(final View v) {
                if (System.currentTimeMillis() - at < 5000) { power(); return; }
                at = System.currentTimeMillis(); ((Button) v).setText("再按一次：到原廠關機"); ((Button) v).setTextSize(15);
                v.postDelayed(new Runnable() { public void run() { ((Button) v).setText("關機"); ((Button) v).setTextSize(20); } }, 5000);
            } }));
        inline.setVisibility(View.GONE);
        return r;
    }

    // ---------------- 讓原廠一直播無聲的歌 ----------------
    final ExecutorService files = Executors.newSingleThreadExecutor(); // 換檔、還原依序做，不會搶
    final Quiet quiet = new Quiet(new Quiet.Host() {
        public void log(String s) { PlayerService.this.log(s); }
        public void order() { PlayerService.this.order(quietSong()); }
        public boolean ordering() { for (Relay.Task t : relay.list) if (t.path.endsWith("send_song") && t.body.contains(J.q(quiet.no))) return true; return false; }
        public void skip() { remote(me(), "1"); }
        public void swap() {
            final Borrow b = lib.borrow; final Set<String> used = new HashSet<>(); for (List<Deck.Song> l : Arrays.asList(deck.list, deck.sung, deck.pubs)) for (Deck.Song s : l) used.add(s.no);
            if (b == null) return; // 還在掃歌曲，掃完會再叫一次
            files.execute(new Runnable() { public void run() {
                String n = ""; try { boolean was = b.in(); b.put(lib, used, new Borrow.Src() { public InputStream open() throws IOException { return new java.util.zip.GZIPInputStream(getAssets().open("quiet.bin")); } }); n = b.no; if (!was) PlayerService.this.log("借用 " + n + " 放無聲影片，原檔 " + (b.keep.length() >> 20) + "MB 保管在 " + b.dir); } catch (Exception e) { PlayerService.this.log("換無聲影片 " + e); }
                final String r = n; ui.post(new Runnable() { public void run() { quiet.swapped(r); } });
            } });
        }
        public void list() {
            final String u = relay.api + "/wechat_service/areadysong_list?" + "mac=" + enc(deck.mac) + "&model=" + enc(deck.model) + "&vername=jlink&set_lang=1&roomid=" + enc(deck.room) + "&song_lib_id=" + enc(sp.getString("lib", "04"));
            new Thread() { public void run() {
                List<String> l = null;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); c.setConnectTimeout(6000); c.setReadTimeout(8000);
                    ByteArrayOutputStream o = new ByteArrayOutputStream(); try (InputStream i = c.getInputStream()) { byte[] b = new byte[8192]; for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n); }
                    org.json.JSONObject j = new org.json.JSONObject(o.toString("UTF-8"));
                    if (j.optInt("status") == 200) { l = new ArrayList<>(); org.json.JSONArray a = j.getJSONObject("result").getJSONObject("items").optJSONArray("song_list"); for (int i = 0; a != null && i < a.length(); i++) { org.json.JSONObject s = a.getJSONObject(i); l.add(s.optString("song_no", s.optString("songid", s.optString("song_id")))); } }
                } catch (Exception e) { PlayerService.this.log("讀原廠已點 " + e); l = null; }
                final List<String> r = l; ui.post(new Runnable() { public void run() { quiet.got(r, System.currentTimeMillis()); } });
            } }.start();
        }
    });
    Deck.Song quietSong() { Deck.Song s = new Deck.Song(); s.no = quiet.no; s.name = "伴奏"; s.singer = "KTV"; s.raw = me(); s.lib = sp.getString("lib", "04"); return s; }
    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return ""; } }
    /** 原廠在底下時：讓它播無聲的歌。 */
    void hushVendor() {
        if (!deck.on || !busy || !scanned || lib.borrow == null || deck.mac.isEmpty() || quiet.st != Quiet.OFF) return;
        lan.on = false; cloudPause = true; quiet.start(System.currentTimeMillis(), Math.max(0, fetch.warm - (System.currentTimeMillis() - fetch.upAt)));
    }
    /** 剛打開播放器、還沒人唱：先把原廠帶起來播無聲的歌，之後唱到一半點新歌就不會吵到。 */
    final Runnable warmUp = new Runnable() { public void run() {
        if (!deck.on || busy || deck.mac.isEmpty() || !fetch.wait.isEmpty()) return;
        if (!scanned) { ui.postDelayed(this, 1000); return; }
        fetch.upAt = System.currentTimeMillis(); engine();
    } };
    /** 回原廠：把借用的歌還原，請它切掉無聲的歌。 */
    void giveBack() {
        if (quiet.on()) remote(me(), "1"); if (quiet.orders > 0 && (quiet.hold() || quiet.next)) unorder(quietSong(), false);
        quiet.stop(); final Borrow b = lib.borrow; if (b == null || !b.in()) return;
        files.execute(new Runnable() { public void run() { log(b.back() ? "借用的歌已還原 " + b.no : "借用的歌還原失敗 " + b.no); } });
    }

    static final ComponentName VENDOR = new ComponentName("com.player.boxplayer.karaok", "com.player.boxplayer.karaok.MainActivity");
    void open(Intent i) { try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { log("開啟失敗 " + e); } }

    void vendor() { giveBack(); alone(); hide(); open(new Intent().setComponent(VENDOR)); }
    void quit() { if (alive()) { vendor(); return; } giveBack(); alone(); hide(); Intent h = new Intent(Intent.ACTION_MAIN); h.addCategory(Intent.CATEGORY_HOME); open(h); } // 服務留著，原廠畫面上才有按鈕、手機也叫得出播放器

    /** 在我們的畫面底下啟動原廠。 */
    @Override public void engine() {
        lcd = prop("app.ktv.lcdprimary"); log("在底下啟動原廠軟體，螢幕標記 [" + lcd + "]");
        busy = true; underAt = System.currentTimeMillis(); lan.heard = false; lan.on = true; flipAt = System.currentTimeMillis() + 6000;
        try { startActivity(new Intent().setComponent(VENDOR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { log("原廠軟體開不起來 " + e); }
    }
    boolean hushBad; // 無聲的歌沒成功：照 3.0 的方式送一次暫停
    void watchUnder(long now) {
        if (!busy) return;
        if (quiet.st == Quiet.OFF) hushVendor(); quiet.tick(now, fetch.cur == null);
        if (quiet.st == Quiet.BAD && !hushBad) { hushBad = true; cloudPause = false; lan.on = true; } else if (quiet.st != Quiet.BAD) hushBad = false;
        /* 主機內部的暫停沒有回應時，才用雲端送一次暫停 */
        if (!lan.heard && !cloudPause && !deck.mac.isEmpty() && now - underAt > 12000) { cloudPause = true; log("內部暫停沒有回應，改用雲端送一次"); remote(me(), "2"); }
    }
    /** 螢幕怎麼接是原廠決定的：它在的時候兩個螢幕會對調。只在真的改變時才跟著換，平常絕不重開電視畫面。 */
    int odd;
    void watchFlag(long now) {
        String p = prop("app.ktv.lcdprimary");
        if (busy && !under && flipAt > 0) { if (!p.equals(lcd) || now > flipAt) { log("螢幕標記 [" + lcd + "]→[" + p + "]，跟著對調"); lcd = p; under = true; flipAt = 0; odd = 0; closeTv(); openTv(); } return; }
        boolean v = p.equals("true"); if (p.isEmpty() || v == under) { odd = 0; return; }
        if (++odd < 2) return;
        odd = 0; lcd = p; log(v ? "原廠自己回來了" : "原廠自己關掉了");
        if (v) { busy = under = true; underAt = now; fetch.upAt = now; cloudPause = false; lan.heard = false; quiet.stop(); } else alone();
        closeTv(); openTv();
    }
    @Override public void post(Runnable r) { ui.post(r); }
    @Override public void order(Deck.Song s) {
        for (Relay.Task t : new ArrayList<>(relay.list)) if (t.path.endsWith("send_song") && t.body.contains(J.q(s.no))) relay.list.remove(t); // 上一次還沒送出去的就不用了，免得點兩次
        relay.add("/wechat_client/send_song", "{" + s.raw + ",\"songid\":" + J.q(s.no) + ",\"stop\":0,\"song_lib_id\":" + J.q(s.lib) + ",\"openid\":\"\",\"singer_name\":" + J.q(s.singer) + ",\"song_name\":" + J.q(s.name) + ",\"type\":0}", 80000);
    }
    /** 抓好後原廠會想自己播這首：把它切掉，免得白白佔資源。 */
    @Override public void unorder(Deck.Song s, boolean playing) {
        for (Relay.Task t : new ArrayList<>(relay.list)) if (t.path.endsWith("send_song") && t.body.contains(J.q(s.no))) relay.list.remove(t); // 送過但沒收到回覆的也可能已經點進原廠，所以一律再送取消
        relay.add("/wechat_client/areadysong", "{" + s.raw + ",\"msgtype\":\"order_del\",\"songid\":" + J.q(s.no) + "}", 12000);
        if (playing) { remote(s.raw, "1"); if (!lan.heard) { remote(s.raw, "2"); relay.list.get(relay.list.size() - 1).next = System.currentTimeMillis() + 6000; } } // 切掉原廠那首；它接著會公播，再停住
    }
    @Override public boolean pending(String no) { for (Relay.Task t : relay.list) if (t.path.endsWith("areadysong") && t.body.contains(J.q(no))) return true; return false; }
    @Override public String ask() { return relay.ask(); }
    @Override public String asked(String id, String st, String msg) {
        int n = Deck.num(id, 0);
        if (st.isEmpty()) return relay.claim(n) ? Deck.ok("") : Deck.bad("別支手機已經在送了");
        relay.result(n, Deck.num(st, 0), "手機代送 " + msg); return Deck.ok("");
    }

    static String clock(int ms) { int s = ms / 1000; return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60; }

    int beat, retry, sysWas = -1;
    @Override public int sysVol() { return sysWas; }
    final Runnable tick = new Runnable() { public void run() {
        if (beat % 2 == 0) { paintChip(); int s = am.getStreamVolume(3); if (s != sysWas) { log("主機音量 " + (sysWas < 0 ? "" : sysWas + "→") + s + "／" + am.getStreamMaxVolume(3)); sysWas = s; deck.touch(); } }
        if (bar == null || fetch == null) { beat++; ui.postDelayed(this, 500); return; }
        int d = dur(), p = pos();
        if (!dragging) { bar.setProgress(d > 0 ? (int) (1000L * p / d) : 0); times.setText(d > 0 ? clock(p) + " / " + clock(d) : ""); }
        if (beat % 2 == 0) { boolean w = !fetch.wait.isEmpty(); long now = System.currentTimeMillis(); if (deck.on) { if (beat % 60 == 0) Hold.set(PlayerService.this, true); saveLive(); watchUnder(now); watchFlag(now); fetch.tick(now); lan.fast = !fetch.wait.isEmpty(); if (volNow() != lastSys) applyGain(); } relay.tick(now); if (w) changed(); }
        if (++beat % 10 == 0) {
            paintQr();
            if (deck.on && built && wins.size() < 2 && ((DisplayManager) getSystemService(DISPLAY_SERVICE)).getDisplays().length > 1 && retry++ < 3) again();
        }
        ui.postDelayed(this, 500);
    } };

    String saved = "";
    @Override public void changed() {
        if (title == null) return;
        String d = deck.save(); if (!d.equals(saved)) { saved = d; sp.edit().putString("deck", d).apply(); }
        Deck.Song s = deck.now();
        title.setText(s == null ? "請用手機點歌" : (s.pub ? "公播中　" : "正在播放　") + s.tv + "　" + s.tvs);
        playB.setText(deck.paused ? "播放" : "暫停"); vocalB.setText(deck.vocal == 0 ? "現在：原唱" : "現在：伴唱");
        StringBuilder b = new StringBuilder();
        for (int i = 1; i < deck.list.size(); i++) b.append(i).append("　").append(deck.list.get(i).tv).append("　").append(deck.list.get(i).tvs).append('\n');
        for (Deck.Song w : fetch.wait) b.append(w == fetch.cur ? "下載中 " + (fetch.mb() > 0 ? fetch.mb() + "MB" : "…") : "等待下載").append("　").append(w.tv).append("　").append(w.tvs).append('\n');
        queueT.setText(b.length() == 0 ? "沒有待播的歌" : b);
        paintQr();
    }
}
