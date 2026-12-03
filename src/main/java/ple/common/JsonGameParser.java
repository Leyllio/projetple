package ple.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Parseur tolérant des lignes JSON du master dataset et des schémas de test.
 *
 * <p>Il découvre les decks (chaîne hexadécimale ou tableau de cartes), les identifiants
 * joueurs, le round, la date et le gagnant. Les dates sont converties en buckets temporels
 * pour la déduplication des matchs miroirs.</p>
 */
public final class JsonGameParser {
    private static final Pattern DECK_FIELD = Pattern.compile("(?i)(deck|cards|cardids|card_ids|team)");
    private static final Pattern PLAYER_FIELD = Pattern.compile("(?i)(player|user|account|tag|^p[12]$)");
    private static final Pattern ID_FIELD = Pattern.compile("(?i)(^id$|^card$|cardid|card_id|idcard)");
    private static final Pattern PLAYER_ID_FIELD = Pattern.compile(
            "(?i)(^id$|^tag$|^utag$|^ctag$|^playerid$|player_id$|accountid$|account_id$)");
    private static final Pattern TIME_FIELD = Pattern.compile("(?i)(date|time|timestamp)");
    private static final Pattern ROUND_FIELD = Pattern.compile("(?i)(^round$|round.*id|match.*id|battle.*id)");
    private static final Pattern WIN_FIELD = Pattern.compile("(?i)(winner|win|result|outcome)");
    private static final Pattern HEX = Pattern.compile("^[0-9a-f]+$");
    private static final Pattern WINNER_A = Pattern.compile("(1|p1|player1|a|true|first|winner1)");
    private static final Pattern WINNER_B = Pattern.compile("(2|p2|player2|b|false|second|winner2)");

    private static final int MAX_DECK_DEPTH = 6;
    private static final int MAX_SCALAR_DEPTH = 8;
    private static final int HEX_CHARS_PER_CARD = 2;
    private static final long MILLIS_THRESHOLD = 100_000_000_000L;
    private static final long SECONDS_THRESHOLD = 1_000_000_000L;
    private static final long MILLIS_PER_SECOND = 1000L;
    private static final String HEX_PREFIX = "0x";
    private static final String ZERO = "0";
    private static final String ONE = "1";

    private final ObjectMapper mapper;
    private final long window;
    private final long tolerance;
    private final int deckSize;

    public JsonGameParser(long window, long tolerance, int deckSize) {
        this.mapper = new ObjectMapper();
        this.window = window > 0 ? window : Config.DEFAULT_TIME_WINDOW_MS;
        this.tolerance = Math.max(0L, tolerance);
        this.deckSize = deckSize > 0 ? deckSize : Config.DEFAULT_DECK_SIZE;
    }

