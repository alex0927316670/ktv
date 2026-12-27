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

    public static void key(String ip, String code, int k) throws Exception {
        DatagramSocket s = new DatagramSocket();
        try {
            byte[] m = b(code + ":jlink:remote:" + k);
            s.send(new DatagramPacket(m, m.length, InetAddress.getByName(ip), PORT));
        } finally { s.close(); }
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
