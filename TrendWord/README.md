# TrendWord

A daily word-guessing game for the terminal, written in Java. Inspired by Wordle and Semantle, but the
answers come from what the world is searching for today.

Each day the game picks **five hidden topics** from the trending Google searches. You type any word or short
phrase, and the game scores how close in *meaning* your guess is to each topic (0-100). Use the scores to
work out what the topics are, then guess a topic exactly to solve it. Find all five to finish the day.

At the start you are told the **category** of each topic (every puzzle has five topics from five different
categories) and the **shape** of each answer (one blank per letter), so you know where to begin:

```
  Today's categories (each topic fits one, and each letter is a blank):
    T1  Money & Business    _ _ _   _ _ _ _ _ _
    T2  Technology          _ _ _ _ _
    T3  Food & Drink        _ _ _ _ _
```

Your **final score** is out of 1000: `1000 - 15 x (guesses beyond 5) - 40 x (hints used)`, so a perfect game
(one guess per topic, no hints) scores 1000. Giving up scores 0. Ratings: S 850+, A 700+, B 550+, C 400+, D below.

```
    #  Guess                        T1      T2      T3      T4      T5
    3  money                      30.9    74.0    17.1    32.5    75.2

  T2  [##########]  74.0  burning  best: "money"
  T5  [##########]  75.2  burning  best: "money"
```

(Here "money" is very close to two topics, which turn out to be *student loans* and *tax refund*.)

## Running it

Requires **Java 17 or newer** (no other dependencies).

```bash
./run.sh                 # compiles on first run, then plays
./run.sh --offline       # skip Google Trends and use the built-in topic list
./run.sh --geo=GB        # trends for another country (two-letter code)
./run.sh --reset         # discard today's saved progress and start over
./run.sh --no-color      # plain text (colors are on automatically in a real terminal)
```

Without the script (also works on Windows), from this folder:

```bash
javac -d out src/*.java
java -cp out Main
```

The game must be started from this folder because it reads `data/vectors.txt.gz`.

### Commands

| Command | What it does |
|---|---|
| any word or phrase | make a guess |
| `/hint N` | reveal one more leading letter of each word in target N (-40 points) |
| `/history` | show every guess and its scores |
| `/status` | show your closest guess for each target |
| `/stats` | lifetime statistics (played, solved, average guesses, streaks) |
| `/giveup` | reveal all answers and end today's puzzle |
| `/quit` | save and exit |

Progress is saved after every guess in `~/.trendword/` (override with the `TRENDWORD_HOME` environment
variable), so you can quit and resume the same day's puzzle.

## How it works

**1. Words become numbers.** The game uses pre-trained GloVe word embeddings (50 dimensions, trained on
Wikipedia and Gigaword news). Each word is a list of 50 numbers, learned so that words used in similar
contexts get similar numbers. `WordVectors.java` loads the 40,000 most common words.

**2. Phrases are averaged.** A multi-word topic such as "student loans" is the average of its word vectors
(after dropping filler words like "the", "of", "vs"). Every vector is scaled to length 1 first so that long
or rare words don't dominate.

**3. Similarity is the angle between vectors.** The score is the *cosine similarity* of the guess vector
and the target vector, times 100. Two vectors pointing the same way score high; unrelated ones score near 0.
Because the vectors have length 1, this is just their dot product.

**4. Categories.** The ten categories are Sports, Entertainment, Technology, Money & Business, Politics &
News, Weather & Nature, Food & Drink, Health & Science, Holidays & Culture, and Travel & Places. A topic's
category comes from (a) a hand-checked label for the built-in topics, (b) keywords such as "vs", "nfl",
"recipe" or "forecast", or (c) the closest category by cosine similarity to a few typical words per
category. If none of these is confident, the topic is skipped, because a wrong category would be a
misleading clue.

**5. Temperature labels.** cold (<25), cool, warm (40), hot (55), burning (70+). These thresholds were
tuned by hand against GloVe's score range, where related words typically land between 40 and 80.

**6. Daily puzzle.** `Game.create` shuffles the candidate topics using today's date as the random seed,
skips topics the model mostly doesn't know, that share a word with a chosen topic, that are in an already
used category, or whose category isn't confident, and takes five. The day's puzzle is saved on first run, so it stays the same all day even though the live trends change.

**7. Trend data.** `TrendFetcher.java` downloads Google's public Trends RSS feed
(`trends.google.com/trending/rss?geo=US`) and reads the `<title>` of each `<item>`. The XML parser has DTDs
disabled because the data comes from the network. If the feed is unreachable or its format changes, the
game falls back to a built-in list of topics, so it always works.

### Files

| File | Role |
|---|---|
| `src/Main.java` | terminal interface, commands, display |
| `src/Game.java` | puzzle state, guess scoring, hints, final score, save/resume |
| `src/Categories.java` | assigns each topic one of ten categories |
| `src/WordVectors.java` | loading embeddings, phrase vectors, cosine similarity |
| `src/TrendFetcher.java` | Google Trends RSS download and parsing, offline topic list |
| `src/Stats.java` | lifetime statistics |
| `data/vectors.txt.gz` | the trimmed GloVe vectors (rebuild with `tools/make_vectors.sh`) |

## Known limitations

- Because five different categories are required and unsure categories are skipped, real trending topics
  that are hard to categorize (often people's names) are less likely to be chosen. If fewer than five
  usable topics remain, the rest come from the built-in list and the header says "some topics from the
  built-in list".
- Trending searches are often names, scores or brand-new words ("kendrick lamar", "chiefs vs bills") that
  GloVe, trained on older text, may not know. Topics the model mostly doesn't know are skipped; for a topic
  with one unknown word, only the known words count toward its score. You can still solve any topic by typing
  it exactly.
- Embeddings capture *association*, not strict meaning, so "doctor" can be close to "hospital" and to
  "nurse". Scores for proper names are the least reliable.
- With 5 targets, a very general guess (like "money") scores moderately high against many topics. Specific
  guesses give the most information.
- I could not test the live Google Trends download in my build environment (it blocks that site), so check it
  on your machine: the startup line should say "N found". If it says "unavailable", you are offline or Google
  changed the feed; the game still runs on the built-in list.

## Ideas for next steps

Difficulty levels (e.g. 3 vs 7 targets, or no temperature labels), a larger embedding model (GloVe 100d/300d),
a "closest word" reveal after giving up, and sharing results as text like Wordle.

## AI tools used

*Add your own notes here before submitting; your proposal asks for AI use to be documented.* This
implementation was generated with Claude (Anthropic), including the game design, the code, and the
choice of GloVe vectors. Tested with scripted play-throughs, including unknown words, duplicate guesses, hints,
resume after quitting, giving up, and RSS parsing of a sample feed.

## Credits

Word vectors: GloVe `glove-wiki-gigaword-50` (Pennington, Socher and Manning, 2014), distributed via
gensim-data. Trend data: Google Trends.
