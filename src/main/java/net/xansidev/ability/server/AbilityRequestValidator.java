package net.xansidev.ability.server;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.server.AbilityValidationContext.TargetSnapshot;

public final class AbilityRequestValidator {
    private AbilityRequestValidator() {
    }

    public record ValidationResult(
        AbilityResultCode code,
        AbilityAction action,
        long remainingCooldownTicks
    ) {
        public ValidationResult {
            Objects.requireNonNull(code, "code");
        }

        public boolean accepted() {
            return code.accepted();
        }
    }

    public static ValidationResult validate(
        AbilityValidationContext ctx,
        AbilitySessionState session,
        UUID casterUuid
    ) {
        Objects.requireNonNull(ctx, "ctx");

        if (ctx.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION) {
            return reject(AbilityResultCode.PROTOCOL_MISMATCH, null);
        }

        if (!ctx.configValid()) {
            return reject(AbilityResultCode.CONFIG_INVALID, null);
        }

        Optional<AbilityAction> maybeAction = AbilityAction.fromWireId(ctx.actionWireId());
        if (maybeAction.isEmpty()) {
            return reject(AbilityResultCode.UNKNOWN_ACTION, null);
        }
        AbilityAction action = maybeAction.get();

        if (!ctx.casterPermissions().contains(action.requiredPermission())) {
            return reject(AbilityResultCode.MISSING_PERMISSION, action);
        }

        if (!ctx.casterAlive() || ctx.casterSpectator()) {
            return reject(AbilityResultCode.CASTER_UNAVAILABLE, action);
        }

        if (ctx.requestId() > 0 && session != null && session.isDuplicateRequest(casterUuid, ctx.requestId())) {
            return reject(AbilityResultCode.DUPLICATE_REQUEST, action);
        }

        if (!action.ignoresCooldown() && session != null) {
            long remaining = session.remainingCooldownTicks(casterUuid, action, ctx.serverTick());
            if (remaining > 0L) {
                return new ValidationResult(AbilityResultCode.ON_COOLDOWN, action, remaining);
            }
        }

        if (action.requiresTarget()) {
            TargetSnapshot target = ctx.target();
            if (target == null || !target.exists()) {
                return reject(AbilityResultCode.MISSING_TARGET, action);
            }
            if (target.expectedUuid() != null && !target.expectedUuid().equals(target.actualUuid())) {
                return reject(AbilityResultCode.TARGET_IDENTITY_MISMATCH, action);
            }
            if (target.worldId() == null || !target.worldId().equals(ctx.casterWorldId())) {
                return reject(AbilityResultCode.WRONG_WORLD, action);
            }
            if (target.selfTarget()) {
                return reject(AbilityResultCode.TARGET_FORBIDDEN, action);
            }
            if (!target.living() || !target.alive() || target.spectator()) {
                return reject(AbilityResultCode.TARGET_UNAVAILABLE, action);
            }
            if (!target.clientCompatible()) {
                return reject(AbilityResultCode.UNSUPPORTED_CLIENT, action);
            }
            if (!target.allowedByPolicy()) {
                return reject(AbilityResultCode.TARGET_FORBIDDEN, action);
            }
            double maxRange = ctx.maxRangeBlocks();
            double distanceSq = target.distanceSq();
            if (!Double.isFinite(distanceSq)
                || !Double.isFinite(maxRange)
                || maxRange <= 0.0
                || distanceSq < 0.0
                || distanceSq > maxRange * maxRange) {
                return reject(AbilityResultCode.TARGET_OUT_OF_RANGE, action);
            }
            if (!target.hasLineOfSight()) {
                return reject(AbilityResultCode.NO_LINE_OF_SIGHT, action);
            }
            if (session == null || session.getSelection(casterUuid, ctx.serverTick())
                    .filter(selection -> selection.entityId() == target.entityId()
                            && selection.uuid().equals(target.actualUuid())).isEmpty()) {
                return reject(AbilityResultCode.RESELECT_TARGET, action);
            }
        }

        return new ValidationResult(AbilityResultCode.ACCEPTED, action, 0L);
    }

    private static ValidationResult reject(AbilityResultCode code, AbilityAction action) {
        return new ValidationResult(code, action, 0L);
    }
}
