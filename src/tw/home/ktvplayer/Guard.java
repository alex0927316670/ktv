package tw.home.ktvplayer;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.os.Process;
import android.provider.Settings;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** 守門程式：獨立的小程序。播放器不見就叫它回來、清掉背景用不到的程式、記錄記憶體和被關掉的原因。不碰原廠軟體。 */
public class Guard extends Service {
    static final String VENDOR = "com.player.boxplayer.karaok";
    static final long LOOK = 10000, CLEAN = 300000, WAKE = 60000;
    final Handler ui = new Handler(Looper.getMainLooper());
    final ArrayDeque<String> last = new ArrayDeque<>(); // 最近一分鐘的記憶體
    ActivityManager am; boolean bound; long cleaned, downAt; int beat;

    @Override public IBinder onBind(Intent i) { return new Binder(); }
    @Override public void onCreate() {
        super.onCreate(); am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        startForeground(2, new Notification.Builder(this).setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("KTV 播放器守門").build());
        log("守門程式啟動"); cleaned = SystemClock.elapsedRealtime();
        /* 連守門程式也被關掉時，由系統鬧鐘叫回來 */
        PendingIntent p = PendingIntent.getService(this, 0, new Intent(this, Guard.class), PendingIntent.FLAG_UPDATE_CURRENT);
        ((AlarmManager) getSystemService(ALARM_SERVICE)).setRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + WAKE, WAKE, p);
        ui.post(look); ui.post(fine);
    }
    @Override public int onStartCommand(Intent i, int f, int id) { hold(); return START_STICKY; }
    @Override public void onDestroy() { ui.removeCallbacksAndMessages(null); if (bound) try { unbindService(link); } catch (Exception ignored) { } super.onDestroy(); }

    void hold() { if (!bound) bound = bindService(new Intent(this, PlayerService.class), link, BIND_AUTO_CREATE | BIND_IMPORTANT); }
    final ServiceConnection link = new ServiceConnection() {
        public void onServiceConnected(ComponentName n, IBinder b) { if (downAt > 0) { log("播放器回來了，" + (SystemClock.elapsedRealtime() - downAt) + "ms"); downAt = 0; } }
        public void onServiceDisconnected(ComponentName n) {
            downAt = SystemClock.elapsedRealtime(); Context c = Guard.this;
            startService(new Intent(c, PlayerService.class).putExtra("back", true)); // 先叫回來，再查原因
            new Thread() { public void run() { why(); } }.start();
        }
    };

    ActivityManager.MemoryInfo mem() { ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo(); am.getMemoryInfo(m); return m; }
    static long mb(long b) { return b >> 20; }
    int pss(int pid) { try { return pid <= 0 ? 0 : am.getProcessMemoryInfo(new int[]{pid})[0].getTotalPss() >> 10; } catch (Exception e) { return 0; } }
    int mine() { List<ActivityManager.RunningAppProcessInfo> l = am.getRunningAppProcesses(); if (l != null) for (ActivityManager.RunningAppProcessInfo p : l) if (p.processName.equals(getPackageName())) return p.pid; return 0; }
    /** 原廠的程序：Android 7 只能從它的服務看到。 */
    int vendor() { int all = 0; Set<Integer> s = new HashSet<>(); try { for (ActivityManager.RunningServiceInfo r : am.getRunningServices(200)) if (r.pid > 0 && r.service.getPackageName().equals(VENDOR) && s.add(r.pid)) all += pss(r.pid); } catch (Exception ignored) { } return all; }

    /** 每 2 秒記一筆，只留最近 30 秒，被關掉時才寫進紀錄：看是記憶體、影片用的記憶體（CMA），還是優先順序掉下去。 */
    final ArrayDeque<String> close = new ArrayDeque<>(); int pid;
    static String word(String all, String k) { for (String l : all.split("\n")) if (l.startsWith(k + ":")) return String.valueOf(Deck.num(l.replaceAll("[^0-9]", ""), 0) >> 10); return "?"; }
    static String proc(String p) { try (BufferedReader r = new BufferedReader(new FileReader(p))) { StringBuilder b = new StringBuilder(); for (String l; (l = r.readLine()) != null; ) b.append(l).append('\n'); return b.toString().trim(); } catch (IOException e) { return ""; } }
    final Runnable fine = new Runnable() { public void run() {
        if (downAt == 0) {
            if (pid == 0 || !new File("/proc/" + pid).exists()) pid = mine();
            String m = proc("/proc/meminfo"), t = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + " 可用 " + word(m, "MemAvailable") + " 空 " + word(m, "MemFree") + " 影片用剩 " + word(m, "CmaFree") + " 交換剩 " + word(m, "SwapFree") + " 優先 " + proc("/proc/" + pid + "/oom_score_adj");
            synchronized (close) { close.add(t); while (close.size() > 15) close.poll(); }
        }
        ui.postDelayed(this, 2000);
    } };
    final Runnable look = new Runnable() { public void run() {
        hold(); ActivityManager.MemoryInfo m = mem(); long now = SystemClock.elapsedRealtime();
        String t = "剩 " + mb(m.availMem) + "／" + mb(m.totalMem) + "MB" + (m.lowMemory ? "（不足）" : "");
        if (beat++ % 6 == 0) { int v = vendor(); t += "，播放器 " + pss(mine()) + "MB，原廠 " + (v > 0 ? v + "MB" : "讀不到") + "，系統門檻 " + mb(m.threshold) + "MB"; log("記憶體 " + t); }
        synchronized (last) { last.add(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + " " + t); while (last.size() > 6) last.poll(); }
        boolean low = m.lowMemory || m.availMem < m.threshold * 3 / 2;
        if (now - cleaned > (low ? 60000 : CLEAN)) { cleaned = now; new Thread() { public void run() { clean(); } }.start(); }
        ui.postDelayed(this, LOOK);
    } };

    /** 只關沒在前面、也沒有重要工作的程式（系統自己會擋）；原廠、桌面、輸入法、系統核心一律跳過。 */
    static boolean keep(String p) {
        if (p.equals("android") || p.startsWith("tw.home.") || p.startsWith("com.player.") || p.matches("(?i).*(justlink|jlink|jiashilian|hilauncher|karaok|ktv|allwinner|softwinner|rockchip|amlogic|hisilicon|mediatek|qualcomm).*")) return true;
        if (!p.startsWith("com.android.")) return false;
        return !p.matches("com\\.android\\.(browser|gallery3d|gallery|music|musicfx|email|calendar|deskclock|calculator2|calculator|soundrecorder|camera2|camera|quicksearchbox|contacts|dialer|mms|exchange|printspooler|wallpaper\\..*|dreams\\..*|chrome|vending)");
    }
    void clean() {
        try {
            PackageManager pm = getPackageManager(); Set<String> no = new HashSet<>(); long a = mem().availMem; int n = 0;
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)) no.add(r.activityInfo.packageName);
            String im = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD); if (im != null) no.add(im.split("/")[0]);
            for (ApplicationInfo i : pm.getInstalledApplications(0)) {
                if (i.uid < Process.FIRST_APPLICATION_UID || (i.flags & ApplicationInfo.FLAG_PERSISTENT) != 0 || no.contains(i.packageName) || keep(i.packageName)) continue;
                am.killBackgroundProcesses(i.packageName); n++;
            }
            Thread.sleep(1500); long d = mb(mem().availMem - a); if (Math.abs(d) >= 5) log("清背景程式（檢查 " + n + " 個），可用記憶體 " + mb(a) + "→" + (mb(a) + d) + "MB");
        } catch (Exception e) { log("清背景程式 " + e); }
    }

    /** 播放器為什麼不見：自己出錯會留下紀錄；什麼都沒留就是被系統或別的程式關掉。 */
    void why() {
        File f = new File(getFilesDir(), "crash.txt"); String c = Live.get(f); f.delete(); ActivityManager.MemoryInfo m = mem();
        StringBuilder b = new StringBuilder("播放器被關掉了。");
        if (!c.isEmpty()) b.append("原因：播放器自己出錯\n").append(c);
        else {
            String n = nativeCrash();
            if (!n.isEmpty()) b.append("原因：播放元件出錯\n").append(n);
            else b.append("播放器沒有出錯紀錄，是被系統或別的程式關掉").append(m.lowMemory || m.availMem < m.threshold * 2 ? "，當時記憶體不足" : "");
        }
        synchronized (last) { for (String s : last) b.append("\n    ").append(s); }
        synchronized (close) { for (String s : close) b.append("\n    ").append(s); }
        b.append("\n    系統關程式的門檻 ").append(proc("/sys/module/lowmemorykiller/parameters/minfree")).append("｜").append(proc("/sys/module/lowmemorykiller/parameters/adj"));
        b.append("\n    關掉後剩 ").append(mb(m.availMem)).append("MB，系統門檻 ").append(mb(m.threshold)).append("MB");
        log(b.toString());
    }
    /** 只讀得到自己程式的系統紀錄。 */
    String nativeCrash() {
        StringBuilder b = new StringBuilder(); java.lang.Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-v", "time", "-t", "300", "libc:F", "DEBUG:F", "AndroidRuntime:E", "*:S"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8")); long now = System.currentTimeMillis(); SimpleDateFormat d = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US); String y = new SimpleDateFormat("yyyy-", Locale.US).format(new Date());
            for (String l; (l = r.readLine()) != null; ) { if (l.length() < 18 || l.startsWith("-")) continue; try { if (now - d.parse(y + l.substring(0, 14)).getTime() > 15000) continue; } catch (Exception e) { continue; } if (b.length() < 1500) b.append(l).append('\n'); }
        } catch (Exception ignored) { } finally { if (p != null) p.destroy(); }
        return b.toString().trim();
    }

    synchronized void log(String s) {
        String l = new SimpleDateFormat("MM/dd HH:mm:ss", Locale.US).format(new Date()) + "  " + s;
        File f = new File(getFilesDir(), "guard.txt"); if (f.length() > 200000) f.renameTo(new File(getFilesDir(), "guard-old.txt"));
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f, true), "UTF-8")) { w.write(l + "\n"); } catch (IOException ignored) { }
        android.util.Log.i("ktvguard", l);
    }
}
