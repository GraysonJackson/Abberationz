package net.xansidev.ability.compulsion;

/**
 * Pure-Java conversion from a world XZ waypoint into Minecraft camera-relative player movement input.
 * Uses Minecraft's yaw convention:
 * <ul>
 *     <li>0° = South (+Z), 90° = West (-X), 180° = North (-Z), -90° = East (+X)</li>
 *     <li>{@code forwardVec = (-sin(yaw), cos(yaw))}</li>
 *     <li>{@code leftVec = (cos(yaw), sin(yaw))} (positive sideways = LEFT/A, negative = RIGHT/D)</li>
 * </ul>
 */
public final class PlayerMoveIntent {

    private static final double PRESS_THRESHOLD = 0.2;

    private PlayerMoveIntent() {
    }

    public record InputState(
            float forward,
            float sideways,
            boolean pressingForward,
            boolean pressingBack,
            boolean pressingLeft,
            boolean pressingRight,
            boolean jump
    ) {
        public static final InputState ZERO = new InputState(0f, 0f, false, false, false, false, false);
    }

    public static InputState compute(
            double playerX,
            double playerZ,
            float playerYawDegrees,
            double waypointX,
            double waypointZ,
            double stopDistance,
            boolean allowJump,
            boolean paused
    ) {
        if (paused) {
            return InputState.ZERO;
        }
        if (!Double.isFinite(playerX)
                || !Double.isFinite(playerZ)
                || !Float.isFinite(playerYawDegrees)
                || !Double.isFinite(waypointX)
                || !Double.isFinite(waypointZ)
                || !Double.isFinite(stopDistance)) {
            return InputState.ZERO;
        }

        double dx = waypointX - playerX;
        double dz = waypointZ - playerZ;
        double distSq = dx * dx + dz * dz;
        double effectiveStop = Math.max(0.0, stopDistance);
        if (!Double.isFinite(distSq) || distSq <= effectiveStop * effectiveStop) {
            return InputState.ZERO;
        }

        double dist = Math.sqrt(distSq);
        if (dist == 0.0 || !Double.isFinite(dist)) {
            return InputState.ZERO;
        }

        double unitDx = dx / dist;
        double unitDz = dz / dist;

        double yawRad = Math.toRadians(playerYawDegrees);
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);

        // forwardVec = (-sin(yaw), cos(yaw)), leftVec = (cos(yaw), sin(yaw))
        double rawForward = unitDx * (-sin) + unitDz * cos;
        double rawSideways = unitDx * cos + unitDz * sin;

        boolean pressingForward = rawForward > PRESS_THRESHOLD;
        boolean pressingBack = rawForward < -PRESS_THRESHOLD;
        boolean pressingLeft = rawSideways > PRESS_THRESHOLD;
        boolean pressingRight = rawSideways < -PRESS_THRESHOLD;

        float forward = clamp((float) rawForward, -1f, 1f);
        float sideways = clamp((float) rawSideways, -1f, 1f);
        boolean jump = allowJump && (pressingForward || pressingBack || pressingLeft || pressingRight);

        return new InputState(forward, sideways, pressingForward, pressingBack, pressingLeft, pressingRight, jump);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
