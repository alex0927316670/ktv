package tw.home.ktvplayer;

import android.content.Context;
import android.net.Uri;
import android.view.SurfaceHolder;
import com.google.android.exoplayer2.*;
import com.google.android.exoplayer2.audio.*;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.trackselection.TrackSelectionOverride;
import com.google.android.exoplayer2.upstream.FileDataSource;
import com.google.android.exoplayer2.video.VideoSize;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.*;

/** 新核心：用 ExoPlayer（開源）解碼，聲音先經過自己的變調再送出去，不靠主機韌體。 */
class NewCore implements Core, Player.Listener {
    final Ear ear; ExoPlayer p; final Chan chan = new Chan(); boolean ready; int type = -1, applied = -1, w, h;

    /** 只有一條音軌的歌，左右聲道分別是伴唱和原唱：挑一邊放到兩邊。 */
    static class Chan extends BaseAudioProcessor {
        volatile int side = -1; // -1 不動、0 左、1 右
        @Override protected AudioProcessor.AudioFormat onConfigure(AudioProcessor.AudioFormat f) { return f.encoding == C.ENCODING_PCM_16BIT && f.channelCount == 2 ? f : AudioProcessor.AudioFormat.NOT_SET; }
        @Override public void queueInput(ByteBuffer in) {
            if (!in.hasRemaining()) return; int n = in.remaining(), s = side; ByteBuffer o = replaceOutputBuffer(n);
            if (s < 0) o.put(in); else for (int i = in.position(), e = in.limit(); i + 3 < e; i += 4) { short v = in.getShort(i + s * 2); o.putShort(v); o.putShort(v); }
            in.position(in.limit()); o.flip();
        }
    }

    /** 聲音的順序：挑聲道 → 變調 →（測試時）量音高 → 喇叭。 */
    static class Chain implements AudioProcessorChain {
        final SonicAudioProcessor sonic = new SonicAudioProcessor(); final AudioProcessor[] all;
        Chain(Chan c, Meter m) { all = m == null ? new AudioProcessor[]{c, sonic} : new AudioProcessor[]{c, sonic, m}; }
        @Override public AudioProcessor[] getAudioProcessors() { return all; }
        @Override public PlaybackParameters applyPlaybackParameters(PlaybackParameters q) { sonic.setSpeed(q.speed); sonic.setPitch(q.pitch); return q; }
        @Override public boolean applySkipSilenceEnabled(boolean b) { return false; }
        @Override public long getMediaDuration(long d) { return sonic.getMediaDuration(d); }
        @Override public long getSkippedOutputFrameCount() { return 0; }
    }
    /** 只在測試機使用：每秒記一次實際輸出的音高。 */
    static class Meter extends BaseAudioProcessor {
        final Ear ear; int n, z; short last; Meter(Ear e) { ear = e; }
        @Override protected AudioProcessor.AudioFormat onConfigure(AudioProcessor.AudioFormat f) { return f; }
        @Override public void queueInput(ByteBuffer in) {
            if (!in.hasRemaining()) return; int c = inputAudioFormat.channelCount, r = inputAudioFormat.sampleRate; ByteBuffer o = replaceOutputBuffer(in.remaining());
            for (int i = in.position(), e = in.limit(); i + 1 < e; i += 2 * c) { short v = in.getShort(i); if (last < 0 && v >= 0) z++; last = v; if (++n >= r) { final int hz = z; n = z = 0; ear.log("音高 " + hz + "Hz"); } }
            o.put(in); o.flip();
        }
    }

