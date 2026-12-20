package net.xansidev.ability.fire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FireBurnPolicyTest {

    @Test
    void freshIgniteAppliesRequestedBurn() {
        assertTrue(FireBurnPolicy.shouldApplyBurn(0, 80));
        assertEquals(80, FireBurnPolicy.effectiveFireTicks(0, 80));
    }

    @Test
    void negativeFireTicksStateStartsNewBurn() {
        assertTrue(FireBurnPolicy.shouldApplyBurn(-20, 80));
        assertEquals(80, FireBurnPolicy.effectiveFireTicks(-20, 80));
    }

    @Test
    void longerExistingBurnIsPreserved() {
        assertFalse(FireBurnPolicy.shouldApplyBurn(200, 80));
        assertEquals(200, FireBurnPolicy.effectiveFireTicks(200, 80));
    }

    @Test
    void equalExistingBurnIsNotReapplied() {
        assertFalse(FireBurnPolicy.shouldApplyBurn(80, 80));
        assertEquals(80, FireBurnPolicy.effectiveFireTicks(80, 80));
    }

    @Test
    void shorterExistingBurnIsExtended() {
        assertTrue(FireBurnPolicy.shouldApplyBurn(40, 80));
        assertEquals(80, FireBurnPolicy.effectiveFireTicks(40, 80));
    }

    @Test
    void zeroAndNegativeBurnRequestsAreIgnored() {
        assertFalse(FireBurnPolicy.shouldApplyBurn(0, 0));
        assertEquals(0, FireBurnPolicy.effectiveFireTicks(0, 0));
        assertFalse(FireBurnPolicy.shouldApplyBurn(40, 0));
        assertEquals(40, FireBurnPolicy.effectiveFireTicks(40, 0));
        assertFalse(FireBurnPolicy.shouldApplyBurn(-20, 0));
        assertEquals(-20, FireBurnPolicy.effectiveFireTicks(-20, 0));
        assertFalse(FireBurnPolicy.shouldApplyBurn(0, -10));
        assertEquals(0, FireBurnPolicy.effectiveFireTicks(0, -10));
        assertFalse(FireBurnPolicy.shouldApplyBurn(50, -10));
        assertEquals(50, FireBurnPolicy.effectiveFireTicks(50, -10));
    }

    @Test
    void burstRadiusIncludesExactBoundaryAndExcludesOutside() {
        assertTrue(FireBurnPolicy.isWithinBurstRadius(0.0, 4.0));
        assertTrue(FireBurnPolicy.isWithinBurstRadius(16.0, 4.0));
        assertFalse(FireBurnPolicy.isWithinBurstRadius(4.01 * 4.01, 4.0));
        assertFalse(FireBurnPolicy.isWithinBurstRadius(Math.nextUp(16.0), 4.0));
    }

    @Test
    void burstRadiusRejectsInvalidInputs() {
        assertFalse(FireBurnPolicy.isWithinBurstRadius(-0.01, 4.0));
        assertFalse(FireBurnPolicy.isWithinBurstRadius(0.0, 0.0));
        assertFalse(FireBurnPolicy.isWithinBurstRadius(0.0, -4.0));
        assertFalse(FireBurnPolicy.isWithinBurstRadius(Double.NaN, 4.0));
        assertFalse(FireBurnPolicy.isWithinBurstRadius(4.0, Double.NaN));
        assertFalse(FireBurnPolicy.isWithinBurstRadius(Double.POSITIVE_INFINITY, 4.0));
        assertFalse(FireBurnPolicy.isWithinBurstRadius(4.0, Double.POSITIVE_INFINITY));
        assertFalse(FireBurnPolicy.isWithinBurstRadius(4.0, Double.MAX_VALUE));
    }

    @Test
    void damageValidationAcceptsZeroAndFinitePositiveValues() {
        assertTrue(FireBurnPolicy.isValidDamage(0.0));
        assertTrue(FireBurnPolicy.isValidDamage(4.0));
        assertTrue(FireBurnPolicy.isValidDamage(Float.MAX_VALUE));
        assertFalse(FireBurnPolicy.isValidDamage(-0.01));
        assertFalse(FireBurnPolicy.isValidDamage(Double.NaN));
        assertFalse(FireBurnPolicy.isValidDamage(Double.POSITIVE_INFINITY));
        assertFalse(FireBurnPolicy.isValidDamage(Double.NEGATIVE_INFINITY));
        assertFalse(FireBurnPolicy.isValidDamage(Double.MAX_VALUE));
    }
}
