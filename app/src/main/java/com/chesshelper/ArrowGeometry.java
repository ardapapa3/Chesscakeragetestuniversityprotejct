// ArrowGeometry.java — Hamle oklarının geometrisi: kare merkezleri, at için L yolu, iki okun çakışma kontrolü
// Android'e bağımlı değildir (yalnızca float hesabı); ArrowView yalnızca çizer.
package com.chesshelper;

public final class ArrowGeometry {

    private static final float SECOND_SCALE = 0.8f;   // iki ok da aynı boyutta
    private static final float SHIFT = 0.16f;         // çakışmada her ok kare boyunun bu kadarı yana kayar
    private static final float SAMPLE_STEP = 0.08f;   // çakışma örnekleme adımı (kare boyu)
    private static final float SHARED_END_RADIUS = 0.5f; // ortak kare merkezi çevresi çakışma sayılmaz
    private static final int OVERLAP_SAMPLES = 4;     // bu kadar örnek üst üste ise okların karıştığı kabul edilir
    private static final float PARALLEL_COS = 0.866f; // ~30°: daha dik kesişen oklar karışmış sayılmaz

    private ArrowGeometry() {}

    public static final class Shape {
        public final float[] pts;       // x0,y0,x1,y1,...: gövde, ok başının tabanında biter
        public final float tipX, tipY, leftX, leftY, rightX, rightY;
        public final float strokeWidth;

        Shape(float[] pts, float tipX, float tipY, float leftX, float leftY,
              float rightX, float rightY, float strokeWidth) {
            this.pts = pts;
            this.tipX = tipX; this.tipY = tipY;
            this.leftX = leftX; this.leftY = leftY;
            this.rightX = rightX; this.rightY = rightY;
            this.strokeWidth = strokeWidth;
        }

        Shape shifted(float dx, float dy) {
            float[] p = pts.clone();
            for (int i = 0; i < p.length; i += 2) {
                p[i] += dx;
                p[i + 1] += dy;
            }
            return new Shape(p, tipX + dx, tipY + dy, leftX + dx, leftY + dy,
                    rightX + dx, rightY + dy, strokeWidth);
        }

        // gövde + uç noktası: çakışma ölçümünde ok boyunun tamamı
        float[] fullPath() {
            float[] p = new float[pts.length + 2];
            System.arraycopy(pts, 0, p, 0, pts.length);
            p[pts.length] = tipX;
            p[pts.length + 1] = tipY;
            return p;
        }
    }

    public static final class Pair {
        public final Shape best;
        public final Shape alt; // null: ikinci ok çizilmez
        Pair(Shape best, Shape alt) { this.best = best; this.alt = alt; }
    }

    // left/top/size: tahtanın çizim alanındaki sol-üst köşesi ve kenar uzunluğu; flipped: siyah altta
    public static float centerX(char file, float left, float size, boolean flipped) {
        int col = file - 'a';
        if (flipped) col = 7 - col;
        return left + (col + 0.5f) * size;
    }

    public static float centerY(char rank, float top, float size, boolean flipped) {
        int row = '8' - rank;
        if (flipped) row = 7 - row;
        return top + (row + 0.5f) * size;
    }

    private static boolean validSquares(String m) {
        return m != null && m.length() >= 4
                && m.charAt(0) >= 'a' && m.charAt(0) <= 'h' && m.charAt(2) >= 'a' && m.charAt(2) <= 'h'
                && m.charAt(1) >= '1' && m.charAt(1) <= '8' && m.charAt(3) >= '1' && m.charAt(3) <= '8'
                && !m.regionMatches(0, m, 2, 2);
    }

