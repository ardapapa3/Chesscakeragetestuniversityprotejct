// ArrowView.java — En iyi hamleyi gökkuşağı okla gösterir.
package com.chesshelper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

public class ArrowView extends View {

    private static final long RAINBOW_PERIOD_MS = 1500;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RectF board;
    private String move, altMove;
    private boolean flipped, mistake;

    public ArrowView(Context context) {
        super(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.MITER);
        head.setStyle(Paint.Style.FILL);
    }

    // board: ekran pikseli, move: "e2e4", altMove: ikinci hamle ya da null (sarı ok çizilmez), flipped: siyah altta
    public void show(RectF board, String move, String altMove, boolean flipped, boolean mistake) {
        this.mistake = mistake;
        this.board = board;
        this.move = move;
        this.altMove = altMove;
        this.flipped = flipped;
        invalidate();
    }

    public void clear() {
        move = null;
        altMove = null;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (move == null || board == null) return;

        int[] offset = new int[2];
        getLocationOnScreen(offset);

        ArrowGeometry.Pair arrows = ArrowGeometry.layout(move, altMove,
                board.left - offset[0], board.top - offset[1], board.width() / 8f, flipped);

        if (arrows.best != null) {
            drawRainbow(canvas, arrows.best);
            postInvalidateOnAnimation(); // renk akışı için sürekli yeniden çiz
        }
    }

    // Rengi ok boyunca akan, ana ok
    private void drawRainbow(Canvas canvas, ArrowGeometry.Shape s) {
        float phase = (SystemClock.uptimeMillis() % RAINBOW_PERIOD_MS) / (float) RAINBOW_PERIOD_MS;
        int[] colors = new int[7];
        float[] hsv = {0, 1f, 1f};
        for (int i = 0; i < colors.length; i++) {
            hsv[0] = (i * 60f + phase * 360f) % 360f;
            colors[i] = Color.HSVToColor(hsv);
        }
        float x0 = s.pts[0], y0 = s.pts[1];
        Shader rainbow = new LinearGradient(x0, y0, s.tipX, s.tipY, colors, null, Shader.TileMode.CLAMP);

        line.setShader(rainbow);
        line.setAlpha(255);
        line.setStrokeWidth(s.strokeWidth);
        head.setShader(rainbow);
        head.setAlpha(255);
        canvas.drawPath(body(s), line);
        canvas.drawPath(tip(s), head);
        line.setShader(null);
        head.setShader(null);
    }

    private static Path body(ArrowGeometry.Shape s) {
        Path path = new Path();
        path.moveTo(s.pts[0], s.pts[1]);
        for (int i = 2; i + 1 < s.pts.length; i += 2) path.lineTo(s.pts[i], s.pts[i + 1]);
        return path;
    }

    private static Path tip(ArrowGeometry.Shape s) {
        Path tip = new Path();
        tip.moveTo(s.tipX, s.tipY);
        tip.lineTo(s.leftX, s.leftY);
        tip.lineTo(s.rightX, s.rightY);
        tip.close();
        return tip;
    }

}
