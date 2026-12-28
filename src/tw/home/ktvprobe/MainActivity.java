package tw.home.ktvprobe;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.zip.*;

public class MainActivity extends Activity {
    final StringBuilder rep = new StringBuilder();
    final List<File> ok = new ArrayList<>();
    final Handler ui = new Handler(Looper.getMainLooper());
    TextView log, head;
    Web web;
    MediaPlayer mp;
    Dialog tv;
    SurfaceView here;
    Button scanB, playB, tvB;
    int idx = -1;

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(14));
        root.setBackgroundColor(0xff160d20);
        head = tx("KTV 檢測　手機請開 http://" + ip() + ":" + Web.PORT, 20, 0xffffd166);
        root.addView(head);
        LinearLayout r = new LinearLayout(this);
        scanB = bt("1 開始檢測", new View.OnClickListener() { public void onClick(View v) { scan(); } });
        playB = bt("2 在這裡試播", new View.OnClickListener() { public void onClick(View v) { play(false); } });
        tvB = bt("3 試播到電視", new View.OnClickListener() { public void onClick(View v) { play(true); } });
        r.addView(scanB); r.addView(playB); r.addView(tvB);
        r.addView(bt("快轉 30 秒", new View.OnClickListener() { public void onClick(View v) { seek(); } }));
        r.addView(bt("換聲道", new View.OnClickListener() { public void onClick(View v) { channel(); } }));
        r.addView(bt("停止", new View.OnClickListener() { public void onClick(View v) { stop(); } }));
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.addView(r); root.addView(hs);
        playB.setEnabled(false); tvB.setEnabled(false);
        here = new SurfaceView(this);
        root.addView(here, new LinearLayout.LayoutParams(dp(400), dp(225)));
        ScrollView sv = new ScrollView(this);
        log = tx("只會讀取檔案，不會改動原廠軟體或歌曲。按「1 開始檢測」。", 15, 0xffeeeeee);
        sv.addView(log);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        web = new Web(); web.start();
    }

    @Override protected void onDestroy() { stop(); web.close(); super.onDestroy(); }

    TextView tx(String s, int z, int c) { TextView t = new TextView(this); t.setText(s); t.setTextSize(z); t.setTextColor(c); return t; }
    Button bt(String s, View.OnClickListener l) { Button b = new Button(this); b.setText(s); b.setTextSize(17); b.setOnClickListener(l); return b; }

    static String ip() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InetAddress a : Collections.list(n.getInetAddresses())) if (!a.isLoopbackAddress() && a instanceof Inet4Address) return a.getHostAddress();
        } catch (Exception ignored) { }
        return "(沒有網路)";
    }

    void add(final String s) {
        synchronized (rep) { rep.append(s).append('\n'); }
        try { web.report = rep.toString().getBytes("UTF-8"); } catch (Exception ignored) { }
        ui.post(new Runnable() { public void run() { log.append("\n" + s); } });
    }

    void scan() {
        scanB.setEnabled(false);
        new Thread() { @Override public void run() {
            try { doScan(); } catch (Throwable t) { add("檢測中斷：" + t); }
            pack();
            ui.post(new Runnable() { public void run() {
                playB.setEnabled(!ok.isEmpty()); tvB.setEnabled(!ok.isEmpty()); scanB.setEnabled(true);
                add(ok.isEmpty() ? "== 完成。沒有找到可以播的歌曲檔。" : "== 完成。請按 2 和 3 試播。");
                pack();
            } });
        } }.start();
    }

    void doScan() throws Exception {
        add("== 主機");
        add(Build.MANUFACTURER + " / " + Build.MODEL + " / " + Build.HARDWARE + " / Android " + Build.VERSION.RELEASE + " / " + Arrays.toString(Build.SUPPORTED_ABIS));
        add("核心 " + Runtime.getRuntime().availableProcessors() + "，記憶體 " + Scan.read("/proc/meminfo", 60).split("\n")[0]);
        for (Display d : ((DisplayManager) getSystemService(DISPLAY_SERVICE)).getDisplays()) { Point p = new Point(); d.getRealSize(p); add("螢幕 " + d.getDisplayId() + " " + d.getName() + " " + p.x + "x" + p.y + " flags=" + d.getFlags()); }
        add("== 聲音");
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_ALL)) add((d.isSink() ? "輸出 " : "輸入 ") + d.getType() + " " + d.getProductName() + " 聲道" + Arrays.toString(d.getChannelCounts()));
        add(Scan.read("/proc/asound/cards", 2000));
        add(Scan.read("/proc/asound/pcm", 2000));
        add("== 儲存裝置");
        for (String l : Scan.read("/proc/mounts", 20000).split("\n")) if (l.matches(".*(/mnt|/storage|/sdcard|fuse|vfat|ntfs|exfat|nfs|cifs).*")) add(l);
        add("== 資料夾（約需 1～3 分鐘）");
        Scan s = new Scan();
        s.run(180);
        add(s.out.toString());
        add("== 抽查檔案");
        ok.clear();
        int shots = 0;
        for (File f : s.samples(26)) {
            String h = Scan.hex(f, 200), k = Scan.kind(h);
            add(f.getAbsolutePath() + "  " + (f.length() >> 20) + "MB  " + k + "\n   檔頭 " + h.substring(0, Math.min(48, h.length())));
            boolean video = false;
            MediaExtractor x = new MediaExtractor();
            try {
                x.setDataSource(f.getAbsolutePath());
                for (int i = 0; i < x.getTrackCount(); i++) { MediaFormat m = x.getTrackFormat(i); add("   音軌/影像 " + i + " " + m); if (String.valueOf(m.getString(MediaFormat.KEY_MIME)).startsWith("video")) video = true; }
            } catch (Throwable e) { add("   解析失敗 " + e); } finally { x.release(); }
            MediaPlayer p = new MediaPlayer();
            try {
                p.setDataSource(f.getAbsolutePath()); p.prepare();
                add("   播放器可開啟，長度 " + p.getDuration() / 1000 + " 秒，畫面 " + p.getVideoWidth() + "x" + p.getVideoHeight());
                for (MediaPlayer.TrackInfo t : p.getTrackInfo()) add("   播放器軌道 type=" + t.getTrackType() + " " + t.getLanguage());
                if (p.getVideoWidth() > 0) { video = true; ok.add(f); }
            } catch (Throwable e) { add("   播放器打不開 " + e); } finally { p.release(); }
            if (video && shots < 10) {
                MediaMetadataRetriever g = new MediaMetadataRetriever();
                try {
                    g.setDataSource(f.getAbsolutePath());
                    Bitmap bm = g.getFrameAtTime(60000000L);
                    if (bm != null) { ByteArrayOutputStream o = new ByteArrayOutputStream(); Bitmap.createScaledBitmap(bm, 640, 360, true).compress(Bitmap.CompressFormat.JPEG, 80, o); web.pics.put("s" + (++shots) + ".jpg", o.toByteArray()); add("   截圖 s" + shots + ".jpg 成功"); }
                    else add("   截圖失敗（沒有畫面）");
                } catch (Throwable e) { add("   截圖失敗 " + e); } finally { try { g.release(); } catch (Throwable ignored) { } }
            }
        }
        add("== 網路小幫手 " + (web.err.isEmpty() ? "正常 http://" + ip() + ":" + Web.PORT : "失敗 " + web.err));
    }

    void pack() {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            ZipOutputStream z = new ZipOutputStream(o);
            z.putNextEntry(new ZipEntry("report.txt")); z.write(rep.toString().getBytes("UTF-8")); z.closeEntry();
            synchronized (web.pics) { for (Map.Entry<String, byte[]> e : web.pics.entrySet()) { z.putNextEntry(new ZipEntry(e.getKey())); z.write(e.getValue()); z.closeEntry(); } }
            z.close(); web.zip = o.toByteArray();
        } catch (Exception e) { add("打包失敗 " + e); }
    }

    void stop() {
        if (mp != null) { try { mp.stop(); } catch (Exception ignored) { } mp.release(); mp = null; }
        if (tv != null) { try { tv.dismiss(); } catch (Exception ignored) { } tv = null; }
    }

    void play(boolean onTv) {
        stop();
        if (ok.isEmpty()) return;
        idx = (idx + 1) % ok.size();
        final File f = ok.get(idx);
        if (!onTv) { start(f, here.getHolder(), "這裡"); return; }
        Display[] ds = ((DisplayManager) getSystemService(DISPLAY_SERVICE)).getDisplays();
        if (ds.length < 2) { add("試播到電視：只有一個螢幕，沒辦法獨立輸出"); pack(); return; }
        final Presentation p = new Presentation(this, ds[ds.length - 1]);
        SurfaceView v = new SurfaceView(p.getContext());
        p.setContentView(v);
        v.getHolder().addCallback(new SurfaceHolder.Callback() {
            public void surfaceCreated(SurfaceHolder h) { start(f, h, "電視"); }
            public void surfaceChanged(SurfaceHolder h, int a, int b, int c) { }
            public void surfaceDestroyed(SurfaceHolder h) { }
        });
        try { p.show(); tv = p; } catch (Exception e) { add("試播到電視失敗 " + e); pack(); }
    }

    void start(final File f, SurfaceHolder h, final String where) {
        try {
            mp = new MediaPlayer();
            mp.setDataSource(f.getAbsolutePath());
            mp.setDisplay(h);
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() { public boolean onError(MediaPlayer m, int a, int b) { add("試播錯誤 " + a + "," + b); pack(); return true; } });
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { public void onPrepared(MediaPlayer m) { m.start(); add("試播（" + where + "）" + f.getName() + " 開始，長度 " + m.getDuration() / 1000 + " 秒"); pack(); } });
            mp.prepareAsync();
        } catch (Exception e) { add("試播失敗 " + e); pack(); }
    }

    void seek() {
        if (mp == null) return;
        try {
            final int a = mp.getCurrentPosition(); mp.seekTo(Math.min(mp.getDuration() - 5000, a + 30000));
            ui.postDelayed(new Runnable() { public void run() { try { if (mp != null) { add("快轉：" + a / 1000 + " 秒 → " + mp.getCurrentPosition() / 1000 + " 秒"); pack(); } } catch (Exception ignored) { } } }, 1500);
        } catch (Exception e) { add("快轉失敗 " + e); }
    }

    int ch;
    /** 有兩條音軌就換音軌；只有一條就輪流試只開左、只開右聲道。 */
    void channel() {
        if (mp == null) return;
        ch++;
        try {
            List<Integer> a = new ArrayList<>();
            MediaPlayer.TrackInfo[] t = mp.getTrackInfo();
            for (int i = 0; i < t.length; i++) if (t[i].getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) a.add(i);
            if (a.size() > 1) { int k = a.get(ch % a.size()); mp.selectTrack(k); add("換到音軌 " + k + "（共 " + a.size() + " 條）"); }
            else { int m = ch % 3; mp.setVolume(m == 2 ? 0 : 1, m == 1 ? 0 : 1); add("單音軌，現在：" + (m == 0 ? "左右都開" : m == 1 ? "只開左聲道" : "只開右聲道")); }
        } catch (Exception e) { add("換聲道失敗 " + e); }
        pack();
    }
}
