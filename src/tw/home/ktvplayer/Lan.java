package tw.home.ktvplayer;

import java.net.*;
import java.util.*;

/** 在主機內部對原廠引擎送「暫停」（跟原廠手機 App 同一套指令）。這個指令只會停、不會變成播放，重複送也沒關係。 */
class Lan extends Thread {
    interface Host { void log(String s); String lanIp(); }
    final Host h; final String code; int port = 19967;
    volatile boolean on, heard, fast; // fast＝正在下載，每秒都送 final Set<String> seen = new HashSet<>();
    volatile DatagramSocket s;
    Lan(Host h, String mac) { this.h = h; code = mac.length() == 12 ? mac.substring(4) : ""; setDaemon(true); }

    static String mac() {
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/sys/class/net/eth0/address"))) { String a = r.readLine().replace(":", "").trim(); if (a.length() == 12) return a; } catch (Exception ignored) { }
        try { StringBuilder t = new StringBuilder(); for (byte x : NetworkInterface.getByName("eth0").getHardwareAddress()) t.append(String.format("%02x", x)); return t.toString(); } catch (Exception e) { return ""; }
    }

    void send(String m) {
        for (String to : new String[]{"127.0.0.1", h.lanIp()}) try { if (to.isEmpty()) continue; byte[] b = m.getBytes("UTF-8"); s.send(new DatagramPacket(b, b.length, InetAddress.getByName(to), port)); } catch (Exception ignored) { }
    }

    @Override public void run() {
        if (code.isEmpty()) { h.log("讀不到主機編號，不能直接暫停原廠"); return; }
        int n = 0;
        while (true) {
            try {
                if (s == null) { s = new DatagramSocket(); s.setSoTimeout(700); }
                if (on) {
                    if (n++ % 10 == 0) send("00000000:jlink:auth:" + code);
                    send(code + ":jlink:pause");
                } else n = 0;
                long end = System.currentTimeMillis() + (n > 60 && !fast ? 4000 : 1000); // 剛啟動每秒送，之後放慢
                byte[] b = new byte[600];
                while (System.currentTimeMillis() < end) {
                    DatagramPacket p = new DatagramPacket(b, b.length);
                    try { s.receive(p); } catch (SocketTimeoutException e) { continue; }
                    String t = new String(b, 0, p.getLength(), "UTF-8");
                    if (t.contains("client:")) heard = true;
                    if (seen.size() < 12 && seen.add(t)) h.log("原廠回應 " + t.replace(code, "＊"));
                }
            } catch (Exception e) { try { Thread.sleep(2000); } catch (InterruptedException x) { return; } }
        }
    }
}
