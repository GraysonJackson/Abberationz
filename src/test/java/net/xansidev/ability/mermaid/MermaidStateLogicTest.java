package net.xansidev.ability.mermaid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MermaidStateLogicTest {

    private static final MermaidStyleConfig H2O_STYLE = new MermaidStyleConfig(
        "h2o", 1, 0x1E90FF, true, 0xFF69B4, true, 0x00FFFF, true, false
    );
    private static final MermaidStyleConfig PERMANENT_STYLE = new MermaidStyleConfig(
        "siren", 2, 0x336699, false, MermaidStyleConfig.NO_COLOR, false, MermaidStyleConfig.NO_COLOR, false, true
    );

    @Test
    void unassignedPlayerStaysInactiveEvenInWaterRainOrPermanentStyle() {
        MermaidPlayerState inWater = MermaidStateLogic.step(
            MermaidPlayerState.INACTIVE, false, true, false, true, 40, PERMANENT_STYLE
        );
        assertEquals(MermaidPlayerState.INACTIVE, inWater);
        assertFalse(inWater.isVisuallyTransformed());

        MermaidPlayerState inRain = MermaidStateLogic.step(
            MermaidPlayerState.INACTIVE, false, false, true, true, 40, PERMANENT_STYLE
        );
        assertEquals(MermaidPlayerState.INACTIVE, inRain);
        assertFalse(inRain.isVisuallyTransformed());
    }

    @Test
    void waterOrBubbleContactActivatesImmediatelyOnTickOne() {
        MermaidPlayerState next = MermaidStateLogic.step(
            MermaidPlayerState.INACTIVE, true, true, false, false, 0, H2O_STYLE
        );
        assertTrue(next.entitled());
        assertTrue(next.wet());
        assertEquals(0, next.dryTicksRemaining());
        assertEquals(H2O_STYLE, next.style());
        assertTrue(next.isVisuallyTransformed());
    }

    @Test
    void allowRainActivationFalseIgnoresRainAndDoesNotRefreshDryOutTimer() {
        MermaidPlayerState fromDry = MermaidStateLogic.step(
            MermaidStateLogic.resetDry(true, H2O_STYLE), true, false, true, false, 10, H2O_STYLE
        );
        assertFalse(fromDry.wet());
        assertEquals(0, fromDry.dryTicksRemaining());
        assertFalse(fromDry.isVisuallyTransformed());

        MermaidPlayerState active = new MermaidPlayerState(true, true, 5, H2O_STYLE);
        MermaidPlayerState inRain = MermaidStateLogic.step(
            active, true, false, true, false, 10, H2O_STYLE
        );
        assertTrue(inRain.wet());
        assertEquals(4, inRain.dryTicksRemaining());
    }

    @Test
    void allowRainActivationTrueActivatesAndRefreshesDryOutTimer() {
        MermaidPlayerState activated = MermaidStateLogic.step(
            MermaidStateLogic.resetDry(true, H2O_STYLE), true, false, true, true, 10, H2O_STYLE
        );
        assertTrue(activated.wet());
        assertEquals(10, activated.dryTicksRemaining());
        assertTrue(activated.isVisuallyTransformed());

        MermaidPlayerState countingDown = new MermaidPlayerState(true, true, 3, H2O_STYLE);
        MermaidPlayerState refreshed = MermaidStateLogic.step(
            countingDown, true, false, true, true, 10, H2O_STYLE
        );
        assertTrue(refreshed.wet());
        assertEquals(10, refreshed.dryTicksRemaining());
    }

    @Test
    void dryOutTicksZeroClearsImmediatelyOnExit() {
        MermaidPlayerState wet = MermaidStateLogic.step(
            MermaidPlayerState.INACTIVE, true, true, false, false, 0, H2O_STYLE
        );
        assertTrue(wet.wet());
        assertEquals(0, wet.dryTicksRemaining());

        MermaidPlayerState dry = MermaidStateLogic.step(
            wet, true, false, false, false, 0, H2O_STYLE
        );
        assertTrue(dry.entitled());
        assertFalse(dry.wet());
        assertEquals(0, dry.dryTicksRemaining());
        assertFalse(dry.isVisuallyTransformed());
    }

    @Test
    void dryOutTicksPositiveCountsDownAccuratelyAndReEntryRefreshes() {
        MermaidPlayerState state = MermaidStateLogic.step(
            MermaidPlayerState.INACTIVE, true, true, false, false, 3, H2O_STYLE
        );
        assertEquals(new MermaidPlayerState(true, true, 3, H2O_STYLE), state);

        state = MermaidStateLogic.step(state, true, false, false, false, 3, H2O_STYLE);
        assertEquals(new MermaidPlayerState(true, true, 2, H2O_STYLE), state);

        // Re-entry refreshes full timer
        state = MermaidStateLogic.step(state, true, true, false, false, 3, H2O_STYLE);
        assertEquals(new MermaidPlayerState(true, true, 3, H2O_STYLE), state);

        state = MermaidStateLogic.step(state, true, false, false, false, 3, H2O_STYLE);
        assertEquals(2, state.dryTicksRemaining());
        assertTrue(state.wet());

        state = MermaidStateLogic.step(state, true, false, false, false, 3, H2O_STYLE);
        assertEquals(1, state.dryTicksRemaining());
        assertTrue(state.wet());

        state = MermaidStateLogic.step(state, true, false, false, false, 3, H2O_STYLE);
        assertEquals(0, state.dryTicksRemaining());
        assertTrue(state.wet());

        state = MermaidStateLogic.step(state, true, false, false, false, 3, H2O_STYLE);
        assertEquals(0, state.dryTicksRemaining());
        assertFalse(state.wet());
        assertFalse(state.isVisuallyTransformed());
    }

    @Test
    void roleLossImmediatelyClearsEntitledWetDryTicksAndStyle() {
        MermaidPlayerState wet = new MermaidPlayerState(true, true, 25, PERMANENT_STYLE);
        MermaidPlayerState lost = MermaidStateLogic.step(
            wet, false, true, true, true, 25, PERMANENT_STYLE
        );
        assertEquals(MermaidPlayerState.INACTIVE, lost);
        assertFalse(lost.entitled());
        assertFalse(lost.wet());
        assertEquals(0, lost.dryTicksRemaining());
        assertEquals(MermaidStyleConfig.DEFAULT, lost.style());
        assertFalse(lost.isVisuallyTransformed());
    }

    @Test
    void resetDryClearsWetAndTimerWhileRespectingEntitlementAndPermanentStyle() {
        MermaidPlayerState entitledDry = MermaidStateLogic.resetDry(true, PERMANENT_STYLE);
        assertTrue(entitledDry.entitled());
        assertFalse(entitledDry.wet());
        assertEquals(0, entitledDry.dryTicksRemaining());
        assertEquals(PERMANENT_STYLE, entitledDry.style());
        assertTrue(entitledDry.isVisuallyTransformed());

        MermaidPlayerState unentitledDry = MermaidStateLogic.resetDry(false, PERMANENT_STYLE);
        assertEquals(MermaidPlayerState.INACTIVE, unentitledDry);
        assertFalse(unentitledDry.isVisuallyTransformed());
    }

    @Test
    void styleHelpersNormalizeStockTailsAndValidateFields() {
        assertEquals("", MermaidStyleConfig.normalizeTail("default"));
        assertEquals("", MermaidStyleConfig.normalizeTail("DEFAULT"));
        assertEquals("", MermaidStyleConfig.normalizeTail(""));
        assertEquals("ariel", MermaidStyleConfig.normalizeTail("ARIEL"));
        assertEquals("h2o", MermaidStyleConfig.normalizeTail("H2O"));
        assertEquals("siren", MermaidStyleConfig.normalizeTail("Siren"));

        assertTrue(MermaidStyleConfig.isValidStockTail(""));
        assertTrue(MermaidStyleConfig.isValidStockTail("default"));
        assertTrue(MermaidStyleConfig.isValidStockTail("ariel"));
        assertTrue(MermaidStyleConfig.isValidStockTail("h2o"));
        assertTrue(MermaidStyleConfig.isValidStockTail("siren"));
        assertFalse(MermaidStyleConfig.isValidStockTail("shark"));
        assertFalse(MermaidStyleConfig.isValidStockTail(null));

        assertEquals(0, MermaidStyleConfig.defaultModelForTail(""));
        assertEquals(0, MermaidStyleConfig.defaultModelForTail("default"));
        assertEquals(0, MermaidStyleConfig.defaultModelForTail("ariel"));
        assertEquals(1, MermaidStyleConfig.defaultModelForTail("h2o"));
        assertEquals(2, MermaidStyleConfig.defaultModelForTail("siren"));

        assertEquals("", MermaidStyleConfig.DEFAULT.mermodTexturePath());
        assertEquals("mermod:textures/tail/h2o.png", H2O_STYLE.mermodTexturePath());
        assertEquals("mermod:textures/tail/siren.png", PERMANENT_STYLE.mermodTexturePath());

        assertThrows(IllegalArgumentException.class, () ->
            new MermaidStyleConfig("shark", 0, -1, false, -1, false, -1, false, false));
        assertThrows(IllegalArgumentException.class, () ->
            new MermaidStyleConfig("h2o", 3, -1, false, -1, false, -1, false, false));
        assertThrows(IllegalArgumentException.class, () ->
            new MermaidStyleConfig("h2o", 1, -2, false, -1, false, -1, false, false));
        assertThrows(IllegalArgumentException.class, () ->
            new MermaidStyleConfig("h2o", 1, 0x1000000, false, -1, false, -1, false, false));
    }
}
