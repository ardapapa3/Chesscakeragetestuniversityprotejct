// MoveGen.java — Yasal hamle üretimi; "taş asma" hatası ve şah kontrolü için
package com.chesshelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

final class MoveGen {

    private static final int[][] KNIGHT = {{1,2},{2,1},{-1,2},{-2,1},{1,-2},{2,-1},{-1,-2},{-2,-1}};
    private static final int[][] LINES = {{1,0},{-1,0},{0,1},{0,-1}};
    private static final int[][] DIAGS = {{1,1},{1,-1},{-1,1},{-1,-1}};
    private static final int[][] ALL = {{1,0},{-1,0},{0,1},{0,-1},{1,1},{1,-1},{-1,1},{-1,-1}};

    private final char[] b = new char[64]; // 0 = a8
    private boolean white;
    private String castling;
    private int ep = -1;

    private MoveGen() {}

    MoveGen(String fen) {
        String[] f = fen.trim().split("\\s+");
        int s = 0;
        for (char ch : f[0].toCharArray()) {
            if (ch >= '1' && ch <= '8') s += ch - '0';
            else if (ch != '/') b[s++] = ch;
        }
        white = f[1].equals("w");
        castling = f[2];
        if (!f[3].equals("-")) ep = square(f[3]);
    }

    private static int square(String s) {
        return ('8' - s.charAt(1)) * 8 + s.charAt(0) - 'a';
    }

    private static String name(int s) {
        return "" + (char) ('a' + s % 8) + (char) ('8' - s / 8);
    }

    private static boolean own(char p, boolean w) {
        return p != 0 && Character.isUpperCase(p) == w;
    }

    private char at(int r, int c) {
        return r < 0 || r > 7 || c < 0 || c > 7 ? 0 : b[r * 8 + c];
    }

    boolean attacked(int s, boolean byWhite) {
        int r = s / 8, c = s % 8;
        char p = byWhite ? 'P' : 'p', n = byWhite ? 'N' : 'n', k = byWhite ? 'K' : 'k';
        int pr = byWhite ? r + 1 : r - 1;
        if (at(pr, c - 1) == p || at(pr, c + 1) == p) return true;
        for (int[] d : KNIGHT) if (at(r + d[0], c + d[1]) == n) return true;
        for (int[] d : ALL) {
            if (at(r + d[0], c + d[1]) == k) return true;
            char slider = d[0] == 0 || d[1] == 0 ? 'r' : 'b';
            for (int y = r + d[0], x = c + d[1]; y >= 0 && y < 8 && x >= 0 && x < 8; y += d[0], x += d[1]) {
                char q = b[y * 8 + x];
                if (q == 0) continue;
                if (own(q, byWhite)) {
                    char t = Character.toLowerCase(q);
                    if (t == 'q' || t == slider) return true;
                }
                break;
            }
        }
        return false;
    }

    private boolean kingAttacked(boolean w) {
        char k = w ? 'K' : 'k';
        for (int s = 0; s < 64; s++) if (b[s] == k) return attacked(s, !w);
        return false;
    }

    boolean inCheck() { return kingAttacked(white); }

    private void pseudo(List<String> out) {
        for (int s = 0; s < 64; s++) {
            char p = b[s];
            if (!own(p, white)) continue;
            int r = s / 8, c = s % 8;
            char t = Character.toLowerCase(p);
            if (t == 'p') {
                int dir = white ? -1 : 1, y = r + dir;
                if (y < 0 || y > 7) continue;
                if (b[y * 8 + c] == 0) {
                    pawnMove(out, s, y * 8 + c);
                    if (r == (white ? 6 : 1) && b[(y + dir) * 8 + c] == 0) {
                        out.add(name(s) + name((y + dir) * 8 + c));
                    }
                }
                for (int x : new int[]{c - 1, c + 1}) {
                    if (x < 0 || x > 7) continue;
                    int to = y * 8 + x;
                    if (own(b[to], !white) || to == ep) pawnMove(out, s, to);
                }
            } else if (t == 'n' || t == 'k') {
                for (int[] d : t == 'n' ? KNIGHT : ALL) {
                    int y = r + d[0], x = c + d[1];
                    if (y >= 0 && y < 8 && x >= 0 && x < 8 && !own(b[y * 8 + x], white)) {
                        out.add(name(s) + name(y * 8 + x));
                    }
                }
                if (t == 'k') castles(out, s);
            } else {
                for (int[] d : t == 'r' ? LINES : t == 'b' ? DIAGS : ALL) {
                    for (int y = r + d[0], x = c + d[1]; y >= 0 && y < 8 && x >= 0 && x < 8; y += d[0], x += d[1]) {
                        char q = b[y * 8 + x];
                        if (own(q, white)) break;
                        out.add(name(s) + name(y * 8 + x));
                        if (q != 0) break;
                    }
                }
            }
        }
    }

