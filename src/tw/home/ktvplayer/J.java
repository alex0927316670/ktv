package tw.home.ktvplayer;

import java.util.*;

/** 夠用的 JSON：輸出字串、讀一層的物件。 */
class J {
    static String s(Map<String, String> m, String k) { String v = m.get(k); return v == null ? "" : v; }
    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) { if (c == '"' || c == '\\') b.append('\\').append(c); else if (c < 32 || c == 0x2028 || c == 0x2029) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
        return b.append('"').toString();
    }
    static Map<String, String> parse(String t) {
        Map<String, String> m = new HashMap<>();
        int[] i = {0};
        ws(t, i);
        if (at(t, i) != '{') return m;
        i[0]++;
        while (true) {
            ws(t, i);
            if (at(t, i) == ',') { i[0]++; continue; }
            if (at(t, i) != '"') return m;
            String k = str(t, i);
            ws(t, i);
            if (at(t, i) != ':') return m;
            i[0]++;
            ws(t, i);
            if (at(t, i) == '"') m.put(k, str(t, i));
            else { int a = i[0], deep = 0; // 裡面還有一層 {} 或 [] 時整段跳過，後面的欄位才讀得到
                while (i[0] < t.length()) { char c = t.charAt(i[0]); if (c == '"') { str(t, i); continue; } if (c == '{' || c == '[') deep++; else if (deep == 0 && (c == ',' || c == '}')) break; else if (c == '}' || c == ']') deep--; i[0]++; } String v = t.substring(a, i[0]).trim(); if (!v.equals("null")) m.put(k, v); }
        }
    }
    static char at(String t, int[] i) { return i[0] < t.length() ? t.charAt(i[0]) : 0; }
    static void ws(String t, int[] i) { while (i[0] < t.length() && t.charAt(i[0]) <= ' ') i[0]++; }
    static String str(String t, int[] i) {
        StringBuilder b = new StringBuilder();
        for (i[0]++; i[0] < t.length(); i[0]++) {
            char c = t.charAt(i[0]);
            if (c == '"') { i[0]++; break; }
            if (c != '\\') { b.append(c); continue; }
            c = at(t, new int[]{++i[0]});
            if (c == 'u' && i[0] + 4 < t.length()) { try { b.append((char) Integer.parseInt(t.substring(i[0] + 1, i[0] + 5), 16)); } catch (Exception e) { } i[0] += 4; }
            else b.append(c == 'n' ? '\n' : c == 't' ? '\t' : c == 'r' ? '\r' : c == 'b' || c == 'f' ? ' ' : c);
        }
        return b.toString();
    }
}
