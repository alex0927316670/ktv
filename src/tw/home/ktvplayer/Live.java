package tw.home.ktvplayer;

import java.io.*;
import java.util.*;

/** 播放現況：每秒記一次，播放器被關掉後照這份接著唱。時間一律用「開機後經過的毫秒」，不受主機時鐘影響。 */
class Live {
    static final long OLD = 600000; // 超過 10 分鐘就不接了
    final File f, h; String was = "";
    String no = "", name = "", singer = ""; int pos, vocal = 1, tone; boolean paused, muted, pub; long at;
    Live(File dir) { f = new File(dir, "live.txt"); h = new File(dir, "back.txt"); }

    static String c(String s) { return s.replaceAll("[\t\r\n]", " "); }
    void save(long now) { put(f, now + "\t" + c(no) + "\t" + pos + "\t" + vocal + "\t" + tone + "\t" + (paused ? 1 : 0) + "\t" + (muted ? 1 : 0) + "\t" + (pub ? 1 : 0) + "\t" + c(name) + "\t" + c(singer) + "\t."); }
    /** 使用者自己收起或關機：不用接。 */
    void clear() { f.delete(); }
    void fresh() { f.delete(); h.delete(); }
    boolean load(long now) {
        String[] a = get(f).split("\t", -1); if (a.length < 11) return false; // 最後的「.」：歌手空白時才不會被去掉
        try { at = Long.parseLong(a[0]); pos = Integer.parseInt(a[2]); vocal = Integer.parseInt(a[3]); tone = Integer.parseInt(a[4]); } catch (NumberFormatException e) { return false; }
        no = a[1]; paused = a[5].equals("1"); muted = a[6].equals("1"); pub = a[7].equals("1"); name = a[8]; singer = a[9];
        return at <= now && now - at < OLD; // 比現在還晚＝主機重開過
    }

    static final int GO = 0, SKIP = 1, STOP = 2;
    /** 同一首 5 分鐘內關掉第 3 次就跳過這首；10 分鐘內關掉第 6 次就先不自動蓋上去，避免一直閃。 */
    int again(long now) {
        StringBuilder b = new StringBuilder(); int all = 1, same = 1;
        for (String l : get(h).split("\n")) {
            String[] a = l.split("\t", -1); if (a.length < 2) continue; long t; try { t = Long.parseLong(a[0]); } catch (NumberFormatException e) { continue; }
            if (t > now || now - t > 600000) continue;
            all++; if (!no.isEmpty() && a[1].equals(no) && now - t < 300000) same++; b.append(l).append('\n');
        }
        put(h, b.append(now).append('\t').append(c(no)).append('\n').toString());
        return all >= 6 ? STOP : same >= 3 ? SKIP : GO;
    }

    static String get(File f) { try (DataInputStream i = new DataInputStream(new FileInputStream(f))) { byte[] b = new byte[(int) f.length()]; i.readFully(b); return new String(b, "UTF-8").trim(); } catch (IOException e) { return ""; } }
    static void put(File f, String s) {
        File n = new File(f.getPath() + ".new");
        try (FileOutputStream o = new FileOutputStream(n)) { o.write(s.getBytes("UTF-8")); } catch (IOException e) { return; }
        n.renameTo(f);
    }
}
