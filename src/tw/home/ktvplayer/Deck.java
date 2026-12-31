package tw.home.ktvplayer;

import java.util.*;

/** 點歌清單與指令。不碰 Android，方便在電腦上測試。所有方法都在同一條執行緒呼叫。 */
class Deck {
    static class Song {
        String no = "", name = "", singer = "", tv = "", tvs = "", raw = "", lib = ""; long id; boolean pub; // pub＝公播 // tv＝電視上顯示的繁體歌名、歌手
        String json(boolean local) { return "{\"ID\":" + id + ",\"song_no\":" + J.q(no) + ",\"song_name\":" + J.q(name) + ",\"singer_name\":" + J.q(singer) + ",\"localexist\":" + (local ? 1 : 0) + (pub ? ",\"pub\":1" : "") + "}"; }
    }
    interface Out {
        boolean has(String no);
        void play(Song s);          // null＝沒有歌，顯示待機畫面
        void pause(boolean on);
        void seekTo(int ms);
        void vocal(int type);       // 0 原唱、1 伴唱
        void tone(int n);
        int volume(int delta);      // 回傳目前音量 0～20
        boolean mute();
        String mine(String cmd, Map<String, String> p); // 自己加的歌：list、set、del
        long mineVer();
        void bringUp(); int sysVol(); boolean power();            // 打開原廠軟體，讓使用者用它關機
        boolean core(int set);      // 播放核心：1 新、0 舊、-1 只查詢
        int toneWay(int set);       // 升降調方式：1 主機韌體、2 Android 標準、0 只查詢
        boolean boot(int set);      // 開機自動啟動：1 開、0 關、-1 只查詢
        int pos();
        int dur();
        void say(String s);
        void changed();
        void swap(String no);
        String fetch(Song s);       // 排入下載；null＝成功
        boolean unfetch(String no);
        String ask();               // 要請手機代送的雲端指令
        String asked(String id, String status, String msg); // 手機認領（status 空白）或回報結果
        String waiting();           // 下載中的歌（JSON 陣列）
    }

    final List<Song> list = new ArrayList<>(), sung = new ArrayList<>();
    final Out out;
    boolean on, paused, muted;
    int vocal = 1, tone, vol, seq;
    long next = System.currentTimeMillis();
    String err = "", mac = "", room = "", model = "";

    Deck(Out o) { out = o; }

    static String VER = "2.1";
    Song now() { return list.isEmpty() ? null : list.get(0); }

    void touch() { seq++; out.changed(); }

    /* 公播：沒人點歌時循環播這份清單；依手機設定照順序或隨機 */
    final List<Song> pubs = new ArrayList<>(); int pubI, pubBad; String pubv = "", pubLast = "";
    Song nextPub() {
        if (pubBad >= 5) return null; // 連續播不出來就停，避免一直跳
        for (int k = 0; k < pubs.size(); k++) {
            Song a = pubs.get(pubI++ % pubs.size()); if (!out.has(a.no)) continue;
            Song s = new Song(); s.no = a.no; s.name = s.tv = a.name; s.singer = s.tvs = a.singer; s.pub = true; s.id = ++next; pubLast = s.no; return s;
        }
        return null;
    }
    boolean pubNow() { return now() != null && now().pub; }
    int waiting() { return list.size() - (pubNow() ? 1 : 0); }
    void start() {
        if (list.isEmpty()) { Song p = nextPub(); if (p != null) list.add(p); }
        paused = false; vocal = pubNow() ? 0 : 1; tone = 0; out.play(now()); touch();
    }
    /** 畫面準備好但沒有歌：有公播就開始播。 */
    boolean idle() { if (!list.isEmpty() || pubs.isEmpty()) return false; Song p = nextPub(); if (p == null) return false; list.add(p); vocal = 0; paused = false; tone = 0; out.play(p); touch(); return true; }
    void setPub(String v, String items, boolean seq) {
        pubTxt = null; pubs.clear(); pubI = pubBad = 0; pubv = v;
        for (String l : items.split("\n")) { String[] a = l.split("\t", -1); if (a.length < 3 || !a[0].matches("[A-Za-z0-9_]{1,24}")) continue; Song s = new Song(); s.no = a[0]; s.name = a[1]; s.singer = a[2]; pubs.add(s); }
        pubTxt = null; if (!seq) Collections.shuffle(pubs);
        else for (int i = 0; i < pubs.size(); i++) if (pubs.get(i).no.equals(pubLast)) pubI = i + 1; // 名次更新時從剛才那首接著播，不從頭來
        if (pubs.isEmpty() && pubNow()) { list.remove(0); start(); } else if (list.isEmpty()) start(); else touch();
    }

    void add(Song s) { s.id = ++next; list.add(s); if (list.size() == 1) start(); else touch(); }

