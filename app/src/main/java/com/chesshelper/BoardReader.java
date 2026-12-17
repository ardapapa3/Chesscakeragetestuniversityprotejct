// BoardReader.java — Tahtayı ve taşları cihazda piksellerden okur (chess.com yeşil tema)
package com.chesshelper;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public final class BoardReader {

    private static final int N = 32;
    // Geç oyunda az taş var, kare doldurma oranı düşer → eşiği gevşet
    private static final double MAX_SCORE = 48;

    private final List<Character> pieces = new ArrayList<>();
    private final List<short[]> shapes = new ArrayList<>();

    public static final class Board {
        public final int left, top, size;
        Board(int left, int top, int size) { this.left = left; this.top = top; this.size = size; }
    }

    public static final class Reading {
        public final String placement;
        public final boolean flipped;
        Reading(String placement, boolean flipped) { this.placement = placement; this.flipped = flipped; }
    }

    public boolean isCalibrated() { return !shapes.isEmpty(); }

    // ── Tahtayı bul ─────────────────────────────────────────────────────────

    private static final double GRID_FIT = 0.82; // çizgi örneklerinin en az bu kadarı tutmalı
    private Board last;

    // Önce son bulunan yer, sonra tam genişlik tahta (milisaniyeler), olmazsa ayrıntılı arama
    public Board locate(int[] px, int w, int h) {
        if (px == null || w < 160 || h < 160 || (long) w * h > px.length) return null;
        if (last != null && last.left + last.size <= w && last.top + last.size < h
                && gridFit(px, w, h, last.left, last.top, last.size) >= GRID_FIT) return last;
        Board found = findFullWidth(px, w, h);
        if (found == null) found = findBoard(px, w, h);
        last = found;
        return found;
    }

    static Board findFullWidth(int[] px, int w, int h) {
        int size = w - w % 8, left = (w - size) / 2;
        double best = 0;
        int first = -1, end = -1;
        for (int top = 0; top + size <= h; top++) {
            double fit = gridFit(px, w, h, left, top, size);
            if (fit > best + 1e-9) {
                best = fit;
                first = end = top;
            } else if (first >= 0 && top == end + 1 && fit >= best - 1e-9) {
                end = top;
            }
        }
        // Aynı skoru veren aralığın ortası gerçek kenardır
        return best >= GRID_FIT ? new Board(left, (first + end + 1) / 2, size) : null;
    }

    // Yatay kare sınırlarında (ve tahtanın üst/alt kenarında) renk gerçekten değişiyor mu: 0..1
    private static double gridFit(int[] px, int w, int h, int left, int top, int size) {
        int square = size / 8, hit = 0, total = 0;
        for (int line = 0; line <= 8; line++) {
            int y = top + line * square;
            int above = Math.max(0, y - 2), below = Math.min(h - 1, y + 1);
            for (int col = 0; col < 8; col++) {
                for (int k = 0; k < 2; k++) {
                    int x = left + col * square + (k == 0 ? square / 16 : square - 1 - square / 16);
                    int a = px[above * w + x], b = px[below * w + x];
                    int d = Math.abs(((a >> 16) & 255) - ((b >> 16) & 255))
                            + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255))
                            + Math.abs((a & 255) - (b & 255));
                    if (d > 30) hit++;
                    total++;
                }
            }
        }
        return (double) hit / total;
    }

    // Yedek: tahta renginden bağımsız 8x8 dama deseni araması

    public static Board findBoard(int[] px, int w, int h) {
        if (px == null || w < 160 || h < 160 || (long) w * h > px.length) return null;

        // Kare boyutunu ekran genişliğine göre tara. Renk kodu/tema sabit değildir;
        // her adayın 64 karesindeki iç bölgelerin renkleri karşılaştırılır.
        int minSquare = Math.max(24, Math.min(w, h) / 16);
        int maxSquare = Math.min(w, h) / 8;
        int positionStep = Math.max(4, Math.min(w, h) / 90);
        int sizeStep = Math.max(1, Math.min(w, h) / 360);
        Board best = null;
        double bestScore = 0;

        for (int square = minSquare; square <= maxSquare; square += sizeStep) {
            int boardSize = square * 8;
            if (boardSize > w || boardSize > h) continue;
            for (int top = 0; top + boardSize <= h; top += positionStep) {
                for (int left = 0; left + boardSize <= w; left += positionStep) {
                    double score = checkerScore(px, w, left, top, square) + edgeBonus(w, h, left, top, boardSize);
                    if (score > bestScore) {
                        bestScore = score;
                        best = new Board(left, top, boardSize);
                    }
                }
            }
        }
        // Gerçek bir dama tahtasında iki kare tonu arasında belirgin fark bulunmalı.
        if (bestScore < 8.0 || best == null) return null;

        // Kaba taramanın ardından yakın çevrede piksel hassasiyetinde dar arama.
        int coarseSquare = best.size / 8;
        double refinedScore = bestScore;
        Board refined = best;
        for (int square = Math.max(minSquare, coarseSquare - 2);
             square <= Math.min(maxSquare, coarseSquare + 2); square++) {
            int size = square * 8;
            for (int top = Math.max(0, best.top - positionStep);
                 top <= Math.min(h - size, best.top + positionStep); top++) {
                for (int left = Math.max(0, best.left - positionStep);
                     left <= Math.min(w - size, best.left + positionStep); left++) {
                    double score = checkerScore(px, w, left, top, square) + edgeBonus(w, h, left, top, size);
                    if (score > refinedScore) {
                        refinedScore = score;
                        refined = new Board(left, top, size);
                    }
                }
            }
        }
        best = refined;
        int refinedSquare = best.size / 8;
        int alignedTop = alignHorizontalEdge(px, w, h, best.left, best.top, refinedSquare);
        int alignedLeft = alignVerticalEdge(px, w, h, best.left, best.top, refinedSquare);
        // Ufak kaymalar kare içindeki taşlardan etkilenebilir; yalnızca belirgin
        // bir grid-sınırı düzeltmesi bulunduğunda kaba konumu değiştir.
        if (Math.abs(alignedTop - best.top) < Math.max(8, refinedSquare / 8)) alignedTop = best.top;
        if (Math.abs(alignedLeft - best.left) < Math.max(8, refinedSquare / 8)) alignedLeft = best.left;
        best = new Board(alignedLeft, alignedTop, best.size);

        // Birçok mobil satranç tahtası ekranın kenarına kadar uzanır.
        // Tarama adımı nedeniyle bulunan kenar birkaç piksel içeride kalmışsa
        // ekran sınırına oturt; aksi hâlde kare koordinatları kayar.
        int rightGap = w - (best.left + best.size);
        int bottomGap = h - (best.top + best.size);
        if (best.left <= w * 0.02 && rightGap >= 0 && rightGap <= w * 0.04) {
            if (w <= h - best.top) return new Board(0, best.top, w);
        }
        if (best.top <= h * 0.02 && bottomGap >= 0 && bottomGap <= h * 0.04) {
            int edgeSize = h - best.top;
            if (edgeSize <= w - best.left) return new Board(best.left, best.top, edgeSize);
        }
        return best;
    }

    private static int alignHorizontalEdge(int[] px, int w, int h, int left, int top, int square) {
        int radius = Math.max(2, square / 3), bestTop = top;
        double best = -1;
        for (int candidate = Math.max(0, top - radius);
             candidate <= Math.min(h - square * 8, top + radius); candidate++) {
            double score = 0;
            for (int boundary = 1; boundary < 8; boundary++) {
                int y0 = candidate + boundary * square - 1;
                int y1 = y0 + 2;
                if (y0 < 0 || y1 >= h) continue;
                double[] d0 = parityDifference(px, w, left, y0, square, true);
                double[] d1 = parityDifference(px, w, left, y1, square, true);
                for (int c = 0; c < 3; c++) score += Math.abs(d0[c] - d1[c]);
            }
            if (score > best) { best = score; bestTop = candidate; }
        }
        return bestTop;
    }

    private static int alignVerticalEdge(int[] px, int w, int h, int left, int top, int square) {
        int radius = Math.max(2, square / 3), bestLeft = left;
        double best = -1;
        for (int candidate = Math.max(0, left - radius);
             candidate <= Math.min(w - square * 8, left + radius); candidate++) {
            double score = 0;
            for (int boundary = 1; boundary < 8; boundary++) {
                int x0 = candidate + boundary * square - 1;
                int x1 = x0 + 2;
                if (x0 < 0 || x1 >= w) continue;
                double[] d0 = parityDifference(px, w, x0, top, square, false);
                double[] d1 = parityDifference(px, w, x1, top, square, false);
                for (int c = 0; c < 3; c++) score += Math.abs(d0[c] - d1[c]);
            }
            if (score > best) { best = score; bestLeft = candidate; }
        }
        return bestLeft;
    }

    // true: even/odd columns at one scanline; false: even/odd rows at one scanline.
    private static double[] parityDifference(int[] px, int w, int origin, int scan,
                                             int square, boolean horizontal) {
        double[][] sums = new double[2][3];
        int[] offsets = {square / 4, (square * 3) / 4};
        for (int i = 0; i < 8; i++) {
            int group = i & 1;
            for (int offset : offsets) {
                int x = horizontal ? origin + i * square + offset : scan;
                int y = horizontal ? scan : origin + i * square + offset;
                int color = px[y * w + x];
                sums[group][0] += (color >> 16) & 255;
                sums[group][1] += (color >> 8) & 255;
                sums[group][2] += color & 255;
            }
        }
        double[] difference = new double[3];
        for (int c = 0; c < 3; c++) difference[c] = (sums[0][c] - sums[1][c]) / 8.0;
        return difference;
    }

    private static double edgeBonus(int width, int height, int left, int top, int size) {
        int right = width - left - size;
        int bottom = height - top - size;
        // Kenarlara sıfır boşlukla yerleşen mobil tahtalarda doğru kare ölçüsünü seçmeye yardım eder.
        boolean horizontalFit = left <= width * 0.02 && right >= 0 && right <= width * 0.04;
        boolean verticalFit = top <= height * 0.02 && bottom >= 0 && bottom <= height * 0.04;
        return horizontalFit || verticalFit ? 24.0 : 0.0;
    }

    private static double checkerScore(int[] px, int stride, int left, int top, int square) {
        double[][] sums = new double[2][3];
        double[][] squares = new double[2][3];
        int[] counts = new int[2];
        int[] offsets = {square / 4, (square * 3) / 4};

        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                int[] channels = new int[3];
                int k = 0;
                int[] rs = new int[4], gs = new int[4], bs = new int[4];
                for (int oy : offsets) {
                    for (int ox : offsets) {
                        int color = px[(top + row * square + oy) * stride + left + col * square + ox];
                        rs[k] = (color >> 16) & 255;
                        gs[k] = (color >> 8) & 255;
                        bs[k] = color & 255;
                        k++;
                    }
                }
                java.util.Arrays.sort(rs);
                java.util.Arrays.sort(gs);
                java.util.Arrays.sort(bs);
                channels[0] = (rs[1] + rs[2]) / 2;
                channels[1] = (gs[1] + gs[2]) / 2;
                channels[2] = (bs[1] + bs[2]) / 2;
                int parity = (row + col) & 1;
                counts[parity]++;
                for (int c = 0; c < 3; c++) {
                    sums[parity][c] += channels[c];
                    squares[parity][c] += channels[c] * channels[c];
                }
            }
        }

        double distance2 = 0, variance = 0;
        for (int c = 0; c < 3; c++) {
            double m0 = sums[0][c] / counts[0], m1 = sums[1][c] / counts[1];
            double delta = m0 - m1;
            distance2 += delta * delta;
            double v0 = Math.max(0, squares[0][c] / counts[0] - m0 * m0);
            double v1 = Math.max(0, squares[1][c] / counts[1] - m1 * m1);
            variance += Math.sqrt(v0) + Math.sqrt(v1);
        }
        return Math.sqrt(distance2) - 0.18 * variance;
    }

    // ── Kare örnekleme ──────────────────────────────────────────────────────

    private static short[] sample(int[] px, int w, Board board, int row, int col) {
        float s = board.size / 8f;
        float x0 = board.left + col * s, y0 = board.top + row * s;

        float[][] edge = {{.5f,.03f},{.03f,.5f},{.97f,.5f},{.8f,.04f},{.04f,.8f},{.96f,.2f},{.2f,.96f}};
        int[] r = new int[edge.length], g = new int[edge.length], b = new int[edge.length];
        for (int i = 0; i < edge.length; i++) {
            int c = px[(int) (y0 + edge[i][1] * s) * w + (int) (x0 + edge[i][0] * s)];
            r[i] = (c >> 16) & 255; g[i] = (c >> 8) & 255; b[i] = c & 255;
        }
        java.util.Arrays.sort(r); java.util.Arrays.sort(g); java.util.Arrays.sort(b);
        int br = r[r.length / 2], bg = g[g.length / 2], bb = b[b.length / 2];

        short[] out = new short[N * N];
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                float fx = .06f + .88f * (i + .5f) / N, fy = .06f + .88f * (j + .5f) / N;
                int c = px[(int) (y0 + fy * s) * w + (int) (x0 + fx * s)];
                int cr = (c >> 16) & 255, cg = (c >> 8) & 255, cb = c & 255;
                int d = (cr - br) * (cr - br) + (cg - bg) * (cg - bg) + (cb - bb) * (cb - bb);
                boolean label = (fx < .22f && fy < .25f) || (fx > .78f && fy > .75f);
                out[j * N + i] = label || d < 25 * 25 ? -1 : (short) ((cr * 3 + cg * 6 + cb) / 10);
            }
        }
        return out;
    }

    private static boolean isEmpty(short[] shape) {
        int dark = 0;
        for (short v : shape) if (v >= 0 && v < 100) dark++;
        return dark < N * N / 25;
    }

    private static double brightness(short[] shape) {
        long sum = 0;
        int n = 0;
        for (short v : shape) if (v >= 0) { sum += v; n++; }
        return n == 0 ? 0 : (double) sum / n;
    }

    private static int labelInk(int[] px, int w, Board board, int row) {
        float s = board.size / 8f;
        int x0 = board.left, y0 = (int) (board.top + row * s);
        int bg = px[(y0 + (int) (s * .5f)) * w + x0 + (int) (s * .03f)];
        int ink = 0;
        for (int y = y0 + (int) (s * .05f); y < y0 + (int) (s * .28f); y++) {
            for (int x = x0 + (int) (s * .02f); x < x0 + (int) (s * .15f); x++) {
                int c = px[y * w + x];
                if (Math.abs(((c >> 8) & 255) - ((bg >> 8) & 255)) > 30) ink++;
            }
        }
        return ink;
    }

    // ── Kalibrasyon ──────────────────────────────────────────────────────────

    public boolean calibrate(int[] px, int w, Board board) {
        short[][] squares = new short[64][];
        for (int i = 0; i < 64; i++) {
            squares[i] = sample(px, w, board, i / 8, i % 8);
            boolean shouldBeEmpty = i >= 16 && i < 48;
            if (isEmpty(squares[i]) != shouldBeEmpty) return false;
        }
        double top = 0, bottom = 0;
        for (int i = 0; i < 16; i++) {
            top += brightness(squares[i]);
            bottom += brightness(squares[48 + i]);
        }
        boolean flipped = top > bottom;

        String start = "rnbqkbnrpppppppp................................PPPPPPPPRNBQKBNR";
        pieces.clear();
        shapes.clear();
        for (int i = 0; i < 64; i++) {
            char p = start.charAt(flipped ? 63 - i : i);
            if (p != '.') add(p, squares[i]);
        }
        return true;
    }

    void add(char piece, short[] shape) {
        pieces.add(piece);
        shapes.add(shape);
    }

    void learn(char piece, int[] px, int w, Board board, int row, int col) {
        add(piece, sample(px, w, board, row, col));
    }

    // ── Okuma ───────────────────────────────────────────────────────────────

    public Reading read(int[] px, int w, Board board, boolean playWhite) {
        char[] squares = new char[64];
        for (int i = 0; i < 64; i++) {
            short[] shape = sample(px, w, board, i / 8, i % 8);
            squares[i] = '.';
            if (isEmpty(shape)) continue;

            double best = Double.MAX_VALUE;
            char bestPiece = '.';
            for (int t = 0; t < shapes.size(); t++) {
                double score = difference(shape, shapes.get(t));
                // Birkaç piksellik kaymayı tolere et
                for (int dy = -1; dy <= 1 && score > 12; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx != 0 || dy != 0) score = Math.min(score, difference(shape, shapes.get(t), dx, dy));
                    }
                }
                if (score < best) {
                    best = score;
                    bestPiece = pieces.get(t);
                }
            }
            // Tek bir taşı bile atlamak motora veziri astırabilir: emin değilsek okuma
            if (best > MAX_SCORE) return null;
            squares[i] = bestPiece;
        }

        // Yön, seçilen renkten: kendi rengin altta. Parlaklıktan tahmin oyun sonunda tahtayı ters çeviriyordu
        boolean flipped = !playWhite;

        StringBuilder out = new StringBuilder();
        for (int row = 0; row < 8; row++) {
            int empty = 0;
            for (int col = 0; col < 8; col++) {
                int i = row * 8 + col;
                char p = squares[flipped ? 63 - i : i];
                if (p == '.') { empty++; continue; }
                if (empty > 0) out.append(empty);
                empty = 0;
                out.append(p);
            }
            if (empty > 0) out.append(empty);
            if (row < 7) out.append('/');
        }
        return new Reading(out.toString(), flipped);
    }

    private static double difference(short[] a, short[] b, int dx, int dy) {
        short[] moved = new short[N * N];
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                int x = i + dx, y = j + dy;
                moved[j * N + i] = x < 0 || x >= N || y < 0 || y >= N ? -1 : a[y * N + x];
            }
        }
        return difference(moved, b);
    }

    private static double difference(short[] a, short[] b) {
        long sum = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] < 0 && b[i] < 0) continue;
            sum += a[i] < 0 || b[i] < 0 ? 90 : Math.abs(a[i] - b[i]);
        }
        return (double) sum / a.length;
    }

    // ── Kaydet / yükle ──────────────────────────────────────────────────────

    public void save(OutputStream stream) throws IOException {
        DataOutputStream out = new DataOutputStream(stream);
        out.writeInt(shapes.size());
        for (int t = 0; t < shapes.size(); t++) {
            out.writeChar(pieces.get(t));
            for (short v : shapes.get(t)) out.writeShort(v);
        }
        out.flush();
    }

    public void load(InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(stream);
        int count = in.readInt();
        pieces.clear();
        shapes.clear();
        for (int t = 0; t < count; t++) {
            char piece = in.readChar();
            short[] shape = new short[N * N];
            for (int i = 0; i < shape.length; i++) shape[i] = in.readShort();
            add(piece, shape);
        }
    }
}
