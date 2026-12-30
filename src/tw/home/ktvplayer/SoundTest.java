package tw.home.ktvplayer;

import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** 測試版專用：播放器改走另一條聲道、把原廠用的「媒體」聲道靜音，喇叭還有沒有聲音、升降調還能不能用。一題一題問，結果寫進紀錄。 */
class SoundTest {
    static final int[] WAY = {AudioManager.STREAM_ALARM, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_VOICE_CALL};
    static final String[] NAME = {"鬧鐘", "系統", "通知", "通話"};
    static final String[] PICK = {"11007559", "9000028", "9000001", "9000002"};
    final PlayerService s; final AudioManager am; final Handler ui = new Handler(Looper.getMainLooper());
    boolean on; int way, step, was = -1, tone, tk; float g = 1; Core core; MediaPlayer other; String a, b, msg = ""; final StringBuilder sum = new StringBuilder();
    SoundTest(PlayerService s) { this.s = s; am = s.am; }
    /** 上次測到一半就被關掉：音量先還原。 */
    void restore() {
        for (int i = 0; i < WAY.length; i++) if (s.sp.contains("ts" + i)) try { am.setStreamVolume(WAY[i], s.sp.getInt("ts" + i, 1), 0); } catch (Exception e) { s.log("聲音測試 還原「" + NAME[i] + "」" + e); }
        if (s.sp.contains("hush")) am.setStreamVolume(3, s.sp.getInt("hush", 0), 0);
        android.content.SharedPreferences.Editor e = s.sp.edit().remove("hush"); for (int i = 0; i < WAY.length; i++) e.remove("ts" + i); e.commit();
    }

    void start() {
        if (on) return;
        a = b = null; List<String> l = new ArrayList<>(Arrays.asList(PICK)); for (String k : s.lib.map.keySet()) { l.add(k); if (l.size() > 60) break; }
        for (String k : l) { String p = s.lib.find(k); if (p == null || p.endsWith(".mp3")) continue; if (a == null) a = p; else if (!p.equals(a)) { b = p; break; } }
        if (b == null) { s.log("聲音測試：歌曲還沒讀取好"); s.say("歌曲還沒讀取好，等一下再按"); return; }
        g = s.gainNow(); was = am.getStreamVolume(3);
        if (was == 0) { s.say("主機音量是 0，請先調大"); return; }
        on = true; way = 0; step = 0; tone = 0; sum.setLength(0); s.remember(); s.release(); OldCore.drop();
        android.content.SharedPreferences.Editor e = s.sp.edit().putInt("hush", was); e.commit();
        s.log("聲音測試開始，媒體音量 " + was + "／" + am.getStreamMaxVolume(3) + "，Android " + Build.VERSION.RELEASE); ui.post(hush); go();
    }
    /** 原廠會自己把音量調回來，所以測試時一直看著。 */
    final Runnable hush = new Runnable() { public void run() { if (!on) return; if (am.getStreamVolume(3) != 0) am.setStreamVolume(3, 0, 0); ui.postDelayed(this, 200); } };

    /** 換到能用的聲道；和媒體綁在一起的（媒體靜音它就沒聲音）直接跳過。 */
    boolean tune() {
        for (; way < WAY.length; way++) {
            int max = am.getStreamMaxVolume(WAY[way]); am.setStreamVolume(3, 0, 0);
            if (!s.sp.contains("ts" + way)) s.sp.edit().putInt("ts" + way, am.getStreamVolume(WAY[way])).commit();
            try { am.setStreamVolume(WAY[way], Math.max(1, Math.round((float) was * max / am.getStreamMaxVolume(3))), 0); } catch (Exception e) { s.log("聲音測試 " + NAME[way] + " " + e); continue; }
            int v = am.getStreamVolume(WAY[way]), m = am.getStreamVolume(3); s.log("聲音測試 聲道「" + NAME[way] + "」音量 " + v + "／" + max + "，媒體 " + m);
            if (v > 0 && m == 0) return true;
            s.log("聲音測試 「" + NAME[way] + "」和媒體綁在一起，跳過"); note(NAME[way] + "：和媒體綁在一起");
        }
        return false;
    }
    void note(String t) { sum.append(sum.length() > 0 ? "；" : "").append(t); }

