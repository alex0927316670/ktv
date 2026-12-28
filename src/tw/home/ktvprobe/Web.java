package tw.home.ktvprobe;

import java.io.*;
import java.net.*;
import java.util.*;

/** App 開著時，讓同一個 WiFi 的手機看報告。只提供報告與截圖，不能讀其他檔案。 */
class Web extends Thread {
    static final int PORT = 8899;
    volatile byte[] report = {}, zip = {};
    final Map<String, byte[]> pics = Collections.synchronizedMap(new LinkedHashMap<String, byte[]>());
    ServerSocket ss;
    volatile String err = "";

    @Override public void run() {
        try {
            ss = new ServerSocket(PORT);
            while (true) {
                final Socket s = ss.accept();
                new Thread() { @Override public void run() { try { serve(s); } catch (Exception ignored) { } finally { try { s.close(); } catch (Exception ignored) { } } } }.start();
            }
        } catch (Exception e) { err = String.valueOf(e.getMessage()); }
    }

    void close() { try { if (ss != null) ss.close(); } catch (Exception ignored) { } }

    void serve(Socket s) throws Exception {
        s.setSoTimeout(5000);
        String q = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8")).readLine();
        String[] a = q == null ? new String[0] : q.split(" ");
        String p = a.length > 1 && a[0].equals("GET") ? a[1] : "";
        byte[] b; String type, extra = "", st = "200 OK";
        if (p.equals("/report.zip")) { b = zip; type = "application/zip"; extra = "Content-Disposition: attachment; filename=ktv-report.zip\r\n"; }
        else if (p.startsWith("/pic/") && pics.containsKey(p.substring(5))) { b = pics.get(p.substring(5)); type = "image/jpeg"; }
        else if (p.equals("/")) {
            StringBuilder h = new StringBuilder("<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'><title>KTV 檢測報告</title><body style='font:16px sans-serif;background:#160d20;color:#eee;padding:12px'><h2>KTV 檢測報告</h2>");
            h.append(zip.length > 0 ? "<p><a href=/report.zip style='display:inline-block;padding:14px 22px;border-radius:12px;background:#ff3d8b;color:#fff'>下載報告檔</a>" : "<p>檢測還沒完成，稍後重新整理");
            for (String k : pics.keySet()) h.append("<p>").append(k).append("<br><img style='max-width:100%' src='/pic/").append(k).append("'>");
            h.append("<pre style='white-space:pre-wrap;word-break:break-all;font-size:13px'>").append(new String(report, "UTF-8").replace("&", "&amp;").replace("<", "&lt;")).append("</pre>");
            b = h.toString().getBytes("UTF-8"); type = "text/html; charset=utf-8";
        } else { b = "not found".getBytes(); type = "text/plain"; st = "404 Not Found"; }
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 " + st + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length + "\r\nCache-Control: no-store\r\n" + extra + "Connection: close\r\n\r\n").getBytes());
        o.write(b); o.flush();
    }
}
