package tw.home.ktvplayer;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** 只接受點歌網頁送來的指令；別的網站不能操作。 */
class Http extends Thread {
    static final int PORT = 8898;
    static final String SITE = "https://alex0927316670.github.io";
    interface App { String handle(String cmd, Map<String, String> p); String log(); String receive(InputStream in, long len, Map<String, String> p); void zip(OutputStream o) throws IOException; }
    final App app;
    final ExecutorService pool = Executors.newFixedThreadPool(6);
    volatile ServerSocket ss;
    volatile String err = "";
    String site = SITE;
    /** 直接從主機開的點歌網頁：去抓最新的點歌網頁來用。跟主機同一個來源，所以 iPhone 也連得到播放器。 */
    String page(String file) {
        return "<!DOCTYPE html><html lang=\"zh-Hant\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,viewport-fit=cover\"><title>KTV 點歌</title></head>"
            + "<body style=\"margin:0;background:#16081f;color:#f6eefc;font:20px sans-serif;display:grid;place-items:center;height:100vh;text-align:center\"><div id=\"m\">點歌網頁開啟中…</div><script>"
            + "(function(){var S='" + site + "/ktv/';fetch(S+'" + file + "?t='+Date.now(),{cache:'no-store'}).then(function(r){if(!r.ok)throw 0;return r.text()}).then(function(t){if(t.indexOf('</html>')<0)throw 0;document.open();document.write(t);document.close()})"
            + ".catch(function(){document.getElementById('m').innerHTML='打不開點歌網頁，請確認手機可以上網，再重新整理'})})()</script></body></html>";
    }
    static boolean home(String host) { return host.matches("(127\\.0\\.0\\.1|192\\.168\\.\\d+\\.\\d+|10\\.\\d+\\.\\d+\\.\\d+|172\\.(1[6-9]|2\\d|3[01])\\.\\d+\\.\\d+):8898"); }

    Http(App a) { app = a; setDaemon(true); }

    @Override public void run() {
        for (int k = 0; k < 20; k++) {
            try {
                ss = new ServerSocket(); ss.setReuseAddress(true); ss.bind(new InetSocketAddress(PORT)); err = "";
                while (true) {
                    final Socket s = ss.accept();
                    pool.execute(new Runnable() { public void run() { try { serve(s); } catch (Exception ignored) { } finally { try { s.close(); } catch (Exception ignored) { } } } });
                }
            } catch (Exception e) { err = String.valueOf(e.getMessage()); if (ss != null && ss.isClosed()) return; }
            try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
        }
    }

    void close() { try { if (ss != null) ss.close(); } catch (Exception ignored) { } pool.shutdownNow(); }

    static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); int c;
        while ((c = in.read()) >= 0 && c != '\n') { if (c != '\r') b.write(c); if (b.size() > 8000) throw new IOException("long"); }
        return b.toString("UTF-8");
    }

    void serve(Socket s) throws Exception {
        s.setSoTimeout(15000); s.setTcpNoDelay(true);
        InputStream in = new BufferedInputStream(s.getInputStream());
        String[] a = line(in).split(" ");
        long len = 0; String origin = "", host = "", l;
        while (!(l = line(in)).isEmpty()) {
            int i = l.indexOf(':'); if (i < 0) continue;
            String k = l.substring(0, i).trim().toLowerCase(Locale.US), v = l.substring(i + 1).trim();
            if (k.equals("content-length")) len = Long.parseLong(v); else if (k.equals("origin")) origin = v; else if (k.equals("host")) host = v;
        }
        String m = a[0], path = a.length > 1 ? a[1] : "/", body = "", type = "application/json; charset=utf-8", st = "200 OK";
        int q = path.indexOf('?'); String query = q >= 0 ? path.substring(q) : ""; if (q >= 0) path = path.substring(0, q);
        String cmd = path.substring(path.lastIndexOf('/') + 1);
        boolean read = cmd.equals("state") || cmd.equals("mine") || cmd.equals("areadysong_list");
        if (m.equals("GET") && cmd.equals("diag.zip")) {
            OutputStream o = s.getOutputStream(); o.write("HTTP/1.1 200 OK\r\nContent-Type: application/zip\r\nContent-Disposition: attachment; filename=ktv-diag.zip\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
            app.zip(o); o.flush(); return;
        }
        /* 網頁要的其他檔案（歌單、圖示…）轉到正式網站拿 */
        if (m.equals("GET") && path.matches("/[a-z0-9-]+\\.(js|json|txt|png|webmanifest)") && query.matches("(\\?[A-Za-z0-9=&._-]*)?")) {
            OutputStream o = s.getOutputStream(); o.write(("HTTP/1.1 302 Found\r\nLocation: " + site + "/ktv" + path + query + "\r\nContent-Length: 0\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("UTF-8")); o.flush(); return;
        }
        boolean mayPost = m.equals("POST") && (origin.equals(site) || home(host) && origin.equals("http://" + host));
        if (mayPost && cmd.equals("mine_up")) { s.setSoTimeout(60000); long[] left = {len}; InputStream lim = new FilterInputStream(in) {
                public int read() throws IOException { int r = left[0] > 0 ? super.read() : -1; if (r >= 0) left[0]--; return r; }
                public int read(byte[] k, int o, int n) throws IOException { if (left[0] <= 0) return -1; int r = super.read(k, o, (int) Math.min(n, left[0])); if (r > 0) left[0] -= r; return r; }
            };
            body = app.receive(lim, len, Mine.query(query));
            byte[] k = new byte[1 << 16]; while (lim.read(k, 0, k.length) > 0) { } /* 退件也要收完，不然瀏覽器只看到斷線、看不到原因 */
        }
        else if (len < 0 || len > 400000) { st = "413 Too Large"; }
        else if (m.equals("OPTIONS")) st = "204 No Content";
        else if (m.equals("GET") && read) body = app.handle(cmd, new HashMap<String, String>());
        else if (m.equals("GET") && (path.equals("/") || path.equals("/index.html"))) { body = page(""); type = "text/html; charset=utf-8"; }
        else if (m.equals("GET") && path.equals("/add")) { body = page("add.html"); type = "text/html; charset=utf-8"; }
        else if (m.equals("GET") && cmd.equals("log")) { body = app.log(); type = "text/plain; charset=utf-8"; }
        else if (mayPost) {
            byte[] b = new byte[(int) len]; int n = 0, r;
            while (n < len && (r = in.read(b, n, (int) len - n)) > 0) n += r;
            body = app.handle(cmd, J.parse(new String(b, 0, n, "UTF-8")));
        } else st = "403 Forbidden";
        byte[] b = body.getBytes("UTF-8");
        String cors = origin.equals(site) ? "Access-Control-Allow-Origin: " + site + "\r\nVary: Origin\r\nAccess-Control-Allow-Methods: GET, POST\r\nAccess-Control-Allow-Headers: Content-Type\r\nAccess-Control-Allow-Private-Network: true\r\nAccess-Control-Max-Age: 600\r\n" : "";
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 " + st + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length + "\r\nCache-Control: no-store\r\n" + cors + "Connection: close\r\n\r\n").getBytes("UTF-8"));
        o.write(b); o.flush();
    }
}
