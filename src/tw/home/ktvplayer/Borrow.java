package tw.home.ktvplayer;

import java.io.*;
import java.util.*;

/** 借用一首沒人唱的歌：原檔搬到 ktv_quiet 保管，原位置放無聲影片。都在同一顆硬碟上改名，不複製，隨時可以搬回去。 */
class Borrow {
    /** 曲庫裡最冷門的 DJ 串燒，排行、公播、種子歌單都沒有用到。 */
    static final String[] PICK = {"4014650", "4014652", "4014649", "4015138", "4014621", "4015378"};
    interface Src { InputStream open() throws IOException; }
    final File dir, quiet, note; String no = ""; File song, keep;
    Borrow(String root) { dir = new File(new File(root).getParentFile(), "ktv_quiet"); quiet = new File(dir, "quiet.mp4"); note = new File(dir, "song.txt"); read(); }

    private void read() { String[] a = Live.get(note).trim().split("\t"); if (a.length == 2) set(a[0], a[1]); }
    private void set(String n, String path) { no = n; song = new File(path); keep = new File(dir, "original-" + song.getName()); }
    boolean in() { return keep != null && keep.length() > 0; }
    /** 播放器自己要播這首時，用保管的原檔。 */
    String real(String n) { return in() && n.equals(no) ? keep.getPath() : null; }

    /** 放入無聲影片。失敗就回復原狀。 */
    void put(Lib lib, Set<String> used, Src src) throws IOException {
        if (in()) { // 上次換好了，或換到一半被關掉
            if (song.length() > 0) return;
            if (quiet.length() > 0 && quiet.renameTo(song)) return;
            back(); 
        }
        dir.mkdirs(); if (!dir.isDirectory()) throw new IOException("建不了資料夾 " + dir);
        if (no.isEmpty() || song.length() == 0 || used.contains(no)) { String p = null; for (String n : PICK) if (!used.contains(n) && (p = lib.find(n)) != null) { set(n, p); break; } if (p == null) throw new IOException("找不到可以借用的歌"); 
            write(note, new ByteArrayInputStream((no + "\t" + song.getPath()).getBytes("UTF-8"))); }
        long real = song.length();
        if (quiet.length() == 0) { File t = new File(dir, "quiet.part"); write(t, src.open()); if (!t.renameTo(quiet)) throw new IOException("存不了無聲影片"); }
        if (!song.renameTo(keep) || keep.length() != real) { if (song.length() == 0) keep.renameTo(song); throw new IOException("搬不動 " + song); }
        if (!quiet.renameTo(song)) { keep.renameTo(song); throw new IOException("放不進 " + song); }
    }
    /** 還原。 */
    boolean back() {
        if (!in()) return true;
        if (song.length() > 0 && !song.renameTo(quiet)) return false;
        return keep.renameTo(song);
    }
    static void write(File f, InputStream in) throws IOException { try (InputStream i = in; FileOutputStream o = new FileOutputStream(f)) { byte[] b = new byte[1 << 16]; for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n); o.getFD().sync(); } }
}
