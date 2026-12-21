package net.xansidev.ability;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public enum AbilityResultCode {
    ACCEPTED(0, true, "accepted"),
    PHASE_UNAVAILABLE(1, false, "phase_unavailable"),
    UNKNOWN_ACTION(2, false, "unknown_action"),
    PROTOCOL_MISMATCH(3, false, "protocol_mismatch"),
    CONFIG_INVALID(4, false, "config_invalid"),
    MISSING_PERMISSION(5, false, "missing_permission"),
    CASTER_UNAVAILABLE(6, false, "caster_unavailable"),
    ON_COOLDOWN(7, false, "on_cooldown"),
    DUPLICATE_REQUEST(8, false, "duplicate_request"),
    MISSING_TARGET(9, false, "missing_target"),
    TARGET_IDENTITY_MISMATCH(10, false, "target_identity_mismatch"),
    WRONG_WORLD(11, false, "wrong_world"),
    TARGET_OUT_OF_RANGE(12, false, "target_out_of_range"),
    TARGET_UNAVAILABLE(13, false, "target_unavailable"),
    TARGET_FORBIDDEN(14, false, "target_forbidden"),
    NO_LINE_OF_SIGHT(15, false, "no_line_of_sight"),
    UNSUPPORTED_CLIENT(16, false, "unsupported_client"),
    RESELECT_TARGET(17, false, "reselect_target");

    private static final Map<Integer, AbilityResultCode> BY_WIRE_ID;

    static {
        Map<Integer, AbilityResultCode> byWireId = new HashMap<>();
        for (AbilityResultCode code : values()) {
            if (byWireId.put(code.wireId, code) != null) {
                throw new IllegalStateException("Duplicate AbilityResultCode wireId: " + code.wireId);
            }
        }
        BY_WIRE_ID = Collections.unmodifiableMap(byWireId);
    }

    private final int wireId;
    private final boolean accepted;
    private final String id;
    private final String translationKey;

    AbilityResultCode(int wireId, boolean accepted, String id) {
        this.wireId = wireId;
        this.accepted = accepted;
        this.id = id;
        this.translationKey = "abberationz.ability.result." + id;
    }

    public int wireId() {
        return wireId;
    }

    public boolean accepted() {
        return accepted;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public static Optional<AbilityResultCode> fromWireId(int wireId) {
        return Optional.ofNullable(BY_WIRE_ID.get(wireId));
    }
}
