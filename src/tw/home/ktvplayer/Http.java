package tw.home.ktvplayer;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** 只接受點歌網頁送來的指令；別的網站不能操作。 */
class Http extends Thread {
    static final int PORT = 8898;
    static final String SITE = "https://alex0927316670.github.io";
    interface App { String handle(String cmd, Map<String, String> p); String log(); void zip(OutputStream o) throws IOException; }
    final App app;
    final ExecutorService pool = Executors.newFixedThreadPool(6);
    volatile ServerSocket ss;
    volatile String err = "";
    String site = SITE;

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
        int len = 0; String origin = "", l;
        while (!(l = line(in)).isEmpty()) {
            int i = l.indexOf(':'); if (i < 0) continue;
            String k = l.substring(0, i).trim().toLowerCase(Locale.US), v = l.substring(i + 1).trim();
            if (k.equals("content-length")) len = Integer.parseInt(v); else if (k.equals("origin")) origin = v;
        }
        String m = a[0], path = a.length > 1 ? a[1] : "/", body = "", type = "application/json; charset=utf-8", st = "200 OK";
        int q = path.indexOf('?'); if (q >= 0) path = path.substring(0, q);
        String cmd = path.substring(path.lastIndexOf('/') + 1);
        boolean read = cmd.equals("state") || cmd.equals("areadysong_list");
        if (m.equals("GET") && cmd.equals("diag.zip")) {
            OutputStream o = s.getOutputStream(); o.write("HTTP/1.1 200 OK\r\nContent-Type: application/zip\r\nContent-Disposition: attachment; filename=ktv-diag.zip\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
            app.zip(o); o.flush(); return;
        }
        if (len < 0 || len > 400000) { st = "413 Too Large"; }
        else if (m.equals("OPTIONS")) st = "204 No Content";
        else if (m.equals("GET") && read) body = app.handle(cmd, new HashMap<String, String>());
        else if (m.equals("GET") && cmd.equals("log")) { body = app.log(); type = "text/plain; charset=utf-8"; }
        else if (m.equals("POST") && origin.equals(site)) {
            byte[] b = new byte[len]; int n = 0, r;
            while (n < len && (r = in.read(b, n, len - n)) > 0) n += r;
            body = app.handle(cmd, J.parse(new String(b, 0, n, "UTF-8")));
        } else st = "403 Forbidden";
        byte[] b = body.getBytes("UTF-8");
        String cors = origin.equals(site) ? "Access-Control-Allow-Origin: " + site + "\r\nVary: Origin\r\nAccess-Control-Allow-Methods: GET, POST\r\nAccess-Control-Allow-Headers: Content-Type\r\nAccess-Control-Allow-Private-Network: true\r\nAccess-Control-Max-Age: 600\r\n" : "";
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 " + st + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length + "\r\nCache-Control: no-store\r\n" + cors + "Connection: close\r\n\r\n").getBytes("UTF-8"));
        o.write(b); o.flush();
    }
}
