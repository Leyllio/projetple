package ple.common;

import org.apache.hadoop.conf.Configuration;

/**
 * Clés de configuration Hadoop et valeurs par défaut du projet.
 */
public final class Config {
    public static final String TIME_WINDOW_MS = "ple.time.window.ms";
    public static final String TIME_TOLERANCE_MS = "ple.time.tolerance.ms";
    public static final String ARCHETYPE_SIZES = "ple.archetype.sizes";
    public static final String ARCHETYPE_HEX = "ple.archetype.hex";
    public static final String DECK_SIZE = "ple.deck.size";
    public static final String REDUCERS = "ple.reducers";
    public static final String REDUCER_BYTES = "ple.reducer.bytes";
    public static final String MAX_REDUCERS = "ple.reducers.max";
    public static final String COMPRESS_INTERMEDIATE = "ple.compress.intermediate";
    public static final String COMPRESS_MAP_OUTPUT = "ple.compress.map.output";
    public static final String GRAPH_COMBINE_ENTRIES = "ple.graph.combine.entries";
    public static final String STATS_TOP_K = "ple.stats.topk";

    public static final long DEFAULT_TIME_WINDOW_MS = 5000L;
    public static final long DEFAULT_TIME_TOLERANCE_MS = 3000L;
    public static final int DEFAULT_DECK_SIZE = 8;
    public static final String DEFAULT_ARCHETYPE_SIZES = "1";
    public static final int MIN_ARCHETYPE_SIZE = 1;
    public static final int MAX_ARCHETYPE_SIZE = 8;
    public static final int DEFAULT_GRAPH_COMBINE_ENTRIES = 200_000;
    public static final int DEFAULT_STATS_TOP_K = 50;

    private Config() {
    }

    private static long getLong(Configuration conf, String key, long defaultValue) {
        return conf.getLong(key, defaultValue);
    }

    private static boolean getBoolean(Configuration conf, String key, boolean defaultValue) {
        return conf.getBoolean(key, defaultValue);
    }

    private static int getInt(Configuration conf, String key, int defaultValue) {
        return conf.getInt(key, defaultValue);
    }

    public static long timeWindow(Configuration conf) {
        return getLong(conf, TIME_WINDOW_MS, DEFAULT_TIME_WINDOW_MS);
    }

    public static long timeTolerance(Configuration conf) {
        return getLong(conf, TIME_TOLERANCE_MS, DEFAULT_TIME_TOLERANCE_MS);
    }

    public static int deckSize(Configuration conf) {
        return getInt(conf, DECK_SIZE, DEFAULT_DECK_SIZE);
    }

    public static boolean archetypeHex(Configuration conf) {
        return getBoolean(conf, ARCHETYPE_HEX, false);
    }

    public static int graphCombineEntries(Configuration conf) {
        return Math.max(1, getInt(conf, GRAPH_COMBINE_ENTRIES, DEFAULT_GRAPH_COMBINE_ENTRIES));
    }

    public static int statsTopK(Configuration conf) {
        return Math.max(1, getInt(conf, STATS_TOP_K, DEFAULT_STATS_TOP_K));
    }

    public static int[] archetypeSizes(Configuration conf) {
        String raw = conf.get(ARCHETYPE_SIZES, DEFAULT_ARCHETYPE_SIZES).trim();
        boolean[] selected = new boolean[MAX_ARCHETYPE_SIZE + 1];
        String[] parts = raw.split(",");
        for (String part : parts) {
            String token = part.trim();
            if (token.isEmpty()) {
                continue;
            }
            int dash = token.indexOf('-');
            if (dash > 0) {
                int from = Integer.parseInt(token.substring(0, dash).trim());
                int to = Integer.parseInt(token.substring(dash + 1).trim());
                for (int i = from; i <= to; i++) {
                    if (i >= MIN_ARCHETYPE_SIZE && i <= MAX_ARCHETYPE_SIZE) {
                        selected[i] = true;
                    }
                }
            } else {
                int size = Integer.parseInt(token);
                if (size >= MIN_ARCHETYPE_SIZE && size <= MAX_ARCHETYPE_SIZE) {
                    selected[size] = true;
                }
            }
        }
        int total = 0;
        for (boolean value : selected) {
            if (value) {
                total++;
            }
        }
        int[] result = new int[total];
        int index = 0;
        for (int i = MIN_ARCHETYPE_SIZE; i <= MAX_ARCHETYPE_SIZE; i++) {
            if (selected[i]) {
                result[index++] = i;
            }
        }
        if (result.length == 0) {
            return new int[]{MIN_ARCHETYPE_SIZE};
        }
        return result;
    }
}
