package net.xansidev.ability.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.orders.OrderRegistry.InstallResult;
import net.xansidev.ability.orders.OrderRegistry.RejectReason;
import net.xansidev.ability.orders.OrderTargetSelector.VictimCandidate;
import org.junit.jupiter.api.Test;

class OrderRegistryTest {

    private static final String OVERWORLD = "minecraft:overworld";
    private static final UUID CASTER_A = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID CASTER_B = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID MOB_1 = UUID.fromString("00000000-0000-0000-0000-000000000011");
    private static final UUID MOB_2 = UUID.fromString("00000000-0000-0000-0000-000000000012");
    private static final UUID MOB_3 = UUID.fromString("00000000-0000-0000-0000-000000000013");
    private static final UUID VICTIM_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID VICTIM_B = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

    @Test
    void orderKindMapsCleanlyToAndFromAbilityAction() {
        assertEquals(AbilityAction.ORDER_MOVE_AWAY, OrderKind.MOVE_AWAY.toAction());
        assertEquals(AbilityAction.ORDER_FOLLOW_ME, OrderKind.FOLLOW_ME.toAction());
        assertEquals(AbilityAction.ORDER_PROTECT_ME, OrderKind.PROTECT_ME.toAction());
        assertEquals(AbilityAction.ORDER_ATTACK, OrderKind.ATTACK.toAction());

        for (OrderKind kind : OrderKind.values()) {
            assertEquals(Optional.of(kind), OrderKind.fromAction(kind.toAction()));
        }
        assertEquals(Optional.empty(), OrderKind.fromAction(AbilityAction.ORDER_RELEASE));
        assertEquals(Optional.empty(), OrderKind.fromAction(AbilityAction.GHOSTY_SHRIEK));
        assertEquals(Optional.empty(), OrderKind.fromAction(AbilityAction.BAAASHI_FIREBALL));
        assertEquals(Optional.empty(), OrderKind.fromAction(null));
    }

    @Test
    void orderRecordValidatesInvariantsAndInitializesProgressDefaults() {
        OrderRecord moveAway = new OrderRecord(1L, CASTER_A, MOB_1, OVERWORLD, OrderKind.MOVE_AWAY, 10L, 410L, 17.5, VICTIM_A);
        assertEquals(17.5, moveAway.retreatRadiusBlocks());
        assertNull(moveAway.capturedVictimUuid());
        assertEquals(Double.POSITIVE_INFINITY, moveAway.lastDistanceSq());
        assertEquals(10L, moveAway.lastProgressTick());
        assertEquals(-1L, moveAway.lastRepathTick());
        assertEquals(-1L, moveAway.stuckSinceTick());
        assertEquals(-1L, moveAway.lastTeleportTick());
        assertEquals(-1L, moveAway.lastAttackTick());
        assertEquals(-1L, moveAway.noApproachSinceTick());
        assertNull(moveAway.activeProtectThreatUuid());
        assertFalse(moveAway.isExpired(409L));
        assertTrue(moveAway.isExpired(410L));

        OrderRecord attack = new OrderRecord(2L, CASTER_A, MOB_1, OVERWORLD, OrderKind.ATTACK, 10L, 100L, 18.0, VICTIM_A);
        assertEquals(0.0, attack.retreatRadiusBlocks());
        assertEquals(VICTIM_A, attack.capturedVictimUuid());

        assertThrows(IllegalArgumentException.class, () ->
            new OrderRecord(0L, CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 100L, 0.0, null));
        assertThrows(IllegalArgumentException.class, () ->
            new OrderRecord(3L, CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 100L, 99L, 0.0, null));
        assertThrows(IllegalArgumentException.class, () ->
            new OrderRecord(4L, CASTER_A, MOB_1, OVERWORLD, OrderKind.MOVE_AWAY, 10L, 100L, 14.99, null));
        assertThrows(IllegalArgumentException.class, () ->
            new OrderRecord(5L, CASTER_A, MOB_1, OVERWORLD, OrderKind.MOVE_AWAY, 10L, 100L, 20.01, null));
        assertThrows(NullPointerException.class, () ->
            new OrderRecord(6L, CASTER_A, MOB_1, OVERWORLD, OrderKind.ATTACK, 10L, 100L, 0.0, null));
    }

