import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Scanner;

/**
 * TrendWord: a Semantle-style terminal game. Five hidden topics come from today's Google Trends.
 * Guess words; each guess is scored by how semantically close it is to every hidden topic.
 */
public final class Main {

    private static boolean color;

    public static void main(String[] args) {
        boolean offline = false, reset = false;
        String geo = "US";
        Boolean forceColor = null;
        for (String a : args) {
            if (a.equals("--offline")) offline = true;
            else if (a.equals("--reset")) reset = true;
            else if (a.equals("--color")) forceColor = true;
            else if (a.equals("--no-color")) forceColor = false;
            else if (a.startsWith("--geo=")) geo = a.substring(6).toUpperCase();
            else if (a.equals("--help") || a.equals("-h")) {
                System.out.println("Usage: java -cp out Main [--offline] [--geo=US] [--reset] [--color|--no-color]");
                return;
            }
        }
        color = forceColor != null ? forceColor : (System.console() != null && System.getenv("NO_COLOR") == null);

        Path dataDir = Path.of(System.getProperty("trendword.data", "data"));
        Path saveDir = System.getenv("TRENDWORD_HOME") != null
                ? Path.of(System.getenv("TRENDWORD_HOME"))
                : Path.of(System.getProperty("user.home"), ".trendword");

        System.out.println();
        System.out.println(bold("  T R E N D W O R D"));
        System.out.println("  A daily semantic guessing game built from today's trending searches");
        System.out.println();

        WordVectors wv;
        try {
            System.out.print("  Loading word vectors... ");
            wv = WordVectors.load(dataDir.resolve("vectors.txt.gz"));
            System.out.println(wv.size() + " words ready.");
        } catch (Exception e) {
            System.out.println("failed.");
            System.out.println("  Could not read " + dataDir.resolve("vectors.txt.gz") + " (" + e.getMessage() + ").");
            System.out.println("  Run the game from the TrendWord folder (use ./run.sh), or rebuild the file with tools/make_vectors.sh.");
            return;
        }

        LocalDate today = LocalDate.now();
        Path progress = saveDir.resolve("puzzle-" + today + ".txt");
        if (reset) {
            try {
                Files.deleteIfExists(progress);
            } catch (Exception ignored) {
                // nothing to reset
            }
        }
        Stats stats = new Stats(saveDir.resolve("stats.properties"));

        Game game = Game.load(wv, today, progress);
        boolean resumed = game != null;
        if (!resumed) {
            List<String> live = List.of();
            if (!offline) {
                System.out.print("  Fetching today's trending searches (" + geo + ")... ");
                live = TrendFetcher.fetchLive(geo);
                System.out.println(live.isEmpty() ? "unavailable, using the built-in topic list." : live.size() + " found.");
            }
            game = Game.create(wv, today, live, offline);
            game.save(progress);
        }

        printIntro(game, resumed);
        if (resumed && !game.guesses.isEmpty()) {
            printHistory(game);
            printStatus(game);
        }

        Scanner in = new Scanner(System.in);
        while (!game.finished()) {
            System.out.print("\n  guess> ");
            System.out.flush();
            if (!in.hasNextLine()) {
                System.out.println("\n  Progress saved. See you next time!");
                return;
            }
            String line = in.nextLine().trim();
            if (line.isEmpty()) continue;

            if (line.startsWith("/")) {
                if (!handleCommand(line, game, stats, in)) {
                    game.save(progress);
                    System.out.println("  Progress saved. See you next time!");
                    return;
                }
                game.save(progress);
                continue;
            }

            Game.Outcome o = game.submit(line);
            if (o.status() != Game.Status.OK) {
                System.out.println("  " + o.message());
                continue;
            }
            printHeader(game);
            printRow(game, game.guesses.size(), o.guess());
            if (o.guess().hit() >= 0) {
                System.out.println();
                System.out.println("  " + green("Found one! ") + "\"" + game.targets.get(o.guess().hit()) + "\" was target T"
                        + (o.guess().hit() + 1) + ".  (" + game.solvedCount() + "/" + Game.N + " solved)");
            }
            if (!o.message().isEmpty()) System.out.println("  " + o.message());
            if (!game.allSolved()) printStatus(game);
            game.save(progress);
        }

        finish(game, stats);
        game.save(progress);
    }