    // Geçersiz hamle için null
    public static Shape build(String move, float left, float top, float size, boolean flipped, float scale) {
        if (!validSquares(move)) return null;
        float x1 = centerX(move.charAt(0), left, size, flipped);
        float y1 = centerY(move.charAt(1), top, size, flipped);
        float x2 = centerX(move.charAt(2), left, size, flipped);
        float y2 = centerY(move.charAt(3), top, size, flipped);

        // At hamlesi L şeklinde: önce uzun kenar, sonra kısa kenar
        float bendX = x1, bendY = y1;
        int files = Math.abs(move.charAt(2) - move.charAt(0));
        int ranks = Math.abs(move.charAt(3) - move.charAt(1));
        if (files * ranks == 2) {
            if (files == 2) bendX = x2; else bendY = y2;
        }

        float dx = x2 - bendX, dy = y2 - bendY;
        float length = (float) Math.hypot(dx, dy);
        float ux = dx / length, uy = dy / length;
        float headLength = size * 0.45f * scale, headHalf = size * 0.3f * scale;
        float baseX = x2 - ux * headLength, baseY = y2 - uy * headLength;

        float[] pts = (bendX != x1 || bendY != y1)
                ? new float[]{x1, y1, bendX, bendY, baseX, baseY}
                : new float[]{x1, y1, baseX, baseY};
        return new Shape(pts, x2, y2,
                baseX - uy * headHalf, baseY + ux * headHalf,
                baseX + uy * headHalf, baseY - ux * headHalf,
                size * 0.18f * scale);
    }

    // Birinci (kırmızı) ve ikinci (sarı) ok. İkinci hamle yoksa, geçersizse veya birinciyle aynı karelerse alt = null.
    // Oklar aynı doğrultuda üst üste biniyorsa ikisi zıt yönlere kaydırılır; çaprazlaşan oklar kaydırılmaz.
    public static Pair layout(String best, String alt, float left, float top, float size, boolean flipped) {
        Shape red = build(best, left, top, size, flipped, SECOND_SCALE);
        if (red == null) return new Pair(null, null);
        if (alt == null || alt.regionMatches(0, best, 0, 4)) return new Pair(red, null);
        Shape yellow = build(alt, left, top, size, flipped, SECOND_SCALE);
        if (yellow == null) return new Pair(red, null);

        boolean sameFrom = alt.regionMatches(0, best, 0, 2);
        boolean sameTo = alt.regionMatches(2, best, 2, 2);
        if (overlaps(red, yellow, size, sameFrom, sameTo)) {
            float vx = red.tipX - red.pts[0], vy = red.tipY - red.pts[1];
            float len = (float) Math.hypot(vx, vy);
            float nx = -vy / len * SHIFT * size, ny = vx / len * SHIFT * size;
            red = red.shifted(nx, ny);
            yellow = yellow.shifted(-nx, -ny);
        }
        return new Pair(red, yellow);
    }

    static boolean overlaps(Shape red, Shape yellow, float size, boolean sameFrom, boolean sameTo) {
        float[] a = red.fullPath(), b = yellow.fullPath();
        float touch = (red.strokeWidth + yellow.strokeWidth) / 2f;
        float excl = SHARED_END_RADIUS * size;
        float step = SAMPLE_STEP * size;
        int count = 0;
        for (int i = 0; i + 3 < b.length; i += 2) {
            float sx = b[i], sy = b[i + 1], ex = b[i + 2], ey = b[i + 3];
            float segLen = (float) Math.hypot(ex - sx, ey - sy);
            int n = Math.max(1, (int) (segLen / step));
            for (int k = 0; k <= n; k++) {
                float px = sx + (ex - sx) * k / n, py = sy + (ey - sy) * k / n;
                if (sameFrom && Math.hypot(px - b[0], py - b[1]) < excl) continue;
                if (sameTo && Math.hypot(px - yellow.tipX, py - yellow.tipY) < excl) continue;
                int seg = nearestSegment(px, py, a);
                float ax = a[seg + 2] - a[seg], ay = a[seg + 3] - a[seg + 1];
                float bx = ex - sx, by = ey - sy;
                float cos = Math.abs(ax * bx + ay * by)
                        / ((float) Math.hypot(ax, ay) * (float) Math.hypot(bx, by));
                if (cos >= PARALLEL_COS && distanceToSegment(px, py, a, seg) < touch) count++;
            }
        }
        return count >= OVERLAP_SAMPLES;
    }

    // p dizisindeki en yakın doğru parçasının başlangıç indeksi
    private static int nearestSegment(float px, float py, float[] p) {
        int best = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i + 3 < p.length; i += 2) {
            float d = distanceToSegment(px, py, p, i);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    private static float distanceToSegment(float px, float py, float[] p, int i) {
        float ax = p[i], ay = p[i + 1], bx = p[i + 2], by = p[i + 3];
        float vx = bx - ax, vy = by - ay;
        float len2 = vx * vx + vy * vy;
        float t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * vx + (py - ay) * vy) / len2));
        return (float) Math.hypot(px - (ax + t * vx), py - (ay + t * vy));
    }
}
