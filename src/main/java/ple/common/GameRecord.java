package ple.common;

public final class GameRecord {
    public static final int WINNER_NONE = 0;
    public static final int WINNER_A = 1;
    public static final int WINNER_B = 2;

    private static final int FIELD_COUNT = 9;
    private static final int INDEX_PLAYER_A = 0;
    private static final int INDEX_PLAYER_B = 1;
    private static final int INDEX_DECK_A = 2;
    private static final int INDEX_DECK_B = 3;
    private static final int INDEX_ROUND = 4;
    private static final int INDEX_TIME = 5;
    private static final int INDEX_WINNER = 6;
    private static final int INDEX_BUCKET_ONE = 7;
    private static final int INDEX_BUCKET_TWO = 8;
    private static final String FIELD_SEPARATOR = "\t";

    private final String playerA;
    private final String playerB;
    private final String deckA;
    private final String deckB;
    private final String round;
    private final String time;
    private final int winner;
    private final long bucketOne;
    private final long bucketTwo;

    public GameRecord(String playerA, String playerB, String deckA, String deckB, String round,
                      String time, int winner, long bucketOne, long bucketTwo) {
        this.playerA = sanitize(playerA);
        this.playerB = sanitize(playerB);
        this.deckA = sanitize(deckA);
        this.deckB = sanitize(deckB);
        this.round = sanitize(round);
        this.time = sanitize(time);
        this.winner = winner;
        this.bucketOne = bucketOne;
        this.bucketTwo = bucketTwo;
    }

    public static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
    }

    public static GameRecord fromLine(String line) {
        String[] fields = line.split(FIELD_SEPARATOR, -1);
        if (fields.length < FIELD_COUNT) {
            return null;
        }
        return new GameRecord(
                fields[INDEX_PLAYER_A],
                fields[INDEX_PLAYER_B],
                fields[INDEX_DECK_A],
                fields[INDEX_DECK_B],
                fields[INDEX_ROUND],
                fields[INDEX_TIME],
                parseInt(fields[INDEX_WINNER]),
                parseLong(fields[INDEX_BUCKET_ONE]),
                parseLong(fields[INDEX_BUCKET_TWO]));
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (RuntimeException exception) {
            return WINNER_NONE;
        }
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (RuntimeException exception) {
            return 0L;
        }
    }

    public String toLine() {
        return String.join(FIELD_SEPARATOR, playerA, playerB, deckA, deckB, round, time,
                String.valueOf(winner), String.valueOf(bucketOne), String.valueOf(bucketTwo));
    }

    public GameRecord canonicalOrder() {
        if (playerA.compareTo(playerB) <= 0) {
            return this;
        }
        int swappedWinner = winner == WINNER_A ? WINNER_B : (winner == WINNER_B ? WINNER_A : WINNER_NONE);
        return new GameRecord(playerB, playerA, deckB, deckA, round, time,
                swappedWinner, bucketOne, bucketTwo);
    }

    public String playerA() {
        return playerA;
    }

    public String playerB() {
        return playerB;
    }

    public String deckA() {
        return deckA;
    }

    public String deckB() {
        return deckB;
    }

    public String round() {
        return round;
    }

    public int winner() {
        return winner;
    }

    public long bucketOne() {
        return bucketOne;
    }

    public long bucketTwo() {
        return bucketTwo;
    }
}
