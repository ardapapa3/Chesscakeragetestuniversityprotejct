// ScreenSignature.java — Bot ekranının alt buton çubuğunu hatırlar
package com.chesshelper;

public final class ScreenSignature {

    private static final int COLS = 270, ROWS = 48;
    private static final double MAX_DIFFERENCE = 1.5;

    private ScreenSignature() {}

    // Tahtanın altındaki buton çubuğundan gri tonlu örnek
    public static byte[] of(int[] px, int w, int h, BoardReader.Board board) {
        int below = h - (board.top + board.size);
        int top = board.top + board.size + (int) (below * .50f);
        int bottom = board.top + board.size + (int) (below * .76f);
        byte[] out = new byte[COLS * ROWS];
        for (int j = 0; j < ROWS; j++) {
            int y = top + (bottom - top) * j / ROWS;
            for (int i = 0; i < COLS; i++) {
                int c = px[y * w + w * i / COLS];
                out[j * COLS + i] = (byte) ((((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255)) / 10);
            }
        }
        return out;
    }

    public static double difference(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) return 255;
        long sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs((a[i] & 255) - (b[i] & 255));
        return (double) sum / a.length;
    }

    public static boolean matches(byte[] a, byte[] b) {
        return difference(a, b) < MAX_DIFFERENCE;
    }
}
