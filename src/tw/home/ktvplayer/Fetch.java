package tw.home.ktvplayer;

import java.io.*;
import java.net.*;
import java.util.*;

/** 沒下載的歌：請主機上的原廠軟體去抓（送出跟原廠手機 App 一樣的點歌指令），抓好後取消原廠那筆，改由播放器播。 */
class Fetch {
    interface Host { File done(String no); File temp(String no); void log(String s); void ready(Deck.Song s); void fail(Deck.Song s, String why); long used(long add); void engine(boolean run); boolean alive(); }
    static final long DAY = 500L << 20;
    final List<Deck.Song> wait = new ArrayList<>();
    final Host h; final String code; int port = 19967; String to = "127.0.0.1";
    long boot = 90000, warm = 9000, again = 20000, start = 70000, stall = 120000;     // 啟動、暖機、重送、沒開始、沒進度
    Deck.Song cur; long sent, moved, size, last = -1, oldTemp, bootAt, aliveAt; int tries;

    Fetch(Host h, String mac) { this.h = h; code = mac.length() == 12 ? mac.substring(4) : ""; }

    static String mac() {
        String a = "";
        try (BufferedReader r = new BufferedReader(new FileReader("/sys/class/net/eth0/address"))) { a = r.readLine().replace(":", "").trim(); } catch (Exception ignored) { }
        if (a.length() == 12) return a;
        try { byte[] b = NetworkInterface.getByName("eth0").getHardwareAddress(); StringBuilder t = new StringBuilder(); for (byte x : b) t.append(String.format("%02x", x)); return t.toString(); } catch (Exception e) { return ""; }
    }

    void tell(final String... cmd) {
        new Thread() { public void run() {
            try (DatagramSocket s = new DatagramSocket()) {
                for (String c : cmd) { byte[] b = c.getBytes("UTF-8"); s.send(new DatagramPacket(b, b.length, InetAddress.getByName(to), port)); Thread.sleep(250); }
            } catch (Exception e) { h.log("送指令給原廠失敗 " + e); }
        } }.start();
    }

    /** 回傳 null＝已排入下載，否則是不能下載的原因。 */
    String add(Deck.Song s) {
        if (code.isEmpty()) return "讀不到主機編號，沒辦法下載";
        if (h.used(0) >= DAY) return "今天已下載約 500MB，明天再抓這首";
        for (Deck.Song w : wait) if (w.no.equals(s.no)) return "這首已經在下載了";
        wait.add(s); return null;
    }

    boolean remove(String no) {
        for (Iterator<Deck.Song> i = wait.iterator(); i.hasNext(); ) { Deck.Song s = i.next(); if (!s.no.equals(no)) continue; i.remove(); if (s == cur) { cur = null; tell(code + ":jlink:down_del:" + no, code + ":jlink:delorder:" + no); } return true; }
        return false;
    }

    void order() { tell("00000000:jlink:auth:" + code, code + ":jlink:selectsong:" + cur.no); }

    int mb() { return (int) (size >> 20); }

    /** 每秒呼叫一次。 */
    void tick(long now) {
        if (cur == null) {
            if (wait.isEmpty()) { if (bootAt > 0) { bootAt = aliveAt = 0; h.engine(false); } return; }
            if (bootAt == 0) { bootAt = now; aliveAt = 0; h.engine(true); return; }
            if (aliveAt == 0) {
                if (now - bootAt > 2000 && h.alive()) { aliveAt = now; h.log("原廠引擎已啟動，" + (now - bootAt) / 1000 + " 秒"); }
                else if (now - bootAt > boot) { h.log("原廠引擎沒有啟動"); for (Deck.Song s : new ArrayList<>(wait)) { wait.remove(s); h.fail(s, "原廠軟體沒有啟動"); } }
                return;
            }
            if (now - aliveAt < warm) return;
            tries = 1;
            cur = wait.get(0); size = 0; last = -1; sent = moved = now; oldTemp = h.temp(cur.no).length();
            h.log("請原廠下載 " + cur.no + " " + cur.name);
            order();
            return;
        }
        File d = h.done(cur.no); boolean ok = d != null; long z = ok ? d.length() : h.temp(cur.no).length();
        if (!ok && last < 0 && z == oldTemp) z = 0; // 以前留下的暫存檔不算
        if (z != last && z > 0) { if (last < 0) h.log("原廠開始下載 " + cur.no); last = z; size = z; moved = now; return; }
        if (ok) {
            Deck.Song s = cur; cur = null; wait.remove(s); h.used(z);
            h.log("下載完成 " + s.no + "，" + (z >> 20) + "MB，" + (now - sent) / 1000 + " 秒");
            tell(code + ":jlink:delorder:" + s.no);
            if (wait.isEmpty()) { bootAt = aliveAt = 0; h.engine(false); } // 馬上結束原廠，免得它自己播
            h.ready(s); return;
        }
        if (last < 0 && tries < 3 && now - sent > again * tries) { tries++; h.log("再請原廠下載一次 " + cur.no); order(); }
        if (now - moved > (last < 0 ? start : stall)) {
            Deck.Song s = cur; cur = null; wait.remove(s);
            tell(code + ":jlink:down_del:" + s.no, code + ":jlink:delorder:" + s.no);
            h.fail(s, last < 0 ? "原廠軟體沒有開始下載" : "下載中斷");
        }
    }
}
