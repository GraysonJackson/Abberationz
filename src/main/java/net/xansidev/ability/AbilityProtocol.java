package net.xansidev.ability;

import java.util.UUID;

public final class AbilityProtocol {
    public static final int PROTOCOL_VERSION = 1;
    public static final int SELECTION_TTL_TICKS = 200;
    public static final int NO_ENTITY_ID = -1;
    public static final UUID ZERO_UUID = new UUID(0L, 0L);

    private AbilityProtocol() {
    }
}
