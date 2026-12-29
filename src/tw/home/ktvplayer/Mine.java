package tw.home.ktvplayer;

import android.media.*;
import java.io.*;
import java.net.URLDecoder;
import java.util.*;

/** 自己加的歌：影片存進主機硬碟自己的資料夾，不動原廠的檔案。songs.txt 每行一首，用 Tab 分隔。 */
class Mine {
    static class Row { String no = "", name = "", singer = "", lang = "1", py = "", a = "", b = "", warn = ""; boolean lr; long t; } // a 原唱檔、b 伴唱檔、lr 左右聲道分開
    interface Host { void log(String s); void mineChanged(); }
    static final String EXT = "mp4|m4v|mkv|webm|mov|ts|mpg|mpeg|avi";
    static final long SPARE = new File("/data/local/tmp/ktvmeter").exists() ? 0 : 2L << 30; // 至少留 2GB 給原廠下載
    final Host h; File dir; final List<Row> rows = new ArrayList<>(); long ver = 1;
    Mine(Host h) { this.h = h; }
    static boolean is(String no) { return no.startsWith("my"); }

    /** 依序試：歌曲硬碟上的獨立資料夾（移除播放器也不會不見）→ 系統給播放器的資料夾，挑空間最大的。 */
    synchronized boolean open(File[] own) {
        List<File> l = new ArrayList<>(Arrays.asList(new File("/mnt/link2src/ktv_mine"), new File("/mnt/justlinkMedia/ktv_mine"), new File("/storage/48504CCB504CC184/ktv_mine")));
        List<File> o = new ArrayList<>(); for (File f : own) if (f != null) o.add(new File(f, "ktv_mine"));
        Collections.sort(o, new Comparator<File>() { public int compare(File a, File b) { return Long.compare(b.getParentFile().getTotalSpace(), a.getParentFile().getTotalSpace()); } }); l.addAll(o);
        for (File f : l) if (new File(f, "songs.txt").length() > 0 && can(f)) { use(f); return true; } // 以前用過的優先
        for (File f : l) if (f.getParentFile().exists() && can(f)) { use(f); return true; }
        h.log("自己加的歌：找不到可以寫入的資料夾"); return false;
    }
    static boolean can(File f) { f.mkdirs(); File t = new File(f, ".test"); try (FileOutputStream o = new FileOutputStream(t)) { o.write(1); o.flush(); } catch (IOException e) { return false; } boolean ok = t.length() == 1; t.delete(); return ok; }
    void use(File f) {
        dir = f; rows.clear();
        File s = new File(f, "songs.txt"); if (s.length() == 0) s = new File(f, "songs.bak");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(s), "UTF-8"))) {
            for (String l; (l = r.readLine()) != null; ) { String[] a = l.split("\t", -1); if (a.length < 10 || !is(a[0])) continue; Row w = new Row(); w.no = a[0]; w.name = a[1]; w.singer = a[2]; w.lang = a[3]; w.py = a[4]; w.a = a[5]; w.b = a[6]; w.lr = a[7].equals("1"); w.t = Long.parseLong(a[8]); w.warn = a[9]; rows.add(w); }
        } catch (FileNotFoundException ignored) { } catch (Exception e) { h.log("讀取自己加的歌 " + e); }
        File[] old = f.listFiles(); if (old != null) for (File x : old) if (x.getName().endsWith(".part") && x.lastModified() < System.currentTimeMillis() - 3600000) x.delete();
        ver = System.currentTimeMillis(); h.log("自己加的歌 " + rows.size() + " 首，" + f + "，剩 " + (f.getUsableSpace() >> 30) + "GB");
    }
    static String c(String s) { return s == null ? "" : s.replaceAll("[\\t\\r\\n]+", " ").trim(); }
    synchronized void save() throws IOException {
        StringBuilder b = new StringBuilder();
        for (Row w : rows) b.append(w.no).append('\t').append(c(w.name)).append('\t').append(c(w.singer)).append('\t').append(c(w.lang)).append('\t').append(c(w.py)).append('\t').append(w.a).append('\t').append(w.b).append('\t').append(w.lr ? 1 : 0).append('\t').append(w.t).append('\t').append(c(w.warn)).append('\n');
        File n = new File(dir, "songs.new"), s = new File(dir, "songs.txt"), k = new File(dir, "songs.bak");
        try (FileOutputStream o = new FileOutputStream(n)) { o.write(b.toString().getBytes("UTF-8")); o.getFD().sync(); }
        k.delete(); s.renameTo(k); if (!n.renameTo(s)) throw new IOException("存不了清單");
        ver = Math.max(ver + 1, System.currentTimeMillis()); h.mineChanged();
    }
    synchronized Row row(String no) { for (Row w : rows) if (w.no.equals(no)) return w; return null; }
    /** {原唱檔, 伴唱檔或 null}；只有伴唱檔時就用它。 */
    synchronized String[] files(String no) {
        Row w = row(no); if (w == null || dir == null) return null;
        File a = w.a.isEmpty() ? null : new File(dir, w.a), b = w.b.isEmpty() ? null : new File(dir, w.b);
        if (a != null && a.length() == 0) a = null; if (b != null && b.length() == 0) b = null;
        return a == null && b == null ? null : a == null ? new String[]{b.getPath(), null} : new String[]{a.getPath(), b == null ? null : b.getPath()};
    }
    synchronized String json() {
        StringBuilder s = new StringBuilder("{\"status\":200,\"ver\":" + ver + ",\"ok\":" + (dir != null) + ",\"free\":" + (dir == null ? 0 : Math.max(0, dir.getUsableSpace() - SPARE)) + ",\"songs\":[");
        for (int i = 0; i < rows.size(); i++) { Row w = rows.get(i); long z = (w.a.isEmpty() ? 0 : new File(dir, w.a).length()) + (w.b.isEmpty() ? 0 : new File(dir, w.b).length());
            s.append(i > 0 ? "," : "").append("{\"no\":").append(J.q(w.no)).append(",\"name\":").append(J.q(w.name)).append(",\"singer\":").append(J.q(w.singer)).append(",\"lang\":").append(J.q(w.lang)).append(",\"py\":").append(J.q(w.py)).append(",\"a\":").append(!w.a.isEmpty()).append(",\"b\":").append(!w.b.isEmpty()).append(",\"lr\":").append(w.lr).append(",\"size\":").append(z).append(",\"t\":").append(w.t).append(",\"warn\":").append(J.q(w.warn)).append('}'); }
        return s + "]}";
    }
    synchronized String set(Map<String, String> p) {
        Row w = row(J.s(p, "no")); if (w == null) return Deck.bad("找不到這首");
        if (c(J.s(p, "name")).isEmpty()) return Deck.bad("歌名不能空白");
        w.name = c(J.s(p, "name")); w.singer = c(J.s(p, "singer")); w.lang = J.s(p, "lang").matches("[1-6]") ? J.s(p, "lang") : "1"; w.py = c(J.s(p, "py")); w.lr = J.s(p, "lr").equals("1");
        try { save(); return Deck.ok(""); } catch (IOException e) { return Deck.bad("存檔失敗：" + e.getMessage()); }
    }
    synchronized String del(String no) {
        Row w = row(no); if (w == null) return Deck.bad("找不到這首");
        rows.remove(w); try { save(); } catch (IOException e) { rows.add(w); return Deck.bad("存檔失敗：" + e.getMessage()); }
        for (String f : new String[]{w.a, w.b}) if (!f.isEmpty()) new File(dir, f).delete();
        h.log("刪除自己加的歌 " + w.name); return Deck.ok("");
    }

    static Map<String, String> query(String q) { Map<String, String> m = new HashMap<>(); try { for (String x : q.replaceFirst("^\\?", "").split("&")) { int i = x.indexOf('='); if (i > 0) m.put(x.substring(0, i), URLDecoder.decode(x.substring(i + 1), "UTF-8")); } } catch (Exception ignored) { } return m; }

    /** 收影片：先寫成 .part，收齊才改名、加進清單；中途斷線不會留下壞歌。 */
    String receive(InputStream in, long len, Map<String, String> p) {
        try { return take(in, len, p); } catch (RuntimeException e) { h.log("收影片出錯：" + e); return Deck.bad("主機收檔案時出錯：" + e.getMessage()); }
    }
    private String take(InputStream in, long len, Map<String, String> p) {
        if (dir == null) return Deck.bad("主機找不到可以存歌的地方");
        String name = c(J.s(p, "name")), singer = c(J.s(p, "singer")), ext = J.s(p, "ext").toLowerCase(Locale.US); boolean b = J.s(p, "kind").equals("b");
        if (name.isEmpty()) return Deck.bad("沒有歌名"); if (!ext.matches(EXT)) return Deck.bad("不支援這種檔案"); if (len < 10000) return Deck.bad("檔案是空的");
        if (dir.getUsableSpace() - len < SPARE) return Deck.bad("硬碟空間不夠");
        File t; try { t = File.createTempFile("up-", ".part", dir); } catch (IOException e) { return Deck.bad("主機寫不進硬碟"); }
        long got = 0;
        try (FileOutputStream o = new FileOutputStream(t)) { byte[] k = new byte[1 << 17]; int r; while (got < len && (r = in.read(k, 0, (int) Math.min(k.length, len - got))) > 0) { o.write(k, 0, r); got += r; } o.getFD().sync(); }
        catch (IOException e) { t.delete(); h.log("收影片中斷 " + name + "：" + e); return Deck.bad("傳到一半中斷了"); }
        if (got != len) { t.delete(); return Deck.bad("傳到一半中斷了"); }
        String warn = check(t);
        synchronized (this) {
            Row w = null; for (Row x : rows) if (x.name.equalsIgnoreCase(name) && x.singer.equalsIgnoreCase(singer) && (b ? x.b : x.a).isEmpty()) w = x;
            boolean fresh = w == null; if (fresh) { w = new Row(); long id = System.currentTimeMillis(); while (row("my" + Long.toString(id, 36)) != null) id++; w.no = "my" + Long.toString(id, 36); w.name = name; w.singer = singer; w.t = System.currentTimeMillis(); if (J.s(p, "lang").matches("[1-6]")) w.lang = J.s(p, "lang"); w.py = c(J.s(p, "py")); }
            String f = w.no + (b ? "-b." : ".") + ext;
            if (!t.renameTo(new File(dir, f))) { t.delete(); return Deck.bad("主機存檔失敗"); }
            if (b) w.b = f; else w.a = f; if (!warn.isEmpty()) w.warn = warn; if (fresh) rows.add(w);
            try { save(); } catch (IOException e) { return Deck.bad("存檔失敗：" + e.getMessage()); }
            h.log("加入 " + name + " " + singer + (b ? "（伴唱）" : "") + "，" + (len >> 20) + "MB" + (warn.isEmpty() ? "" : "，" + warn));
            return Deck.ok(",\"no\":" + J.q(w.no) + ",\"warn\":" + J.q(warn));
        }
    }
    /** 先看主機解不解得開，免得唱的時候才發現。 */
    static String check(File f) {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getPath()); boolean v = false, s = false; StringBuilder bad = new StringBuilder(); MediaCodecList l = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            for (int i = 0; i < x.getTrackCount(); i++) { MediaFormat m = x.getTrackFormat(i); String t = m.getString(MediaFormat.KEY_MIME); v |= t.startsWith("video/"); s |= t.startsWith("audio/"); if (!t.startsWith("video/") && !t.startsWith("audio/")) continue; boolean can = false; for (MediaCodecInfo c : l.getCodecInfos()) if (!c.isEncoder()) for (String y : c.getSupportedTypes()) can |= y.equalsIgnoreCase(t); if (!can) bad.append(bad.length() > 0 ? "、" : "").append(t.replaceAll(".*/", "")); }
            return bad.length() > 0 ? "主機可能播不了這種格式（" + bad + "），建議轉成 H.264 的 mp4" : !v && !s ? "讀不出影片內容" : !s ? "這個影片沒有聲音" : "";
        } catch (Throwable e) { return "讀不出影片內容，可能播不了"; } finally { x.release(); }
    }
}