    /** 目前這首結束：good＝播完或切歌，記進唱過；false＝播不出來。 */
    void advance(boolean good) {
        if (list.isEmpty()) return;
        Song s = list.remove(0);
        if (s.pub) pubBad = good ? 0 : pubBad + 1;
        else if (good) {
            for (Iterator<Song> i = sung.iterator(); i.hasNext(); ) if (i.next().no.equals(s.no)) i.remove();
            sung.add(0, s);
            while (sung.size() > 100) sung.remove(sung.size() - 1);
        }
        start();
    }

    void failed(String why) { if (now() != null && !now().pub) err = now().no + " " + now().name + "：" + why; advance(false); }

    /** 同一首可能點兩次，從最後面找；播放中的不算。 */
    int find(String no) { for (int i = list.size() - 1; i > 0; i--) if (list.get(i).no.equals(no)) return i; return -1; }

    void seek(int ms) {
        int d = out.dur();
        if (now() == null || d <= 0) return;
        ms = Math.max(0, Math.min(d - 3000, ms));
        out.seekTo(ms);
    }

    static String ok(String extra) { return "{\"status\":200,\"message\":\"ok\"" + extra + "}"; }
    static String bad(String m) { return "{\"status\":500,\"message\":" + J.q(m) + "}"; }
    static int num(String s, int d) { try { return (int) Math.round(Double.parseDouble(s)); } catch (Exception e) { return d; } }

    String key(int n) {
        if (n == 3 || n == 4) { vol = out.volume(n == 3 ? 1 : -1); muted = false; out.say("音量 " + vol); touch(); return ok(""); }
        if (n == 5) { muted = out.mute(); out.say(muted ? "靜音" : "取消靜音"); touch(); return ok(""); }
        if (now() == null) return bad("現在沒有在播歌");
        switch (n) {
            case 1: advance(true); break;
            case 2: paused = !paused; out.pause(paused); out.say(paused ? "暫停" : "播放"); break;
            case 6: vocal = 1 - vocal; out.vocal(vocal); out.say(vocal == 0 ? "原唱" : "伴唱"); break;
            case 10: seek(0); if (paused) { paused = false; out.pause(false); } out.say("重唱"); break;
            case 11: case 12: case 13:
                tone = n == 12 ? 0 : Math.max(-5, Math.min(5, tone + (n == 13 ? 1 : -1)));
                out.tone(tone); out.say(tone == 0 ? "原調" : (tone > 0 ? "升 " : "降 ") + Math.abs(tone) + " 調"); break;
            case 20: out.swap(now().no); out.vocal(vocal); out.say("已對調這首的原唱、伴唱"); break;
            default: return bad("播放器還沒有這個功能");
        }
        touch();
        return ok("");
    }

    String state() {
        Song s = now();
        return "{\"app\":\"ktvplayer\",\"v\":1,\"on\":" + on + ",\"seq\":" + seq + ",\"no\":" + J.q(s == null ? "" : s.no) + ",\"id\":" + (s == null ? 0 : s.id)
            + ",\"pos\":" + out.pos() + ",\"dur\":" + out.dur() + ",\"paused\":" + paused + ",\"vocal\":" + vocal + ",\"tone\":" + tone + ",\"vol\":" + vol + ",\"sys\":" + out.sysVol() + ",\"muted\":" + muted + ",\"n\":" + waiting() + ",\"pub\":" + pubNow() + ",\"core\":" + out.core(-1) + ",\"tw\":" + out.toneWay(0) + ",\"mine\":" + out.mineVer() + ",\"boot\":" + out.boot(-1) + ",\"ver\":" + J.q(VER) + ",\"pubv\":" + J.q(pubv) + ",\"ask\":" + out.ask() + ",\"wait\":" + out.waiting() + ",\"err\":" + J.q(err) + "}";
    }

