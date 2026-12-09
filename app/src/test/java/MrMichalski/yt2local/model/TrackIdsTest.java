package MrMichalski.yt2local.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TrackIdsTest {

    @Test
    public void idsAreEightBase32Chars() {
        String id = TrackIds.newId();
        assertEquals(8, id.length());
        assertTrue(TrackIds.isValid(id));
    }

    @Test
    public void idsDiffer() {
        assertNotEquals(TrackIds.newId(), TrackIds.newId());
    }

    @Test
    public void generatedIdAvoidsTakenIds() {
        String taken = TrackIds.newId();
        java.util.Set<String> set = new java.util.HashSet<>();
        set.add(taken);
        String id = TrackIds.newId(set);
        assertFalse(set.contains(id));
    }

    @Test
    public void rejectsWrongShape() {
        assertFalse(TrackIds.isValid(null));
        assertFalse(TrackIds.isValid("short"));
        assertFalse(TrackIds.isValid("!!!!!!!!"));
    }
}
