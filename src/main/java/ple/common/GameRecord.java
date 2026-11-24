package ple.common;

public final class GameRecord {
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
        String[] fields = line.split("\t", -1);
        if (fields.length < 9) {
            return null;
        }
        return new GameRecord(fields[0], fields[1], fields[2], fields[3], fields[4], fields[5],
                parseInt(fields[6]), parseLong(fields[7]), parseLong(fields[8]));
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (RuntimeException exception) {
            return 0;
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
        return String.join("\t", playerA, playerB, deckA, deckB, round, time,
                String.valueOf(winner), String.valueOf(bucketOne), String.valueOf(bucketTwo));
    }

    public GameRecord canonicalOrder() {
        if (playerA.compareTo(playerB) <= 0) {
            return this;
        }
        return new GameRecord(playerB, playerA, deckB, deckA, round, time,
                winner == 1 ? 2 : (winner == 2 ? 1 : 0), bucketOne, bucketTwo);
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

    public String time() {
        return time;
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
