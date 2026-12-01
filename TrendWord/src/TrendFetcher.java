import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Gets today's trending Google searches from the public Google Trends RSS feed. */
final class TrendFetcher {

    private static final String[] FEEDS = {
            "https://trends.google.com/trending/rss?geo=%s",
            "https://trends.google.com/trends/trendingsearches/daily/rss?geo=%s"
    };

    /** Returns trending search titles, or an empty list if the feed cannot be reached or parsed. */
    static List<String> fetchLive(String geo) {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(8))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        for (String template : FEEDS) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(String.format(template, geo)))
                        .timeout(Duration.ofSeconds(10))
                        .header("User-Agent", "Mozilla/5.0 (TrendWord student project)")
                        .GET().build();
                HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() != 200) continue;
                List<String> titles = parseRss(resp.body());
                if (!titles.isEmpty()) return titles;
            } catch (Exception e) {
                // try the next feed, then fall back to the offline list
            }
        }
        return List.of();
    }

    /** Pulls the {@code <title>} of every {@code <item>} out of an RSS document. */
    static List<String> parseRss(String xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        // The XML comes from the network, so turn off DTDs and external entities.
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        DocumentBuilder b = f.newDocumentBuilder();
        Document doc = b.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        List<String> titles = new ArrayList<>();
        NodeList items = doc.getElementsByTagName("item");
        for (int i = 0; i < items.getLength(); i++) {
            NodeList t = ((Element) items.item(i)).getElementsByTagName("title");
            if (t.getLength() > 0) {
                String title = t.item(0).getTextContent().trim();
                if (!title.isEmpty()) titles.add(title);
            }
        }
        return titles;
    }

    private static final java.util.Map<String, String> OFFLINE = new java.util.LinkedHashMap<>();

    private static void add(String category, String... topics) {
        for (String t : topics) OFFLINE.put(t, category);
    }

    static {
        add("Sports", "super bowl", "world cup", "premier league", "champions league", "nba scores", "lakers",
                "world series", "march madness", "wimbledon", "formula one", "olympics", "football scores",
                "tennis open", "marathon");
        add("Entertainment", "taylor swift", "oscars", "grammy awards", "star wars", "harry potter",
                "marvel movies", "netflix series", "pokemon", "met gala");
        add("Technology", "video games", "playstation", "minecraft", "tiktok", "youtube", "iphone", "tesla",
                "elon musk");
        add("Money & Business", "stock market", "bitcoin price", "black friday", "cyber monday", "amazon prime",
                "gas prices", "housing market", "interest rates", "student loans", "tax refund");
        add("Politics & News", "election results", "supreme court", "white house", "president", "congress");
        add("Weather & Nature", "weather forecast", "hurricane", "earthquake", "tornado warning", "climate change",
                "solar eclipse");
        add("Food & Drink", "ice cream", "pizza", "coffee", "thanksgiving dinner", "birthday cake");
        add("Health & Science", "vaccine", "nasa launch", "space station", "flu symptoms", "cancer research");
        add("Holidays & Culture", "thanksgiving", "christmas", "halloween costumes", "new year", "fashion week");
        add("Travel & Places", "disney world", "airport delays", "hawaii vacation", "new york city", "london hotels");
    }

    /** Used when there is no internet connection, so the game is always playable. */
    static List<String> offlineTopics() {
        return new ArrayList<>(OFFLINE.keySet());
    }

    /** The hand-checked category of a built-in topic, or null for any other topic. */
    static String offlineCategory(String topic) {
        return OFFLINE.get(topic.trim().toLowerCase());
    }
}
