package tw.home.ktvremote;

import java.net.*;
import java.util.*;

/** 與點歌機在家裡 WiFi 內溝通：UDP 19967，內容為「8 碼連線碼:指令」。 */
public class Link {
    public static int PORT = 19967;
    public static final int UP = 2, DOWN = 3, RIGHT = 4, LEFT = 5, OK = 6;

    static byte[] b(String s) { return s.getBytes(java.nio.charset.StandardCharsets.UTF_8); }

    static List<InetAddress> targets() {
        List<InetAddress> r = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InterfaceAddress a : n.getInterfaceAddresses()) if (a.getBroadcast() != null) r.add(a.getBroadcast());
            }
        } catch (Exception ignored) { }
        return r;
    }

    /** 主機回應：「00000000:client:auth:連線碼」或「連線碼:client:…」。 */
    static boolean isReply(String msg, String code) {
        String m = msg.toLowerCase(Locale.ROOT), c = code.toLowerCase(Locale.ROOT);
        if (m.startsWith("00000000:client:auth:")) return m.startsWith(c, 21);
        return m.startsWith(c + ":client:");
    }

    /** 最近一次尋找主機時收到的內容，連不上時顯示給使用者看。 */
    public static volatile String log = "";

    /** 找主機。ip 有填就只問那一台；回傳主機 IP，找不到回傳 null。 */
    public static String pair(String code, String ip, int ms) throws Exception {
        DatagramSocket s = new DatagramSocket(null);
        try {
            s.setReuseAddress(true);
            s.setBroadcast(true);
            s.bind(new InetSocketAddress(PORT));
            s.setSoTimeout(400);
            byte[] q = b("00000000:jlink:auth:" + code);
            List<InetAddress> to = ip.isEmpty() ? targets() : Collections.singletonList(InetAddress.getByName(ip));
            log = "";
            long end = System.currentTimeMillis() + ms, next = 0;
            byte[] buf = new byte[10240];
            while (System.currentTimeMillis() < end) {
                if (System.currentTimeMillis() >= next) {
                    for (InetAddress a : to) try { s.send(new DatagramPacket(q, q.length, a, PORT)); } catch (Exception ignored) { }
                    next = System.currentTimeMillis() + 1000;
                }
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    s.receive(p);
                    String m = new String(buf, 0, p.getLength(), "UTF-8"), from = p.getAddress().getHostAddress();
                    if (isReply(m, code)) return from;
                    if (!m.contains(":jlink:") && log.length() < 300) log += from + "：" + m.substring(0, Math.min(60, m.length())) + "\n";
                } catch (SocketTimeoutException ignored) { }
            }
            return null;
        } finally { s.close(); }
    }

    /** 送一個指令（同一個 socket 依序送，順序不會亂）。 */
    static DatagramSocket out;
    public static synchronized void send(String ip, String code, String cmd) throws Exception {
        if (out == null || out.isClosed()) out = new DatagramSocket();
        byte[] m = b(code + ":" + cmd);
        out.send(new DatagramPacket(m, m.length, InetAddress.getByName(ip), PORT));
    }

    public static void key(String ip, String code, int k) throws Exception { send(ip, code, "jlink:remote:" + k); }

    // 滑鼠：0|dx|dy 相對移動；1|0|0 點一下
    public static void move(String ip, String code, int dx, int dy) throws Exception { send(ip, code, "jlink:mousectl:0|" + dx + "|" + dy + "|"); }
    public static void click(String ip, String code) throws Exception { send(ip, code, "jlink:mousectl:1|0|0|"); }

    static final int STEP = 20, TICK = 16;
    /** App 自己記的游標位置（只累計送出去的距離）。 */
    public static volatile int x, y;

    public interface Target { int[] get(); }

    /** 用固定的小步伐走到目標；走的途中目標可以改變（手指還在拖）。教的時候和正式用時走法相同。 */
    public static void walk(String ip, String code, Target t) throws Exception {
        while (true) {
            int[] g = t.get();
            int dx = g[0] - x, dy = g[1] - y;
            if (dx == 0 && dy == 0) return;
            double d = Math.max(1, Math.hypot(dx, dy) / STEP);
            int mx = (int) Math.round(dx / d), my = (int) Math.round(dy / d);
            move(ip, code, mx, my);
            x += mx; y += my;
            Thread.sleep(TICK);
        }
    }

    /** 備用模式用：推回左上角，從零開始算。 */
    public static void corner(String ip, String code) throws Exception {
        for (int i = 0; i < 8; i++) { move(ip, code, -500, -500); Thread.sleep(TICK); }
        x = 0; y = 0;
    }

    /** 走到 (tx, ty) 點一下。snap＝主機會自己把游標拉回左上角，所以每次都從左上角重走。 */
    public static void tap(String ip, String code, final int tx, final int ty, boolean snap) throws Exception {
        if (snap) corner(ip, code);
        walk(ip, code, () -> new int[]{tx, ty});
        Thread.sleep(snap ? TICK : 80);
        click(ip, code);
    }

    /** p＝{小影片x,y, 快進x,y, 快退x,y, 縮小x,y}。放大 → 點 n 次 → 縮回原畫面 → 游標停回小影片上。 */
    public static void seek(String ip, String code, final int[] p, boolean fwd, int n, boolean snap, int openMs, int tapMs) throws Exception {
        tap(ip, code, p[0], p[1], snap);
        Thread.sleep(openMs);
        int o = fwd ? 2 : 4;
        for (int i = 0; i < n; i++) { tap(ip, code, p[o], p[o + 1], snap); Thread.sleep(tapMs); }
        tap(ip, code, p[6], p[7], snap);
        if (!snap) { Thread.sleep(300); walk(ip, code, () -> new int[]{p[0], p[1]}); }
    }

    /** 黃框停在 ▷▷ 時：快進＝按 n 次確認。 */
    public static int[] forward(int n) { int[] r = new int[n]; Arrays.fill(r, OK); return r; }

    /** 黃框停在 ▷▷ 時：往左 gap 格到 ◁◁，按 n 次，再回到 ▷▷。 */
    public static int[] back(int n, int gap) {
        int[] r = new int[n + gap * 2];
        for (int i = 0; i < r.length; i++) r[i] = i < gap ? LEFT : i < gap + n ? OK : RIGHT;
        return r;
    }
}
