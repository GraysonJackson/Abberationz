package net.xansidev.ability.compulsion;

import net.xansidev.ability.compulsion.PlayerMoveIntent.InputState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerMoveIntentTest {

    private static final float EPS = 1e-5f;

    @Test
    void yawZeroFacingSouthMapsWorldDirections() {
        // Facing +Z: +Z is forward, -Z is back, +X is left, -X is right.
        InputState forward = PlayerMoveIntent.compute(0, 0, 0f, 0, 5, 0.5, false, false);
        assertEquals(1f, forward.forward(), EPS);
        assertEquals(0f, forward.sideways(), EPS);
        assertTrue(forward.pressingForward());
        assertFalse(forward.pressingBack());
        assertFalse(forward.pressingLeft());
        assertFalse(forward.pressingRight());

        InputState back = PlayerMoveIntent.compute(0, 0, 0f, 0, -5, 0.5, false, false);
        assertEquals(-1f, back.forward(), EPS);
        assertEquals(0f, back.sideways(), EPS);
        assertTrue(back.pressingBack());

        InputState left = PlayerMoveIntent.compute(0, 0, 0f, 5, 0, 0.5, false, false);
        assertEquals(0f, left.forward(), EPS);
        assertEquals(1f, left.sideways(), EPS);
        assertTrue(left.pressingLeft());

        InputState right = PlayerMoveIntent.compute(0, 0, 0f, -5, 0, 0.5, false, false);
        assertEquals(0f, right.forward(), EPS);
        assertEquals(-1f, right.sideways(), EPS);
        assertTrue(right.pressingRight());
    }

    @Test
    void yawNinetyFacingWestMapsWorldDirections() {
        // Facing -X: -X is forward, +X is back, +Z is left, -Z is right.
        InputState forward = PlayerMoveIntent.compute(0, 0, 90f, -5, 0, 0.5, false, false);
        assertEquals(1f, forward.forward(), EPS);
        assertEquals(0f, forward.sideways(), EPS);
        assertTrue(forward.pressingForward());

        InputState back = PlayerMoveIntent.compute(0, 0, 90f, 5, 0, 0.5, false, false);
        assertEquals(-1f, back.forward(), EPS);
        assertTrue(back.pressingBack());

        InputState left = PlayerMoveIntent.compute(0, 0, 90f, 0, 5, 0.5, false, false);
        assertEquals(0f, left.forward(), EPS);
        assertEquals(1f, left.sideways(), EPS);
        assertTrue(left.pressingLeft());

        InputState right = PlayerMoveIntent.compute(0, 0, 90f, 0, -5, 0.5, false, false);
        assertEquals(0f, right.forward(), EPS);
        assertEquals(-1f, right.sideways(), EPS);
        assertTrue(right.pressingRight());
    }

    @Test
    void yawOneEightyFacingNorthMapsWorldDirections() {
        // Facing -Z: -Z is forward, +Z is back, -X is left, +X is right.
        InputState forward = PlayerMoveIntent.compute(0, 0, 180f, 0, -5, 0.5, false, false);
        assertEquals(1f, forward.forward(), EPS);
        assertEquals(0f, forward.sideways(), EPS);
        assertTrue(forward.pressingForward());

        InputState back = PlayerMoveIntent.compute(0, 0, 180f, 0, 5, 0.5, false, false);
        assertEquals(-1f, back.forward(), EPS);
        assertTrue(back.pressingBack());

        InputState left = PlayerMoveIntent.compute(0, 0, 180f, -5, 0, 0.5, false, false);
        assertEquals(0f, left.forward(), EPS);
        assertEquals(1f, left.sideways(), EPS);
        assertTrue(left.pressingLeft());

        InputState right = PlayerMoveIntent.compute(0, 0, 180f, 5, 0, 0.5, false, false);
        assertEquals(0f, right.forward(), EPS);
        assertEquals(-1f, right.sideways(), EPS);
        assertTrue(right.pressingRight());
    }

    @Test
    void yawMinusNinetyFacingEastMapsWorldDirections() {
        // Facing +X: +X is forward, -X is back, -Z is left, +Z is right.
        InputState forward = PlayerMoveIntent.compute(0, 0, -90f, 5, 0, 0.5, false, false);
        assertEquals(1f, forward.forward(), EPS);
        assertEquals(0f, forward.sideways(), EPS);
        assertTrue(forward.pressingForward());

        InputState back = PlayerMoveIntent.compute(0, 0, -90f, -5, 0, 0.5, false, false);
        assertEquals(-1f, back.forward(), EPS);
        assertTrue(back.pressingBack());

        InputState left = PlayerMoveIntent.compute(0, 0, -90f, 0, -5, 0.5, false, false);
        assertEquals(0f, left.forward(), EPS);
        assertEquals(1f, left.sideways(), EPS);
        assertTrue(left.pressingLeft());

        InputState right = PlayerMoveIntent.compute(0, 0, -90f, 0, 5, 0.5, false, false);
        assertEquals(0f, right.forward(), EPS);
        assertEquals(-1f, right.sideways(), EPS);
        assertTrue(right.pressingRight());
    }

    @Test
    void yawFortyFiveProjectsDiagonallyOntoLocalAxes() {
        float invSqrt2 = (float) (Math.sqrt(2.0) / 2.0);
        // Facing SW (-sin45, cos45): waypoint due South (0, +5) is forward+left.
        InputState dueSouth = PlayerMoveIntent.compute(0, 0, 45f, 0, 5, 0.5, false, false);
        assertEquals(invSqrt2, dueSouth.forward(), EPS);
        assertEquals(invSqrt2, dueSouth.sideways(), EPS);
        assertTrue(dueSouth.pressingForward());
        assertTrue(dueSouth.pressingLeft());
        assertFalse(dueSouth.pressingBack());
        assertFalse(dueSouth.pressingRight());

        // Waypoint directly along SW (-5, +5) is pure forward.
        InputState alongForward = PlayerMoveIntent.compute(0, 0, 45f, -5, 5, 0.5, false, false);
        assertEquals(1f, alongForward.forward(), EPS);
        assertEquals(0f, alongForward.sideways(), EPS);
        assertTrue(alongForward.pressingForward());
        assertFalse(alongForward.pressingLeft());
        assertFalse(alongForward.pressingRight());
    }

    @Test
    void stopsCleanlyInsideAndAtStopDistance() {
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(1.0, 2.0, 0f, 1.0, 2.0, 0.5, true, false));
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(0.0, 0.0, 0f, 0.3, 0.4, 0.5, true, false));
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(0.0, 0.0, 0f, 0.2, 0.2, 0.5, true, false));
    }

    @Test
    void returnsZeroWhenPaused() {
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(0.0, 0.0, 0f, 0.0, 10.0, 0.5, true, true));
    }

    @Test
    void handlesNonFiniteInputsSafely() {
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(Double.NaN, 0.0, 0f, 0.0, 5.0, 0.5, true, false));
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(0.0, Double.POSITIVE_INFINITY, 0f, 0.0, 5.0, 0.5, true, false));
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(0.0, 0.0, Float.NaN, 0.0, 5.0, 0.5, true, false));
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(0.0, 0.0, 0f, Double.NEGATIVE_INFINITY, 5.0, 0.5, true, false));
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(0.0, 0.0, 0f, 0.0, Double.NaN, 0.5, true, false));
        assertEquals(InputState.ZERO, PlayerMoveIntent.compute(0.0, 0.0, 0f, 0.0, 5.0, Double.NaN, true, false));
    }

    @Test
    void allowJumpOnlyAppliesWhenMoving() {
        InputState movingWithJump = PlayerMoveIntent.compute(0, 0, 0f, 0, 5, 0.5, true, false);
        assertTrue(movingWithJump.jump());

        InputState movingWithoutJump = PlayerMoveIntent.compute(0, 0, 0f, 0, 5, 0.5, false, false);
        assertFalse(movingWithoutJump.jump());

        InputState stoppedWithJump = PlayerMoveIntent.compute(0, 0, 0f, 0, 0.2, 0.5, true, false);
        assertFalse(stoppedWithJump.jump());
    }
}
