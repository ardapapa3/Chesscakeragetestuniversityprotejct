// UciAnalysis.java — Stockfish çıktısını ayrıştırır: Elo aralığı, MultiPV satırları, ikinci hamle seçimi
// Android'e bağımlı değildir; saf mantık olduğu için cihaz olmadan test edilebilir.
package com.chesshelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

public final class UciAnalysis {

    // İkinci hamle, birinci sıradaki hamleden en fazla bu kadar centipawn kötü olabilir.
    // Kalibre edilmemiş başlangıç değeri: 100 cp ≈ bir piyonluk fark.
    public static final int ALT_MAX_LOSS_CP = 100;

    private static final int MATE_SCORE = 100000;
    private static final int ELO_STEP = 100;
    private static final Pattern MOVE = Pattern.compile("[a-h][1-8][a-h][1-8][qrbn]?");

    private UciAnalysis() {}

    // ── Elo aralığı ──────────────────────────────────────────────────────────

    public static final class EloRange {
        public final int min, max;
        EloRange(int min, int max) { this.min = min; this.max = max; }
    }

    // "option name UCI_Elo type spin default 1320 min 1320 max 3190" → aralık; başka satır için null
    public static EloRange parseEloOption(String line) {
        if (line == null) return null;
        String[] t = line.trim().split("\\s+");
        if (t.length < 3 || !t[0].equals("option") || !t[1].equals("name") || !t[2].equals("UCI_Elo")) {
            return null;
        }
        Integer min = null, max = null;
        for (int i = 3; i + 1 < t.length; i++) {
            try {
                if (t[i].equals("min")) min = Integer.parseInt(t[i + 1]);
                else if (t[i].equals("max")) max = Integer.parseInt(t[i + 1]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (min == null || max == null || min <= 0 || max < min) return null;
        return new EloRange(min, max);
    }

    // elo: 0 = sınırsız (UCI_LimitStrength kapalı); aksi halde [min, max] aralığına çekilir
    public static int normalizeElo(int elo, int min, int max) {
        if (elo <= 0) return 0;
        return Math.max(min, Math.min(max, elo));
    }

    // Ayar adımı: dir=+1 yukarı, -1 aşağı. Değerler 100'ün katlarına oturur;
    // en üstte bir adım daha "sınırsız" (0), en altta aralığın alt sınırı.
    public static int stepElo(int current, int dir, int min, int max) {
        if (dir > 0) {
            if (current == 0) return 0;
            int next = (current / ELO_STEP + 1) * ELO_STEP;
            return next > max ? 0 : Math.max(next, min);
        }
        if (dir < 0) {
            int from = current == 0 ? max + 1 : current; // sınırsızdan inince en üst ölçüye
            int prev = (from % ELO_STEP == 0) ? from - ELO_STEP : (from / ELO_STEP) * ELO_STEP;
            return Math.max(min, Math.min(max, prev));
        }
        return normalizeElo(current, min, max);
    }

    // applied: 0 = sınırsız, <0 = motor Elo ayarını desteklemiyor
    public static String eloText(int applied) {
        if (applied < 0) return "Elo ayarı yok";
        if (applied == 0) return "Elo maks";
        return "Elo " + applied;
    }

    // ── MultiPV satırları ────────────────────────────────────────────────────

    public static final class Candidate {
        public final int multiPv, depth, scoreCp;
        public final String move;
        Candidate(int multiPv, int depth, int scoreCp, String move) {
            this.multiPv = multiPv;
            this.depth = depth;
            this.scoreCp = scoreCp;
            this.move = move;
        }
    }

    public static final class Result {
        public final String bestMove;          // motorun oynayacağı hamle ("(none)" olabilir)
        public final List<Candidate> lines;    // aynı derinlikteki MultiPV satırları, sıralı
        public final int appliedElo;           // 0 = sınırsız, <0 = desteklenmiyor
        Result(String bestMove, List<Candidate> lines, int appliedElo) {
            this.bestMove = bestMove;
            this.lines = lines;
            this.appliedElo = appliedElo;
        }
    }

    // "info depth 14 ... multipv 2 score cp 35 ... pv e2e4 e7e5" → Candidate; kullanılamayan satır için null
    public static Candidate parseInfo(String line) {
        if (line == null) return null;
        String[] t = line.trim().split("\\s+");
        if (t.length < 2 || !t[0].equals("info")) return null;

        int depth = -1, multiPv = 1, score = 0;
        boolean hasScore = false;
        String move = null;
        for (int i = 1; i < t.length; i++) {
            try {
                switch (t[i]) {
                    case "depth":
                        depth = Integer.parseInt(t[++i]);
                        break;
                    case "multipv":
                        multiPv = Integer.parseInt(t[++i]);
                        break;
                    case "score":
                        String kind = t[++i];
                        int value = Integer.parseInt(t[++i]);
                        if (kind.equals("cp")) {
                            score = value;
                        } else if (kind.equals("mate")) {
                            score = value > 0 ? MATE_SCORE - value : -MATE_SCORE - value;
                        } else {
                            return null;
                        }
                        hasScore = true;
                        break;
                    case "lowerbound":
                    case "upperbound":
                        return null; // aspirasyon penceresi dışı, güvenilmez skor
                    case "pv":
                        move = i + 1 < t.length ? t[i + 1] : null;
                        i = t.length; // pv satırın sonuna kadar gider
                        break;
                    default:
                        break;
                }
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
                return null;
            }
        }
        if (!hasScore || depth < 1 || multiPv < 1 || move == null || !MOVE.matcher(move).matches()) {
            return null;
        }
        return new Candidate(multiPv, depth, score, move);
    }

    // Aramanın tüm info satırlarından, karşılaştırılabilir (aynı derinlikte) MultiPV satırlarını seçer.
    // Yarım kalmış son derinlik atlanır: iki satırı olan en derin derinlik kullanılır.
    public static Result buildResult(String bestMove, List<String> infoLines, int appliedElo) {
        Map<Integer, Map<Integer, Candidate>> byDepth = new TreeMap<>();
        int maxCount = 0;
        for (String line : infoLines) {
            Candidate c = parseInfo(line);
            if (c == null) continue;
            Map<Integer, Candidate> atDepth = byDepth.computeIfAbsent(c.depth, d -> new TreeMap<>());
            atDepth.put(c.multiPv, c);
            maxCount = Math.max(maxCount, atDepth.size());
        }
        int need = maxCount; // tüm adaylar aynı derinlikten
        List<Candidate> chosen = new ArrayList<>();
        for (Map.Entry<Integer, Map<Integer, Candidate>> e : byDepth.entrySet()) {
            if (e.getValue().size() >= need) {
                chosen = new ArrayList<>(e.getValue().values()); // artan derinlik sırasıyla gezilir; son uygun derinlik kalır
            }
        }
        Collections.sort(chosen, Comparator.comparingInt(c -> c.multiPv));
        return new Result(bestMove, chosen, appliedElo);
    }

    // ── İkinci hamle ─────────────────────────────────────────────────────────

    // Birinci hamleden (best) farklı, anlamlı en güçlü alternatif; yoksa null.
    // Anlamlı: aynı karelere gitmeyen, ve sıralamadaki 1. satıra göre ALT_MAX_LOSS_CP'den fazla kötü olmayan hamle.
    public static String pickAlternative(String best, List<Candidate> lines) {
        if (best == null || !MOVE.matcher(best).matches() || lines == null || lines.isEmpty()) return null;
        int top = lines.get(0).scoreCp;
        for (Candidate c : lines) {
            if (c.move.regionMatches(0, best, 0, 4)) continue; // aynı kareler (terfi türü farkı dahil): aynı ok
            if (top - c.scoreCp > ALT_MAX_LOSS_CP) continue;
            return c.move;
        }
        return null;
    }
}
