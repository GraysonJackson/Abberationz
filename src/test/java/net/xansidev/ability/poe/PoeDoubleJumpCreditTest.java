package net.xansidev.ability.poe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PoeDoubleJumpCreditTest {

    private static final float EPS = 1e-4f;

    @Test
    void observedSecondBoostRequiresRenewedImpulseAndBallisticContinuation() {
        assertTrue(PoeDoubleJumpService.matchesBoostImpulse(-0.152, 0.65));
        assertTrue(PoeDoubleJumpService.matchesBoostImpulse(0.333, 0.65));
        assertTrue(PoeDoubleJumpService.matchesBoostContinuation(0.65, 0.5586, 0.08));
        assertFalse(PoeDoubleJumpService.matchesBoostContinuation(0.65, 0.0, 0.08));
        assertFalse(PoeDoubleJumpService.matchesBoostContinuation(0.65, -0.9, 0.08));
    }

    @Test
    void ordinaryJumpAfterForgedAirborneRequestCannotBeASecondBoost() {
        // The reproduced single-jump trace first moves +.42, then +.3332.
        assertFalse(PoeDoubleJumpService.matchesBoostImpulse(0.42, 0.3332));
        assertFalse(PoeDoubleJumpService.matchesBoostImpulse(0.3332, 0.248));
        // Jump Boost can make a first jump move .65, but continuation decelerates.
        assertFalse(PoeDoubleJumpService.matchesBoostImpulse(0.74, 0.65));
        assertFalse(PoeDoubleJumpService.matchesBoostImpulse(-0.152, 1.0));
    }

    @Test
    void exactReproClearsLandingFallDamage() {
        double boostY = 151.18;
        double peakY = 153.765;
        float fallDistance = 3.99f;

        float credit = PoeDoubleJumpService.computeBoostCredit(boostY, peakY);
        float adjusted = PoeDoubleJumpService.adjustedFallDistance(fallDistance, boostY, peakY);

        assertEquals(2.585f, credit, EPS);
        assertEquals(1.405f, adjusted, EPS);
        assertTrue(adjusted <= 3.0f);
    }

    @Test
    void packetDelayReproStillClearsLandingFallDamage() {
        double boostY = 151.70;
        double peakY = 153.765;
        float fallDistance = 3.99f;

        float credit = PoeDoubleJumpService.computeBoostCredit(boostY, peakY);
        float adjusted = PoeDoubleJumpService.adjustedFallDistance(fallDistance, boostY, peakY);

        assertEquals(2.065f, credit, EPS);
        assertEquals(1.925f, adjusted, EPS);
        assertTrue(adjusted <= 3.0f);
    }

    @Test
    void cliffDropWithDoubleJumpPreservesLongFallDamage() {
        double boostY = 154.0;
        double peakY = 156.6;
        float fallDistance = 12.6f;

        float credit = PoeDoubleJumpService.computeBoostCredit(boostY, peakY);
        float adjusted = PoeDoubleJumpService.adjustedFallDistance(fallDistance, boostY, peakY);

        assertEquals(2.6f, credit, EPS);
        assertEquals(10.0f, adjusted, EPS);
    }

    @Test
    void fakeBoostWithZeroClimbGrantsNoProtection() {
        assertEquals(0.0f, PoeDoubleJumpService.computeBoostCredit(150.0, 150.0), EPS);
        assertEquals(5.0f, PoeDoubleJumpService.adjustedFallDistance(5.0f, 150.0, 150.0), EPS);

        assertEquals(0.0f, PoeDoubleJumpService.computeBoostCredit(150.0, 148.5), EPS);
        assertEquals(5.0f, PoeDoubleJumpService.adjustedFallDistance(5.0f, 150.0, 148.5), EPS);
    }

    @Test
    void creditIsCappedAtThreeBlocks() {
        float credit = PoeDoubleJumpService.computeBoostCredit(100.0, 112.0);
        float adjusted = PoeDoubleJumpService.adjustedFallDistance(12.0f, 100.0, 112.0);

        assertEquals(PoeDoubleJumpService.MAX_BOOST_CREDIT_BLOCKS, credit, EPS);
        assertEquals(9.0f, adjusted, EPS);
    }

    @Test
    void adjustedFallDistanceNeverDropsBelowZero() {
        float adjusted = PoeDoubleJumpService.adjustedFallDistance(1.2f, 100.0, 103.5);
        assertEquals(0.0f, adjusted, EPS);
    }

    @Test
    void nonFiniteAndNonPositiveInputsAreSafe() {
        assertEquals(0.0f, PoeDoubleJumpService.computeBoostCredit(Double.NaN, 100.0), EPS);
        assertEquals(0.0f, PoeDoubleJumpService.computeBoostCredit(100.0, Double.NaN), EPS);
        assertEquals(0.0f, PoeDoubleJumpService.computeBoostCredit(Double.NEGATIVE_INFINITY, 100.0), EPS);
        assertEquals(0.0f, PoeDoubleJumpService.computeBoostCredit(100.0, Double.POSITIVE_INFINITY), EPS);

        assertEquals(0.0f, PoeDoubleJumpService.adjustedFallDistance(0.0f, 100.0, 103.0), EPS);
        assertEquals(-1.5f, PoeDoubleJumpService.adjustedFallDistance(-1.5f, 100.0, 103.0), EPS);
        assertTrue(Float.isNaN(PoeDoubleJumpService.adjustedFallDistance(Float.NaN, 100.0, 103.0)));
        assertEquals(Float.POSITIVE_INFINITY,
                PoeDoubleJumpService.adjustedFallDistance(Float.POSITIVE_INFINITY, 100.0, 103.0));
        assertEquals(5.0f, PoeDoubleJumpService.adjustedFallDistance(5.0f, Double.NaN, 103.0), EPS);
    }
}
