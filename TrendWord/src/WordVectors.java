import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Word embeddings (GloVe, 50 dimensions). Every word is a vector of 50 numbers; words used in
 * similar contexts end up with vectors that point in similar directions. A phrase is represented
 * by the average of its word vectors, and similarity is the cosine of the angle between two vectors.
 */
final class WordVectors {

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "the", "of", "in", "on", "at", "to", "for", "and", "or", "vs", "v", "is", "are",
            "s", "with", "by", "from", "how", "what", "who", "when", "where", "today", "live");

    private final Map<String, float[]> vectors = new HashMap<>();

    static WordVectors load(Path file) throws IOException {
        WordVectors wv = new WordVectors();
        try (InputStream in = Files.newInputStream(file);
             BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(in), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] parts = line.split(" ");
                if (parts.length < 3) continue;
                float[] v = new float[parts.length - 1];
                for (int i = 1; i < parts.length; i++) v[i - 1] = Float.parseFloat(parts[i]);
                wv.vectors.put(parts[0], normalize(v));
            }
        }
        return wv;
    }

    int size() {
        return vectors.size();
    }

    boolean has(String word) {
        return vectors.containsKey(word);
    }

    static boolean isStopWord(String word) {
        return STOP_WORDS.contains(word);
    }

    /** Lower-cases, strips accents and splits on anything that is not a letter or digit. */
    static List<String> tokenize(String text) {
        String t = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
        List<String> tokens = new ArrayList<>();
        for (String s : t.split("[^\\p{L}\\p{N}]+")) {
            if (!s.isEmpty()) tokens.add(s);
        }
        return tokens;
    }

    /** Words that carry meaning (not stop words), or all words if the phrase is only stop words. */
    static List<String> contentTokens(String text) {
        List<String> all = tokenize(text);
        List<String> content = new ArrayList<>();
        for (String s : all) if (!isStopWord(s)) content.add(s);
        return content.isEmpty() ? all : content;
    }

    /** Content words of the phrase that this model has no vector for. */
    List<String> unknownTokens(String text) {
        List<String> unknown = new ArrayList<>();
        for (String s : contentTokens(text)) if (!has(s)) unknown.add(s);
        return unknown;
    }

    /** Average of the (unit) vectors of the known content words; null if there are none. */
    float[] phraseVector(String text) {
        float[] sum = null;
        int n = 0;
        for (String s : contentTokens(text)) {
            float[] v = vectors.get(s);
            if (v == null) continue;
            if (sum == null) sum = new float[v.length];
            for (int i = 0; i < v.length; i++) sum[i] += v[i];
            n++;
        }
        if (n == 0) return null;
        return normalize(sum);
    }

    /** Cosine similarity of two unit vectors is just their dot product. */
    static double cosine(float[] a, float[] b) {
        double dot = 0;
        for (int i = 0; i < a.length; i++) dot += a[i] * b[i];
        return dot;
    }

    private static float[] normalize(float[] v) {
        double norm = 0;
        for (float x : v) norm += x * x;
        norm = Math.sqrt(norm);
        if (norm == 0) return v;
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) out[i] = (float) (v[i] / norm);
        return out;
    }
}
