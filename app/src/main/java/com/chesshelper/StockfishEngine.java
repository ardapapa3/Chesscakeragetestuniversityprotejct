// StockfishEngine.java — Stockfish ARM64 binary'yi native kütüphane klasöründen process olarak çalıştır
package com.chesshelper;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class StockfishEngine {

    private static final String TAG = "StockfishEngine";
    private static final String BINARY_NAME = "libstockfish.so";

    private final Context context;
    private Process process;
    private PrintWriter writer;
    private BufferedReader reader;
    private File binaryFile;

    private volatile boolean started = false;

    public StockfishEngine(Context ctx) {
        this.context = ctx;
    }

    public void start() {
        try {
            binaryFile = findBinary();
            if (binaryFile == null) return;

            ProcessBuilder pb = new ProcessBuilder(binaryFile.getAbsolutePath());
            pb.redirectErrorStream(true);
            process = pb.start();

            writer = new PrintWriter(process.getOutputStream(), true);
            reader = new BufferedReader(new InputStreamReader(process.getInputStream()));

            sendCommand("uci");
            waitFor("uciok", 3000);

            int cores = Runtime.getRuntime().availableProcessors();
            int threads = Math.max(1, Math.min(8, cores - 1));
            sendCommand("setoption name Threads value " + threads);
            sendCommand("setoption name Hash value 256");
            sendCommand("setoption name Ponder value false");
            sendCommand("isready");
            waitFor("readyok", 10000);

            started = true;
            Log.d(TAG, "Stockfish hazır");
        } catch (Exception e) {
            Log.e(TAG, "Stockfish başlatılamadı: " + e.getMessage());
        }
    }

    public boolean isStarted() { return started; }

    // Tek aramada MultiPV satırlarını ve motorun hamlesini döndür; motor cevap vermezse null.
    // bestMove: "e2e4", hamle yoksa "(none)"
    public UciAnalysis.Result analyze(String fen, int moveTimeMs) throws Exception {
        if (process == null || !process.isAlive()) {
            start(); // yeniden başlat
        }
        if (process == null) return null;

        sendCommand("setoption name MultiPV value 1");
        // Güç sınırlaması kapalı: yalnızca motorun en iyi hamlesi alınır.
        sendCommand("setoption name UCI_LimitStrength value false");
        sendCommand("position fen " + fen);
        // Sabit derinlik yerine süre: süre içinde ulaşabildiği en derine iner
        sendCommand("go movetime " + moveTimeMs);

        List<String> infoLines = new ArrayList<>();
        String line = waitFor("bestmove", moveTimeMs + 10000, infoLines::add);
        if (line.isEmpty()) {
            stop(); // takılan motoru kapat, sonraki denemede yeniden başlar
            process = null;
            return null;
        }
        String[] parts = line.split("\\s+");
        if (parts.length < 2) return null;
        return UciAnalysis.buildResult(parts[1], infoLines, 0);
    }

    // Tek hamleyi 16 yarım hamle (8 hamle) derinliğe kadar arar. Derinliğe ulaşılamazsa false
    public boolean staysWinning(String fen, String move) {
        if (process == null || !process.isAlive()) return false;
        sendCommand("setoption name MultiPV value 1");
        sendCommand("position fen " + fen);
        sendCommand("go depth 16 searchmoves " + move);
        List<String> infoLines = new ArrayList<>();
        try {
            if (waitFor("bestmove", 3000, infoLines::add).isEmpty()) {
                sendCommand("stop");
                waitFor("bestmove", 2000);
                return false;
            }
        } catch (IOException e) {
            return false;
        }
        UciAnalysis.Result r = UciAnalysis.buildResult(move, infoLines, 0);
        if (r.lines.isEmpty()) return false;
        UciAnalysis.Candidate c = r.lines.get(0);
        return c.depth >= 16 && c.scoreCp >= 50;
    }

    private void sendCommand(String cmd) {
        if (writer != null) {
            writer.println(cmd);
            writer.flush();
        }
    }

    private String waitFor(String keyword, long timeoutMs) throws IOException {
        return waitFor(keyword, timeoutMs, null);
    }

    // keyword'ü içeren satıra kadar okur; aradaki satırlar sink'e verilir
    private String waitFor(String keyword, long timeoutMs, Consumer<String> sink) throws IOException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        String line;
        while (System.currentTimeMillis() < deadline) {
            if (reader.ready()) {
                line = reader.readLine();
                if (line != null && line.contains(keyword)) return line;
                if (line != null && sink != null) sink.accept(line);
            } else if (!process.isAlive()) {
                break;
            } else {
                android.os.SystemClock.sleep(10);
            }
        }
        return "";
    }

    // Android 10+ veri klasöründen çalıştırmaya izin vermez; binary APK ile native kütüphane olarak kurulur
    private File findBinary() {
        File file = new File(context.getApplicationInfo().nativeLibraryDir, BINARY_NAME);
        if (!file.exists()) {
            Log.e(TAG, "Binary bulunamadı: " + file.getAbsolutePath());
            return null;
        }
        return file;
    }

    public void stop() {
        started = false;
        try {
            if (writer != null) {
                writer.println("quit");
                writer.flush();
            }
            if (process != null) process.destroy();
        } catch (Exception e) {
            // ignore
        }
    }
}
