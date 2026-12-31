package fake;
import android.app.Service; import android.content.Intent; import android.media.MediaPlayer; import android.os.IBinder;
/** 跟原廠一樣用 MediaPlayer、音量設 1。再啟動一次＝換一首（重設後重新載入）。 */
public class Tone extends Service {
    MediaPlayer m;
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) {
        try { if (m == null) m = new MediaPlayer(); m.reset(); m.setDataSource("/data/local/tmp/t.wav"); m.setLooping(true); m.setVolume(1f, 1f); m.prepare(); m.start(); m.setVolume(1f, 1f); } catch (Exception e) { android.util.Log.e("KTVMUTE", "tone", e); }
        return START_NOT_STICKY;
    }
}
