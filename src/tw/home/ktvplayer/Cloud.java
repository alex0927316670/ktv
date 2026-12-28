package tw.home.ktvplayer;

import java.io.*;
import java.net.*;
import java.nio.*;

/** 原廠下載伺服器的用戶端：跟原廠軟體用同樣的詢問方式，身分是這台主機自己的 MAC。 */
class Cloud implements Closeable {
    static final int PORT = 19959, CHUNK = 0x80000;
    static String host = "";
    final Socket s; final DataInputStream in; final String mac;

    Cloud(String mac) throws IOException { this(mac, host.isEmpty() ? server() : host, PORT); }
    Cloud(String mac, String h, int port) throws IOException {
        this.mac = mac; s = new Socket(); s.connect(new InetSocketAddress(h, port), 8000); s.setSoTimeout(15000);
        in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 65536));
    }
    @Override public void close() { try { s.close(); } catch (IOException ignored) { } }

    static String text(String f) { try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) { String l = r.readLine(); return l == null ? "" : l.replace("\ufeff", "").trim(); } catch (Exception e) { return ""; } }
    static String server() { String a = text("/system/media/cloud_ip.txt"); if (a.isEmpty()) a = text("/system/media/cloud_dns.txt"); return a.isEmpty() ? "www5.ktvdownload.com" : a; }

    static String mac() {
        String a = text("/sys/class/net/eth0/address").replace(":", "");
        if (a.length() == 12) return a;
        try { byte[] b = NetworkInterface.getByName("eth0").getHardwareAddress(); StringBuilder t = new StringBuilder(); for (byte x : b) t.append(String.format("%02x", x)); return t.toString(); } catch (Exception e) { return ""; }
    }

    void send(int mode, int op, int cmd, String data, long off, int size) throws IOException {
        StringBuilder b = new StringBuilder("{\n\t\"head\":\t\"jlink\",\n\t\"type\":\t\"S801\",\n\t\"id\":\t" + J.q(mac) + ",\n\t\"mode\":\t" + mode + ",\n\t\"operate\":\t" + op + ",\n\t\"cmd\":\t" + cmd);
        if (data != null) b.append(",\n\t\"data\":\t").append(J.q(data));
        if (size > 0) b.append(",\n\t\"size\":\t").append(size).append(",\n\t\"offset\":\t\"").append(off).append("\",\n\t\"fd\":\t50");
        s.getOutputStream().write(b.append("\n}").toString().getBytes("UTF-8")); s.getOutputStream().flush();
    }

    /** 會員資格：伺服器回「MAC 1」表示可以下載。 */
    String check() throws IOException { send(2, 3, 2, null, 0, 0); byte[] b = new byte[4096]; int n = in.read(b); return n < 1 ? "" : new String(b, 0, n, "UTF-8").replace("\0", "").trim(); }

    String raw = "";
    /** 檔案大小；沒有這個檔案回傳 -1。 */
    long size(int cmd, String name) throws IOException {
        send(0, 0, cmd, name, 0, 0);
        byte[] b = new byte[32]; in.readFully(b);
        ByteBuffer q = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        StringBuilder t = new StringBuilder(); for (byte x : b) t.append(String.format("%02x", x)); raw = t.toString();
        return q.getInt(0) <= -1 || q.getInt(8) == -1 ? -1 : q.getLong(16) + 8;
    }

    byte[] read(int cmd, String name, long off, int size) throws IOException {
        send(0, 1, cmd, name, off, size);
        byte[] h = new byte[12]; in.readFully(h);
        int n = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN).getInt(4);
        if (n < 1 || n > size) throw new IOException("伺服器回傳長度 " + n);
        byte[] d = new byte[n]; in.readFully(d); return d;
    }

    interface Say { void p(String s); }

    /** 省流量測試：硬碟裡已有的歌只抓開頭 2MB，跟硬碟的檔案比對。 */
    static boolean test(String mac, String h, int port, String no, String file, Say o) {
        o.p("下載測試：伺服器 " + h + "，歌號 " + no + "，硬碟大小 " + new File(file).length());
        if (mac.length() != 12) { o.p("讀不到主機 MAC，停止"); return false; }
        try (Cloud c = new Cloud(mac, h, port)) { String r = c.check(); o.p("會員檢查：" + (r.isEmpty() ? "沒有回應" : r.toLowerCase().startsWith(mac.toLowerCase()) ? "MAC 相符，結果 " + r.substring(mac.length()).trim() : r)); }
        catch (Exception e) { o.p("會員檢查失敗：" + e); if (e instanceof ConnectException || e instanceof SocketTimeoutException && String.valueOf(e.getMessage()).contains("connect") || e instanceof UnknownHostException) return false; }
        String ext = file.substring(file.lastIndexOf('.')), dir = no.length() > 3 ? no.substring(0, 3) : no;
        for (String n : new String[]{no + ext, no, "song/" + no + ext, "song/" + dir + "/" + no + ext, dir + "/" + no + ext, "song/cloud/" + no + ext}) {
            try (Cloud c = new Cloud(mac, h, port)) {
                long z = c.size(1, n);
                o.p("詢問 " + n + "：" + (z < 0 ? "沒有" : "大小 " + z) + "　[" + c.raw + "]");
                if (z < 0 || z < 1000000) continue;
                int got = 0, same = 0; long t = System.currentTimeMillis();
                try (RandomAccessFile f = new RandomAccessFile(file, "r")) {
                    while (got < 4 * CHUNK) { byte[] a = c.read(1, n, got, CHUNK), b = new byte[a.length]; f.seek(got); f.readFully(b); for (int i = 0; i < a.length; i++) if (a[i] == b[i]) same++; got += a.length; }
                }
                long ms = Math.max(1, System.currentTimeMillis() - t);
                o.p("抓了 " + got + " 位元組，" + ms + "ms（每秒 " + got / ms + "KB），跟硬碟相同 " + (100L * same / got) + "%");
                o.p(same == got ? "結論：可以直接下載" : "結論：抓得到，但內容跟硬碟不同"); return same == got;
            } catch (Exception e) { o.p("詢問 " + n + "：失敗 " + e); }
            try { Thread.sleep(400); } catch (InterruptedException e) { return false; }
        }
        o.p("結論：沒有找到檔案"); return false;
    }
}
