package tw.home.ktvplayer;

import java.io.*;
import java.net.*;
import java.util.*;

/** 送雲端點歌指令給原廠軟體（跟點歌網頁平常送的一樣）。主機自己送不出去時，交給手機代送。 */
class Relay {
    static class Task { int id; String path, body; long until, next; }
    interface Host { void log(String s); void post(Runnable r); }
    String api = "https://wx-apis.jiashilian.com/api";
    final List<Task> list = new ArrayList<>();
    final Host h; int ids; boolean dead, busy;
    Relay(Host h) { this.h = h; }

    void add(String path, String body, long ms) { Task t = new Task(); t.id = ++ids; t.path = path; t.body = body; t.until = System.currentTimeMillis() + ms; list.add(t); }

    void tick(final long now) {
        while (!list.isEmpty() && now > list.get(0).until) h.log("雲端指令逾時 " + list.remove(0).path);
        if (list.isEmpty() || busy || dead || now < list.get(0).next) return;
        final Task t = list.get(0); busy = true;
        new Thread() { public void run() {
            int st = 0; String er = "";
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(api + t.path).openConnection();
                c.setConnectTimeout(6000); c.setReadTimeout(8000); c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
                c.getOutputStream().write(t.body.getBytes("UTF-8"));
                BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8")); StringBuilder b = new StringBuilder(); String l; while ((l = r.readLine()) != null) b.append(l);
                Map<String, String> m = J.parse(b.toString()); st = Deck.num(J.s(m, "status"), 0); er = J.s(m, "message");
            } catch (Exception e) { er = e.toString(); st = -1; }
            final int s = st; final String e = er;
            h.post(new Runnable() { public void run() { busy = false; if (s == -1) { dead = true; h.log("主機連不到雲端，改由手機代送：" + e); } else result(t.id, s, e); } });
        } }.start();
    }

    void result(int id, int st, String msg) {
        for (Task t : new ArrayList<>(list)) if (t.id == id) {
            if (st == 200) { list.remove(t); h.log("雲端指令已送出 " + t.path); }
            else if (t.path.endsWith("send_remote")) { list.remove(t); h.log("雲端遙控沒成功，不重送：" + st + " " + msg); } // 暫停是「按一下切換」，重送會變成又播
            else { t.next = System.currentTimeMillis() + 5000; h.log("雲端指令沒成功，5 秒後再送：" + st + " " + msg); }
        }
    }

    /** 給手機看的待送指令；一次一個。 */
    String ask() {
        if (!dead || list.isEmpty() || System.currentTimeMillis() < list.get(0).next) return "null";
        Task t = list.get(0); return "{\"id\":" + t.id + ",\"path\":" + J.q(t.path) + ",\"body\":" + t.body + "}";
    }
    /** 好幾支手機同時連著時，只讓一支送。 */
    boolean claim(int id) { for (Task t : list) if (t.id == id && System.currentTimeMillis() >= t.next) { t.next = System.currentTimeMillis() + 10000; return true; } return false; }
}