    String handle(String cmd, Map<String, String> p) {
        if (cmd.equals("state")) return state();
        if (cmd.equals("mine")) return out.mine("list", p);
        if (cmd.equals("areadysong_list")) {
            StringBuilder a = new StringBuilder(), b = new StringBuilder();
            for (Song s : list) a.append(a.length() > 0 ? "," : "").append(s.json(true));
            for (Song s : sung) b.append(b.length() > 0 ? "," : "").append(s.json(true));
            return ok(",\"result\":{\"items\":{\"song_list\":[" + a + "],\"sung_list\":[" + b + "]}}");
        }
        if (cmd.equals("open")) { out.bringUp(); return ok(""); }
        if (!on) return bad("主機上的播放器沒有開著");
        String no = J.s(p, "songid");
        switch (cmd) {
            case "send_song": {
                if (!no.matches("[A-Za-z0-9_]{1,24}")) return bad("歌號不對");
                                if (!J.s(p, "mac").isEmpty()) { mac = J.s(p, "mac"); room = J.s(p, "roomid"); model = J.s(p, "model"); }
                Song s = new Song(); s.no = no; s.name = J.s(p, "song_name"); s.singer = J.s(p, "singer_name");
                if (s.name.isEmpty()) s.name = "歌號 " + no;
                s.tv = J.s(p, "tv_name").isEmpty() ? s.name : J.s(p, "tv_name"); s.tvs = J.s(p, "tv_singer").isEmpty() ? s.singer : J.s(p, "tv_singer");
                if (Mine.is(no) && !out.has(no)) return bad("找不到這首自己加的歌，可能已經刪除");
                if (!out.has(no)) {
                    s.raw = "\"mac\":" + J.q(J.s(p, "mac")) + ",\"roomid\":" + J.q(J.s(p, "roomid")) + ",\"model\":" + J.q(J.s(p, "model")) + ",\"set_lang\":1"; s.lib = J.s(p, "song_lib_id");
                    s.id = ++next; String why = out.fetch(s); if (why != null) return bad(why);
                    touch(); return ok(",\"wait\":1");
                }
                add(s);
                return ok("");
            }
            case "areadysong": {
                int i = find(no);
                if (i < 0 && J.s(p, "msgtype").equals("order_del") && out.unfetch(no)) { touch(); return ok(""); }
                if (i < 0) return bad("清單裡找不到這首");
                Song s = list.remove(i);
                if (J.s(p, "msgtype").equals("order_insert")) list.add(1, s);
                touch();
                return ok("");
            }
            case "pub": setPub(J.s(p, "v"), J.s(p, "items"), J.s(p, "ord").equals("seq")); return ok(",\"n\":" + pubs.size());
            case "mine_set": return out.mine("set", p);
            case "mine_del":
                if (now() != null && now().no.equals(no) || find(no) > 0) return bad("這首正在播或在已點清單裡，請先切歌或刪除");
                return out.mine("del", p);
            case "power": return out.power() ? ok("") : bad("播放器沒有開在前面");
            case "toneway": out.toneWay(num(J.s(p, "on"), 1)); touch(); return ok("");
            case "core": out.core(num(J.s(p, "on"), 1)); touch(); return ok("");
            case "boot": out.boot(num(J.s(p, "on"), 0)); touch(); return ok("");
            case "asked": return out.asked(J.s(p, "id"), J.s(p, "status"), J.s(p, "message"));
            case "send_remote": return key(num(J.s(p, "number"), 0));
            case "seek": {
                if (now() == null) return bad("現在沒有在播歌");
                if (p.containsKey("by")) { int d = num(J.s(p, "by"), 0); seek(out.pos() + d * 1000); out.say((d > 0 ? "快轉 " : "倒退 ") + Math.abs(d) + " 秒"); }
                else seek(num(J.s(p, "to"), 0));
                return ok("");
            }
        }
        return bad("不認得的指令");
    }

    /* 存檔：主機重開後清單還在 */
    static String esc(String s) { return s.indexOf('\t') < 0 && s.indexOf('\n') < 0 && s.indexOf('\r') < 0 ? s : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' '); }
    String pubTxt; // 公播清單很長又很少變，整理好的文字留著用
    String save() {
        StringBuilder b = new StringBuilder("D\t" + esc(mac) + "\t" + esc(room) + "\t" + esc(model) + "\n");
        for (Song s : list) if (!s.pub) b.append("L\t").append(esc(s.no)).append('\t').append(esc(s.name)).append('\t').append(esc(s.singer)).append('\t').append(esc(s.tv)).append('\t').append(esc(s.tvs)).append('\n');
        for (Song s : sung) b.append("S\t").append(esc(s.no)).append('\t').append(esc(s.name)).append('\t').append(esc(s.singer)).append('\t').append(esc(s.tv)).append('\t').append(esc(s.tvs)).append('\n');
        b.append("V\t").append(esc(pubv)).append("\t\t\n");
        if (pubTxt != null) return b.append(pubTxt).toString();
        int at = b.length(); for (Song s : pubs) b.append("P\t").append(esc(s.no)).append('\t').append(esc(s.name)).append('\t').append(esc(s.singer)).append('\n');
        pubTxt = b.substring(at); return b.toString();
    }
    void load(String t) {
        pubTxt = null;
        for (String l : t.split("\n")) {
            String[] a = l.split("\t", -1);
            if (a.length < 4) continue;
            if (a[0].equals("D")) { mac = a[1]; room = a[2]; model = a[3]; continue; }
            if (a[0].equals("V")) { pubv = a[1]; continue; }
            Song s = new Song(); s.no = a[1]; s.name = a[2]; s.singer = a[3]; s.tv = a.length > 4 ? a[4] : s.name; s.tvs = a.length > 5 ? a[5] : s.singer; s.id = ++next;
            (a[0].equals("L") ? list : a[0].equals("P") ? pubs : sung).add(s);
        }
    }
}