    private void pawnMove(List<String> out, int from, int to) {
        if (to / 8 == 0 || to / 8 == 7) {
            for (char c : new char[]{'q', 'r', 'b', 'n'}) out.add(name(from) + name(to) + c);
        } else {
            out.add(name(from) + name(to));
        }
    }

    private void castles(List<String> out, int s) {
        if (s != (white ? 60 : 4) || attacked(s, !white)) return;
        char rook = white ? 'R' : 'r';
        if (castling.indexOf(white ? 'K' : 'k') >= 0 && b[s + 3] == rook && b[s + 1] == 0 && b[s + 2] == 0
                && !attacked(s + 1, !white) && !attacked(s + 2, !white)) {
            out.add(name(s) + name(s + 2));
        }
        if (castling.indexOf(white ? 'Q' : 'q') >= 0 && b[s - 4] == rook && b[s - 1] == 0 && b[s - 2] == 0
                && b[s - 3] == 0 && !attacked(s - 1, !white) && !attacked(s - 2, !white)) {
            out.add(name(s) + name(s - 2));
        }
    }

    private MoveGen after(String m) {
        MoveGen n = new MoveGen();
        System.arraycopy(b, 0, n.b, 0, 64);
        n.white = !white;
        int from = square(m.substring(0, 2)), to = square(m.substring(2, 4));
        char p = n.b[from];
        char t = Character.toLowerCase(p);
        if (t == 'p' && to == ep) n.b[to + (white ? 8 : -8)] = 0;
        n.b[from] = 0;
        n.b[to] = m.length() > 4 ? (white ? Character.toUpperCase(m.charAt(4)) : m.charAt(4)) : p;
        if (t == 'p' && Math.abs(to - from) == 16) n.ep = (from + to) / 2;
        if (t == 'k' && Math.abs(to - from) == 2) {
            int rookFrom = to > from ? from + 3 : from - 4;
            n.b[(from + to) / 2] = n.b[rookFrom];
            n.b[rookFrom] = 0;
        }
        String rights = castling;
        for (int s : new int[]{from, to}) {
            if (s == 60) rights = rights.replace("K", "").replace("Q", "");
            if (s == 4) rights = rights.replace("k", "").replace("q", "");
            if (s == 63) rights = rights.replace("K", "");
            if (s == 56) rights = rights.replace("Q", "");
            if (s == 7) rights = rights.replace("k", "");
            if (s == 0) rights = rights.replace("q", "");
        }
        n.castling = rights;
        return n;
    }

    List<String> legal() {
        List<String> all = new ArrayList<>(), out = new ArrayList<>();
        pseudo(all);
        for (String m : all) if (!after(m).kingAttacked(white)) out.add(m);
        return out;
    }

    long perft(int depth) {
        if (depth == 0) return 1;
        long n = 0;
        for (String m : legal()) n += after(m).perft(depth - 1);
        return n;
    }

    // Hamleden sonra rakip, sıradaki tarafın vezirini hemen alabiliyor mu (vezir değişimi hariç)
    boolean dropsQueen(String m) {
        if (Character.toLowerCase(b[square(m.substring(2, 4))]) == 'q') return false;
        MoveGen next = after(m);
        for (String reply : next.legal()) {
            if (next.b[square(reply.substring(2, 4))] == (white ? 'Q' : 'q')) return true;
        }
        return false;
    }

    // En az 300'lük bir taşı, rakibin saldırdığı ve savunulmayan kareye koy (matta kalmadan)
    String hangingBlunder(Random rng) {
        List<String> moves = legal();
        Collections.shuffle(moves, rng);
        for (String m : moves.subList(0, Math.min(18, moves.size()))) {
            if (Character.toLowerCase(b[square(m.substring(0, 2))]) == 'k') continue;
            MoveGen next = after(m);
            List<String> replies = next.legal();
            if (replies.isEmpty()) continue; // mat veya pat
            boolean mated = false;
            for (String reply : replies) {
                MoveGen end = next.after(reply);
                if (end.inCheck() && end.legal().isEmpty()) {
                    mated = true;
                    break;
                }
            }
            if (mated) continue;
            int to = square(m.substring(2, 4));
            char t = Character.toLowerCase(next.b[to]);
            if (t != 'n' && t != 'b' && t != 'r') continue;
            if (next.attacked(to, !white) && !next.attacked(to, white)) return m;
        }
        return null;
    }
}
