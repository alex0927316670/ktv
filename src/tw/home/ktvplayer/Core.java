package tw.home.ktvplayer;

import android.content.Context;
import android.media.MediaPlayer;
import android.view.SurfaceHolder;
import java.util.*;

/** 播放核心：新（自己解碼、自己變調）和舊（主機內建播放器）共用的介面。 */
interface Core {
    interface Ear { void ready(int w, int h); void done(); void error(String why); void log(String s); }
    void open(String path, SurfaceHolder v, int from, int type, int tone) throws Exception;
    void play(boolean on);
    void seek(int ms);
    int pos();
    int dur();
    void vocal(int type);   // 0 原唱、1 伴唱
    void tone(int n);
    void gain(float g);     // 0～1，播放器自己的音量
    void release();
}

/** 主機內建播放器。升降調有兩種方式：1 主機韌體（跟原廠一樣：打開檔案時開啟一次，之後只設定數值）、2 Android 標準功能。 */
class OldCore implements Core {
    final Ear ear; MediaPlayer mp = new MediaPlayer(); boolean ready; int tone; float g = 1;
    OldCore(Ear e) { ear = e; }
    static volatile int way = 1; static String ret = "";
    boolean call(String fn, int v) { try { Object o = MediaPlayer.class.getMethod(fn, int.class).invoke(mp, v); ret = String.valueOf(o); return !(o instanceof Integer && (Integer) o < 0) && !Boolean.FALSE.equals(o); } catch (Throwable e) { ret = "沒有這個功能"; return false; } }
    @Override public void open(String path, SurfaceHolder v, final int from, final int type, final int n) throws Exception {
        mp.setAudioStreamType(3);
        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() { public boolean onError(MediaPlayer x, int a, int b) { if (mp != null) ear.error("播放器錯誤 " + a + "," + b); return true; } });
        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { public void onCompletion(MediaPlayer x) { if (mp != null && ready) ear.done(); } });
        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { public void onPrepared(MediaPlayer x) {
            if (mp == null) return;
            ready = true; if (from > 0) mp.seekTo(from);
            gain(g); mp.start(); vocal(type); if (n != 0) tone(n);
            ear.ready(mp.getVideoWidth(), mp.getVideoHeight());
        } });
        mp.setDataSource(path); mp.setDisplay(v); mp.setScreenOnWhilePlaying(true); if (way == 1) { call("enableTone", 1); ear.log("開啟韌體變調：" + ret); } mp.prepareAsync();
    }
    @Override public void play(boolean on) { if (ready) { if (on) mp.start(); else mp.pause(); } }
    @Override public void seek(int ms) { if (ready) mp.seekTo(ms); }
    @Override public int pos() { return ready ? mp.getCurrentPosition() : 0; }
    @Override public int dur() { return ready ? Math.max(0, mp.getDuration()) : 0; }
    @Override public void vocal(int type) {
        if (!ready) return;
        List<Integer> a = new ArrayList<>(); MediaPlayer.TrackInfo[] t = mp.getTrackInfo();
        for (int i = 0; i < t.length; i++) if (t[i].getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) a.add(i);
        if (a.size() > 1) { call("switchChannel", 2); mp.selectTrack(a.get(type)); if (tone != 0) tone(tone); }
        else if (!call("switchChannel", type == 0 ? 1 : 0)) mp.setVolume(type == 0 ? 0 : g, type == 0 ? g : 0);
    }
    @Override public void tone(int n) { tone = n; if (!ready) return; 
        if (way == 1) { call("setPitch", n); ear.log("升降調 " + n + "，方式 1（主機韌體）：" + ret); return; }
        try {
            boolean on = mp.isPlaying(); mp.setPlaybackParams(new android.media.PlaybackParams().allowDefaults().setSpeed(1f).setPitch((float) Math.pow(2, n / 12.0))); if (!on) mp.pause();
            ear.log("升降調 " + n + "，方式 2（Android 標準）：主機回報 " + mp.getPlaybackParams().getPitch());
        } catch (Throwable e) { ear.log("升降調 " + n + "，方式 2 失敗 " + e); }
    }
    @Override public void gain(float v) { g = v; if (ready) mp.setVolume(v, v); }
    @Override public void release() { ready = false; MediaPlayer m = mp; mp = null; if (m == null) return; try { m.reset(); } catch (Exception ignored) { } m.release(); }
}
