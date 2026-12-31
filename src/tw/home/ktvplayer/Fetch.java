package tw.home.ktvplayer;

import java.io.*;
import java.util.*;

/** 沒下載的歌：在底下啟動原廠軟體，用雲端點歌請它去抓，抓好後取消原廠那筆，改由播放器播。原廠啟動後就留在底下待命。 */
class Fetch {
    interface Host { /** {下載好的大小或 -1, 暫存檔大小}；還沒查到＝null。在旁邊查，不能讓按鍵等硬碟。 */ long[] probe(String no); void log(String s); void ready(Deck.Song s); void fail(Deck.Song s, String why); long used(long add); void engine(); void order(Deck.Song s); void unorder(Deck.Song s, boolean playing); boolean pending(String no); boolean hold(); boolean quiet(); void noQuiet(); }
    final List<Deck.Song> wait = new ArrayList<>();
    final Host h;
    long warm = 12000, start = 100000, stall = 120000;     // 等原廠啟動、多久沒開始、多久沒進度就放棄
    Deck.Song cur; long upAt, sent, moved, size, last = -1, oldTemp, cutAt; boolean keep, quiet; int again; // quiet＝原廠正在播無聲的歌，新歌只會排隊，不用搶著取消； cutAt＝什麼時候取消原廠的已點；keep＝取消後下載會停，改回下載完才取消

    Fetch(Host h) { this.h = h; }

    /** 回傳 null＝已排入下載，否則是不能下載的原因。 */
    String add(Deck.Song s) {
        for (Deck.Song w : wait) if (w.no.equals(s.no)) return "這首已經在下載了";
        wait.add(s); return null;
    }

    boolean remove(String no) {
        for (Iterator<Deck.Song> i = wait.iterator(); i.hasNext(); ) { Deck.Song s = i.next(); if (!s.no.equals(no)) continue; i.remove(); if (s == cur) { cur = null; h.unorder(s, false); } return true; }
        return false;
    }

    int mb() { return cur == null ? 0 : (int) (size >> 20); }

    /** 每秒呼叫一次。 */
    void tick(long now) {
        if (cur == null) {
            if (wait.isEmpty()) return;
            if (upAt == 0) { upAt = now; h.engine(); return; }
            if (now - upAt < warm || h.hold()) return;
            long[] b = h.probe(wait.get(0).no); if (b == null) return; // 先知道以前有沒有留下暫存檔
            keep = false; again = 0; quiet = h.quiet();
            cur = wait.get(0); size = 0; last = -1; cutAt = 0; sent = moved = now; oldTemp = b[1];
            h.log("請原廠下載 " + cur.no + " " + cur.name);
            h.order(cur); return;
        }
        long[] f = h.probe(cur.no); boolean ok = f != null && f[0] >= 0; long z = f == null ? last < 0 ? oldTemp : last : ok ? f[0] : f[1];
        if (!ok && last < 0 && z == oldTemp) z = 0; // 以前留下的暫存檔不算
        if (z != last && z > 0) { if (last < 0) h.log("原廠開始下載 " + cur.no); last = z; size = z; moved = now;
            /* 原廠把「下載」和「已點」分開記：一開始下載就取消已點，下載照跑，下載完它就不會自己播 */
            if (!ok && cutAt == 0 && !keep && !quiet) { cutAt = now; h.unorder(cur, false); h.log("先取消原廠的已點 " + cur.no); }
            return;
        }
        if (!ok && cutAt > 0 && last > 0 && now - moved > 20000) { h.log("取消已點後下載停住，重新請原廠下載"); keep = true; cutAt = 0; moved = now; h.order(cur); return; }
        if (ok) {
            Deck.Song s = cur; cur = null; wait.remove(s); h.used(z);
            h.log("下載完成 " + s.no + "，" + (z >> 20) + "MB，" + (now - sent) / 1000 + " 秒");
            if (quiet) h.unorder(s, false); else if (cutAt == 0 || h.pending(s.no)) h.unorder(s, true); h.ready(s); return;
        }
        /* 原廠播無聲的歌時沒有去下載排隊的歌：改回原本的方式 */
        if (quiet && last < 0 && again < 2 && now - moved > 15000) { again++; moved = now; h.log("原廠 15 秒沒有開始下載 " + cur.no + "，再點一次（第 " + again + " 次）"); h.order(cur); return; } // 指令有時會在雲端掉了
        if (quiet && last < 0 && now - moved > 20000) { quiet = false; moved = now; h.noQuiet(); return; }
        if (now - moved > (last < 0 ? start : stall)) {
            Deck.Song s = cur; cur = null; wait.remove(s); h.unorder(s, false);
            h.fail(s, last < 0 ? "原廠軟體沒有開始下載" : "下載中斷");
        }
    }
}