    public GameRecord parse(String line) {
        JsonNode root;
        try {
            root = mapper.readTree(line);
        } catch (Exception exception) {
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        List<DeckCandidate> candidates = new ArrayList<>();
        collectDecks((ObjectNode) root, candidates, 0);
        candidates.removeIf(candidate -> candidate.cards.size() != deckSize);
        if (candidates.size() < 2) {
            return null;
        }
        candidates.sort(Comparator.comparingInt((DeckCandidate candidate) -> candidate.cards.size()).reversed());
        DeckCandidate first = candidates.get(0);
        DeckCandidate second = candidates.get(1);
        String deckA = canonicalDeck(first);
        String deckB = canonicalDeck(second);
        if (deckA.isEmpty() || deckB.isEmpty()) {
            return null;
        }
        String playerA = playerOf(first, deckA);
        String playerB = playerOf(second, deckB);
        if (playerA.equals(playerB)) {
            playerA = deckA;
            playerB = deckB;
        }
        String round = findScalar(root, ROUND_FIELD, 0).orElse("");
        String time = findScalar(root, TIME_FIELD, 0).orElse("");
        long[] buckets = buckets(time);
        boolean zeroBasedWinner = root.has("players") && root.get("players").isArray()
                && root.get("players").size() >= 2;
        int winner = winnerOf(root, playerA, playerB, zeroBasedWinner);
        return new GameRecord(playerA, playerB, deckA, deckB, round, time, winner, buckets[0], buckets[1]);
    }

    private void collectDecks(ObjectNode parent, List<DeckCandidate> found, int depth) {
        if (depth > MAX_DECK_DEPTH) {
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = parent.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String name = entry.getKey();
            JsonNode value = entry.getValue();
            if (value instanceof ArrayNode && value.size() == deckSize) {
                List<String> cards = cardsOf((ArrayNode) value);
                if (DECK_FIELD.matcher(name).find() || cards.size() == deckSize) {
                    found.add(new DeckCandidate(parent, name, cards));
                }
            } else if (value.isTextual() && DECK_FIELD.matcher(name).find()) {
                List<String> cards = decodeHexDeck(value.asText());
                if (cards.size() == deckSize) {
                    found.add(new DeckCandidate(parent, name, cards));
                }
            }
            if (value instanceof ObjectNode) {
                collectDecks((ObjectNode) value, found, depth + 1);
            } else if (value instanceof ArrayNode) {
                for (JsonNode item : value) {
                    if (item instanceof ObjectNode) {
                        collectDecks((ObjectNode) item, found, depth + 1);
                    }
                }
            }
        }
    }

    private List<String> cardsOf(ArrayNode array) {
        List<String> cards = new ArrayList<>();
        for (JsonNode item : array) {
            String card = cardId(item);
            if (card != null && !card.isEmpty()) {
                cards.add(card.replace(',', '_'));
            }
        }
        return cards;
    }

    private List<String> decodeHexDeck(String raw) {
        List<String> cards = new ArrayList<>();
        String text = raw.trim().toLowerCase(Locale.ROOT);
        if (text.startsWith(HEX_PREFIX)) {
            text = text.substring(HEX_PREFIX.length());
        }
        if (!HEX.matcher(text).matches()) {
            return cards;
        }
        if (text.length() == deckSize * HEX_CHARS_PER_CARD) {
            for (int index = 0; index < text.length(); index += HEX_CHARS_PER_CARD) {
                cards.add(text.substring(index, index + HEX_CHARS_PER_CARD));
            }
        } else if (text.length() == deckSize) {
            for (int index = 0; index < text.length(); index++) {
                cards.add(text.substring(index, index + 1));
            }
        }
        return cards;
    }

    private String canonicalDeck(DeckCandidate candidate) {
        List<String> cards = new ArrayList<>(candidate.cards);
        Archetypes.sortCards(cards);
        return String.join(",", cards);
    }

    private String cardId(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.isValueNode()) {
            return node.asText();
        }
        if (node instanceof ObjectNode) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            String fallback = null;
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                if (!entry.getValue().isValueNode()) {
                    continue;
                }
                if (ID_FIELD.matcher(entry.getKey()).find()) {
                    return entry.getValue().asText();
                }
                if (fallback == null) {
                    fallback = entry.getValue().asText();
                }
            }
            return fallback;
        }
        return null;
    }

    private String playerOf(DeckCandidate candidate, String fallback) {
        ObjectNode parent = candidate.parent;
        String suffix = candidate.field.replaceAll("(?i).*?([12]).*", "$1");
        if (suffix.equals("1") || suffix.equals("2")) {
            String player = findPlayer(parent, "player" + suffix, "p" + suffix, "user" + suffix);
            if (!player.isEmpty()) {
                return player;
            }
        }
        String player = findPlayer(parent);
        if (!player.isEmpty()) {
            return player;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = parent.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            if (PLAYER_ID_FIELD.matcher(entry.getKey()).find() && entry.getValue().isValueNode()) {
                String text = entry.getValue().asText();
                if (!text.isEmpty()) {
                    return GameRecord.sanitize(text);
                }
            }
        }
        return fallback;
    }

    private String findPlayer(ObjectNode parent, String... preferred) {
        for (String name : preferred) {
            JsonNode value = parent.get(name);
            if (value != null && value.isValueNode() && !value.asText().isEmpty()) {
                return GameRecord.sanitize(value.asText());
            }
        }
        Iterator<Map.Entry<String, JsonNode>> fields = parent.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String name = entry.getKey();
            JsonNode value = entry.getValue();
            if (!value.isValueNode() || DECK_FIELD.matcher(name).find() || TIME_FIELD.matcher(name).find()
                    || WIN_FIELD.matcher(name).find()) {
                continue;
            }
            if (PLAYER_FIELD.matcher(name).find() && !name.toLowerCase(Locale.ROOT).contains("deck")) {
                String text = value.asText();
                if (!text.isEmpty()) {
                    return GameRecord.sanitize(text);
                }
            }
        }
        return "";
    }

    private Optional<String> findScalar(JsonNode node, Pattern pattern, int depth) {
        if (depth > MAX_SCALAR_DEPTH || !(node instanceof ObjectNode)) {
            return Optional.empty();
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            if (pattern.matcher(entry.getKey()).find() && entry.getValue().isValueNode()) {
                return Optional.of(entry.getValue().asText());
            }
        }
        fields = node.fields();
        while (fields.hasNext()) {
            JsonNode value = fields.next().getValue();
            if (value instanceof ObjectNode) {
                Optional<String> found = findScalar(value, pattern, depth + 1);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }

    private long[] buckets(String rawTime) {
        Long millis = parseTime(rawTime);
        if (millis == null) {
            long hash = rawTime.hashCode();
            return new long[]{hash, hash};
        }
        return new long[]{Math.floorDiv(millis, window), Math.floorDiv(millis + tolerance, window)};
    }

    private Long parseTime(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            long number = Long.parseLong(value);
            if (number > MILLIS_THRESHOLD) {
                return number;
            }
            if (number > SECONDS_THRESHOLD) {
                return number * MILLIS_PER_SECOND;
            }
            return number;
        } catch (NumberFormatException ignored) {
        }
        try {
            return OffsetDateTime.parse(value).toInstant().toEpochMilli();
        } catch (DateTimeParseException ignored) {
        }
        try {
            return Instant.parse(value).toEpochMilli();
        } catch (DateTimeParseException ignored) {
        }
        try {
            return LocalDateTime.parse(value).toInstant(ZoneOffset.UTC).toEpochMilli();
        } catch (DateTimeParseException ignored) {
        }
        return null;
    }

    private int winnerOf(JsonNode root, String playerA, String playerB, boolean zeroBased) {
        Optional<String> raw = findScalar(root, WIN_FIELD, 0);
        if (!raw.isPresent()) {
            return GameRecord.WINNER_NONE;
        }
        String value = raw.get().trim().toLowerCase(Locale.ROOT);
        if (zeroBased) {
            if (value.equals(ZERO)) {
                return GameRecord.WINNER_A;
            }
            if (value.equals(ONE)) {
                return GameRecord.WINNER_B;
            }
        }
        if (WINNER_A.matcher(value).matches()) {
            return GameRecord.WINNER_A;
        }
        if (WINNER_B.matcher(value).matches()) {
            return GameRecord.WINNER_B;
        }
        if (value.equals(playerA.toLowerCase(Locale.ROOT))) {
            return GameRecord.WINNER_A;
        }
        if (value.equals(playerB.toLowerCase(Locale.ROOT))) {
            return GameRecord.WINNER_B;
        }
        return GameRecord.WINNER_NONE;
    }

    private static final class DeckCandidate {
        private final ObjectNode parent;
        private final String field;
        private final List<String> cards;

        private DeckCandidate(ObjectNode parent, String field, List<String> cards) {
            this.parent = parent;
            this.field = field;
            this.cards = cards;
        }
    }
}
