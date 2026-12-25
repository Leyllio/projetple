package ple.common;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ArchetypesTest {
    @Test
    public void generatesSingleCardArchetypes() {
        List<String> result = Archetypes.generate("1,2,3,4,5,6,7,8", new int[]{1}, false);
        assertEquals(8, result.size());
        assertTrue(result.contains("1"));
        assertTrue(result.contains("8"));
        assertFalse(result.contains("1,2"));
    }

    @Test
    public void generatesFullDeckAndHexEncoding() {
        List<String> full = Archetypes.generate("8,7,6,5,4,3,2,1", new int[]{8}, false);
        assertEquals(1, full.size());
        assertEquals("1,2,3,4,5,6,7,8", full.get(0));
        List<String> hex = Archetypes.generate("1,2", new int[]{1}, true);
        assertTrue(hex.contains("0001"));
        assertTrue(hex.contains("0002"));
    }

    @Test
    public void canonicalisesPairOrder() {
        assertEquals("0001", Archetypes.canonical("0006", "0001"));
        assertEquals("0001;0006", "0001" + ";" + "0006");
        assertTrue(Archetypes.hasSize(4, new int[]{1, 4}));
        assertFalse(Archetypes.hasSize(3, new int[]{1, 4}));
    }

    @Test
    public void recordRoundTripKeepsCanonicalPair() {
        GameRecord record = new GameRecord("A", "B", "1,2", "3,4", "r1", "t", 1, 10L, 11L);
        GameRecord mirrored = new GameRecord("B", "A", "3,4", "1,2", "r1", "t", 2, 10L, 11L);
        GameRecord restored = GameRecord.fromLine(record.toLine());
        assertEquals(record.toLine(), restored.toLine());
        assertEquals("A", record.canonicalOrder().playerA());
        assertEquals(record.canonicalOrder().toLine(), mirrored.canonicalOrder().toLine());
    }

    @Test
    public void countsArchetypesPerDeck() {
        assertEquals(8L, Archetypes.countPerDeck(8, new int[]{1}));
        assertEquals(28L, Archetypes.countPerDeck(8, new int[]{2}));
        assertEquals(1L, Archetypes.countPerDeck(8, new int[]{8}));
        assertEquals(255L, Archetypes.countPerDeck(8, new int[]{1, 2, 3, 4, 5, 6, 7, 8}));
        assertEquals(8L, Archetypes.countPerDeck(8, new int[]{1, 1}));
    }
}
