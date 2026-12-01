import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** The state of one day's puzzle: five hidden trending topics and the player's guesses. */
final class Game {

    static final int N = 5;

    /** One guess with its similarity to every target (0-100 scale); hit is the target it solved, or -1. */
    record Guess(String text, double[] scores, int hit) {}

    enum Status { OK, EMPTY, UNKNOWN, DUPLICATE }

    record Outcome(Status status, Guess guess, String message) {}

    final LocalDate date;
    final String source;            // "live", "offline" or "mixed"
    final List<String> targets;
    final List<String> categories = new ArrayList<>();
    final boolean[] solved = new boolean[N];
    final int[] hints = new int[N];
    final List<Guess> guesses = new ArrayList<>();
    boolean gaveUp;
    boolean recorded;               // stats already updated for this puzzle

    private final WordVectors wv;
    private final float[][] targetVecs = new float[N][];
    private final Set<String> seenKeys = new HashSet<>();

    Game(WordVectors wv, LocalDate date, String source, List<String> targets) {
        this.wv = wv;
        this.date = date;
        this.source = source;
        this.targets = targets;
        Categories cats = new Categories(wv);
        for (int i = 0; i < N; i++) {
            targetVecs[i] = wv.phraseVector(targets.get(i));
            categories.add(cats.of(wv, targets.get(i)));
        }
    }

    /** Picks five targets from five different categories, using the date as the random seed. */
    static Game create(WordVectors wv, LocalDate date, List<String> live, boolean offlineOnly) {
        Categories cats = new Categories(wv);
        List<String> chosen = new ArrayList<>();
        Set<String> usedWords = new HashSet<>();
        Set<String> usedCategories = new HashSet<>();
        int liveCount = offlineOnly ? 0 : pick(wv, cats, live, date, chosen, usedWords, usedCategories);
        if (chosen.size() < N) {
            pick(wv, cats, TrendFetcher.offlineTopics(), date, chosen, usedWords, usedCategories);
        }
        String source = liveCount == 0 ? "offline" : (liveCount == N ? "live" : "mixed");
        return new Game(wv, date, source, chosen.subList(0, N));
    }

    private static int pick(WordVectors wv, Categories cats, List<String> candidates, LocalDate date,
                            List<String> chosen, Set<String> usedWords, Set<String> usedCategories) {
        List<String> shuffled = new ArrayList<>(candidates);
        Collections.shuffle(shuffled, new Random(date.toEpochDay()));
        int added = 0;
        for (String c : shuffled) {
            if (chosen.size() >= N) break;
            List<String> words = WordVectors.contentTokens(c);
            if (words.isEmpty() || words.size() > 4) continue;
            int unknown = wv.unknownTokens(c).size();
            if (unknown >= words.size() || unknown > words.size() - unknown) continue; // mostly unknown to the model
            boolean overlaps = false;
            for (String w : words) if (usedWords.contains(w)) overlaps = true;
            if (overlaps) continue;
            Categories.Result r = cats.classify(wv, c);
            if (!r.confident()) continue; // a wrong category would be a misleading clue
            String cat = r.name();
            if (usedCategories.contains(cat)) continue;
            chosen.add(c.trim());
            usedWords.addAll(words);
            usedCategories.add(cat);
            added++;
        }
        return added;
    }

    boolean allSolved() {
        for (boolean s : solved) if (!s) return false;
        return true;
    }

    boolean finished() {
        return gaveUp || allSolved();
    }

    int solvedCount() {
        int n = 0;
        for (boolean s : solved) if (s) n++;
        return n;
    }

    int totalHints() {
        int n = 0;
        for (int h : hints) n += h;
        return n;
    }

    private static String key(String text) {
        return String.join(" ", WordVectors.tokenize(text));
    }

    Outcome submit(String raw) {
        String text = raw.trim();
        String k = key(text);
        if (k.isEmpty()) {
            return new Outcome(Status.EMPTY, null, "Type a word or short phrase made of letters or numbers.");
        }
        if (!seenKeys.add(k)) {
            return new Outcome(Status.DUPLICATE, null, "You already guessed \"" + text + "\".");
        }

        int hit = -1;
        for (int i = 0; i < N; i++) {
            if (!solved[i] && key(targets.get(i)).equals(k)) hit = i;
        }

        float[] gv = wv.phraseVector(text);
        if (gv == null && hit < 0) {
            seenKeys.remove(k);
            return new Outcome(Status.UNKNOWN, null,
                    "I don't know \"" + String.join("\", \"", wv.unknownTokens(text)) + "\". Try a more common word.");
        }

        double[] scores = new double[N];
        for (int i = 0; i < N; i++) {
            if (i == hit) scores[i] = 100.0;
            else if (gv == null || targetVecs[i] == null) scores[i] = 0.0;
            else scores[i] = WordVectors.cosine(gv, targetVecs[i]) * 100.0;
        }
        if (hit >= 0) solved[hit] = true;
        Guess g = new Guess(text, scores, hit);
        guesses.add(g);

        String note = "";
        List<String> unknown = wv.unknownTokens(text);
        if (hit < 0 && !unknown.isEmpty()) {
            note = "(Ignored words the model doesn't know: " + String.join(", ", unknown) + ")";
        }
        return new Outcome(Status.OK, g, note);
    }

