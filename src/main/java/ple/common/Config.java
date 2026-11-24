package ple.common;

import org.apache.hadoop.conf.Configuration;

public final class Config {
    public static final String TIME_WINDOW_MS = "ple.time.window.ms";
    public static final String TIME_TOLERANCE_MS = "ple.time.tolerance.ms";
    public static final String ARCHETYPE_SIZES = "ple.archetype.sizes";
    public static final String ARCHETYPE_HEX = "ple.archetype.hex";
    public static final String DECK_SIZE = "ple.deck.size";

    private Config() {
    }

    public static long getLong(Configuration conf, String key, long defaultValue) {
        return conf.getLong(key, defaultValue);
    }

    public static boolean getBoolean(Configuration conf, String key, boolean defaultValue) {
        return conf.getBoolean(key, defaultValue);
    }

    public static int getInt(Configuration conf, String key, int defaultValue) {
        return conf.getInt(key, defaultValue);
    }

    public static int[] archetypeSizes(Configuration conf) {
        String raw = conf.get(ARCHETYPE_SIZES, "1").trim();
        boolean[] selected = new boolean[9];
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
                    if (i >= 1 && i <= 8) {
                        selected[i] = true;
                    }
                }
            } else {
                int size = Integer.parseInt(token);
                if (size >= 1 && size <= 8) {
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
        for (int i = 1; i <= 8; i++) {
            if (selected[i]) {
                result[index++] = i;
            }
        }
        if (result.length == 0) {
            return new int[]{1};
        }
        return result;
    }
}
