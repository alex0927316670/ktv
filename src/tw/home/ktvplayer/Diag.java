package tw.home.ktvplayer;

import java.io.*;
import java.lang.reflect.Method;
import java.util.*;
import java.util.zip.*;

/** 升降調如果還是沒作用：把主機「播放元件」和播放器紀錄打包，供查明韌體怎麼變調。不含歌曲、不含主機編號。 */
class Diag {
    static final String[] DIRS = {"/system/lib", "/system/lib/hw", "/vendor/lib", "/vendor/lib/hw"};
    static final String WANT = ".*(mediaplayerservice|libmedia|media_jni|cdx|cedar|awplayer|tplayer|xplayer|sonic|soundtouch|audio\\.primary|audioflinger|libaudio).*\\.so";
    static void zip(OutputStream out, String log) throws IOException {
        ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(out, 65536)); z.setLevel(3);
        StringBuilder b = new StringBuilder("== MediaPlayer 的功能\n"); long sum = 0; List<File> pick = new ArrayList<>();
        try { for (Method m : android.media.MediaPlayer.class.getDeclaredMethods()) b.append(m).append('\n'); } catch (Throwable e) { b.append(e).append('\n'); }
        for (String d : DIRS) { File[] fs = new File(d).listFiles(); if (fs == null) { b.append("看不到 ").append(d).append('\n'); continue; }
            for (File f : fs) if (f.isFile() && f.getName().toLowerCase(Locale.US).matches(WANT) && f.canRead() && sum + f.length() < (60L << 20)) { sum += f.length(); pick.add(f); b.append(f).append(' ').append(f.length()).append('\n'); } }
        put(z, "info.txt", new ByteArrayInputStream(b.toString().getBytes("UTF-8")));
        put(z, "log.txt", new ByteArrayInputStream(log.getBytes("UTF-8")));
        for (File f : pick) try (InputStream in = new FileInputStream(f)) { put(z, f.getPath().substring(1), in); } catch (IOException e) { if (e instanceof java.net.SocketException) throw e; }
        z.finish(); z.flush();
    }
    static void put(ZipOutputStream z, String n, InputStream in) throws IOException { z.putNextEntry(new ZipEntry(n)); byte[] b = new byte[65536]; int k; while ((k = in.read(b)) > 0) z.write(b, 0, k); z.closeEntry(); }
}
