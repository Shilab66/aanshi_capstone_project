import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Properties;

/** Lifetime statistics, kept in a small properties file between runs. */
final class Stats {

    private final Properties p = new Properties();
    private final Path file;

    Stats(Path file) {
        this.file = file;
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                p.load(in);
            } catch (IOException e) {
                // start fresh
            }
        }
    }

    private int get(String key) {
        try {
            return Integer.parseInt(p.getProperty(key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    void record(boolean won, int guesses, int hints, int score, LocalDate date) {
        p.setProperty("played", String.valueOf(get("played") + 1));
        if (won) {
            p.setProperty("won", String.valueOf(get("won") + 1));
            p.setProperty("totalGuessesWon", String.valueOf(get("totalGuessesWon") + guesses));
            p.setProperty("totalScore", String.valueOf(get("totalScore") + score));
            if (score > get("bestScore")) p.setProperty("bestScore", String.valueOf(score));
            int best = get("best");
            if (best == 0 || guesses < best) p.setProperty("best", String.valueOf(guesses));
            boolean continues = LocalDate.parse(p.getProperty("lastWin", "1970-01-01")).plusDays(1).equals(date);
            int streak = continues ? get("streak") + 1 : 1;
            p.setProperty("streak", String.valueOf(streak));
            if (streak > get("maxStreak")) p.setProperty("maxStreak", String.valueOf(streak));
            p.setProperty("lastWin", date.toString());
        } else {
            p.setProperty("streak", "0");
        }
        save();
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                p.store(out, "TrendWord statistics");
            }
        } catch (IOException e) {
            // best-effort
        }
    }

    String summary() {
        int played = get("played"), won = get("won");
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("  Puzzles played : %d%n", played));
        sb.append(String.format("  Puzzles solved : %d (%d%%)%n", won, played == 0 ? 0 : Math.round(100.0 * won / played)));
        sb.append(String.format("  Average guesses: %s%n", won == 0 ? "-" : String.format("%.1f", (double) get("totalGuessesWon") / won)));
        sb.append(String.format("  Average score  : %s%n", won == 0 ? "-" : String.valueOf(get("totalScore") / won)));
        sb.append(String.format("  Best score     : %s%n", get("bestScore") == 0 ? "-" : String.valueOf(get("bestScore"))));
        sb.append(String.format("  Best (fewest)  : %s%n", get("best") == 0 ? "-" : String.valueOf(get("best"))));
        sb.append(String.format("  Current streak : %d   Longest: %d", get("streak"), get("maxStreak")));
        return sb.toString();
    }
}