    void go() {
        quiet(); final int my = ++tk; msg = "";
        if (step < 3 && !tune()) step = 9;
        if (step >= 4) { end(); return; }
        try {
            OldCore.stream = WAY[way]; tone = 0;
            final Core[] me = new Core[1];
            Core.Ear ear = new Core.Ear() {
                public void log(String x) { s.log("聲音測試 " + x); }
                public void ready(int w, int h) { ui.post(new Runnable() { public void run() { if (my != tk || core == null) return; if (w1()) s.standby.setVisibility(View.GONE); core.gain(g); s.log("聲音測試 第 " + (step + 1) + " 題開始播"); if (step == 2) pitch(4); } }); }
                boolean w1() { return s.standby != null; }
                public void done() { }
                public void error(final String why) { ui.post(new Runnable() { public void run() { if (my != tk) return; s.log("聲音測試 播不出來：" + why); msg = "（這一段播不出來，請按「沒有」）"; paint(); } }); }
            };
            core = me[0] = step == 2 ? new NewCore(s, ear, WAY[way]) : new OldCore(ear);
            core.open(a, null, false, s.holder, 45000, 0, 0);
            if (step == 3) { // 假裝是原廠：用媒體聲道同時播另一首
                other = new MediaPlayer(); other.setAudioStreamType(3); other.setDataSource(b); other.prepare(); other.seekTo(45000); other.start(); s.log("聲音測試 另一首用媒體聲道播出");
            }
        } catch (Exception e) { s.log("聲音測試 " + e); msg = "（這一段播不出來，請按「沒有」）"; }
        paint();
    }
    void pitch(int n) { tone = n; try { if (core != null) core.tone(n); } catch (Exception e) { s.log("聲音測試 升降調 " + e); } paint(); }
    void answer(boolean yes) {
        if (!on || step >= 4) return;
        String q = step == 0 ? "聽得到" : step == 1 ? "主機升降調有效" : step == 2 ? "新核心聽得到、升調有效" : "聽不到媒體聲道的歌";
        s.log("聲音測試 答案：聲道「" + NAME[way] + "」" + q + "＝" + (yes ? "是" : "否")); note(NAME[way] + " " + q + "＝" + (yes ? "是" : "否"));
        if (step == 0 && !yes) { way++; go(); return; } // 沒聲音：換下一條聲道
        step++; go();
    }
    void quiet() {
        tk++; if (core != null) { try { core.release(); } catch (Exception ignored) { } core = null; } OldCore.drop();
        if (other != null) { try { other.release(); } catch (Exception ignored) { } other = null; }
    }
    /** 測完：音量馬上還原，結果留在畫面上。 */
    void end() { step = 9; quiet(); OldCore.stream = 3; on = false; restore(); s.log("聲音測試結果：" + sum); s.log("聲音測試結束，媒體音量還原到 " + am.getStreamVolume(3)); if (s.standby != null) s.standby.setVisibility(View.VISIBLE); paint(); }
    void stop() { if (!on && view == null) return; if (on) { note("中途停止"); end(); } if (view != null) view.setVisibility(View.GONE); }

    // ---- 主機觸控畫面 ----
    LinearLayout view; TextView title, body; LinearLayout keys; float k = 1;
    View build(android.content.Context c, float den) {
        k = den; view = new LinearLayout(c); view.setOrientation(LinearLayout.VERTICAL); view.setGravity(Gravity.CENTER); view.setBackgroundColor(PlayerService.BG); view.setClickable(true); view.setVisibility(View.GONE);
        title = s.tx(c, 28 * k, PlayerService.GOLD); title.setGravity(Gravity.CENTER); view.addView(title);
        body = s.tx(c, 36 * k, 0xffffffff); body.setGravity(Gravity.CENTER); body.setPadding(Math.round(30 * k), Math.round(24 * k), Math.round(30 * k), Math.round(30 * k)); view.addView(body);
        keys = new LinearLayout(c); keys.setGravity(Gravity.CENTER); view.addView(keys, new LinearLayout.LayoutParams(-1, Math.round(110 * k))); return view;
    }
    void key(String t, int color, final Runnable r) {
        Button b = s.bt(t, color, new View.OnClickListener() { public void onClick(View v) { r.run(); } }); b.setTextSize(28);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); int m = Math.round(12 * k); p.setMargins(m, 0, m, 0); keys.addView(b, p);
    }
    void paint() {
        if (view == null) return; view.setVisibility(View.VISIBLE); keys.removeAllViews();
        if (step >= 4) {
            title.setText("測試完成，音量已還原"); body.setText("請跟 Claude 說「測好了」\n結果已經自動記下來");
            key("關閉", PlayerService.PINK, new Runnable() { public void run() { view.setVisibility(View.GONE); if (s.deck.on) s.play(s.deck.now()); } }); return;
        }
        title.setText("聲音測試　第 " + (step + 1) + " 題，共 4 題" + (step == 0 && way > 0 ? "（換一條聲道再試）" : ""));
        String[] q = {"有沒有聽到歌聲？", "按「升調」和「原調」比比看\n音高有沒有跟著變？", "這是另一種播放方式，已經升調\n有沒有聽到歌聲，而且音調變高？", "只聽到一首歌嗎？\n聽到兩首疊在一起，請按「沒有，兩首」"};
        body.setText(q[step] + (msg.isEmpty() ? "" : "\n" + msg));
        if (step == 1) { key("升調" + (tone > 0 ? " ●" : ""), PlayerService.PANEL, new Runnable() { public void run() { pitch(4); } }); key("原調" + (tone == 0 ? " ●" : ""), PlayerService.PANEL, new Runnable() { public void run() { pitch(0); } }); }
        key(step == 3 ? "對，只有一首" : "有", 0xff1f8a5b, new Runnable() { public void run() { answer(true); } });
        key(step == 3 ? "沒有，兩首" : "沒有", 0xffb3261e, new Runnable() { public void run() { answer(false); } });
    }
    /** 模擬機測試用。 */
    String cmd(Map<String, String> p) {
        String x = J.s(p, "x"); if (x.equals("start")) start(); else if (x.equals("yes") || x.equals("no")) answer(x.equals("yes")); else if (x.equals("up")) pitch(4); else if (x.equals("stop")) stop();
        return "{\"status\":200,\"on\":" + on + ",\"step\":" + step + ",\"way\":" + way + ",\"pos\":" + (core == null ? 0 : core.pos()) + ",\"music\":" + am.getStreamVolume(3) + ",\"mine\":" + (way < WAY.length ? am.getStreamVolume(WAY[way]) : -1) + "}";
    }
}
