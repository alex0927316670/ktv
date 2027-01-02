package tw.home.ktvplayer;

import java.io.*;
import java.net.*;
import java.util.*;

/** 把「主機有哪些歌」送到網路上的共用清單，所有手機看同一份。自己一條最低優先的執行緒，送不出去就留著慢慢補送，不影響唱歌。
 *  設定（網址、密碼）是打包時才放進去的 share.txt；沒有就完全不動作。 */
class Share extends Thread {
    interface Host { void log(String s); }
    static final long SANE = 1798000000000L; // 主機剛開機、時間還沒校正時先不送
    final Host h; final File mark, todo; final String url, key;
    private final LinkedHashSet<String> adds = new LinkedHashSet<>();
    private String full; private int count; private long fullAt, lastAt; private boolean bad;
    long first = 30000, gap = 2000; // 開機先讓播放器忙完

    Share(Host h, File dir, String conf) {
        super("share"); this.h = h; mark = new File(dir, "share-sent.txt"); todo = new File(dir, "share-todo.txt");
        String[] a = conf == null ? new String[0] : conf.trim().split("\\s+");
        boolean ok = a.length == 2 && a[0].startsWith("http"); url = ok ? a[0].replaceAll("/+$", "") + "/box.json" : ""; key = ok ? a[1] : "";
        for (String n : read(todo).split(",")) if (good(n)) adds.add(n);
        setDaemon(true); setPriority(MIN_PRIORITY);
    }
    boolean on() { return !url.isEmpty(); }
    static boolean good(String n) { return n.matches("[A-Za-z0-9_]{4,24}") && !n.startsWith("my"); }

    /** 開機掃到的整份歌單；跟上次送的一樣就不再送。 */
    synchronized void all(Collection<String> nos) {
        if (!on()) return;
        List<String> l = new ArrayList<>(); for (String n : nos) if (good(n)) l.add(n);
        if (l.size() < 1000) return; // 硬碟沒讀完整，不要蓋掉好的
        Collections.sort(l); StringBuilder b = new StringBuilder(l.size() * 9); for (String n : l) b.append(b.length() > 0 ? "," : "").append(n);
        full = b.toString(); count = l.size(); fullAt = System.currentTimeMillis(); notifyAll();
    }
    /** 剛下載好一首。 */
    synchronized void add(String no) { if (on() && good(no) && adds.add(no)) notifyAll(); }

    @Override public void run() {
        if (!on()) return;
        try { Thread.sleep(first); } catch (InterruptedException e) { return; }
        long wait = 30000;
        while (true) {
            String f; List<String> a; int n; long fa;
            synchronized (this) {
                while (full == null && adds.isEmpty()) try { wait(); } catch (InterruptedException e) { return; }
                f = full; n = count; fa = fullAt; a = new ArrayList<>(adds);
            }
            write(todo, join(a));
            String e = null; boolean sent = false;
            try {
                long now = System.currentTimeMillis(); if (now < SANE) throw new IOException("主機時間還沒校正");
                if (lastAt == 0) lastAt = num(read(mark).split(" ")[0]);
                long at = Math.max(now, lastAt + 1);
                if (f != null) {
                    String sum = n + "-" + f.hashCode(); String[] m = read(mark).split(" ");
                    if (m.length > 1 && m[1].equals(sum)) { synchronized (this) { if (full == f) full = null; } continue; }
                    long lat = fa < SANE ? at : fa;
                    /* 整份是剛剛掃的，還沒送出去的新歌接在後面一起送 */
                    StringBuilder x = new StringBuilder(); for (String s : a) x.append(x.length() > 0 ? "," : "").append('"').append(s).append("\":").append(at);
                    send("PUT", "{\"k\":\"" + key + at + "\",\"at\":\"" + at + "\",\"lat\":\"" + lat + "\",\"list\":\"" + f + "\"" + (x.length() > 0 ? ",\"add\":{" + x + "}" : "") + "}");
                    write(mark, at + " " + sum);
                } else {
                    StringBuilder x = new StringBuilder(); for (String s : a) x.append(",\"add/").append(s).append("\":").append(at);
                    send("PATCH", "{\"k\":\"" + key + at + "\",\"at\":\"" + at + "\"" + x + "}");
                    /* 清單變了，下次開機整份要重送 */
                    write(mark, at + " +");
                }
                lastAt = at; sent = true;
            } catch (Throwable t) { e = String.valueOf(t.getMessage() == null ? t : t.getMessage()); }
            if (sent) {
                synchronized (this) { if (full == f) full = null; adds.removeAll(a); write(todo, join(adds)); }
                h.log("共用清單已更新：" + (f != null ? "整份 " + n + " 首" : "") + (a.isEmpty() ? "" : (f != null ? "，" : "") + "新歌 " + join(a))); wait = 30000; bad = false;
                try { Thread.sleep(gap); } catch (InterruptedException x) { return; }
            } else {
                if (!bad) h.log("共用清單送不出去，稍後補送：" + e.replace(key, "＊")); bad = true;
                try { Thread.sleep(wait); } catch (InterruptedException x) { return; }
                wait = Math.min(wait * 2, 600000);
            }
        }
    }

    void send(String method, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url + "?print=silent" + extra).openConnection();
        try {
            c.setConnectTimeout(8000); c.setReadTimeout(15000); c.setRequestMethod("POST"); c.setRequestProperty("X-HTTP-Method-Override", method);
            c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
            byte[] b = body.getBytes("UTF-8"); c.setFixedLengthStreamingMode(b.length); try (OutputStream o = c.getOutputStream()) { o.write(b); }
            int s = c.getResponseCode(); if (s / 100 != 2) throw new IOException("回應 " + s);
        } finally { c.disconnect(); }
    }
    String extra = "";

    static long num(String s) { try { return Long.parseLong(s); } catch (Exception e) { return 0; } }
    static String join(Collection<String> l) { StringBuilder b = new StringBuilder(); for (String s : l) b.append(b.length() > 0 ? "," : "").append(s); return b.toString(); }
    static String read(File f) { try (DataInputStream in = new DataInputStream(new FileInputStream(f))) { byte[] b = new byte[(int) f.length()]; in.readFully(b); return new String(b, "UTF-8").trim(); } catch (Exception e) { return ""; } }
    static void write(File f, String s) { try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes("UTF-8")); } catch (IOException ignored) { } }
}
