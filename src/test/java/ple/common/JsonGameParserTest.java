package ple.common;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class JsonGameParserTest {
    private final JsonGameParser parser = new JsonGameParser(5000L, 3000L, 8);

    @Test
    public void parsesPlayersDecksAndWinner() {
        GameRecord record = parser.parse("{\"player1\":\"A\",\"deck1\":[1,2,3,4,5,6,7,8],"
                + "\"player2\":\"B\",\"deck2\":[9,10,11,12,13,14,15,16],\"round\":\"r1\","
                + "\"date\":\"2026-01-01T10:00:00Z\",\"winner\":1}");
        assertNotNull(record);
        assertEquals("A", record.playerA());
        assertEquals("B", record.playerB());
        assertEquals("1,2,3,4,5,6,7,8", record.deckA());
        assertEquals("9,10,11,12,13,14,15,16", record.deckB());
        assertEquals("r1", record.round());
        assertEquals(1, record.winner());
    }

    @Test
    public void mirroredGamesShareTheSameCanonicalGameKey() {
        String firstLine = "{\"player1\":\"A\",\"deck1\":[1,2,3,4,5,6,7,8],"
                + "\"player2\":\"B\",\"deck2\":[9,10,11,12,13,14,15,16],\"round\":\"r1\","
                + "\"date\":\"2026-01-01T10:00:00Z\",\"winner\":1}";
        String secondLine = "{\"player1\":\"B\",\"deck1\":[9,10,11,12,13,14,15,16],"
                + "\"player2\":\"A\",\"deck2\":[1,2,3,4,5,6,7,8],\"round\":\"r1\","
                + "\"date\":\"2026-01-01T10:00:02Z\",\"winner\":2}";
        GameRecord first = parser.parse(firstLine).canonicalOrder();
        GameRecord second = parser.parse(secondLine).canonicalOrder();
        assertEquals(first.playerA(), second.playerA());
        assertEquals(first.playerB(), second.playerB());
        assertEquals(first.deckA(), second.deckA());
        assertEquals(first.deckB(), second.deckB());
        assertEquals(first.round(), second.round());
        assertEquals(first.bucketOne(), second.bucketOne());
        assertEquals(1, first.winner());
        assertEquals(1, second.winner());
    }

    @Test
    public void rejectsBadInput() {
        assertNull(parser.parse("{not json"));
        assertNull(parser.parse("{\"player1\":\"C\",\"deck1\":[1,2,3],\"player2\":\"D\","
                + "\"deck2\":[4,5,6]}"));
    }

    @Test
    public void parsesRawDataSchema() {
        String line = "{\"date\":\"2024-09-23T16:04:46Z\",\"game\":\"pathOfLegend\",\"round\":0,"
                + "\"winner\":1,\"players\":[{\"utag\":\"#U82CQ9C8Q\",\"ctag\":\"#QYPVC8RG\","
                + "\"exp\":32,\"deck\":\"00010512213c5b5c\"},{\"utag\":\"#8QRCGQJC\",\"deck\":\"080c111416235b66\"}]}";
        GameRecord record = parser.parse(line);
        assertNotNull(record);
        assertEquals("#U82CQ9C8Q", record.playerA());
        assertEquals("#8QRCGQJC", record.playerB());
        assertEquals("00,01,05,12,21,3c,5b,5c", record.deckA());
        assertEquals("08,0c,11,14,16,23,5b,66", record.deckB());
        assertEquals("0", record.round());
        assertEquals(2, record.winner());
    }

    @Test
    public void acceptsNestedPlayerObjects() {
        GameRecord record = parser.parse("{\"match\":{\"p1\":{\"id\":\"X\",\"cards\":[1,2,3,4,5,6,7,8]},"
                + "\"p2\":{\"id\":\"Y\",\"cards\":[9,10,11,12,13,14,15,16]},\"round\":7,"
                + "\"battleTime\":\"2026-01-01T10:00:00Z\",\"result\":\"X\"}}");
        assertNotNull(record);
        assertEquals("1,2,3,4,5,6,7,8", record.deckA());
        assertEquals("9,10,11,12,13,14,15,16", record.deckB());
        assertEquals(1, record.winner());
    }
}
