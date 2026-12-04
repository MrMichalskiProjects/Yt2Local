package MrMichalski.yt2local.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FastScrollMathTest {

    private static final int COUNT = 100;
    private static final int RANGE = 10_000;
    private static final int EXTENT = 1_000;
    private static final float TRAVEL = 900f;
    private static final float DELTA = 0.001f;

    @Test
    public void listOfThreeScreensOrLessIsNotWorthShowing() {
        assertFalse(FastScrollMath.worthShowing(500, 1000));
        assertFalse(FastScrollMath.worthShowing(3000, 1000));
    }

    @Test
    public void longerListIsWorthShowing() {
        assertTrue(FastScrollMath.worthShowing(3001, 1000));
        assertTrue(FastScrollMath.worthShowing(RANGE, EXTENT));
    }

    @Test
    public void emptyExtentIsNotWorthShowing() {
        assertFalse(FastScrollMath.worthShowing(RANGE, 0));
    }

    @Test
    public void travelLeavesRoomForThumbAndInset() {
        assertEquals(752f, FastScrollMath.travel(1000, 200, 48), DELTA);
    }

    @Test
    public void travelIsNeverNegative() {
        assertEquals(0f, FastScrollMath.travel(100, 80, 48), DELTA);
    }

    @Test
    public void thumbAtTopWhenListAtTop() {
        assertEquals(0f, FastScrollMath.thumbTop(0, RANGE, EXTENT, TRAVEL), DELTA);
    }

    @Test
    public void thumbAtBottomWhenListAtEnd() {
        assertEquals(TRAVEL,
                FastScrollMath.thumbTop(RANGE - EXTENT, RANGE, EXTENT, TRAVEL), DELTA);
    }

    @Test
    public void thumbFollowsScrollProportionally() {
        assertEquals(TRAVEL / 2, FastScrollMath.thumbTop(4500, RANGE, EXTENT, TRAVEL), DELTA);
    }

    @Test
    public void thumbStaysInsideTrackOnOvershoot() {
        assertEquals(0f, FastScrollMath.thumbTop(-50, RANGE, EXTENT, TRAVEL), DELTA);
        assertEquals(TRAVEL, FastScrollMath.thumbTop(RANGE, RANGE, EXTENT, TRAVEL), DELTA);
    }

    @Test
    public void thumbStaysAtTopWhenListCannotScroll() {
        assertEquals(0f, FastScrollMath.thumbTop(0, EXTENT, EXTENT, TRAVEL), DELTA);
    }

    @Test
    public void touchAtThumbCenterKeepsItInPlace() {
        assertEquals(100f, FastScrollMath.dragTop(100, 24, 48, TRAVEL), DELTA);
    }

    @Test
    public void dragMovesByDistanceFromCenter() {
        assertEquals(150f, FastScrollMath.dragTop(100, 74, 48, TRAVEL), DELTA);
        assertEquals(50f, FastScrollMath.dragTop(100, -26, 48, TRAVEL), DELTA);
    }

    @Test
    public void dragStaysInsideTrack() {
        assertEquals(0f, FastScrollMath.dragTop(10, -500, 48, TRAVEL), DELTA);
        assertEquals(TRAVEL, FastScrollMath.dragTop(880, 500, 48, TRAVEL), DELTA);
    }

    @Test
    public void thumbAtTopJumpsToFirstRow() {
        FastScrollMath.Jump jump = FastScrollMath.jump(0, TRAVEL, RANGE, EXTENT, COUNT);
        assertNotNull(jump);
        assertEquals(0, jump.position);
        assertEquals(0, jump.offset);
    }

    @Test
    public void thumbAtBottomShowsEndOfList() {
        FastScrollMath.Jump jump = FastScrollMath.jump(TRAVEL, TRAVEL, RANGE, EXTENT, COUNT);
        assertNotNull(jump);
        assertEquals(90, jump.position);
        assertEquals(0, jump.offset);
    }

    @Test
    public void thumbInMiddleJumpsToMiddleRow() {
        FastScrollMath.Jump jump = FastScrollMath.jump(450, TRAVEL, RANGE, EXTENT, COUNT);
        assertNotNull(jump);
        assertEquals(45, jump.position);
        assertEquals(0, jump.offset);
    }

    @Test
    public void jumpScrollsPartwayIntoARow() {
        FastScrollMath.Jump jump = FastScrollMath.jump(455, TRAVEL, RANGE, EXTENT, COUNT);
        assertNotNull(jump);
        assertEquals(45, jump.position);
        assertEquals(-50, jump.offset);
    }

    @Test
    public void jumpNeverPassesLastRow() {
        FastScrollMath.Jump jump = FastScrollMath.jump(TRAVEL, TRAVEL, RANGE, 0, COUNT);
        assertNotNull(jump);
        assertEquals(99, jump.position);
    }

    @Test
    public void jumpStaysOnFirstRowWhenListCannotScroll() {
        FastScrollMath.Jump jump = FastScrollMath.jump(TRAVEL, TRAVEL, EXTENT, EXTENT, 10);
        assertNotNull(jump);
        assertEquals(0, jump.position);
        assertEquals(0, jump.offset);
    }

    @Test
    public void noJumpWithoutRowsRangeOrTravel() {
        assertNull(FastScrollMath.jump(0, TRAVEL, RANGE, EXTENT, 0));
        assertNull(FastScrollMath.jump(0, TRAVEL, 0, EXTENT, COUNT));
        assertNull(FastScrollMath.jump(0, 0, RANGE, EXTENT, COUNT));
    }

    @Test
    public void labelIsOneBasedAndZeroPadded() {
        assertEquals("001", FastScrollMath.label(0));
        assertEquals("042", FastScrollMath.label(41));
    }

    @Test
    public void labelGrowsPastThreeDigits() {
        assertEquals("1000", FastScrollMath.label(999));
    }
}
