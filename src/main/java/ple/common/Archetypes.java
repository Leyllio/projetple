package ple.common;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class Archetypes {
    private static final int HEX_DIGITS = 4;
    private static final String HEX_FORMAT = "%0" + HEX_DIGITS + "x";
    private static final String CARD_SEPARATOR = ",";

    private Archetypes() {
    }

    public static List<String> generate(String deckCsv, int[] sizes, boolean hex) {
        List<String> cards = new ArrayList<>();
        if (!deckCsv.isEmpty()) {
            cards.addAll(Arrays.asList(deckCsv.split(CARD_SEPARATOR)));
        }
        sortCards(cards);
        List<String> result = new ArrayList<>();
        int limit = 1 << cards.size();
        for (int mask = 1; mask < limit; mask++) {
            if (!hasSize(Integer.bitCount(mask), sizes)) {
                continue;
            }
            result.add(archetypeKey(cards, mask, hex));
        }
        return result;
    }

    private static String archetypeKey(List<String> cards, int mask, boolean hex) {
        StringBuilder key = new StringBuilder();
        boolean first = true;
        for (int index = 0; index < cards.size(); index++) {
            if ((mask & (1 << index)) == 0) {
                continue;
            }
            if (!first && !hex) {
                key.append(CARD_SEPARATOR);
            }
            key.append(formatCard(cards.get(index), hex));
            first = false;
        }
        return key.toString();
    }

    public static void sortCards(List<String> cards) {
        long[] values = new long[cards.size()];
        boolean numeric = true;
        for (int index = 0; index < cards.size(); index++) {
            try {
                values[index] = Long.parseLong(cards.get(index));
            } catch (NumberFormatException exception) {
                numeric = false;
                break;
            }
        }
        if (numeric) {
            List<Integer> order = new ArrayList<>();
            for (int index = 0; index < cards.size(); index++) {
                order.add(index);
            }
            order.sort(Comparator.comparingLong(index -> values[index]));
            List<String> sorted = new ArrayList<>();
            for (int index : order) {
                sorted.add(cards.get(index));
            }
            cards.clear();
            cards.addAll(sorted);
        } else {
            Collections.sort(cards);
        }
    }

    public static boolean hasSize(int size, int[] sizes) {
        for (int candidate : sizes) {
            if (candidate == size) {
                return true;
            }
        }
        return false;
    }

    public static long countPerDeck(int deckSize, int[] sizes) {
        if (deckSize <= 0 || sizes == null || sizes.length == 0) {
            return 1L;
        }
        boolean[] seen = new boolean[deckSize + 1];
        long total = 0L;
        for (int size : sizes) {
            if (size >= 1 && size <= deckSize && !seen[size]) {
                seen[size] = true;
                total += binomial(deckSize, size);
            }
        }
        return total > 0L ? total : 1L;
    }

    private static long binomial(int n, int k) {
        int r = Math.min(k, n - k);
        long result = 1L;
        for (int i = 1; i <= r; i++) {
            result = result * (n - r + i) / i;
        }
        return result;
    }

    public static String canonical(String first, String second) {
        return first.compareTo(second) <= 0 ? first : second;
    }

    private static String formatCard(String card, boolean hex) {
        if (!hex) {
            return card;
        }
        try {
            return String.format(Locale.ROOT, HEX_FORMAT, Integer.parseInt(card));
        } catch (NumberFormatException exception) {
            return card;
        }
    }
}
