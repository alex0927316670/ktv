package tw.home.ktvprobe;

import java.io.*;
import java.util.*;

/** 只讀取、不寫入：找出影音檔案放在哪裡。 */
class Scan {
    static final long BIG = 3L << 20;
    static final Set<String> SKIP = new HashSet<>(Arrays.asList("/proc", "/sys", "/dev", "/acct", "/config", "/d", "/data", "/vendor", "/etc", "/sbin"));
    final StringBuilder out = new StringBuilder();
    final List<File> media = new ArrayList<>();
    final Set<String> seen = new HashSet<>();
    int dirs, denied;
    long end;

    static String read(String p, int max) {
        try (InputStream in = new FileInputStream(p)) {
            byte[] b = new byte[max]; int n = 0, r;
            while (n < max && (r = in.read(b, n, max - n)) > 0) n += r;
            return new String(b, 0, n, "UTF-8");
        } catch (Exception e) { return "(讀不到：" + e.getMessage() + ")\n"; }
    }

    static String hex(File f, int n) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[n]; int r = in.read(b); StringBuilder s = new StringBuilder();
            for (int i = 0; i < r; i++) s.append(String.format("%02x", b[i]));
            return s.toString();
        } catch (Exception e) { return "讀不到：" + e.getMessage(); }
    }

    /** 由檔頭判斷是不是正常的影音格式；認不出來很可能是加密。 */
    static String kind(String h) {
        if (h.startsWith("000001ba")) return "MPEG-PS（正常）";
        if (h.startsWith("000001b3")) return "MPEG 影像（正常）";
        if (h.startsWith("1a45dfa3")) return "MKV（正常）";
        if (h.startsWith("47") && h.length() > 380 && h.startsWith("47", 376)) return "MPEG-TS（正常）";
        if (h.startsWith("66747970", 8)) return "MP4（正常）";
        if (h.startsWith("52494646")) return "AVI/WAV（正常）";
        if (h.startsWith("494433") || h.startsWith("fffb")) return "MP3（正常）";
        if (h.startsWith("464c5601")) return "FLV（正常）";
        return "認不出來";
    }

    void run(int seconds) {
        end = System.currentTimeMillis() + seconds * 1000L;
        for (String r : new String[]{"/mnt", "/storage", "/sdcard", "/system/media", "/"}) walk(new File(r), 0);
        out.append("看過 ").append(dirs).append(" 個資料夾，").append(denied).append(" 個沒有權限；超過 3MB 的檔案 ").append(media.size()).append(" 個\n");
        if (System.currentTimeMillis() > end) out.append("（時間到，只掃了一部分）\n");
    }

    void walk(File d, int depth) {
        if (depth > 9 || System.currentTimeMillis() > end) return;
        String path = d.getAbsolutePath();
        if (SKIP.contains(path)) return;
        try { if (!seen.add(d.getCanonicalPath())) return; } catch (IOException e) { return; }
        String[] names = d.list();
        dirs++;
        if (names == null) { denied++; if (depth < 5) out.append("  × 沒權限 ").append(path).append('\n'); return; }
        Arrays.sort(names);
        Map<String, long[]> ext = new TreeMap<>();
        List<File> sub = new ArrayList<>();
        for (String n : names) {
            File f = new File(d, n);
            if (f.isDirectory()) { sub.add(f); continue; }
            long z = f.length();
            if (z < BIG) continue;
            media.add(f);
            int i = n.lastIndexOf('.');
            String e = i < 0 ? "(無副檔名)" : n.substring(i).toLowerCase();
            long[] c = ext.get(e);
            if (c == null) ext.put(e, c = new long[2]);
            c[0]++; c[1] += z;
        }
        if (!ext.isEmpty()) {
            out.append("  ").append(path).append("  共 ").append(names.length).append(" 項：");
            for (Map.Entry<String, long[]> e : ext.entrySet()) out.append(e.getKey()).append(' ').append(e.getValue()[0]).append(" 個 ").append(e.getValue()[1] >> 20).append("MB；");
            out.append('\n');
        } else if (depth <= 3) out.append("  ").append(path).append("  ").append(names.length).append(" 項\n");
        for (File f : sub) walk(f, depth + 1);
    }

    /** 每種副檔名、每個資料夾都抽幾首，並優先挑測試過的歌號。 */
    List<File> samples(int max) {
        String[] want = {"1088461", "1615929", "1090273", "9000032", "9000172", "1086089", "9000616", "1088506", "11007547"};
        LinkedHashSet<File> r = new LinkedHashSet<>();
        for (String w : want) for (File f : media) if (f.getName().contains(w)) r.add(f);
        Map<String, Integer> cnt = new HashMap<>();
        List<File> mix = new ArrayList<>(media);
        Collections.shuffle(mix, new Random(7));
        for (File f : mix) {
            if (r.size() >= max) break;
            String n = f.getName(), k = f.getParent() + (n.lastIndexOf('.') < 0 ? "" : n.substring(n.lastIndexOf('.')));
            Integer c = cnt.get(k);
            if (c != null && c >= 3) continue;
            cnt.put(k, c == null ? 1 : c + 1);
            r.add(f);
        }
        return new ArrayList<>(r);
    }
}
