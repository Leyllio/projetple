package ple.cleaning;

import org.junit.Test;

import ple.common.GameRecord;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class CleaningJobTest {
    @Test
    public void mirrorKeyUsesDecksAndTimeNotPlayerTags() {
        GameRecord first = new GameRecord("A", "B", "1,2", "3,4", "r1", "t", 1, 10L, 10L);
        GameRecord mirror = new GameRecord("X", "Y", "3,4", "1,2", "r1", "t", 2, 10L, 10L);
        assertEquals(CleaningJob.gameKey(first, 10L), CleaningJob.gameKey(mirror, 10L));
    }

    @Test
    public void differentDecksRemainDistinct() {
        GameRecord first = new GameRecord("A", "B", "1,2", "3,4", "r1", "t", 1, 10L, 10L);
        GameRecord other = new GameRecord("A", "B", "1,2", "5,6", "r1", "t", 1, 10L, 10L);
        assertNotEquals(CleaningJob.gameKey(first, 10L), CleaningJob.gameKey(other, 10L));
    }
}
