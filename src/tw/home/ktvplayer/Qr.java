package tw.home.ktvplayer;

import java.util.Arrays;

/** QR code（位元組模式、容錯 L、版本 1～9），電視待機畫面用。 */
class Qr {
    static final int[] ECC = {0, 7, 10, 15, 20, 26, 18, 20, 24, 30}, BLK = {0, 1, 1, 1, 1, 1, 2, 2, 2, 2};
    int ver, size; boolean[][] m, fn;

    static int raw(int v) { int r = (16 * v + 128) * v + 64; if (v >= 2) { int n = v / 7 + 2; r -= (25 * n - 10) * n - 55; if (v >= 7) r -= 36; } return r / 8; }

    static boolean[][] make(byte[] d) {
        Qr q = new Qr();
        for (q.ver = 1; q.ver <= 9; q.ver++) if (d.length + 2 <= raw(q.ver) - ECC[q.ver] * BLK[q.ver]) break;
        if (q.ver > 9) throw new IllegalArgumentException("太長");
        q.size = q.ver * 4 + 17; q.m = new boolean[q.size][q.size]; q.fn = new boolean[q.size][q.size];
        int total = raw(q.ver), ne = ECC[q.ver], nb = BLK[q.ver], cap = total - ne * nb;
        byte[] c = new byte[cap];
        int bit = 0;
        bit = put(c, bit, 4, 4); bit = put(c, bit, d.length, 8);
        for (byte x : d) bit = put(c, bit, x & 255, 8);
        int n = (bit + Math.min(4, cap * 8 - bit) + 7) / 8;
        for (int i = n, p = 0xEC; i < cap; i++, p ^= 0xEC ^ 0x11) c[i] = (byte) p;
        int shortN = nb - total % nb, shortL = total / nb - ne, k = 0;
        byte[][] db = new byte[nb][], eb = new byte[nb][];
        for (int i = 0; i < nb; i++) { int l = shortL + (i < shortN ? 0 : 1); db[i] = Arrays.copyOfRange(c, k, k += l); eb[i] = rs(db[i], ne); }
        byte[] all = new byte[total]; k = 0;
        for (int i = 0; i <= shortL; i++) for (byte[] b : db) if (i < b.length) all[k++] = b[i];
        for (int i = 0; i < ne; i++) for (byte[] b : eb) all[k++] = b[i];
        q.pattern(); q.fill(all);
        int best = 0, low = Integer.MAX_VALUE;
        for (int i = 0; i < 8; i++) { q.mask(i); q.format(i); int p = q.penalty(); if (p < low) { low = p; best = i; } q.mask(i); }
        q.mask(best); q.format(best);
        return q.m;
    }
    static int put(byte[] c, int bit, int v, int n) { for (int i = n - 1; i >= 0; i--, bit++) c[bit >> 3] |= ((v >> i) & 1) << (7 - (bit & 7)); return bit; }
    static int mul(int x, int y) { int z = 0; for (int i = 7; i >= 0; i--) { z = (z << 1) ^ ((z >>> 7) * 0x11D); z ^= ((y >>> i) & 1) * x; } return z; }
    static byte[] rs(byte[] d, int n) {
        int[] g = new int[n]; g[n - 1] = 1; int root = 1;
        for (int i = 0; i < n; i++) { for (int j = 0; j < n; j++) { g[j] = mul(g[j], root); if (j + 1 < n) g[j] ^= g[j + 1]; } root = mul(root, 2); }
        int[] r = new int[n];
        for (byte b : d) { int f = (b & 255) ^ r[0]; System.arraycopy(r, 1, r, 0, n - 1); r[n - 1] = 0; for (int i = 0; i < n; i++) r[i] ^= mul(g[i], f); }
        byte[] o = new byte[n]; for (int i = 0; i < n; i++) o[i] = (byte) r[i]; return o;
    }
    void f(int x, int y, boolean v) { m[y][x] = v; fn[y][x] = true; }
    void pattern() {
        for (int i = 0; i < size; i++) { f(6, i, i % 2 == 0); f(i, 6, i % 2 == 0); }
        int[][] c = {{3, 3}, {size - 4, 3}, {3, size - 4}};
        for (int[] p : c) for (int y = -4; y <= 4; y++) for (int x = -4; x <= 4; x++) { int d = Math.max(Math.abs(x), Math.abs(y)), a = p[0] + x, b = p[1] + y; if (a >= 0 && a < size && b >= 0 && b < size) f(a, b, d != 2 && d != 4); }
        if (ver > 1) {
            int[] al = ver < 7 ? new int[]{6, size - 7} : new int[]{6, (size - 7 + 6) / 2 + (size - 7 + 6) / 2 % 2, size - 7};
            for (int i = 0; i < al.length; i++) for (int j = 0; j < al.length; j++) {
                if (i == 0 && j == 0 || i == 0 && j == al.length - 1 || i == al.length - 1 && j == 0) continue;
                for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) f(al[i] + x, al[j] + y, Math.max(Math.abs(x), Math.abs(y)) != 1);
            }
        }
        format(0);
        if (ver >= 7) { int r = ver; for (int i = 0; i < 12; i++) r = (r << 1) ^ ((r >>> 11) * 0x1F25); int b = ver << 12 | r; for (int i = 0; i < 18; i++) { boolean v = ((b >>> i) & 1) != 0; int x = size - 11 + i % 3, y = i / 3; f(x, y, v); f(y, x, v); } }
    }
    void format(int k) {
        int d = 1 << 3 | k, r = d; for (int i = 0; i < 10; i++) r = (r << 1) ^ ((r >>> 9) * 0x537);
        int b = (d << 10 | r) ^ 0x5412;
        for (int i = 0; i <= 5; i++) f(8, i, g(b, i));
        f(8, 7, g(b, 6)); f(8, 8, g(b, 7)); f(7, 8, g(b, 8));
        for (int i = 9; i < 15; i++) f(14 - i, 8, g(b, i));
        for (int i = 0; i < 8; i++) f(size - 1 - i, 8, g(b, i));
        for (int i = 8; i < 15; i++) f(8, size - 15 + i, g(b, i));
        f(8, size - 8, true);
    }
    static boolean g(int b, int i) { return ((b >>> i) & 1) != 0; }
    void fill(byte[] d) {
        int i = 0;
        for (int r = size - 1; r >= 1; r -= 2) { if (r == 6) r = 5; for (int v = 0; v < size; v++) for (int j = 0; j < 2; j++) { int x = r - j; boolean up = ((r + 1) & 2) == 0; int y = up ? size - 1 - v : v; if (!fn[y][x] && i < d.length * 8) { m[y][x] = ((d[i >> 3] >>> (7 - (i & 7))) & 1) != 0; i++; } } }
    }
    void mask(int k) {
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            boolean v;
            switch (k) { case 0: v = (x + y) % 2 == 0; break; case 1: v = y % 2 == 0; break; case 2: v = x % 3 == 0; break; case 3: v = (x + y) % 3 == 0; break; case 4: v = (x / 3 + y / 2) % 2 == 0; break; case 5: v = x * y % 2 + x * y % 3 == 0; break; case 6: v = (x * y % 2 + x * y % 3) % 2 == 0; break; default: v = ((x + y) % 2 + x * y % 3) % 2 == 0; }
            if (v && !fn[y][x]) m[y][x] ^= true;
        }
    }
    /** 簡化的扣分：只看連續同色和 2x2 色塊，足夠挑出好掃的遮罩。 */
    int penalty() {
        int p = 0;
        for (int a = 0; a < size; a++) for (int t = 0; t < 2; t++) { int run = 0; boolean last = false; for (int b = 0; b < size; b++) { boolean v = t == 0 ? m[a][b] : m[b][a]; if (b > 0 && v == last) { run++; if (run == 5) p += 3; else if (run > 5) p++; } else run = 1; last = v; } }
        for (int y = 0; y + 1 < size; y++) for (int x = 0; x + 1 < size; x++) if (m[y][x] == m[y][x + 1] && m[y][x] == m[y + 1][x] && m[y][x] == m[y + 1][x + 1]) p += 3;
        return p;
    }
}
