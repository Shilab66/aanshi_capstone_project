import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The ten categories a topic can belong to. Each puzzle uses five topics from five different
 * categories. A category is described by a handful of typical words; a topic is placed in the
 * category whose averaged word vector it is closest to (cosine similarity).
 */
final class Categories {

    static final Map<String, String[]> PROTOTYPES = new LinkedHashMap<>();

    static {
        PROTOTYPES.put("Sports", new String[]{"sports", "football", "basketball", "baseball", "soccer", "tennis", "team", "league", "player", "championship", "coach", "playoffs", "stadium"});
        PROTOTYPES.put("Entertainment", new String[]{"movie", "film", "music", "actor", "singer", "concert", "television", "celebrity", "album", "award", "rapper", "hollywood", "song", "band", "series", "episode", "netflix"});
        PROTOTYPES.put("Technology", new String[]{"technology", "computer", "software", "internet", "smartphone", "digital", "robot", "online", "google", "apple", "app", "intelligence", "device"});
        PROTOTYPES.put("Money & Business", new String[]{"money", "stock", "market", "bank", "price", "economy", "company", "business", "finance", "tax", "crypto", "investors", "earnings"});
        PROTOTYPES.put("Politics & News", new String[]{"government", "election", "president", "politics", "law", "court", "congress", "news", "war", "senate", "police", "crime"});
        PROTOTYPES.put("Weather & Nature", new String[]{"weather", "storm", "rain", "snow", "hurricane", "earthquake", "climate", "ocean", "animal", "forest", "wildfire", "flood", "temperature"});
        PROTOTYPES.put("Food & Drink", new String[]{"food", "restaurant", "recipe", "pizza", "cake", "coffee", "drink", "dinner", "cooking", "menu", "chicken", "bread"});
        PROTOTYPES.put("Health & Science", new String[]{"health", "doctor", "disease", "medicine", "vaccine", "hospital", "science", "space", "research", "cancer", "symptoms", "nasa"});
        PROTOTYPES.put("Holidays & Culture", new String[]{"holiday", "christmas", "festival", "tradition", "celebration", "religion", "fashion", "culture", "parade", "tradition"});
        PROTOTYPES.put("Travel & Places", new String[]{"travel", "city", "airport", "hotel", "tourist", "country", "flight", "vacation", "flights", "beach", "trip"});
    }

    /** Words that settle the category on their own (checked before the vectors are used). */
    private static final Map<String, String[]> KEYWORDS = new LinkedHashMap<>();

    static {
        KEYWORDS.put("Sports", new String[]{"vs", "nfl", "nba", "nhl", "mlb", "wnba", "ufc", "ncaa", "score", "scores", "game", "games",
                "playoffs", "match", "football", "basketball", "baseball", "soccer", "tennis", "golf", "hockey", "fc"});
        KEYWORDS.put("Entertainment", new String[]{"netflix", "movie", "movies", "film", "trailer", "season", "episode", "series",
                "album", "song", "tour", "concert", "singer", "actor", "actress", "cast", "rapper", "hulu"});
        KEYWORDS.put("Technology", new String[]{"ai", "chatgpt", "openai", "google", "apple", "iphone", "android", "app", "tech",
                "software", "update", "playstation", "xbox", "nintendo"});
        KEYWORDS.put("Money & Business", new String[]{"bitcoin", "crypto", "stock", "stocks", "deals", "sale", "price", "prices",
                "earnings", "ipo", "powerball", "lottery", "mortgage", "tax", "taxes", "inflation"});
        KEYWORDS.put("Politics & News", new String[]{"election", "shutdown", "trump", "biden", "congress", "senate", "court",
                "war", "ukraine", "israel", "police", "president", "governor", "vote"});
        KEYWORDS.put("Weather & Nature", new String[]{"weather", "forecast", "storm", "snow", "hurricane", "earthquake",
                "tornado", "rain", "wildfire", "flood", "blizzard"});
        KEYWORDS.put("Food & Drink", new String[]{"recipe", "recipes", "restaurant", "pie", "cake", "pizza", "coffee", "menu", "cookies"});
        KEYWORDS.put("Health & Science", new String[]{"ozempic", "vaccine", "flu", "covid", "symptoms", "cancer", "nasa",
                "launch", "health", "disease", "fda", "virus"});
        KEYWORDS.put("Holidays & Culture", new String[]{"thanksgiving", "christmas", "halloween", "holiday", "parade",
                "easter", "fashion", "diwali", "hanukkah"});
        KEYWORDS.put("Travel & Places", new String[]{"flights", "flight", "airport", "hotel", "hotels", "vacation", "travel", "cruise"});
    }

    /** A category and whether we trust it (hand-checked, keyword match, or a clear vector match). */
    record Result(String name, boolean confident) {}

    private final Map<String, float[]> centers = new LinkedHashMap<>();

    Categories(WordVectors wv) {
        for (Map.Entry<String, String[]> e : PROTOTYPES.entrySet()) {
            centers.put(e.getKey(), wv.phraseVector(String.join(" ", e.getValue())));
        }
    }

    /** Built-in topics are hand-checked; then keywords; then the closest category by cosine similarity. */
    Result classify(WordVectors wv, String topic) {
        String known = TrendFetcher.offlineCategory(topic);
        if (known != null) return new Result(known, true);
        java.util.List<String> tokens = WordVectors.tokenize(topic);
        for (Map.Entry<String, String[]> e : KEYWORDS.entrySet()) {
            for (String k : e.getValue()) if (tokens.contains(k)) return new Result(e.getKey(), true);
        }
        float[] v = wv.phraseVector(topic);
        if (v == null) return new Result("Politics & News", false);
        String best = null;
        double bestScore = -2, second = -2;
        for (Map.Entry<String, float[]> e : centers.entrySet()) {
            double sc = WordVectors.cosine(v, e.getValue());
            if (sc > bestScore) {
                second = bestScore;
                bestScore = sc;
                best = e.getKey();
            } else if (sc > second) {
                second = sc;
            }
        }
        return new Result(best, bestScore >= CONFIDENT_SCORE && bestScore - second >= CONFIDENT_MARGIN);
    }

    static final double CONFIDENT_SCORE = 0.75;
    static final double CONFIDENT_MARGIN = 0.08;

    String of(WordVectors wv, String topic) {
        return classify(wv, topic).name();
    }
}
