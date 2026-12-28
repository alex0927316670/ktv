package tw.home.ktvplayer;

import android.content.Context;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** 只讀取：看原廠引擎裡寫的伺服器名稱，以及原廠軟體目前連到哪些伺服器（只記位址，不看內容）。 */
class Vendor extends Thread {
    static final String PKG = "com.player.boxplayer.karaok", SO = "libjlinkjni.so";
    static final LinkedHashSet<String> hosts = new LinkedHashSet<>();
    volatile MainActivity app;
    Vendor() { setDaemon(true); }

    static File lib(Context c) {
        List<String> d = new ArrayList<>();
        try { d.add(c.getPackageManager().getApplicationInfo(PKG, 0).nativeLibraryDir); } catch (Exception ignored) { }
        d.add("/system/lib"); d.add("/vendor/lib");
        for (String b : new String[]{"/system/app", "/system/priv-app"}) { String[] n = new File(b).list(); if (n != null) for (String x : n) d.add(b + "/" + x + "/lib/arm"); }
        for (String x : d) if (x != null) { File f = new File(x, SO); if (f.length() > 0 && f.canRead()) return f; }
        return null;
    }

    static byte[] bytes(File f) throws IOException { byte[] b = new byte[(int) f.length()]; try (DataInputStream i = new DataInputStream(new FileInputStream(f))) { i.readFully(b); } return b; }

    static List<String> about(Context c) {
        List<String> o = new ArrayList<>(); File f = lib(c);
        if (f == null) { o.add("找不到原廠引擎檔"); return o; }
        o.add("原廠引擎 " + f + "，" + f.length() / 1024 + "KB");
        try {
            Set<String> all = find(bytes(f)); o.add("引擎裡的伺服器：" + all);
            for (String h : all) if (h.contains("ktv") || h.contains("down") || h.contains("cloud")) hosts.add(h);
        } catch (Throwable e) { o.add("讀引擎失敗 " + e); }
        return o;
    }

    static Set<String> find(byte[] b) throws IOException {
        Set<String> s = new TreeSet<>();
        Matcher m = Pattern.compile("(?<![A-Za-z0-9._/-])(?:https?://)?((?:[a-z0-9-]+\\.)+(?:com|cn|net|tv)|\\d{1,3}(?:\\.\\d{1,3}){3})(?=[\\x00:/])").matcher(new String(b, "ISO-8859-1"));
        while (m.find()) if (!m.group(1).matches("0\\.0.*|127\\..*|.*(openssl|weixin|curl|w3|xiph)\\..*")) s.add(m.group(1));
        return s;
    }

    /** /proc/net/tcp 的位址是倒過來的十六進位。 */
    static String addr(String h) {
        String[] a = h.split(":"); String x = a[0]; x = x.substring(x.length() - 8);
        StringBuilder s = new StringBuilder(); for (int i = 6; i >= 0; i -= 2) s.append(Integer.parseInt(x.substring(i, i + 2), 16)).append(i > 0 ? "." : "");
        return s + ":" + Integer.parseInt(a[1], 16);
    }

    static Set<String> conns(String file, int uid) {
        Set<String> s = new HashSet<>();
        try (BufferedReader r = new BufferedReader(new FileReader(file))) {
            String l; r.readLine();
            while ((l = r.readLine()) != null) { String[] a = l.trim().split("\\s+"); if (a.length < 8 || Integer.parseInt(a[7]) != uid || !(a[3].equals("01") || a[3].equals("02"))) continue; String x = addr(a[2]); if (!x.matches("(127|0|192\\.168|10)\\..*")) s.add(x + (a[3].equals("02") ? "（連線中）" : "")); }
        } catch (Exception ignored) { }
        return s;
    }

    @Override public void run() {
        Set<String> seen = new HashSet<>(); int uid = -1;
        while (true) {
            MainActivity a = app; if (a == null) return;
            try {
                if (uid < 0) uid = a.getPackageManager().getApplicationInfo(PKG, 0).uid;
                for (String f : new String[]{"/proc/net/tcp", "/proc/net/tcp6"}) for (String x : conns(f, uid)) if (seen.add(x)) a.log("原廠軟體連線 " + x);
            } catch (Exception ignored) { }
            try { Thread.sleep(700); } catch (InterruptedException e) { return; }
        }
    }

    static byte[] report(Context c, String log) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(o)) {
            z.putNextEntry(new ZipEntry("log.txt")); z.write(log.getBytes("UTF-8")); z.closeEntry();
            File f = lib(c); if (f != null) { z.putNextEntry(new ZipEntry(SO)); z.write(bytes(f)); z.closeEntry(); }
        } catch (Throwable e) { return ("失敗 " + e).getBytes(); }
        return o.toByteArray();
    }
}
