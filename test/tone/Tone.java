import android.media.audiofx.Visualizer;
import java.io.*; import java.net.*;
/** 測試用：聽模擬機真正放出來的聲音是 440（原唱）還是 880（伴唱），量換歌和按切換後多久才變。 */
public class Tone {
    static Visualizer v; static byte[] f;
    static int now() { v.getFft(f); int n = f.length, r = v.getSamplingRate() / 1000, bi = 0; double b = 0, s = 0; for (int k = 3; k < n / 2; k++) { double m = Math.hypot(f[2 * k], f[2 * k + 1]); s += m; if (m > b) { b = m; bi = k; } } if (b < 6) return 0; double hz = bi * (double) r / n; return hz > 380 && hz < 500 ? 440 : hz > 800 && hz < 960 ? 880 : (int) hz; }
    static String http(String m, String path, String body) throws Exception {
        try (Socket s = new Socket("127.0.0.1", 8898)) { s.setSoTimeout(8000); byte[] b = body.getBytes("UTF-8"); s.getOutputStream().write((m + " /" + path + " HTTP/1.1\r\nHost: 127.0.0.1\r\nOrigin: https://alex0927316670.github.io\r\nContent-Type: application/json\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8")); s.getOutputStream().write(b);
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] x = new byte[8192]; for (int n; (n = s.getInputStream().read(x)) > 0; ) { o.write(x, 0, n); if (o.toString("UTF-8").trim().endsWith("}")) break; } return o.toString("UTF-8"); } }
    static void key(int n) throws Exception { http("POST", "send_remote", "{\"number\":\"" + n + "\"}"); }
    static int want() throws Exception { String s = http("GET", "state", ""); int i = s.indexOf("\"vocal\":"); return s.charAt(i + 8) == '1' ? 880 : 440; }
    static long t0; static long t() { return System.nanoTime() / 1000000 - t0; }
    static void watch(int ms) throws Exception { int last = -1; StringBuilder b = new StringBuilder(); while (t() < ms) { int x = now(); if (x != last) { b.append(t()).append("ms→").append(x == 0 ? "無聲" : x + "Hz").append("  "); last = x; } Thread.sleep(50); } System.out.println("   " + b); }
    public static void main(String[] a) throws Exception {
        Class.forName("android.app.ActivityThread").getMethod("systemMain").invoke(null);
        v = new Visualizer(0); v.setEnabled(false); v.setCaptureSize(1024); v.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED); v.setEnabled(true); f = new byte[1024];
        for (int i = 0; i < 4; i++) { t0 = 0; t0 = t(); key(1); System.out.println("換歌 " + (i + 1) + "（應該一開始就是 880）"); watch(6000); }
        for (int i = 0; i < 8; i++) { t0 = 0; t0 = t(); key(6); int w = want(); long at = -1; while (t() < 6000) { if (now() == w) { Thread.sleep(150); if (now() == w) { at = t() - 150; break; } } Thread.sleep(20); } System.out.println("按切換 " + (i + 1) + " → " + w + "Hz：" + (at < 0 ? "6 秒內沒有變" : at + "ms 後聲音才變")); Thread.sleep(i % 2 == 0 ? 1500 : 3500); }
        int[] d = {60, 150, 300, 500, 800}; int bad = 0;
        for (int x : d) { t0 = 0; t0 = t(); key(1); Thread.sleep(x); key(6); Thread.sleep(5000); int w = want(), n = now(); System.out.println("換歌後 " + x + "ms 就按切換：畫面 " + w + "，聲音 " + n + (w == n ? "，一致" : "，不一致")); }
        System.exit(0);
    }
}
