package net.xansidev.ability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AbilityEnumsTest {

    @Test
    void abilityPermissionHasUniqueFlagsAndIds() {
        Set<Integer> flags = new HashSet<>();
        Set<String> ids = new HashSet<>();
        Set<String> keys = new HashSet<>();

        for (AbilityPermission permission : AbilityPermission.values()) {
            assertTrue(permission.flag() > 0, "Flag must be positive: " + permission);
            assertEquals(1, Integer.bitCount(permission.flag()), "Flag must be a single bit: " + permission);
            assertTrue(flags.add(permission.flag()), "Duplicate flag: " + permission);
            assertTrue(ids.add(permission.id()), "Duplicate id: " + permission);
            assertEquals("abberationz.ability.permission." + permission.id(), permission.translationKey());
            assertTrue(keys.add(permission.translationKey()), "Duplicate translation key: " + permission);
        }
    }

    @Test
    void abilityPermissionBitmaskRoundTrips() {
        assertEquals(0, AbilityPermission.toMask(null));
        assertEquals(0, AbilityPermission.toMask(Set.of()));
        assertEquals(Set.of(), AbilityPermission.fromMask(0));

        for (AbilityPermission permission : AbilityPermission.values()) {
            Set<AbilityPermission> single = Set.of(permission);
            int mask = AbilityPermission.toMask(single);
            assertEquals(permission.flag(), mask);
            assertEquals(single, AbilityPermission.fromMask(mask));
        }

        Set<AbilityPermission> subset = EnumSet.of(
            AbilityPermission.MERMAID,
            AbilityPermission.GHOSTY_SHRIEK
        );
        assertEquals(subset, AbilityPermission.fromMask(AbilityPermission.toMask(subset)));

        Set<AbilityPermission> all = EnumSet.allOf(AbilityPermission.class);
        int allMask = AbilityPermission.toMask(all);
        assertEquals(all, AbilityPermission.fromMask(allMask));
        assertEquals(all, AbilityPermission.fromMask(allMask | (1 << 20)));
        assertEquals(Set.of(), AbilityPermission.fromMask(1 << 25));
    }

    @Test
    void abilityPermissionFromIdHandlesExactCaseAndUnknown() {
        for (AbilityPermission permission : AbilityPermission.values()) {
            assertEquals(Optional.of(permission), AbilityPermission.fromId(permission.id()));
            assertEquals(Optional.empty(), AbilityPermission.fromId(permission.id().toUpperCase(Locale.ROOT)));
        }
        assertEquals(Optional.empty(), AbilityPermission.fromId(null));
        assertEquals(Optional.empty(), AbilityPermission.fromId(""));
        assertEquals(Optional.empty(), AbilityPermission.fromId("unknown_permission"));
    }

    @Test
    void abilityActionExplicitWireIdsAndStringIdsAreIndependentOfOrdinal() {
        assertEquals(1, AbilityAction.ORDER_MOVE_AWAY.wireId());
        assertEquals("order_move_away", AbilityAction.ORDER_MOVE_AWAY.id());

        assertEquals(2, AbilityAction.ORDER_FOLLOW_ME.wireId());
        assertEquals("order_follow_me", AbilityAction.ORDER_FOLLOW_ME.id());

        assertEquals(3, AbilityAction.ORDER_PROTECT_ME.wireId());
        assertEquals("order_protect_me", AbilityAction.ORDER_PROTECT_ME.id());

        assertEquals(4, AbilityAction.ORDER_ATTACK.wireId());
        assertEquals("order_attack", AbilityAction.ORDER_ATTACK.id());

        assertEquals(5, AbilityAction.ORDER_RELEASE.wireId());
        assertEquals("order_release", AbilityAction.ORDER_RELEASE.id());

        assertEquals(10, AbilityAction.GHOSTY_SHRIEK.wireId());
        assertEquals("ghosty_shriek", AbilityAction.GHOSTY_SHRIEK.id());

        assertEquals(20, AbilityAction.BAAASHI_FIREBALL.wireId());
        assertEquals("baaashi_fireball", AbilityAction.BAAASHI_FIREBALL.id());

        assertEquals(21, AbilityAction.BAAASHI_IGNITION_BURST.wireId());
        assertEquals("baaashi_ignition_burst", AbilityAction.BAAASHI_IGNITION_BURST.id());

        Set<Integer> wireIds = new HashSet<>();
        Set<String> ids = new HashSet<>();
        Set<String> keys = new HashSet<>();

        for (AbilityAction action : AbilityAction.values()) {
            assertTrue(wireIds.add(action.wireId()), "Duplicate wireId: " + action);
            assertTrue(ids.add(action.id()), "Duplicate id: " + action);
            assertEquals("abberationz.ability.action." + action.id(), action.translationKey());
            assertTrue(keys.add(action.translationKey()), "Duplicate translation key: " + action);
            assertEquals(Optional.of(action), AbilityAction.fromWireId(action.wireId()));
            assertEquals(Optional.of(action), AbilityAction.fromId(action.id()));
        }

        // Verify non-contiguous gaps between wire IDs
        assertTrue(AbilityAction.GHOSTY_SHRIEK.wireId() > AbilityAction.GHOSTY_SHRIEK.ordinal());
        assertTrue(AbilityAction.BAAASHI_FIREBALL.wireId() > AbilityAction.BAAASHI_FIREBALL.ordinal());
    }

    @Test
    void abilityActionOrderReleaseAndUnknownWireIds() {
        assertFalse(AbilityAction.ORDER_RELEASE.requiresTarget());
        assertTrue(AbilityAction.ORDER_RELEASE.ignoresCooldown());
        assertEquals(AbilityPermission.GHOSTY_ORDERS, AbilityAction.ORDER_RELEASE.requiredPermission());
        assertEquals("orders", AbilityAction.ORDER_RELEASE.cooldownBucket());

        assertTrue(AbilityAction.ORDER_MOVE_AWAY.requiresTarget());
        assertTrue(AbilityAction.ORDER_FOLLOW_ME.requiresTarget());
        assertTrue(AbilityAction.ORDER_PROTECT_ME.requiresTarget());
        assertTrue(AbilityAction.ORDER_ATTACK.requiresTarget());
        assertFalse(AbilityAction.GHOSTY_SHRIEK.requiresTarget());
        assertFalse(AbilityAction.BAAASHI_FIREBALL.requiresTarget());
        assertFalse(AbilityAction.BAAASHI_IGNITION_BURST.requiresTarget());

        assertEquals(Optional.empty(), AbilityAction.fromWireId(-1));
        assertEquals(Optional.empty(), AbilityAction.fromWireId(0));
        assertEquals(Optional.empty(), AbilityAction.fromWireId(6));
        assertEquals(Optional.empty(), AbilityAction.fromWireId(9));
        assertEquals(Optional.empty(), AbilityAction.fromWireId(11));
        assertEquals(Optional.empty(), AbilityAction.fromWireId(999));

        assertEquals(Optional.empty(), AbilityAction.fromId(null));
        assertEquals(Optional.empty(), AbilityAction.fromId("ORDER_RELEASE"));
        assertEquals(Optional.empty(), AbilityAction.fromId("does_not_exist"));
    }

    @Test
    void abilityResultCodeMetadataAndUnknownWireIds() {
        Set<Integer> wireIds = new HashSet<>();
        Set<String> ids = new HashSet<>();
        Set<String> keys = new HashSet<>();
        int acceptedCount = 0;

        for (AbilityResultCode code : AbilityResultCode.values()) {
            assertTrue(wireIds.add(code.wireId()), "Duplicate wireId: " + code);
            assertTrue(ids.add(code.id()), "Duplicate id: " + code);
            assertEquals("abberationz.ability.result." + code.id(), code.translationKey());
            assertTrue(keys.add(code.translationKey()), "Duplicate translation key: " + code);
            assertEquals(Optional.of(code), AbilityResultCode.fromWireId(code.wireId()));
            if (code.accepted()) {
                acceptedCount++;
                assertEquals(AbilityResultCode.ACCEPTED, code);
            }
        }

        assertEquals(1, acceptedCount, "Only ACCEPTED may have accepted=true");
        assertTrue(AbilityResultCode.ACCEPTED.accepted());
        assertEquals(Optional.empty(), AbilityResultCode.fromWireId(-1));
        assertEquals(Optional.empty(), AbilityResultCode.fromWireId(17));
        assertEquals(Optional.empty(), AbilityResultCode.fromWireId(999));
    }
}
