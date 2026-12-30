package tw.home.ktvplayer;
import java.io.*; import java.util.*;
/** 假的原廠：第一首是正在播的，看我們的流程會不會走到「一直播無聲的歌」。 */
public class QuietTest implements Quiet.Host {
    static int bad; static void ck(String n, boolean b) { System.out.println((b ? "通過：" : "沒過：") + n); if (!b) bad++; }
    long now = 1000000; List<String> f = new ArrayList<>(); boolean cloud = true, lose, swapOk = true; int skips, orders; Quiet q = new Quiet(this);
    public void log(String s) { } public void swap() { q.swapped(swapOk ? "Q" : ""); }
    public void order() { orders++; if (cloud && !lose) f.add("Q"); } public boolean ordering() { return false; }
    public void skip() { skips++; if (!f.isEmpty()) f.remove(0); }
    public void list() { q.got(cloud ? new ArrayList<>(f) : null, now); }
    void run(int s) { for (int i = 0; i < s; i++) { now += 1000; q.tick(now, true); } }
    public static void main(String[] a) throws Exception {
        QuietTest t = new QuietTest(); t.q.start(t.now, 12000); ck("準備中先不下載", t.q.hold()); t.run(40); ck("空的原廠：點一次就在播", t.q.on() && t.orders == 1 && t.skips == 0);
        t.f.add("N1"); t.f.add("N2"); t.run(600); ck("後面排了新歌：不切歌、不重點", t.q.on() && t.orders == 1 && t.skips == 0 && t.f.get(0).equals("Q"));
        t.f.remove(0); t.run(300); ck("原廠跑去播別的：把它換回來", t.q.on() && t.f.get(0).equals("Q"));
        t = new QuietTest(); t.f.addAll(Arrays.asList("A", "B")); t.q.start(t.now, 0); t.run(60); ck("原廠本來就在播歌：切到無聲的歌", t.q.on() && t.f.get(0).equals("Q") && t.skips == 2);
        t = new QuietTest(); t.cloud = false; t.q.start(t.now, 0); t.run(60); ck("讀不到已點：點一次就好", t.q.on() && t.orders == 1);
        t = new QuietTest(); t.lose = true; t.q.start(t.now, 0); t.run(90); ck("原廠沒收到：改回原本方式", t.q.st == Quiet.BAD && t.orders == 3 && !t.q.hold());
        t = new QuietTest(); t.swapOk = false; t.q.start(t.now, 0); t.run(5); ck("檔案換不了：改回原本方式", t.q.st == Quiet.BAD && t.orders == 0);
        t = new QuietTest(); t.q.start(t.now, 0); t.run(60); t.run(5 * 3600 + 2500); ck("快播完前先接一首", t.q.on() && t.orders == 2 && t.f.size() == 2); t.run(1200); t.f.remove(0); t.run(600); ck("接上第二首後繼續", t.q.on() && t.orders == 2 && !t.q.next); t.run(6 * 3600 - 1800 - 600); ck("再快播完時又接一首", t.orders == 3);

        File r = new File(a[0], "x/song"), d = new File(r, "401"); d.mkdirs(); File s = new File(d, "4014652.jlv"); Borrow.write(s, new ByteArrayInputStream(new byte[5000]));
        Lib l = new Lib(); l.root = r.getPath(); final Borrow.Src src = new Borrow.Src() { public InputStream open() { return new ByteArrayInputStream(new byte[77]); } };
        Borrow b = new Borrow(r.getPath()); l.borrow = b; Set<String> none = new HashSet<>(); b.put(l, none, src);
        ck("換成無聲影片，原檔有保管", s.length() == 77 && b.keep.length() == 5000 && l.find("4014652").equals(b.keep.getPath()));
        b = new Borrow(r.getPath()); l.borrow = b; b.put(l, none, src); ck("重開後認得，不會再換一次", s.length() == 77 && b.keep.length() == 5000);
        ck("還原", b.back() && s.length() == 5000 && !b.in() && b.back()); b.put(l, none, src); ck("可以再借一次", s.length() == 77);
        s.renameTo(b.quiet); b = new Borrow(r.getPath()); l.borrow = b; b.put(l, none, src); ck("換到一半被關掉也接得回來", s.length() == 77 && b.keep.length() == 5000);
        s.delete(); b.quiet.delete(); ck("無聲影片不見也能還原", b.back() && s.length() == 5000);
        Lib e = new Lib(); e.root = r.getPath(); Borrow c = new Borrow(r.getPath()); File g = c.dir; for (File x : g.listFiles()) x.delete(); g.delete(); Borrow.write(g, new ByteArrayInputStream(new byte[1])); boolean err = false; try { new Borrow(r.getPath()).put(e, none, src); } catch (IOException x) { err = true; } ck("放不了檔案時原檔不動", err && s.length() == 5000);
        System.exit(bad == 0 ? 0 : 1);
    }
}
