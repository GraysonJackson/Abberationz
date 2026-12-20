package net.xansidev.ability.shriek;

import net.xansidev.ability.shriek.ShriekBeamSelector.Aabb;
import net.xansidev.ability.shriek.ShriekBeamSelector.BeamHit;
import net.xansidev.ability.shriek.ShriekBeamSelector.BeamTarget;
import net.xansidev.ability.shriek.ShriekBeamSelector.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShriekBeamSelectorTest {

    private static final double EPS = 1e-6;
    private static final Vec3 ORIGIN = new Vec3(0.0, 1.5, 0.0);
    private static final Vec3 FORWARD_Z = new Vec3(0.0, 0.0, 1.0);

    @Test
    void exactSingleHitReturnsTargetDistanceAndHitPoint() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        BeamTarget target = new BeamTarget(id, new Aabb(-0.5, 0.0, 4.0, 0.5, 2.0, 5.0), true);

        Optional<BeamHit> hit = ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(target));

        assertTrue(hit.isPresent());
        assertEquals(id, hit.get().targetUuid());
        assertEquals(4.0, hit.get().distance(), EPS);
        assertEquals(0.0, hit.get().hitPoint().x(), EPS);
        assertEquals(1.5, hit.get().hitPoint().y(), EPS);
        assertEquals(4.0, hit.get().hitPoint().z(), EPS);
    }

    @Test
    void selectsSingleClosestOfTwoAlignedTargets() {
        UUID farId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID nearId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        BeamTarget far = new BeamTarget(farId, new Aabb(-0.5, 0.0, 7.0, 0.5, 2.0, 8.0), true);
        BeamTarget near = new BeamTarget(nearId, new Aabb(-0.5, 0.0, 3.0, 0.5, 2.0, 4.0), true);

        Optional<BeamHit> hit = ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(far, near));

        assertTrue(hit.isPresent());
        assertEquals(nearId, hit.get().targetUuid());
        assertEquals(3.0, hit.get().distance(), EPS);
    }

    @Test
    void exactTenBlockBoundaryHitsWhileSlightlyBeyondMisses() {
        UUID boundaryId = UUID.fromString("00000000-0000-0000-0000-000000000010");
        BeamTarget atTen = new BeamTarget(boundaryId, new Aabb(-0.5, 0.0, 10.0, 0.5, 2.0, 11.0), true);
        BeamTarget atTenPointZeroFive = new BeamTarget(boundaryId, new Aabb(-0.5, 0.0, 10.05, 0.5, 2.0, 11.05), true);
        BeamTarget atEleven = new BeamTarget(boundaryId, new Aabb(-0.5, 0.0, 11.0, 0.5, 2.0, 12.0), true);

        Optional<BeamHit> hitTen = ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(atTen));
        assertTrue(hitTen.isPresent());
        assertEquals(10.0, hitTen.get().distance(), EPS);

        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(atTenPointZeroFive)).isEmpty());
        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(atEleven)).isEmpty());
    }

    @Test
    void offRayTargetMisses() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000003");
        BeamTarget offRay = new BeamTarget(id, new Aabb(2.0, 0.0, 4.0, 3.0, 2.0, 5.0), true);

        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(offRay)).isEmpty());
    }

    @Test
    void targetBehindCasterMisses() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000004");
        BeamTarget behind = new BeamTarget(id, new Aabb(-0.5, 0.0, -5.0, 0.5, 2.0, -1.0), true);

        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(behind)).isEmpty());
    }

    @Test
    void hitWidthExpandsTargetBoundsAndAllowsNearMissToConnect() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000005");
        BeamTarget slightlyOff = new BeamTarget(id, new Aabb(0.4, 0.0, 5.0, 1.4, 2.0, 6.0), true);

        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(slightlyOff)).isEmpty());

        Optional<BeamHit> hit = ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.5, List.of(slightlyOff));
        assertTrue(hit.isPresent());
        assertEquals(id, hit.get().targetUuid());
        assertEquals(4.5, hit.get().distance(), EPS);
    }

    @Test
    void ineligibleTargetsAreSkipped() {
        UUID ineligibleId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID eligibleId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        BeamTarget ineligible = new BeamTarget(ineligibleId, new Aabb(-0.5, 0.0, 2.0, 0.5, 2.0, 3.0), false);
        BeamTarget eligible = new BeamTarget(eligibleId, new Aabb(-0.5, 0.0, 6.0, 0.5, 2.0, 7.0), true);

        Optional<BeamHit> hit = ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(ineligible, eligible));

        assertTrue(hit.isPresent());
        assertEquals(eligibleId, hit.get().targetUuid());
        assertEquals(6.0, hit.get().distance(), EPS);
    }

    @Test
    void zeroAndNonFiniteDirectionsReturnEmptySafely() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000006");
        BeamTarget target = new BeamTarget(id, new Aabb(-1.0, 0.0, 2.0, 1.0, 3.0, 4.0), true);

        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, new Vec3(0.0, 0.0, 0.0), 10.0, 0.0, List.of(target)).isEmpty());
        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, new Vec3(Double.NaN, 0.0, 1.0), 10.0, 0.0, List.of(target)).isEmpty());
        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, new Vec3(0.0, Double.POSITIVE_INFINITY, 1.0), 10.0, 0.0, List.of(target)).isEmpty());
        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 0.0, 0.0, List.of(target)).isEmpty());
        assertTrue(ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, -0.1, List.of(target)).isEmpty());
    }

    @Test
    void equalDistanceTieBreaksDeterministicallyByUuid() {
        UUID lowerId = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        UUID higherId = UUID.fromString("00000000-0000-0000-0000-00000000000b");
        Aabb sameBounds = new Aabb(-0.5, 0.0, 5.0, 0.5, 2.0, 6.0);
        BeamTarget higher = new BeamTarget(higherId, sameBounds, true);
        BeamTarget lower = new BeamTarget(lowerId, sameBounds, true);

        Optional<BeamHit> hitOrder1 = ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(higher, lower));
        Optional<BeamHit> hitOrder2 = ShriekBeamSelector.selectClosestHit(ORIGIN, FORWARD_Z, 10.0, 0.0, List.of(lower, higher));

        assertTrue(hitOrder1.isPresent());
        assertTrue(hitOrder2.isPresent());
        assertEquals(lowerId, hitOrder1.get().targetUuid());
        assertEquals(lowerId, hitOrder2.get().targetUuid());
    }

    @Test
    void nonUnitLookDirectionIsNormalizedBeforeRangeCheck() {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000007");
        BeamTarget target = new BeamTarget(id, new Aabb(-0.5, 0.0, 9.0, 0.5, 2.0, 10.0), true);

        Optional<BeamHit> hit = ShriekBeamSelector.selectClosestHit(ORIGIN, new Vec3(0.0, 0.0, 5.0), 10.0, 0.0, List.of(target));

        assertTrue(hit.isPresent());
        assertEquals(9.0, hit.get().distance(), EPS);
    }
}
