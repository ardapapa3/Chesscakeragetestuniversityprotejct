// ChessRules.java — Gemini'den gelen taş dizilimini Stockfish'e vermeden önce kontrol et
package com.chesshelper;

public final class ChessRules {

    private ChessRules() {}

    // Seçilen renge göre FEN kur. Dizilim geçersizse null (geçersiz FEN Stockfish'i çökertir).
    public static String buildFen(String raw, boolean white) {
        if (raw == null) return null;
        String[] fields = raw.trim().split("\\s+");
        char[][] board = parse(fields[0]);
        if (board == null) return null;

        int whiteKings = 0, blackKings = 0;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                char p = board[r][c];
                if (p == 'K') whiteKings++;
                if (p == 'k') blackKings++;
                if ((p == 'p' || p == 'P') && (r == 0 || r == 7)) return null;
            }
        }
        if (whiteKings != 1 || blackKings != 1) return null;

        // Sırası olmayan tarafın şahı tehdit altında olamaz
        if (kingAttacked(board, !white)) return null;

        // Rok hakkı: şah ve kale başlangıç karesindeyse
        String castling = "";
        if (board[7][4] == 'K') {
            if (board[7][7] == 'R') castling += "K";
            if (board[7][0] == 'R') castling += "Q";
        }
        if (board[0][4] == 'k') {
            if (board[0][7] == 'r') castling += "k";
            if (board[0][0] == 'r') castling += "q";
        }
        if (castling.isEmpty()) castling = "-";

        return fields[0] + (white ? " w " : " b ") + castling + " - 0 1";
    }

    // Motorun hamlesi FEN ile tutarlı mı: çıkış karesinde sırası gelen tarafın taşı var, varış karesinde kendi taşı yok.
    // Yasal olma garantisini motor verir; bu yalnızca bozuk çıktıya karşı ucuz bir ek kontrol.
    public static boolean isMoveSane(String fen, String move) {
        if (fen == null || move == null || move.length() < 4) return false;
        String[] fields = fen.trim().split("\\s+");
        if (fields.length < 2) return false;
        char[][] board = parse(fields[0]);
        if (board == null) return false;
        boolean white = fields[1].equals("w");

        int fc = move.charAt(0) - 'a', fr = '8' - move.charAt(1);
        int tc = move.charAt(2) - 'a', tr = '8' - move.charAt(3);
        if (fc < 0 || fc > 7 || fr < 0 || fr > 7 || tc < 0 || tc > 7 || tr < 0 || tr > 7) return false;
        if (fc == tc && fr == tr) return false;

        char from = board[fr][fc], to = board[tr][tc];
        if (from == 0 || Character.isUpperCase(from) != white) return false;
        return to == 0 || Character.isUpperCase(to) != white;
    }

    private static char[][] parse(String placement) {
        String[] ranks = placement.split("/", -1);
        if (ranks.length != 8) return null;
        char[][] board = new char[8][8];
        for (int r = 0; r < 8; r++) {
            int c = 0;
            for (char ch : ranks[r].toCharArray()) {
                if (ch >= '1' && ch <= '8') {
                    c += ch - '0';
                } else if ("pnbrqkPNBRQK".indexOf(ch) >= 0 && c < 8) {
                    board[r][c++] = ch;
                } else {
                    return null;
                }
            }
            if (c != 8) return null;
        }
        return board;
    }

    private static boolean kingAttacked(char[][] b, boolean whiteKing) {
        char king = whiteKing ? 'K' : 'k';
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (b[r][c] == king) return attacked(b, r, c, !whiteKing);
            }
        }
        return false;
    }

    private static boolean attacked(char[][] b, int r, int c, boolean byWhite) {
        // Piyon: beyaz piyon aşağıdan (r+1), siyah piyon yukarıdan (r-1) saldırır
        int pr = byWhite ? r + 1 : r - 1;
        if (is(b, pr, c - 1, 'p', byWhite) || is(b, pr, c + 1, 'p', byWhite)) return true;

        int[][] knight = {{1,2},{2,1},{-1,2},{-2,1},{1,-2},{2,-1},{-1,-2},{-2,-1}};
        for (int[] d : knight) {
            if (is(b, r + d[0], c + d[1], 'n', byWhite)) return true;
        }

        for (int dr = -1; dr <= 1; dr++) {
            for (int dc = -1; dc <= 1; dc++) {
                if (dr == 0 && dc == 0) continue;
                if (is(b, r + dr, c + dc, 'k', byWhite)) return true;
                char slider = (dr == 0 || dc == 0) ? 'r' : 'b';
                int y = r + dr, x = c + dc;
                while (y >= 0 && y < 8 && x >= 0 && x < 8) {
                    if (b[y][x] != 0) {
                        if (is(b, y, x, slider, byWhite) || is(b, y, x, 'q', byWhite)) return true;
                        break;
                    }
                    y += dr;
                    x += dc;
                }
            }
        }
        return false;
    }

    private static boolean is(char[][] b, int r, int c, char type, boolean white) {
        if (r < 0 || r > 7 || c < 0 || c > 7) return false;
        return b[r][c] == (white ? Character.toUpperCase(type) : type);
    }
}