    NewCore(Context c, Ear e) { this(c, e, 3); }
    NewCore(Context c, Ear e, int stream) {
        ear = e;
        DefaultRenderersFactory f = new DefaultRenderersFactory(c) {
            @Override protected AudioSink buildAudioSink(Context x, boolean fl, boolean params, boolean off) {
                return new DefaultAudioSink.Builder().setAudioProcessorChain(new Chain(chan, new File("/data/local/tmp/ktvmeter").exists() ? new Meter(ear) : null)).setEnableFloatOutput(false).setEnableAudioTrackPlaybackParams(false).build();
            }
        };
        f.setEnableDecoderFallback(true);
        /* 主機記憶體只有 1GB：只預讀幾秒 */
        LoadControl l = new DefaultLoadControl.Builder().setBufferDurationsMs(4000, 8000, 300, 600).setTargetBufferBytes(10 << 20).setPrioritizeTimeOverSizeThresholds(false).build();
        p = new ExoPlayer.Builder(c, f).setLoadControl(l).build(); p.addListener(this);
        if (stream != 3) p.setAudioAttributes(new AudioAttributes.Builder().setUsage(stream == 4 ? C.USAGE_ALARM : stream == 1 ? C.USAGE_ASSISTANCE_SONIFICATION : stream == 5 ? C.USAGE_NOTIFICATION : C.USAGE_VOICE_COMMUNICATION).build(), false);
    }
    boolean plain, pair;
    com.google.android.exoplayer2.source.MediaSource src(String f) { return new ProgressiveMediaSource.Factory(new FileDataSource.Factory()).createMediaSource(MediaItem.fromUri(Uri.fromFile(new File(f)))); }
    @Override public void open(String path, String path2, boolean plain, SurfaceHolder v, int from, int t, int n) {
        this.plain = plain; pair = path2 != null;
        type = t; p.setVideoSurfaceHolder(v); tone(n);
        /* 原唱、伴唱兩個檔案同時打開，切換時只換聲音 */
        p.setMediaSource(pair ? new com.google.android.exoplayer2.source.MergingMediaSource(src(path), src(path2)) : src(path));
        if (from > 0) p.seekTo(from);
        p.prepare(); p.setPlayWhenReady(true);
    }
    @Override public void onTracksChanged(Tracks t) { apply(); }
    void apply() {
        if (p == null) return;
        List<Tracks.Group> a = new ArrayList<>(); for (Tracks.Group g : p.getCurrentTracks().getGroups()) if (g.getType() == C.TRACK_TYPE_AUDIO) a.add(g);
        if (a.isEmpty() || applied == type) return;
        applied = type;
        int k = type == 0 ? 0 : pair ? a.size() - 1 : 1;
        if (a.size() > 1) { chan.side = -1; if (!a.get(k).isSelected()) p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().setOverrideForType(new TrackSelectionOverride(a.get(k).getMediaTrackGroup(), 0)).build()); }
        else chan.side = plain ? -1 : type == 0 ? 1 : 0;
    }
    @Override public void onVideoSizeChanged(VideoSize s) { w = s.width; h = s.height; }
    @Override public void onPlaybackStateChanged(int s) {
        if (p == null) return;
        if (s == Player.STATE_READY && !ready) { ready = true; Format f = p.getVideoFormat(), a = p.getAudioFormat(); ear.log("新核心 影像 " + (f == null ? "無" : f.sampleMimeType + " " + f.width + "x" + f.height) + "，聲音 " + (a == null ? "無" : a.sampleMimeType + " " + a.channelCount + " 聲道 " + a.sampleRate)); ear.ready(f == null ? w : f.width, f == null ? h : f.height); }
        else if (s == Player.STATE_ENDED && ready) ear.done();
    }
    @Override public void onPlayerError(PlaybackException e) { if (p != null) { StringBuilder b = new StringBuilder("新核心 " + e.getErrorCodeName() + " " + e.getCause()); if (e.getCause() != null) { StackTraceElement[] k = e.getCause().getStackTrace(); for (int i = 0; i < Math.min(5, k.length); i++) b.append(" < ").append(k[i].getClassName().replaceAll(".*\\.", "")).append('.').append(k[i].getMethodName()).append(':').append(k[i].getLineNumber()); } ear.error(b.toString()); } }
    @Override public void play(boolean on) { if (p != null) p.setPlayWhenReady(on); }
    @Override public void seek(int ms) { if (p != null) p.seekTo(ms); }
    @Override public int pos() { return p == null ? 0 : (int) p.getCurrentPosition(); }
    @Override public int dur() { long d = p == null ? 0 : p.getDuration(); return d == C.TIME_UNSET ? 0 : (int) d; }
    @Override public void vocal(int t) { type = t; apply(); }
    @Override public void tone(int n) { if (p != null) p.setPlaybackParameters(new PlaybackParameters(1f, (float) Math.pow(2, n / 12.0))); }
    @Override public void gain(float g) { if (p != null) p.setVolume(g); }
    @Override public void release() { ready = false; ExoPlayer x = p; p = null; if (x != null) { x.removeListener(this); x.release(); } }
}
