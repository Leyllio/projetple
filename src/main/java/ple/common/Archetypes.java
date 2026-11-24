package ple.common;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class Archetypes {
    private Archetypes() {
    }

    public static List<String> generate(String deckCsv, int[] sizes, boolean hex) {
        List<String> cards = new ArrayList<>();
        if (!deckCsv.isEmpty()) {
            cards.addAll(Arrays.asList(deckCsv.split(",")));
        }
        sortCards(cards);
        List<String> result = new ArrayList<>();
        int limit = 1 << cards.size();
        for (int mask = 1; mask < limit; mask++) {
            if (!hasSize(Integer.bitCount(mask), sizes)) {
                continue;
            }
            StringBuilder key = new StringBuilder();
            boolean first = true;
            for (int index = 0; index < cards.size(); index++) {
                if ((mask & (1 << index)) == 0) {
                    continue;
                }
                if (!first && !hex) {
                    key.append(',');
                }
                key.append(formatCard(cards.get(index), hex));
                first = false;
            }
            result.add(key.toString());
        }
        return result;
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
            java.util.Collections.sort(cards);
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

    public static String canonical(String first, String second) {
        return first.compareTo(second) <= 0 ? first : second;
    }

    public static int compare(String first, String second) {
        return first.compareTo(second);
    }

    private static String formatCard(String card, boolean hex) {
        if (!hex) {
            return card;
        }
        try {
            return String.format(java.util.Locale.ROOT, "%04x", Integer.parseInt(card));
        } catch (NumberFormatException exception) {
            return card;
        }
    }
}