    // ---- commands ----

    /** Returns false if the player asked to quit. */
    private static boolean handleCommand(String line, Game game, Stats stats, Scanner in) {
        String[] parts = line.split("\\s+");
        switch (parts[0].toLowerCase()) {
            case "/quit", "/exit", "/q" -> {
                return false;
            }
            case "/help", "/?" -> printHelp();
            case "/history", "/h" -> printHistory(game);
            case "/status", "/s" -> printStatus(game);
            case "/stats" -> {
                System.out.println();
                System.out.println(stats.summary());
            }
            case "/hint" -> {
                int t = parts.length > 1 ? parseTarget(parts[1]) : -1;
                if (t < 0) {
                    System.out.println("  Usage: /hint 1  (a number from 1 to " + Game.N + " for an unsolved target)");
                } else if (game.solved[t]) {
                    System.out.println("  T" + (t + 1) + " is already solved.");
                } else if (!game.hint(t)) {
                    System.out.println("  No more letters to reveal for T" + (t + 1) + ".");
                } else {
                    System.out.println("  T" + (t + 1) + " (" + game.categories.get(t) + "):  " + game.mask(t)
                            + "   [-" + Game.HINT_PENALTY + " points]");
                }
            }
            case "/giveup" -> {
                System.out.print("  Reveal all answers and end today's puzzle? (y/n) ");
                if (in.hasNextLine() && in.nextLine().trim().toLowerCase().startsWith("y")) {
                    game.gaveUp = true;
                }
            }
            default -> System.out.println("  Unknown command. Type /help for the list.");
        }
        return true;
    }