    /** Best non-solving guess so far for a target, or null. */
    Guess bestGuess(int target) {
        Guess best = null;
        for (Guess g : guesses) {
            if (g.hit() == target) continue;
            if (best == null || g.scores()[target] > best.scores()[target]) best = g;
        }
        return best;
    }

    /** How many letter hints a target can give (every word keeps at least its last letter hidden). */
    int maxHints(int target) {
        int max = 0;
        for (String w : targets.get(target).split("\\s+")) max = Math.max(max, w.length() - 1);
        return max;
    }

    /** Reveals one more leading letter of each word; returns false if nothing is left to reveal. */
    boolean hint(int target) {
        if (hints[target] >= maxHints(target)) return false;
        hints[target]++;
        return true;
    }

    /** The word shape (one underscore per letter), plus as many leading letters as hints were used. */
    String mask(int target) {
        String[] words = targets.get(target).split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (sb.length() > 0) sb.append("   ");
            int show = Math.min(hints[target], Math.max(0, w.length() - 1));
            for (int i = 0; i < w.length(); i++) {
                sb.append(i < show ? w.charAt(i) : '_');
                sb.append(' ');
            }
            sb.setLength(sb.length() - 1);
        }
        return sb.toString();
    }

    // ---- scoring ----

    static final int PAR_GUESSES = 5;     // one guess per topic is the best possible
    static final int GUESS_PENALTY = 15;  // points lost for each guess beyond par
    static final int HINT_PENALTY = 40;   // points lost for each letter hint

    /** 1000 for a perfect game, minus 15 per extra guess and 40 per hint; 0 if you gave up. */
    int score() {
        if (!allSolved()) return 0;
        int extra = Math.max(0, guesses.size() - PAR_GUESSES);
        return Math.max(0, 1000 - GUESS_PENALTY * extra - HINT_PENALTY * totalHints());
    }

    static String rating(int score) {
        if (score >= 850) return "S  Mind reader";
        if (score >= 700) return "A  Sharp";
        if (score >= 550) return "B  Solid";
        if (score >= 400) return "C  Getting there";
        return "D  Keep practicing";
    }

    // ---- saving and resuming (so the same day's puzzle can be continued after quitting) ----

    void save(Path file) {
        List<String> lines = new ArrayList<>();
        lines.add("source=" + source);
        for (String t : targets) lines.add("T=" + t);
        for (Guess g : guesses) lines.add("G=" + g.text());
        StringBuilder h = new StringBuilder();
        for (int i = 0; i < N; i++) h.append(i == 0 ? "" : ",").append(hints[i]);
        lines.add("H=" + h);
        if (gaveUp) lines.add("GIVEUP=1");
        if (recorded) lines.add("RECORDED=1");
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, lines);
        } catch (IOException e) {
            // progress saving is best-effort
        }
    }

    /** Re-creates a saved game by replaying its guesses; returns null if the file is missing or unusable. */
    static Game load(WordVectors wv, LocalDate date, Path file) {
        try {
            if (!Files.exists(file)) return null;
            String source = "offline";
            List<String> targets = new ArrayList<>();
            List<String> guesses = new ArrayList<>();
            int[] hints = new int[N];
            boolean giveUp = false, recorded = false;
            for (String line : Files.readAllLines(file)) {
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                String k = line.substring(0, eq), v = line.substring(eq + 1);
                switch (k) {
                    case "source" -> source = v;
                    case "T" -> targets.add(v);
                    case "G" -> guesses.add(v);
                    case "H" -> {
                        String[] p = v.split(",");
                        for (int i = 0; i < N && i < p.length; i++) hints[i] = Integer.parseInt(p[i].trim());
                    }
                    case "GIVEUP" -> giveUp = true;
                    case "RECORDED" -> recorded = true;
                    default -> { }
                }
            }
            if (targets.size() != N) return null;
            Game g = new Game(wv, date, source, targets);
            for (String s : guesses) g.submit(s);
            System.arraycopy(hints, 0, g.hints, 0, N);
            g.gaveUp = giveUp;
            g.recorded = recorded;
            return g;
        } catch (Exception e) {
            return null;
        }
    }
}
