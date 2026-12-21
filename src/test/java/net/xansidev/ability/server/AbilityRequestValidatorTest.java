package net.xansidev.ability.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.server.AbilityRequestValidator.ValidationResult;
import net.xansidev.ability.server.AbilitySessionState.SelectedTarget;
import net.xansidev.ability.server.AbilityValidationContext.TargetSnapshot;
import org.junit.jupiter.api.Test;

class AbilityRequestValidatorTest {

    // Deterministic fake test UUIDs
    private static final UUID CASTER_UUID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final UUID TARGET_UUID = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");
    private static final UUID OTHER_UUID = UUID.fromString("cccccccc-cccc-4ccc-8ccc-cccccccccccc");

    private static final Set<AbilityPermission> TADO_PERMS = Set.of(AbilityPermission.MERMAID);
    private static final Set<AbilityPermission> GHOSTY_PERMS = EnumSet.of(
        AbilityPermission.MERMAID,
        AbilityPermission.GHOSTY_ORDERS,
        AbilityPermission.GHOSTY_SHRIEK
    );
    private static final Set<AbilityPermission> BAAASHI_PERMS = Set.of(AbilityPermission.BAAASHI_FIRE);

    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    @Test
    void validTargetedOrderAndNonTargetedAbilitiesAreAccepted() {
        AbilitySessionState session = new AbilitySessionState();
        session.setSelection(CASTER_UUID, 7, TARGET_UUID, 100L, 200);

        for (AbilityAction targeted : Set.of(
            AbilityAction.ORDER_MOVE_AWAY,
            AbilityAction.ORDER_FOLLOW_ME,
            AbilityAction.ORDER_PROTECT_ME,
            AbilityAction.ORDER_ATTACK
        )) {
            ValidationResult result = AbilityRequestValidator.validate(
                validContext(targeted, GHOSTY_PERMS, 100L, 1, validTarget()),
                session,
                CASTER_UUID
            );
            assertTrue(result.accepted());
            assertEquals(AbilityResultCode.ACCEPTED, result.code());
            assertEquals(targeted, result.action());
            assertEquals(0L, result.remainingCooldownTicks());
        }

        ValidationResult shriek = AbilityRequestValidator.validate(
            validContext(AbilityAction.GHOSTY_SHRIEK, GHOSTY_PERMS, 100L, 2, null),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, shriek.code());
        assertEquals(AbilityAction.GHOSTY_SHRIEK, shriek.action());

        ValidationResult release = AbilityRequestValidator.validate(
            validContext(AbilityAction.ORDER_RELEASE, GHOSTY_PERMS, 100L, 3, null),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, release.code());
        assertEquals(AbilityAction.ORDER_RELEASE, release.action());

        ValidationResult fireball = AbilityRequestValidator.validate(
            validContext(AbilityAction.BAAASHI_FIREBALL, BAAASHI_PERMS, 100L, 4, null),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, fireball.code());
        assertEquals(AbilityAction.BAAASHI_FIREBALL, fireball.action());

        ValidationResult burst = AbilityRequestValidator.validate(
            validContext(AbilityAction.BAAASHI_IGNITION_BURST, BAAASHI_PERMS, 100L, 5, null),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, burst.code());
        assertEquals(AbilityAction.BAAASHI_IGNITION_BURST, burst.action());
    }