    private static int parseTarget(String s) {
        try {
            int n = Integer.parseInt(s.replaceAll("(?i)^t", ""));
            return n >= 1 && n <= Game.N ? n - 1 : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void finish(Game game, Stats stats) {
        System.out.println();
        if (game.allSolved()) {
            System.out.println("  " + green("You solved all five!") + "  Guesses: " + game.guesses.size()
                    + "   Hints used: " + game.totalHints());
        } else {
            System.out.println("  Today's topics were:");
        }
        for (int i = 0; i < Game.N; i++) {
            System.out.println("    T" + (i + 1) + "  " + game.targets.get(i) + (game.solved[i] ? "" : "   (not found)"));
        }
        if (!game.recorded) {
            stats.record(game.allSolved(), game.guesses.size(), game.totalHints(), game.score(), game.date);
            game.recorded = true;
        }
        System.out.println();
        if (game.allSolved()) {
            System.out.println("  " + bold("FINAL SCORE: " + game.score() + " / 1000") + "   Rating: " + Game.rating(game.score()));
            System.out.println(String.format("  (1000 - %d per guess beyond %d [%d extra] - %d per hint [%d used])",
                    Game.GUESS_PENALTY, Game.PAR_GUESSES, Math.max(0, game.guesses.size() - Game.PAR_GUESSES),
                    Game.HINT_PENALTY, game.totalHints()));
        } else {
            System.out.println("  " + bold("FINAL SCORE: 0 / 1000") + "   (puzzle not completed)");
        }
        System.out.println();
        System.out.println(stats.summary());
        System.out.println("\n  Come back tomorrow for five new topics.");
    }

    // ---- display ----

    private static void printIntro(Game game, boolean resumed) {
        System.out.println();
        System.out.println("  Today: " + game.date + (resumed ? "  (resuming your game)" : "")
                + (game.source.equals("live") ? "" : game.source.equals("mixed")
                        ? "   [some topics from the built-in list]" : "   [offline topics: built-in list]"));
        System.out.println();
        System.out.println("  Five hidden topics (T1-T5) come from today's trending searches. Each topic is a word or short phrase.");
        System.out.println("  Guess any word; you'll see how close it is in meaning to each topic (0-100, higher = closer).");
        System.out.println("  Guess a topic exactly to solve it. Type /help for commands.");
        System.out.println();
        System.out.println(bold("  Today's categories") + " (each topic fits one, and each letter is a blank):");
        for (int i = 0; i < Game.N; i++) {
            System.out.println(String.format("    T%d  %-19s %s", i + 1, game.categories.get(i), game.solved[i] ? game.targets.get(i) : game.mask(i)));
        }
        System.out.println();
        System.out.println("  Score: 1000 for a perfect game, minus " + Game.GUESS_PENALTY + " per guess beyond " + Game.PAR_GUESSES
                + " and " + Game.HINT_PENALTY + " per hint.");
    }

    private static void printHelp() {
        System.out.println();
        System.out.println("  Commands:");
        System.out.println("    /hint N    reveal one more leading letter of target N (costs " + Game.HINT_PENALTY + " points)");
        System.out.println("    /history   show every guess and its scores");
        System.out.println("    /status    show your closest guess for each target");
        System.out.println("    /stats     lifetime statistics");
        System.out.println("    /giveup    reveal all answers and end today's puzzle");
        System.out.println("    /quit      save and exit");
        System.out.println("  Scores: " + temperature(10) + " < " + temperature(30) + " < " + temperature(45) + " < "
                + temperature(60) + " < " + temperature(75));
    }

    private static void printHeader(Game game) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%n  %3s  %-24s", "#", "Guess"));
        for (int i = 0; i < Game.N; i++) sb.append(String.format(" %7s", "T" + (i + 1) + (game.solved[i] ? "*" : "")));
        System.out.println(dim(sb.toString()));
    }

    private static void printRow(Game game, int number, Game.Guess g) {
        StringBuilder sb = new StringBuilder();
        String text = g.text().length() > 24 ? g.text().substring(0, 23) + "~" : g.text();
        sb.append(String.format("  %3d  %-24s", number, text));
        for (int i = 0; i < Game.N; i++) {
            if (g.hit() == i) sb.append(green(String.format(" %7s", "FOUND")));
            else sb.append(colorScore(g.scores()[i], String.format(" %7.1f", g.scores()[i])));
        }
        System.out.println(sb);
    }

    private static void printHistory(Game game) {
        if (game.guesses.isEmpty()) {
            System.out.println("  No guesses yet.");
            return;
        }
        printHeader(game);
        int n = 1;
        for (Game.Guess g : game.guesses) printRow(game, n++, g);
    }

    private static void printStatus(Game game) {
        System.out.println();
        for (int i = 0; i < Game.N; i++) {
            String label = String.format("  T%d  %-18s ", i + 1, game.categories.get(i));
            if (game.solved[i]) {
                System.out.println(label + green("SOLVED  ") + game.targets.get(i));
                continue;
            }
            Game.Guess best = game.bestGuess(i);
            String hint = game.mask(i);
            if (best == null) {
                System.out.println(label + "[----------]   --    no guesses yet     " + hint);
                continue;
            }
            double s = best.scores()[i];
            System.out.println(label + colorScore(s, "[" + bar(s) + "] " + String.format("%5.1f", s) + "  " + String.format("%-8s", temperatureName(s)))
                    + " best: \"" + best.text() + "\"     " + hint);
        }
    }

    private static String bar(double score) {
        int filled = (int) Math.round(Math.max(0, Math.min(1, (score - 10) / 65.0)) * 10);
        return "#".repeat(filled) + "-".repeat(10 - filled);
    }

    static String temperatureName(double s) {
        if (s < 25) return "cold";
        if (s < 40) return "cool";
        if (s < 55) return "warm";
        if (s < 70) return "hot";
        return "burning";
    }

    private static String temperature(double s) {
        return colorScore(s, temperatureName(s));
    }

    // ---- ANSI helpers ----

    private static String colorScore(double s, String text) {
        if (s < 25) return paint("2;34", text);
        if (s < 40) return paint("36", text);
        if (s < 55) return paint("33", text);
        if (s < 70) return paint("38;5;208", text);
        return paint("1;31", text);
    }

    private static String green(String t) { return paint("1;32", t); }
    private static String bold(String t) { return paint("1", t); }
    private static String dim(String t) { return paint("2", t); }

    private static String paint(String code, String text) {
        return color ? "\u001b[" + code + "m" + text + "\u001b[0m" : text;
    }
}
