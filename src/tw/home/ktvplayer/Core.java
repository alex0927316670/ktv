package tw.home.ktvplayer;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.view.SurfaceHolder;
import java.util.*;

/** 播放核心：新（自己解碼、自己變調）和舊（主機內建播放器）共用的介面。 */
interface Core {
    interface Ear { void ready(int w, int h); void done(); void error(String why); void log(String s); /** 現在畫面上要的是原唱 0 還是伴唱 1（歌還在開的時候也可能被按） */ int want(); }
    /** path2：另一個伴唱檔（沒有就 null）；plain：一般立體聲影片，不要把左右聲道當成原唱伴唱。 */
    void open(String path, String path2, boolean plain, SurfaceHolder v, int from, int type, int tone) throws Exception;
    void play(boolean on);
    void seek(int ms);
    int pos();
    int dur();
    void vocal(int type);   // 0 原唱、1 伴唱
    void tone(int n);
    void gain(float g);     // 0～1，播放器自己的音量
    void release();
}

/** 主機內建播放器。步驟照原廠：播放器一建立、載入歌曲之前就開啟韌體變調，之後每首歌都用同一個播放器，只重設再載入。 */
class OldCore implements Core {
    /** 升降調方式：1 完全照原廠；2 每個階段都再開啟一次。 */
    static volatile int way = 1;
    static MediaPlayer keep; static SurfaceHolder keepOn; static int keepWay; // 目前共用的播放器、它的畫面、建立時的方式
    static void drop() { MediaPlayer m = keep; keep = null; keepOn = null; if (m != null) try { m.release(); } catch (Exception ignored) { } }

    final Ear ear; MediaPlayer mp; boolean ready; int tone; float g = 1;
    OldCore(Ear e) { ear = e; }
    static String ret = "";
    boolean call(String fn, int v) { try { Object o = MediaPlayer.class.getMethod(fn, int.class).invoke(mp, v); ret = String.valueOf(o); return !(o instanceof Integer && (Integer) o < 0) && !Boolean.FALSE.equals(o); } catch (Throwable e) { ret = "沒有這個功能"; return false; } }
    boolean plain; int tracks; static int lastTone;
    @Override public void open(String path, String path2, boolean plain, SurfaceHolder v, final int from, final int type, final int n) throws Exception {
        this.plain = plain; if (path2 != null && type == 1) path = path2;
        boolean first = keep == null || keepOn != v || keepWay != way;
        if (first) { drop(); keep = new MediaPlayer(); keepOn = v; keepWay = way; }
        mp = keep;
        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() { public boolean onError(MediaPlayer x, int a, int b) { if (mp != null) { drop(); ear.error("播放器錯誤 " + a + "," + b); } return true; } });
        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { public void onCompletion(MediaPlayer x) { if (mp != null && ready) ear.done(); } });
        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { public void onPrepared(MediaPlayer x) {
            if (mp == null) return;
            ready = true;
            if (way == 2) call("enableTone", 1);
            gain(g); if (n != 0 || lastTone != 0) tone(n);
            /* 兩條音軌的歌：還沒播就選音軌，主機會播一秒多再從頭重來，而且之後回報的音軌是錯的。
               改成先靜音播起來、播放中再選，跳回開頭，好了才出聲 */
            if (audio().size() > 1) { mute = true; mp.setVolume(0, 0); if (from > 0) mp.seekTo(from); mp.start(); final MediaPlayer m = mp; new Handler().postDelayed(new Runnable() { public void run() { if (mp == m && !going) clean(from, n); } }, 200); }
            else { pick(ear.want()); if (from > 0) mp.seekTo(from); go(n); }
        } });
        if (first) { mp.setVolume(1, 1); mp.setDisplay(v); call("enableTone", 1); ear.log("建立播放器，載入歌曲前開啟韌體變調（方式 " + way + "）：" + ret); }
        else if (way == 2) call("enableTone", 1);
        mp.setDataSource(path);
        if (way == 2) call("enableTone", 1);
        mp.prepareAsync();
    }
    boolean going, mute; int cur = -1; // cur：自己記住現在選的是哪一條，不問主機（主機會答錯）
    void clean(final int at, final int n) {
        final MediaPlayer m = mp; final boolean[] once = {false};
        pick(ear.want());
        final Runnable next = new Runnable() { public void run() {
            if (once[0]) return; once[0] = true; if (mp != m || going) return; m.setOnSeekCompleteListener(null);
            if (cur != ear.want()) clean(at, n); else go(n); // 等的時候又按了切換
        } };
        m.setOnSeekCompleteListener(new MediaPlayer.OnSeekCompleteListener() { public void onSeekComplete(MediaPlayer x) { next.run(); } });
        m.seekTo(at); new Handler().postDelayed(next, 1500);
    }
    void go(int n) {
        going = true; mute = false; mp.start(); gain(g); if (way == 2) call("enableTone", 1);
        if (tracks < 2) pick(ear.want()); if (n != 0) tone(n); // 聲道和音調要播放中才保證有效，這兩個不會重新讀檔
        ear.ready(mp.getVideoWidth(), mp.getVideoHeight());
    }
    @Override public void play(boolean on) { if (ready) { if (on) mp.start(); else mp.pause(); } }
    @Override public void seek(int ms) { if (ready) mp.seekTo(ms); }
    @Override public int pos() { return ready ? mp.getCurrentPosition() : 0; }
    @Override public int dur() { return ready ? Math.max(0, mp.getDuration()) : 0; }
    @Override public void vocal(int type) { if (ready && going) pick(type); }
    List<Integer> audio() {
        List<Integer> a = new ArrayList<>(); MediaPlayer.TrackInfo[] t = mp.getTrackInfo();
        for (int i = 0; i < t.length; i++) if (t[i].getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) a.add(i);
        return a;
    }
    /** 選原唱或伴唱。 */
    void pick(int type) {
        List<Integer> a = audio(); tracks = a.size();
        if (a.size() > 1) {
            if (type != cur) {
                int now = -1; try { now = mp.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO); } catch (Exception ignored) { }
                /* 主機說「已經是這條」就不會動作，但它會答錯：先換到另一條再換回來，一定會真的換 */
                boolean lie = now == a.get(type); if (lie) mp.selectTrack(a.get(1 - type));
                mp.selectTrack(a.get(type)); ear.log("選聲音 " + (type == 0 ? "原唱" : "伴唱") + "，主機原本回報第 " + now + " 軌" + (lie ? "（跟要選的一樣，強制重選）" : "")); cur = type;
            }
            call("switchChannel", 2); if (tone != 0) tone(tone);
        }
        else if (plain) call("switchChannel", 2);
        else if (!call("switchChannel", type == 0 ? 1 : 0)) mp.setVolume(type == 0 ? 0 : g, type == 0 ? g : 0);
    }
    @Override public void tone(int n) {
        int was = tone; tone = n; if (!ready) return; lastTone = n;
        if (way == 2) call("enableTone", 1);
        call("setPitch", n); if (n != 0 || was != 0) ear.log("升降調 " + n + "，方式 " + way + "：" + ret);
    }
    @Override public void gain(float v) { g = v; if (ready && !mute) mp.setVolume(v, v); }
    /** 換歌時只重設，播放器留著給下一首用。 */
    @Override public void release() {
        ready = false; MediaPlayer m = mp; mp = null; if (m == null || m != keep) return;
        m.setOnPreparedListener(null); m.setOnCompletionListener(null); m.setOnErrorListener(null); m.setOnSeekCompleteListener(null);
        try { m.stop(); } catch (Exception ignored) { }
        try { m.reset(); } catch (Exception e) { drop(); }
    }
}
