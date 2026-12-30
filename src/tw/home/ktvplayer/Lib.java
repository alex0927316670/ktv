package tw.home.ktvplayer;

import java.io.File;
import java.util.*;

/** 歌號 → 檔案。只讀取，不改動。 */
class Lib {
    static final String[] ROOTS = {"/mnt/link2src/song", "/mnt/justlinkMedia/.jlinksrc/song", "/storage/48504CCB504CC184/.jlinksrc/song"};
    static final String[] EXT = {".jlv", ".mpg", ".mp4", ".mkv", ".mp3"};
    static final Set<String> SKIP = new HashSet<>(Arrays.asList("kugou", "score", "record", "photomv", "baotai", "baotai_new"));
    volatile Map<String, String> map = new HashMap<>();
    volatile String root = ""; volatile Borrow borrow;

    void scan() {
        for (String r : ROOTS) {
            String[] ds = new File(r).list();
            if (ds == null) continue;
            Map<String, String> m = new HashMap<>();
            for (String d : ds) {
                if (SKIP.contains(d)) continue;
                String[] fs = new File(r, d).list();
                if (fs == null) continue;
                for (String f : fs) {
                    int i = f.lastIndexOf('.'), rank = i < 1 ? -1 : Arrays.asList(EXT).indexOf(f.substring(i).toLowerCase(Locale.US));
                    if (rank < 0) continue;
                    String no = f.substring(0, i), old = m.get(no);
                    if (old == null || Arrays.asList(EXT).indexOf(old.substring(old.lastIndexOf('.')).toLowerCase(Locale.US)) > rank) m.put(no, r + "/" + d + "/" + f);
                }
            }
            if (!m.isEmpty()) { root = r; map = m; return; }
        }
    }

    /** 清單是開機時掃的；沒有的話直接看一次檔案，剛下載好的歌也找得到。 */
    String find(String no) {
        String p = map.get(no), real = borrow == null ? null : borrow.real(no); if (real != null) return real; // 借給原廠播無聲影片的那首，用保管的原檔
        if (p != null && new File(p).length() > 0) return p;
        for (String r : root.isEmpty() ? ROOTS : new String[]{root})
            for (String d : new String[]{"cloud", no.length() > 3 ? no.substring(0, 3) : no})
                for (String e : EXT) { File f = new File(r + "/" + d, no + e); if (f.length() > 0) return f.getPath(); }
        return null;
    }
}
