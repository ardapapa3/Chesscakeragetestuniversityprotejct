// OverlayService.java — Foreground servis: ekran yakala, Stockfish çalıştır, overlay göster
package com.chesshelper;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.view.SurfaceControl;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import androidx.core.app.NotificationCompat;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class OverlayService extends Service {

    private static final String CHANNEL_ID = "ragechess_channel";
    private static boolean running = false;

    private WindowManager windowManager;
    private View overlayView;
    private TextView tvMove, tvEval;
    private TextView btnCapture;
    private TextView btnWhite, btnBlack;
    private ArrowView arrowView;
    private volatile boolean playWhite = true;
    private static final int ANALYSIS_TIME_MS = 5000;
    private final Runnable clearArrow = () -> arrowView.clear();

    private MediaProjection mediaProjection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean analyzing = new AtomicBoolean(false);

    private StockfishEngine stockfish;
    private final BoardReader reader = new BoardReader();
    private int screenWidth, screenHeight, screenDpi;

    public static boolean isRunning() { return running; }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        createNotificationChannel();

        SharedPreferences prefs = getSharedPreferences("ragechess", MODE_PRIVATE);

        playWhite = prefs.getBoolean("play_white", true);

        // Gerçek ekran boyutu (durum ve gezinme çubuğu dahil), ok tam otursun
        Rect bounds = ((WindowManager) getSystemService(WINDOW_SERVICE))
                .getMaximumWindowMetrics().getBounds();
        screenWidth = bounds.width();
        screenHeight = bounds.height();
        screenDpi = getResources().getDisplayMetrics().densityDpi;

        stockfish = new StockfishEngine(this);
        executor.submit(stockfish::start); // ağır motor açılışı arayüzü dondurmasın

        try (java.io.FileInputStream in = openFileInput("pieces.bin")) {
            reader.load(in);
        } catch (IOException e) {
            // henüz kalibre edilmemiş
        }

        setupOverlay();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, buildNotification());

        if (intent != null && intent.hasExtra("result_code")) {
            int resultCode = intent.getIntExtra("result_code", -1);
            Intent data = intent.getParcelableExtra("data");

            MediaProjectionManager mgr = (MediaProjectionManager)
                    getSystemService(MEDIA_PROJECTION_SERVICE);
            mediaProjection = mgr.getMediaProjection(resultCode, data);

            setupVirtualDisplay();
        }

        return START_NOT_STICKY;
    }

    // ── Overlay kurulum ──────────────────────────────────────────────────────

    private void setupOverlay() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);

        overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_layout, null);
        tvMove = overlayView.findViewById(R.id.tv_move);
        tvEval = overlayView.findViewById(R.id.tv_eval);
        btnCapture = overlayView.findViewById(R.id.btn_capture);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 20;
        params.y = 200;

        // Sürüklenebilir overlay
        overlayView.setOnTouchListener(new DragTouchListener(params, windowManager, overlayView));

        btnCapture.setOnClickListener(v -> {
            if (!analyzing.get()) {
                captureAndAnalyze();
            }
        });

        btnWhite = overlayView.findViewById(R.id.btn_white);
        btnBlack = overlayView.findViewById(R.id.btn_black);
        btnWhite.setOnClickListener(v -> selectColor(true));
        btnBlack.setOnClickListener(v -> selectColor(false));
        selectColor(playWhite);

        overlayView.findViewById(R.id.btn_calibrate).setOnClickListener(v -> {
            if (!analyzing.get()) calibrate();
        });

        // Ok katmanı: tam ekran, dokunuşlar alttaki uygulamaya geçer
        arrowView = new ArrowView(this);
        WindowManager.LayoutParams arrowParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        arrowParams.alpha = 0.8f; // Android 12+ dokunuş geçirmek için en fazla 0.8
        arrowParams.setFitInsetsTypes(0);
        arrowParams.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;

        windowManager.addView(arrowView, arrowParams);
        windowManager.addView(overlayView, params);
    }

    private void selectColor(boolean white) {
        playWhite = white;
        getSharedPreferences("ragechess", MODE_PRIVATE)
                .edit().putBoolean("play_white", white).apply();
        btnWhite.setSelected(white);
        btnBlack.setSelected(!white);
        mainHandler.removeCallbacks(clearArrow);
        if (arrowView != null) arrowView.clear();
        tvMove.setText("♟ —");
        tvEval.setText("");
    }

    // ── VirtualDisplay / ImageReader ─────────────────────────────────────────

    private void setupVirtualDisplay() {
        imageReader = ImageReader.newInstance(
                screenWidth, screenHeight, PixelFormat.RGBA_8888, 3);

        virtualDisplay = mediaProjection.createVirtualDisplay(
                "ChessCapture",
                screenWidth, screenHeight, screenDpi,
                0, // FLAG_AUTO_MIRROR kaldırıldı: FLAG_SECURE bypass için
                imageReader.getSurface(), null, null
        );
    }

    // ── Ana analiz akışı ─────────────────────────────────────────────────────

    // Başlangıç dizilimindeyken taşların görünümünü öğren
    private void calibrate() {
        analyzing.set(true);
        hideForCapture();
        executor.submit(() -> {
            try {
                Thread.sleep(300);
                Bitmap screen = captureScreen();
                showAfterCapture();
                if (screen == null) {
                    postMove("Ekran yakalanamadı", "");
                    return;
                }
                int[] px = pixels(screen);
                BoardReader.Board board = reader.locate(px, screen.getWidth(), screen.getHeight());
                if (board == null || !reader.calibrate(px, screen.getWidth(), board)) {
                    postMove("Olmadı", "Yeni oyunun ilk hâlinde dene");
                    return;
                }
                try (FileOutputStream out = openFileOutput("pieces.bin", MODE_PRIVATE)) {
                    reader.save(out);
                }
                postMove("Taşlar öğrenildi ✓", "Artık analiz edebilirsin");
            } catch (Exception e) {
                postMove("Bir sorun oldu", "Tekrar dene");
                android.util.Log.e("OverlayService", "Kalibrasyon hatası", e);
            } finally {
                showAfterCapture();
                analyzing.set(false);
            }
        });
    }

    private void hideForCapture() {
        mainHandler.removeCallbacks(clearArrow);
        // Eski kareyi at, sonra kendi katmanlarımızı gizle ki görüntüye girmesin
        Image old = imageReader == null ? null : imageReader.acquireLatestImage();
        if (old != null) old.close();
        arrowView.clear();
        arrowView.setVisibility(View.INVISIBLE);
        overlayView.setVisibility(View.INVISIBLE);
    }

    // Yeniden deneme: eski kareyi at, katmanları tekrar gizle
    private void hideAgain() throws InterruptedException {
        java.util.concurrent.CountDownLatch hidden = new java.util.concurrent.CountDownLatch(1);
        mainHandler.post(() -> {
            hideForCapture();
            hidden.countDown();
        });
        hidden.await();
    }

    private void showAfterCapture() {
        mainHandler.post(() -> {
            arrowView.setVisibility(View.VISIBLE);
            overlayView.setVisibility(View.VISIBLE);
        });
    }

    private static int[] pixels(Bitmap bitmap) {
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        int[] px = new int[w * h];
        bitmap.getPixels(px, 0, w, 0, 0, w, h);
        return px;
    }

    private void captureAndAnalyze() {
        analyzing.set(true);
        boolean white = playWhite;
        if (!reader.isCalibrated()) {
            tvMove.setText("Önce kalibre et");
            tvEval.setText("Yeni oyunda \"Taşları öğren\"");
            analyzing.set(false);
            return;
        }
        hideForCapture();

        executor.submit(() -> {
            try {
                // 1-2. Ekranı al ve tahtayı oku. Taş hareket halindeyse okuma bozulur: 3 kez dene
                BoardReader.Board found = null;
                BoardReader.Reading reading = null;
                String fen = null;
                String error = "Ekran yakalanamadı", hint = "";
                for (int attempt = 0; attempt < 3 && fen == null; attempt++) {
                    if (attempt > 0) {
                        hideAgain();
                        Thread.sleep(250);
                    } else {
                        Thread.sleep(150);
                    }
                    Bitmap screen = captureScreen();
                    showAfterCapture();
                    postMove("Analiz ediliyor…", "");
                    if (screen == null) continue;
                    int[] px = pixels(screen);
                    int width = screen.getWidth(), height = screen.getHeight();
                    screen.recycle();
                    found = reader.locate(px, width, height);
                    if (found == null) {
                        error = "Tahta bulunamadı";
                        hint = "Tahtanın tamamı görünür olmalı";
                        continue;
                    }
                    reading = reader.read(px, width, found, white);
                    if (reading == null) {
                        error = "Taş tanınamadı";
                        hint = "Taşları yeniden öğret";
                        continue;
                    }
                    fen = ChessRules.buildFen(reading.placement, white);
                    if (fen == null) {
                        error = "Tahta okunamadı";
                        hint = "Renk seçimini kontrol et, taşları yeniden öğret";
                    }
                }
                if (fen == null) {
                    postMove(error, hint);
                    return;
                }
                final BoardReader.Board boardAt = found;
                final boolean flipped = reading.flipped;
                final String position = fen;

                // Tek MultiPV çizgisi: motorun kendi bestmove sonucu değiştirilmeden kullanılır.
                UciAnalysis.Result result = stockfish.analyze(position, ANALYSIS_TIME_MS);
                String bestMove = result == null ? null : result.bestMove;
                if ("(none)".equals(bestMove)) {
                    postMove("Hamle yok", "Mat veya pat");
                    return;
                }
                if (bestMove == null || !bestMove.matches("[a-h][1-8][a-h][1-8][qrbn]?")
                        || !ChessRules.isMoveSane(fen, bestMove)) {
                    postMove("Hesaplanamadı", "Tekrar dene");
                    return;
                }

                final String move = bestMove;

                // Yalnızca motorun birinci hamlesi gösterilir.
                String info = (white ? "Beyaz" : "Siyah") + " · Stockfish tam güç";
                postMove(formatMove(bestMove), info);
                mainHandler.post(() -> {
                    if (white != playWhite) return;
                    RectF rect = new RectF(boardAt.left, boardAt.top,
                            boardAt.left + boardAt.size, boardAt.top + boardAt.size);
                    arrowView.show(rect, move, null, flipped, false);
                    mainHandler.postDelayed(clearArrow, 6000);
                });

            } catch (Exception e) {
                postMove("Bir sorun oldu", "Tekrar dene");
                android.util.Log.e("OverlayService", "Analiz hatası", e);
            } finally {
                showAfterCapture();
                analyzing.set(false);
            }
        });
    }

    // SurfaceControl.screenshot — Android 13 internal API, FLAG_SECURE'u atlar bazı romlarda
    private Bitmap captureSurfaceControl() {
        try {
            // android.view.SurfaceControl.screenshot(Rect sourceCrop, int width, int height, int rotation)
            java.lang.reflect.Method m = SurfaceControl.class.getDeclaredMethod(
                    "screenshot",
                    android.graphics.Rect.class, int.class, int.class, int.class);
            m.setAccessible(true);
            Bitmap bmp = (Bitmap) m.invoke(null,
                    new android.graphics.Rect(0, 0, screenWidth, screenHeight),
                    screenWidth, screenHeight, 0);
            return bmp;
        } catch (Exception e) {
            // API yoksa veya erişim reddedildiyse null dön, MediaProjection'a düş
            return null;
        }
    }

    private Bitmap captureScreen() {
        // Önce SurfaceControl dene — FLAG_SECURE bypass
        Bitmap sc = captureSurfaceControl();
        if (sc != null) return sc;

        try {
            Image image = imageReader.acquireLatestImage();
            if (image == null) {
                Thread.sleep(300);
                image = imageReader.acquireLatestImage();
            }
            if (image == null) {
                if (virtualDisplay != null) virtualDisplay.release();
                setupVirtualDisplay();
                Thread.sleep(500);
                image = imageReader.acquireLatestImage();
            }
            if (image == null) return null;

            Image.Plane[] planes = image.getPlanes();
            ByteBuffer buffer = planes[0].getBuffer();
            int pixelStride = planes[0].getPixelStride();
            int rowStride = planes[0].getRowStride();
            int rowPadding = rowStride - pixelStride * screenWidth;

            Bitmap bitmap = Bitmap.createBitmap(
                    screenWidth + rowPadding / pixelStride,
                    screenHeight,
                    Bitmap.Config.ARGB_8888
            );
            bitmap.copyPixelsFromBuffer(buffer);
            image.close();

            // Padding varsa kırp
            if (rowPadding > 0) {
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, screenWidth, screenHeight);
            }
            return bitmap;
        } catch (Exception e) {
            return null;
        }
    }

    // ── Yardımcı ─────────────────────────────────────────────────────────────

    private String formatMove(String uciMove) {
        // "e2e4" → "e2 → e4"
        if (uciMove == null || uciMove.length() < 4) return "?";
        String from = uciMove.substring(0, 2);
        String to = uciMove.substring(2, 4);
        String promo = uciMove.length() > 4 ? " (" + uciMove.charAt(4) + ")" : "";
        return from + " → " + to + promo;
    }

    private void postMove(String move, String eval) {
        mainHandler.post(() -> {
            tvMove.setText(move);
            tvEval.setText(eval);
        });
    }

    // ── Bildirim ─────────────────────────────────────────────────────────────

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "RageChess", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("RageChess")
                .setContentText("Çalışıyor")
          .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        running = false;
        executor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
        if (stockfish != null) stockfish.stop();
        if (virtualDisplay != null) virtualDisplay.release();
        if (imageReader != null) imageReader.close();
        if (mediaProjection != null) mediaProjection.stop();
        try {
            if (overlayView != null) windowManager.removeView(overlayView);
            if (arrowView != null) windowManager.removeView(arrowView);
        } catch (Exception ignored) {
            // görünüm zaten kaldırılmış
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }


    private static class DragTouchListener implements View.OnTouchListener {
        private final WindowManager.LayoutParams params;
        private final WindowManager wm;
        private final View view;
        private int startX, startY;
        private float touchX, touchY;

        DragTouchListener(WindowManager.LayoutParams params, WindowManager wm, View view) {
            this.params = params;
            this.wm = wm;
            this.view = view;
        }

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX = params.x;
                    startY = params.y;
                    touchX = event.getRawX();
                    touchY = event.getRawY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    params.x = startX + (int) (event.getRawX() - touchX);
                    params.y = startY + (int) (event.getRawY() - touchY);
                    wm.updateViewLayout(view, params);
                    return true;
                default:
                    return false;
            }
        }
    }
}
