package tw.home.ktvplayer;

import java.util.*;

/**
 * 讓原廠一直播一首沒有聲音的歌。原廠手上有「正式點的歌」在播時，後面再點的歌只會排隊、在背景下載，不會換歌、不會出聲。
 * 這裡只管流程，不碰 Android，方便在電腦上測試。每秒呼叫一次 tick。
 */
class Quiet {
    interface Host {
        void log(String s);
        void swap();            // 把借來的歌換成無聲影片，完成後呼叫 swapped
        void order();           // 請原廠點這首
        boolean ordering();     // 點歌指令還沒送出去
        void skip();            // 請原廠切歌
        void list();            // 讀原廠的已點，完成後呼叫 got
    }
    static final int OFF = 0, SWAP = 1, ASK = 2, ASKING = 3, SENT = 4, ON = 5, BAD = 6;
    static final long LEN = 6 * 3600000L, AGAIN = LEN - 20 * 60000, LOOK = 120000;
    final Host h; String no = ""; int st; long at, since, looked; int orders, skips, blind, miss; boolean asking, next;
    Quiet(Host h) { this.h = h; }

    boolean on() { return st == ON; }
    /** 還在準備：先不要請原廠下載，免得它直接播出來。 */
    boolean hold() { return st > OFF && st < ON; }
    void start(long now, long warm) { st = SWAP; at = now + warm; orders = skips = blind = miss = 0; asking = next = false; ready = null; h.swap(); }
    void stop() { st = OFF; asking = false; }
    void bad(String why) { st = BAD; h.log("無聲的歌沒有成功（" + why + "），改用原本的方式"); }

    String ready; // swap 的結果：歌號；空白＝失敗
    void swapped(String n) { ready = n; if (n.isEmpty()) { if (hold()) bad("歌曲檔換不了"); } else no = n; }

    void tick(long now, boolean idle) {
        switch (st) {
            case SWAP: if (now >= at && ready != null && !ready.isEmpty()) { st = ASK; at = now; } break;
            case ASK: if (now >= at) { st = ASKING; at = now; asking = true; h.list(); } break;
            case ASKING: if (now - at > 20000) got(null, now); break;
            case SENT: if (!h.ordering()) { st = ASK; at = now + 3000; } else if (now - at > 90000) bad("點歌送不出去"); break;
            case ON:
                if (asking) { if (now - looked > 20000) asking = false; break; }
                if (!next && now - since > AGAIN && idle) { next = true; h.log("無聲的歌快播完了，先接一首"); h.order(); }
                if (idle && now - looked > LOOK) { looked = now; asking = true; h.list(); }
        }
    }

    /** l＝原廠的已點，第一首是正在播的；null＝讀不到。 */
    void got(List<String> l, long now) {
        if (!asking) return; asking = false;
        boolean first = l != null && !l.isEmpty() && l.get(0).equals(no);
        if (st == ON) {
            if (l == null || first) { miss = 0; if (first && next && l.lastIndexOf(no) == 0 && now - since > LEN) { next = false; since = now; } return; }
            if (++miss < 2) { looked = now - LOOK + 5000; return; }
            h.log("原廠換成別的歌了，重新讓它播無聲的歌"); st = ASK; at = now; orders = skips = blind = miss = 0; return;
        }
        if (st != ASKING) return;
        if (first) { on(now, "原廠正在播無聲的歌，之後點的新歌只會在背景下載"); return; }
        if (l == null) {
            if (orders == 0) { order(now); return; }
            if (++blind < 3) { st = ASK; at = now + 3000; return; }
            on(now, "讀不到原廠的已點，當作已經在播無聲的歌"); return;
        }
        if (l.contains(no)) { if (skips++ >= 6) { bad("原廠一直停在別的歌"); return; } h.skip(); st = ASK; at = now + 4000; return; }
        if (orders >= 3) { bad("原廠沒有收到點歌"); return; }
        order(now);
    }
    private void order(long now) { orders++; h.order(); st = SENT; at = now; }
    private void on(long now, String s) { st = ON; since = looked = now; next = false; h.log(s); }
}