    @Test
    void attackGraceExpiresAfterContinuousNoProgressAndResetsOnApproach() {
        OrderRecord attack = new OrderRecord(1L, CASTER_A, MOB_1, OVERWORLD, OrderKind.ATTACK, 10L, 500L, 0.0, VICTIM_A);

        assertFalse(attack.attackApproachExpired(false, 10L, 100L));
        assertFalse(attack.attackApproachExpired(false, 109L, 100L));
        assertFalse(attack.attackApproachExpired(true, 110L, 100L));
        assertFalse(attack.attackApproachExpired(false, 111L, 100L));
        assertFalse(attack.attackApproachExpired(false, 210L, 100L));
        assertTrue(attack.attackApproachExpired(false, 211L, 100L));
        assertEquals(VICTIM_A, attack.capturedVictimUuid());
    }

    @Test
    void singleSlotCapReplacesAtomicallyAndPreservesExistingOrderWhenRejectedByOtherCaster() {
        OrderRegistry registry = new OrderRegistry();

        InstallResult firstA = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 200L, 0.0, null, 1
        );
        assertTrue(firstA.installed());
        assertNotNull(firstA.installedOrder());
        assertTrue(firstA.cancelledOrders().isEmpty());
        assertNull(firstA.rejectReason());

        InstallResult firstB = registry.installReplacing(
            CASTER_B, MOB_2, OVERWORLD, OrderKind.PROTECT_ME, 15L, 200L, 0.0, null, 1
        );
        assertTrue(firstB.installed());

        // Caster A attempts to steal Caster B's MOB_2: rejected without cancelling Caster A's MOB_1 order.
        InstallResult rejected = registry.installReplacing(
            CASTER_A, MOB_2, OVERWORLD, OrderKind.ATTACK, 20L, 200L, 0.0, VICTIM_A, 1
        );
        assertFalse(rejected.installed());
        assertNull(rejected.installedOrder());
        assertTrue(rejected.cancelledOrders().isEmpty());
        assertEquals(RejectReason.TARGET_OWNED_BY_OTHER, rejected.rejectReason());
        assertTrue(registry.isOwnedByOtherCaster(MOB_2, CASTER_A));
        assertFalse(registry.isOwnedByOtherCaster(MOB_2, CASTER_B));
        assertEquals(Optional.of(firstA.installedOrder()), registry.primaryOrderFor(CASTER_A));
        assertEquals(Optional.of(firstA.installedOrder()), registry.orderByTarget(MOB_1));
        assertEquals(Optional.of(firstB.installedOrder()), registry.orderByTarget(MOB_2));