    @Test
    void separateRoleIsolationEnforced() {
        AbilitySessionState session = new AbilitySessionState();

        // Tado cannot use orders, shriek, or fire
        for (AbilityAction action : AbilityAction.values()) {
            assertDenied(
                AbilityRequestValidator.validate(validContext(action, TADO_PERMS, 10L, 1, validTarget()), session, CASTER_UUID),
                AbilityResultCode.MISSING_PERMISSION
            );
        }

        // Ghosty cannot use fire
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(AbilityAction.BAAASHI_FIREBALL, GHOSTY_PERMS, 10L, 1, null),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.MISSING_PERMISSION
        );
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(AbilityAction.BAAASHI_IGNITION_BURST, GHOSTY_PERMS, 10L, 2, null),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.MISSING_PERMISSION
        );

        // Baaashi cannot use orders or shriek
        for (AbilityAction action : Set.of(
            AbilityAction.ORDER_MOVE_AWAY,
            AbilityAction.ORDER_FOLLOW_ME,
            AbilityAction.ORDER_PROTECT_ME,
            AbilityAction.ORDER_ATTACK,
            AbilityAction.ORDER_RELEASE,
            AbilityAction.GHOSTY_SHRIEK
        )) {
            assertDenied(
                AbilityRequestValidator.validate(validContext(action, BAAASHI_PERMS, 10L, 1, validTarget()), session, CASTER_UUID),
                AbilityResultCode.MISSING_PERMISSION
            );
        }

        // Ordinary player denied everything
        for (AbilityAction action : AbilityAction.values()) {
            assertDenied(
                AbilityRequestValidator.validate(validContext(action, Set.of(), 10L, 1, validTarget()), session, CASTER_UUID),
                AbilityResultCode.MISSING_PERMISSION
            );
        }
    }

    @Test
    void protocolMismatchInvalidConfigAndUnknownActionRejected() {
        AbilitySessionState session = new AbilitySessionState();

        AbilityValidationContext badProtocol = new AbilityValidationContext(
            AbilityProtocol.PROTOCOL_VERSION + 1,
            true,
            AbilityAction.GHOSTY_SHRIEK.wireId(),
            GHOSTY_PERMS,
            true,
            false,
            OVERWORLD,
            100L,
            1,
            null,
            6.0
        );
        assertDenied(AbilityRequestValidator.validate(badProtocol, session, CASTER_UUID), AbilityResultCode.PROTOCOL_MISMATCH);

        AbilityValidationContext badConfig = new AbilityValidationContext(
            AbilityProtocol.PROTOCOL_VERSION,
            false,
            AbilityAction.GHOSTY_SHRIEK.wireId(),
            GHOSTY_PERMS,
            true,
            false,
            OVERWORLD,
            100L,
            1,
            null,
            6.0
        );
        assertDenied(AbilityRequestValidator.validate(badConfig, session, CASTER_UUID), AbilityResultCode.CONFIG_INVALID);

        for (int unknownWireId : new int[] {999, 0, -1}) {
            AbilityValidationContext unknownAction = new AbilityValidationContext(
                AbilityProtocol.PROTOCOL_VERSION,
                true,
                unknownWireId,
                GHOSTY_PERMS,
                true,
                false,
                OVERWORLD,
                100L,
                1,
                null,
                6.0
            );
            assertDenied(AbilityRequestValidator.validate(unknownAction, session, CASTER_UUID), AbilityResultCode.UNKNOWN_ACTION);
        }
    }

    @Test
    void deadOrSpectatorCasterRejected() {
        AbilitySessionState session = new AbilitySessionState();

        AbilityValidationContext dead = new AbilityValidationContext(
            AbilityProtocol.PROTOCOL_VERSION,
            true,
            AbilityAction.GHOSTY_SHRIEK.wireId(),
            GHOSTY_PERMS,
            false,
            false,
            OVERWORLD,
            100L,
            1,
            null,
            6.0
        );
        assertDenied(AbilityRequestValidator.validate(dead, session, CASTER_UUID), AbilityResultCode.CASTER_UNAVAILABLE);

        AbilityValidationContext spectator = new AbilityValidationContext(
            AbilityProtocol.PROTOCOL_VERSION,
            true,
            AbilityAction.GHOSTY_SHRIEK.wireId(),
            GHOSTY_PERMS,
            true,
            true,
            OVERWORLD,
            100L,
            1,
            null,
            6.0
        );
        assertDenied(AbilityRequestValidator.validate(spectator, session, CASTER_UUID), AbilityResultCode.CASTER_UNAVAILABLE);
    }

    @Test
    void duplicateRequestIdRejectedWhileNewAndZeroRequestIdsPass() {
        AbilitySessionState session = new AbilitySessionState();
        session.recordRequest(CASTER_UUID, 42);

        ValidationResult duplicate = AbilityRequestValidator.validate(
            validContext(AbilityAction.GHOSTY_SHRIEK, GHOSTY_PERMS, 100L, 42, null),
            session,
            CASTER_UUID
        );
        assertDenied(duplicate, AbilityResultCode.DUPLICATE_REQUEST);

        ValidationResult nextId = AbilityRequestValidator.validate(
            validContext(AbilityAction.GHOSTY_SHRIEK, GHOSTY_PERMS, 100L, 43, null),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, nextId.code());

        // requestId = 0 is never recorded or treated as duplicate
        session.recordRequest(CASTER_UUID, 0);
        ValidationResult zeroId = AbilityRequestValidator.validate(
            validContext(AbilityAction.GHOSTY_SHRIEK, GHOSTY_PERMS, 100L, 0, null),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, zeroId.code());
        assertFalse(session.isDuplicateRequest(CASTER_UUID, 0));
    }

    @Test
    void cooldownEnforcedWithExactRemainingTicksReleaseBypassAndAccurateExpiry() {
        AbilitySessionState session = new AbilitySessionState();
        session.setSelection(CASTER_UUID, 7, TARGET_UUID, 100L, 200);
        session.startCooldown(CASTER_UUID, AbilityAction.ORDER_MOVE_AWAY, 100L, 40);

        ValidationResult onCooldown = AbilityRequestValidator.validate(
            validContext(AbilityAction.ORDER_MOVE_AWAY, GHOSTY_PERMS, 115L, 1, validTarget()),
            session,
            CASTER_UUID
        );
        assertDenied(onCooldown, AbilityResultCode.ON_COOLDOWN);
        assertEquals(25L, onCooldown.remainingCooldownTicks());

        // Different action in same cooldown bucket is also blocked
        ValidationResult sameBucket = AbilityRequestValidator.validate(
            validContext(AbilityAction.ORDER_ATTACK, GHOSTY_PERMS, 139L, 2, validTarget()),
            session,
            CASTER_UUID
        );
        assertDenied(sameBucket, AbilityResultCode.ON_COOLDOWN);
        assertEquals(1L, sameBucket.remainingCooldownTicks());

        // ORDER_RELEASE bypasses active orders cooldown
        ValidationResult release = AbilityRequestValidator.validate(
            validContext(AbilityAction.ORDER_RELEASE, GHOSTY_PERMS, 115L, 3, null),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, release.code());

        // Independent cooldown bucket (shriek) is unaffected
        ValidationResult shriek = AbilityRequestValidator.validate(
            validContext(AbilityAction.GHOSTY_SHRIEK, GHOSTY_PERMS, 115L, 4, null),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, shriek.code());

        // Exactly at cooldownUntilTick (100 + 40 = 140), cooldown has expired
        ValidationResult expired = AbilityRequestValidator.validate(
            validContext(AbilityAction.ORDER_MOVE_AWAY, GHOSTY_PERMS, 140L, 5, validTarget()),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, expired.code());
        assertEquals(0L, expired.remainingCooldownTicks());
    }

    @Test
    void targetedValidationChecksCoverEveryFailureModeAndExactRangeBoundary() {
        AbilitySessionState session = new AbilitySessionState();
        session.setSelection(CASTER_UUID, 7, TARGET_UUID, 100L, 200);

        // Missing target (null and exists=false)
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(AbilityAction.ORDER_MOVE_AWAY, GHOSTY_PERMS, 100L, 1, null),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.MISSING_TARGET
        );
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, false, true, true, false, OVERWORLD, 4.0, false, true, true, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.MISSING_TARGET
        );

        // UUID mismatch
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, OTHER_UUID, 7, true, true, true, false, OVERWORLD, 4.0, false, true, true, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.TARGET_IDENTITY_MISMATCH
        );

        // Wrong world
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, true, true, false, NETHER, 4.0, false, true, true, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.WRONG_WORLD
        );

        // Self target
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, true, true, false, OVERWORLD, 0.0, true, true, true, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.TARGET_FORBIDDEN
        );

        // Dead, spectator, or non-living target
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, true, false, false, OVERWORLD, 4.0, false, true, true, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.TARGET_UNAVAILABLE
        );
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, true, true, true, OVERWORLD, 4.0, false, true, true, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.TARGET_UNAVAILABLE
        );
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, false, true, false, OVERWORLD, 4.0, false, true, true, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.TARGET_UNAVAILABLE
        );

        // Incompatible target client
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, true, true, false, OVERWORLD, 4.0, false, true, true, false)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.UNSUPPORTED_CLIENT
        );

        // Policy / PvP disallowed
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, true, true, false, OVERWORLD, 4.0, false, false, true, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.TARGET_FORBIDDEN
        );

        // Exact boundary distance == range (distanceSq == 36.0 for range == 6.0) passes
        ValidationResult atBoundary = AbilityRequestValidator.validate(
            validContext(
                AbilityAction.ORDER_MOVE_AWAY,
                GHOSTY_PERMS,
                100L,
                1,
                new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, true, true, false, OVERWORLD, 36.0, false, true, true, true)
            ),
            session,
            CASTER_UUID
        );
        assertEquals(AbilityResultCode.ACCEPTED, atBoundary.code());

        // Slightly beyond range fails
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, true, true, false, OVERWORLD, 36.01, false, true, true, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.TARGET_OUT_OF_RANGE
        );

        // No line of sight
        assertDenied(
            AbilityRequestValidator.validate(
                validContext(
                    AbilityAction.ORDER_MOVE_AWAY,
                    GHOSTY_PERMS,
                    100L,
                    1,
                    new TargetSnapshot(TARGET_UUID, TARGET_UUID, 7, true, true, true, false, OVERWORLD, 16.0, false, true, false, true)
                ),
                session,
                CASTER_UUID
            ),
            AbilityResultCode.NO_LINE_OF_SIGHT
        );
    }

    @Test
    void targetedOrderRequiresCurrentMatchingSelection() {
        AbilitySessionState session = new AbilitySessionState();
        AbilityValidationContext request = validContext(
                AbilityAction.ORDER_FOLLOW_ME, GHOSTY_PERMS, 100L, 1, validTarget());
        assertDenied(AbilityRequestValidator.validate(request, session, CASTER_UUID), AbilityResultCode.RESELECT_TARGET);
        session.setSelection(CASTER_UUID, 7, OTHER_UUID, 90L, 20);
        assertDenied(AbilityRequestValidator.validate(request, session, CASTER_UUID), AbilityResultCode.RESELECT_TARGET);
        session.setSelection(CASTER_UUID, 8, TARGET_UUID, 90L, 20);
        assertDenied(AbilityRequestValidator.validate(request, session, CASTER_UUID), AbilityResultCode.RESELECT_TARGET);
        session.setSelection(CASTER_UUID, 7, TARGET_UUID, 90L, 10);
        assertDenied(AbilityRequestValidator.validate(request, session, CASTER_UUID), AbilityResultCode.RESELECT_TARGET);
        session.setSelection(CASTER_UUID, 7, TARGET_UUID, 90L, 11);
        assertTrue(AbilityRequestValidator.validate(request, session, CASTER_UUID).accepted());
    }

    @Test
    void sessionStateLifecycleClearsTransientDisconnectAllAndSelectionTtl() {
        AbilitySessionState session = new AbilitySessionState();

        session.setSelection(CASTER_UUID, 7, TARGET_UUID, 100L, AbilityProtocol.SELECTION_TTL_TICKS);
        session.recordRequest(CASTER_UUID, 99);
        session.startCooldown(CASTER_UUID, AbilityAction.GHOSTY_SHRIEK, 100L, 160);

        // Selection visible before TTL expires, absent at exact expiration tick
        Optional<SelectedTarget> active = session.getSelection(CASTER_UUID, 299L);
        assertTrue(active.isPresent());
        assertEquals(7, active.get().entityId());
        assertEquals(TARGET_UUID, active.get().uuid());
        assertEquals(300L, active.get().expiresAtTick());
        assertTrue(session.getSelection(CASTER_UUID, 300L).isEmpty());

        // clearTransient clears selection + dedup while preserving cooldown
        session.setSelection(CASTER_UUID, 8, TARGET_UUID, 110L, 200);
        session.clearTransient(CASTER_UUID);
        assertTrue(session.getSelection(CASTER_UUID, 120L).isEmpty());
        assertFalse(session.isDuplicateRequest(CASTER_UUID, 99));
        assertEquals(140L, session.remainingCooldownTicks(CASTER_UUID, AbilityAction.GHOSTY_SHRIEK, 120L));

        // clearPlayerOnDisconnect clears selection + dedup while preserving cooldown
        session.setSelection(CASTER_UUID, 9, TARGET_UUID, 120L, 200);
        session.recordRequest(CASTER_UUID, 101);
        session.clearPlayerOnDisconnect(CASTER_UUID);
        assertTrue(session.getSelection(CASTER_UUID, 130L).isEmpty());
        assertFalse(session.isDuplicateRequest(CASTER_UUID, 101));
        assertEquals(130L, session.remainingCooldownTicks(CASTER_UUID, AbilityAction.GHOSTY_SHRIEK, 130L));

        // clearAll clears everything including cooldowns
        session.setSelection(CASTER_UUID, 10, TARGET_UUID, 130L, 200);
        session.recordRequest(CASTER_UUID, 102);
        session.clearAll();
        assertTrue(session.getSelection(CASTER_UUID, 140L).isEmpty());
        assertFalse(session.isDuplicateRequest(CASTER_UUID, 102));
        assertEquals(0L, session.remainingCooldownTicks(CASTER_UUID, AbilityAction.GHOSTY_SHRIEK, 140L));
    }

    private static AbilityValidationContext validContext(
        AbilityAction action,
        Set<AbilityPermission> permissions,
        long serverTick,
        int requestId,
        TargetSnapshot target
    ) {
        return new AbilityValidationContext(
            AbilityProtocol.PROTOCOL_VERSION,
            true,
            action.wireId(),
            permissions,
            true,
            false,
            OVERWORLD,
            serverTick,
            requestId,
            target,
            6.0
        );
    }

    private static TargetSnapshot validTarget() {
        return new TargetSnapshot(
            TARGET_UUID,
            TARGET_UUID,
            7,
            true,
            true,
            true,
            false,
            OVERWORLD,
            16.0,
            false,
            true,
            true,
            true
        );
    }

    private static void assertDenied(ValidationResult result, AbilityResultCode expectedCode) {
        assertFalse(result.accepted());
        assertEquals(expectedCode, result.code());
    }
}