        // Caster A replaces MOB_1 with MOB_3 atomically.
        InstallResult replaced = registry.installReplacing(
            CASTER_A, MOB_3, OVERWORLD, OrderKind.MOVE_AWAY, 25L, 200L, 16.0, null, 1
        );
        assertTrue(replaced.installed());
        assertEquals(List.of(firstA.installedOrder()), replaced.cancelledOrders());
        assertEquals(Optional.empty(), registry.orderByTarget(MOB_1));
        assertEquals(Optional.of(replaced.installedOrder()), registry.orderByTarget(MOB_3));
        assertEquals(1, registry.activeOrdersFor(CASTER_A).size());
        assertTrue(replaced.installedOrder().revision() > firstB.installedOrder().revision());
    }

    @Test
    void replacingSameTargetBySameCasterUpdatesRevisionAndEvictsOldOrder() {
        OrderRegistry registry = new OrderRegistry();

        InstallResult first = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 200L, 0.0, null, 2
        );
        InstallResult second = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.PROTECT_ME, 20L, 200L, 0.0, null, 2
        );
        assertTrue(second.installed());
        assertEquals(List.of(first.installedOrder()), second.cancelledOrders());
        assertEquals(1, registry.activeOrdersFor(CASTER_A).size());
        assertFalse(registry.isCurrentRevision(MOB_1, first.installedOrder().revision()));
        assertTrue(registry.isCurrentRevision(MOB_1, second.installedOrder().revision()));
    }

    @Test
    void staleRevisionRemovalIsNoOpAndCurrentRevisionRemovalCleansUp() {
        OrderRegistry registry = new OrderRegistry();

        InstallResult first = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 200L, 0.0, null, 1
        );
        registry.recordDirectHitByCaster(CASTER_A, MOB_2, 12L);
        assertTrue(registry.isRetaliationAllowed(CASTER_A, MOB_2));

        InstallResult second = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.PROTECT_ME, 15L, 200L, 0.0, null, 1
        );
        // Retaliation exception survives uninterrupted replacement.
        assertTrue(registry.isRetaliationAllowed(CASTER_A, MOB_2));

        // Stale revision does not remove the active order.
        assertEquals(Optional.empty(), registry.removeOrder(first.installedOrder().revision()));
        assertTrue(registry.hasActiveOrder(CASTER_A, 16L));
        assertTrue(registry.isRetaliationAllowed(CASTER_A, MOB_2));

        // Removing the current revision removes the order and clears retaliation exceptions.
        assertEquals(Optional.of(second.installedOrder()), registry.removeOrder(second.installedOrder().revision()));
        assertFalse(registry.hasActiveOrder(CASTER_A, 16L));
        assertFalse(registry.isRetaliationAllowed(CASTER_A, MOB_2));
        assertEquals(Optional.empty(), registry.orderByTarget(MOB_1));
    }

    @Test
    void multiSlotCapEvictsOldestActiveOrder() {
        OrderRegistry registry = new OrderRegistry();

        InstallResult first = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 200L, 0.0, null, 2
        );
        InstallResult second = registry.installReplacing(
            CASTER_A, MOB_2, OVERWORLD, OrderKind.PROTECT_ME, 15L, 200L, 0.0, null, 2
        );
        InstallResult third = registry.installReplacing(
            CASTER_A, MOB_3, OVERWORLD, OrderKind.ATTACK, 20L, 200L, 0.0, VICTIM_A, 2
        );

        assertTrue(third.installed());
        assertEquals(List.of(first.installedOrder()), third.cancelledOrders());
        assertEquals(Optional.empty(), registry.orderByTarget(MOB_1));
        assertEquals(
            List.of(second.installedOrder(), third.installedOrder()),
            registry.activeOrdersFor(CASTER_A)
        );
    }

    @Test
    void releaseAllForCasterIsIdempotentAndClearsTransientState() {
        OrderRegistry registry = new OrderRegistry();

        InstallResult installed = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 200L, 0.0, null, 1
        );
        registry.recordDirectHitByCaster(CASTER_A, MOB_2, 12L);
        registry.recordIncomingHitOnCaster(CASTER_A, MOB_3, 14L);

        List<OrderRecord> released = registry.releaseAllForCaster(CASTER_A);
        assertEquals(List.of(installed.installedOrder()), released);
        assertFalse(registry.hasActiveOrder(CASTER_A, 15L));
        assertEquals(Optional.empty(), registry.orderByTarget(MOB_1));
        assertFalse(registry.isRetaliationAllowed(CASTER_A, MOB_2));
        assertEquals(Optional.empty(), registry.resolveProtectThreat(CASTER_A, 15L, 200L));

        assertTrue(registry.releaseAllForCaster(CASTER_A).isEmpty());
    }

    @Test
    void removeOrdersForTargetCleansUpRetaliationSetsAndCasterState() {
        OrderRegistry registry = new OrderRegistry();

        InstallResult order1 = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 200L, 0.0, null, 2
        );
        InstallResult order2 = registry.installReplacing(
            CASTER_A, MOB_2, OVERWORLD, OrderKind.PROTECT_ME, 10L, 200L, 0.0, null, 2
        );
        registry.recordDirectHitByCaster(CASTER_A, MOB_3, 11L);
        assertTrue(registry.isRetaliationAllowed(CASTER_A, MOB_3));

        // Disappearing non-ordered mob clears its retaliation exception while keeping orders active.
        assertTrue(registry.removeOrdersForTarget(MOB_3).isEmpty());
        assertFalse(registry.isRetaliationAllowed(CASTER_A, MOB_3));
        assertTrue(registry.hasActiveOrder(CASTER_A, 12L));

        // Removing one of two orders keeps caster's remaining order and retaliation exception.
        registry.recordDirectHitByCaster(CASTER_A, VICTIM_A, 12L);
        assertEquals(List.of(order1.installedOrder()), registry.removeOrdersForTarget(MOB_1));
        assertTrue(registry.hasActiveOrder(CASTER_A, 12L));
        assertTrue(registry.isRetaliationAllowed(CASTER_A, VICTIM_A));

        // Removing the last order clears caster's remaining retaliation exception.
        assertEquals(List.of(order2.installedOrder()), registry.removeOrdersForTarget(MOB_2));
        assertFalse(registry.hasActiveOrder(CASTER_A, 12L));
        assertFalse(registry.isRetaliationAllowed(CASTER_A, VICTIM_A));
    }

    @Test
    void collectExpiredPreservesActiveOrdersAndClearsRetaliationOnlyWhenCasterHasNoneLeft() {
        OrderRegistry registry = new OrderRegistry();

        InstallResult expiringA = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.MOVE_AWAY, 0L, 100L, 15.0, null, 1
        );
        InstallResult activeB = registry.installReplacing(
            CASTER_B, MOB_2, OVERWORLD, OrderKind.FOLLOW_ME, 0L, 200L, 0.0, null, 1
        );
        registry.recordDirectHitByCaster(CASTER_A, MOB_3, 10L);
        registry.recordDirectHitByCaster(CASTER_B, VICTIM_A, 10L);

        // At tick 100, Caster A is expired for queries, yet collectExpired still returns it for cleanup.
        assertFalse(registry.hasActiveOrder(CASTER_A, 100L));
        assertTrue(registry.hasActiveOrder(CASTER_B, 100L));

        List<OrderRecord> expired = registry.collectExpired(100L);
        assertEquals(List.of(expiringA.installedOrder()), expired);
        assertEquals(Optional.empty(), registry.orderByTarget(MOB_1));
        assertFalse(registry.isRetaliationAllowed(CASTER_A, MOB_3));
        assertEquals(Optional.empty(), registry.resolveProtectThreat(CASTER_A, 100L, 200L));

        assertEquals(Optional.of(activeB.installedOrder()), registry.orderByTarget(MOB_2));
        assertTrue(registry.isRetaliationAllowed(CASTER_B, VICTIM_A));
    }

    @Test
    void protectThreatPrefersIncomingOverOutgoingAndRespectsMaxAge() {
        OrderRegistry registry = new OrderRegistry();

        registry.recordDirectHitByCaster(CASTER_A, VICTIM_A, 100L);
        assertEquals(Optional.of(VICTIM_A), registry.resolveProtectThreat(CASTER_A, 150L, 200L));

        // Older incoming attacker still takes precedence over newer outgoing hit when both are valid.
        registry.recordIncomingHitOnCaster(CASTER_A, MOB_1, 50L);
        assertEquals(Optional.of(MOB_1), registry.resolveProtectThreat(CASTER_A, 250L, 200L));

        // Incoming expires at age 201; outgoing at tick 100 (age 151) becomes the selected threat.
        assertEquals(Optional.of(VICTIM_A), registry.resolveProtectThreat(CASTER_A, 251L, 200L));

        // Outgoing expires at age 201.
        assertEquals(Optional.empty(), registry.resolveProtectThreat(CASTER_A, 301L, 200L));

        // Self hits are ignored.
        registry.recordDirectHitByCaster(CASTER_A, CASTER_A, 310L);
        registry.recordIncomingHitOnCaster(CASTER_A, CASTER_A, 310L);
        assertEquals(Optional.empty(), registry.resolveProtectThreat(CASTER_A, 310L, 200L));
    }

    @Test
    void protectThreatImmediatelyFallsBackToOlderEligibleIncomingOrOutgoing() {
        OrderRegistry registry = new OrderRegistry();
        registry.recordIncomingHitOnCaster(CASTER_A, MOB_1, 100L);
        registry.recordIncomingHitOnCaster(CASTER_A, MOB_2, 110L);
        registry.recordDirectHitByCaster(CASTER_A, VICTIM_A, 115L);
        registry.recordDirectHitByCaster(CASTER_A, VICTIM_B, 120L);

        assertEquals(Optional.of(MOB_2), registry.resolveProtectThreat(CASTER_A, 121L, 200L));
        assertEquals(Optional.of(MOB_1), registry.resolveProtectThreat(CASTER_A, 121L, 200L,
                id -> !id.equals(MOB_2)));
        assertEquals(Optional.of(VICTIM_B), registry.resolveProtectThreat(CASTER_A, 121L, 200L,
                id -> id.equals(VICTIM_A) || id.equals(VICTIM_B)));
        assertEquals(Optional.of(VICTIM_A), registry.resolveProtectThreat(CASTER_A, 121L, 200L,
                id -> id.equals(VICTIM_A)));
        assertEquals(Optional.empty(), registry.resolveProtectThreat(CASTER_A, 321L, 200L, id -> true));
    }

    @Test
    void directHitOnlyGrantsRetaliationWhileOrderIsActive() {
        OrderRegistry registry = new OrderRegistry();

        // Hit before any active order: recorded for PROTECT_ME, not added to retaliation exceptions.
        registry.recordDirectHitByCaster(CASTER_A, MOB_2, 5L);
        assertFalse(registry.isRetaliationAllowed(CASTER_A, MOB_2));
        assertEquals(Optional.of(MOB_2), registry.resolveProtectThreat(CASTER_A, 10L, 200L));

        registry.installReplacing(CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 200L, 0.0, null, 1);
        assertFalse(registry.isRetaliationAllowed(CASTER_A, MOB_2));

        // Hit during active order grants retaliation through the active order.
        registry.recordDirectHitByCaster(CASTER_A, MOB_2, 15L);
        assertTrue(registry.isRetaliationAllowed(CASTER_A, MOB_2));
    }

    @Test
    void hostileSuppressionRespectsRadiusCharmedMobAndRetaliationBypass() {
        OrderRegistry registry = new OrderRegistry();

        // No active order -> never suppressed.
        assertFalse(registry.shouldSuppressHostileTargeting(MOB_2, CASTER_A, 4.0, 6.0, 10L));

        // Caster compels hostile MOB_1.
        registry.installReplacing(CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 200L, 0.0, null, 1);

        // Inside 6.0 blocks (inclusive) -> suppressed.
        assertTrue(registry.shouldSuppressHostileTargeting(MOB_2, CASTER_A, 36.0, 6.0, 10L));
        // Outside 6.0 blocks -> not suppressed.
        assertFalse(registry.shouldSuppressHostileTargeting(MOB_2, CASTER_A, 36.0001, 6.0, 10L));
        // Invalid distance -> not suppressed.
        assertFalse(registry.shouldSuppressHostileTargeting(MOB_2, CASTER_A, Double.NaN, 6.0, 10L));
        assertFalse(registry.shouldSuppressHostileTargeting(MOB_2, CASTER_A, Double.POSITIVE_INFINITY, 6.0, 10L));

        // Charmed hostile mob is suppressed even outside 6.0 blocks.
        assertTrue(registry.shouldSuppressHostileTargeting(MOB_1, CASTER_A, 1000.0, 6.0, 10L));

        // Direct hit lets MOB_2 retaliate inside 6.0 blocks while MOB_3 stays suppressed.
        registry.recordDirectHitByCaster(CASTER_A, MOB_2, 15L);
        assertFalse(registry.shouldSuppressHostileTargeting(MOB_2, CASTER_A, 4.0, 6.0, 15L));
        assertTrue(registry.shouldSuppressHostileTargeting(MOB_3, CASTER_A, 4.0, 6.0, 15L));

        // Charmed mob stays suppressed even if caster hits it.
        registry.recordDirectHitByCaster(CASTER_A, MOB_1, 16L);
        assertTrue(registry.shouldSuppressHostileTargeting(MOB_1, CASTER_A, 100.0, 6.0, 16L));

        // Once expired, neither charmed mob nor nearby hostile mobs remain suppressed.
        assertFalse(registry.shouldSuppressHostileTargeting(MOB_1, CASTER_A, 4.0, 6.0, 210L));
        assertFalse(registry.shouldSuppressHostileTargeting(MOB_3, CASTER_A, 4.0, 6.0, 210L));
    }

    @Test
    void clearAllClearsEntriesWithoutResettingMonotonicRevision() {
        OrderRegistry registry = new OrderRegistry();

        InstallResult before = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 10L, 200L, 0.0, null, 1
        );
        registry.recordDirectHitByCaster(CASTER_A, MOB_2, 11L);
        registry.recordIncomingHitOnCaster(CASTER_A, MOB_3, 12L);

        registry.clearAll();
        assertFalse(registry.hasActiveOrder(CASTER_A, 12L));
        assertEquals(Optional.empty(), registry.orderByTarget(MOB_1));
        assertFalse(registry.isRetaliationAllowed(CASTER_A, MOB_2));
        assertEquals(Optional.empty(), registry.resolveProtectThreat(CASTER_A, 12L, 200L));

        InstallResult after = registry.installReplacing(
            CASTER_A, MOB_1, OVERWORLD, OrderKind.FOLLOW_ME, 20L, 200L, 0.0, null, 1
        );
        assertTrue(after.installedOrder().revision() > before.installedOrder().revision());
    }

    @Test
    void targetSelectorChoosesNearestEligibleWithinExactRadiusWithStableUuidTieBreak() {
        List<VictimCandidate> candidates = List.of(
            new VictimCandidate(VICTIM_B, 25.0, true),       // exact 5.0 boundary
            new VictimCandidate(VICTIM_A, 25.0, true),       // tie at 5.0 boundary, smaller UUID wins
            new VictimCandidate(MOB_1, 1.0, false),          // ineligible
            new VictimCandidate(MOB_2, 25.0001, true),       // just outside 5.0
            new VictimCandidate(MOB_3, Double.NaN, true)     // non-finite
        );
        assertEquals(Optional.of(VICTIM_A), OrderTargetSelector.selectNearestVictim(candidates, 5.0));

        // Strict nearest wins regardless of UUID ordering.
        List<VictimCandidate> nearest = List.of(
            new VictimCandidate(VICTIM_A, 9.0, true),
            new VictimCandidate(VICTIM_B, 4.0, true)
        );
        assertEquals(Optional.of(VICTIM_B), OrderTargetSelector.selectNearestVictim(nearest, 5.0));

        assertEquals(Optional.empty(), OrderTargetSelector.selectNearestVictim(List.of(), 5.0));
        assertEquals(Optional.empty(), OrderTargetSelector.selectNearestVictim(candidates, -1.0));
        assertEquals(Optional.empty(), OrderTargetSelector.selectNearestVictim(candidates, Double.NaN));
    }

    @Test
    void retreatRadiusAndIsWithinRadiusHandleBoundariesAndClamping() {
        assertEquals(15.0, OrderTargetSelector.chooseRetreatRadius(0.0));
        assertEquals(17.5, OrderTargetSelector.chooseRetreatRadius(0.5));
        assertEquals(20.0, OrderTargetSelector.chooseRetreatRadius(1.0));
        assertEquals(15.0, OrderTargetSelector.chooseRetreatRadius(-5.0));
        assertEquals(20.0, OrderTargetSelector.chooseRetreatRadius(5.0));
        assertEquals(15.0, OrderTargetSelector.chooseRetreatRadius(Double.NaN));

        assertTrue(OrderTargetSelector.isWithinRadius(0.0, 0.0));
        assertTrue(OrderTargetSelector.isWithinRadius(25.0, 5.0));
        assertFalse(OrderTargetSelector.isWithinRadius(25.0001, 5.0));
        assertFalse(OrderTargetSelector.isWithinRadius(-0.01, 5.0));
        assertFalse(OrderTargetSelector.isWithinRadius(1.0, -1.0));
        assertFalse(OrderTargetSelector.isWithinRadius(Double.NaN, 5.0));
        assertFalse(OrderTargetSelector.isWithinRadius(Double.POSITIVE_INFINITY, 5.0));
        assertFalse(OrderTargetSelector.isWithinRadius(1.0, Double.POSITIVE_INFINITY));
    }
}
