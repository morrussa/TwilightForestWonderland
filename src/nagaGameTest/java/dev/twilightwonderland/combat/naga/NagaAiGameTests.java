package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

import java.util.List;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaAiGameTests {
    private record Arena(Naga naga, Cow target, BlockPos origin) implements AutoCloseable {
        NagaCombat combat() { return ((NagaAccess) naga).twilightWonderland$combat(); }
        @Override public void close() { target.discard(); naga.discard(); }
    }

    private static Arena arena(GameTestHelper helper, int offset, double distance, double height) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(offset, 3, 300)).atY(64);
        for (int x = -28; x <= 50; x++) for (int z = -28; z <= 28; z++) {
            level.setBlock(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
            for (int y = 0; y <= 12; y++)
                level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        Naga naga = TFEntities.NAGA.get().create(level);
        naga.moveTo(origin.getX() + .5, origin.getY(), origin.getZ() + .5, -90, 0);
        naga.setRestrictionPoint(GlobalPos.of(level.dimension(), origin));
        naga.setNoAi(true);
        naga.setOnGround(true);
        level.addFreshEntity(naga);
        Cow target = EntityType.COW.create(level);
        target.setPos(naga.getX() + distance, naga.getY() + height, naga.getZ());
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setInvulnerable(true);
        level.addFreshEntity(target);
        naga.setTarget(target);
        naga.tick();
        return new Arena(naga, target, origin);
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void distantGroundTargetIsPursuedInsteadOfWastingAttacks(GameTestHelper helper) {
        try (var a = arena(helper, 1200, 44, 0)) {
            for (int tick = 0; tick < 30; tick++) a.combat().tickDecision();
            helper.assertTrue(a.combat().action() == NagaAction.IDLE,
                    "An out-of-range target requires pursuit, not " + a.combat().action());
            helper.assertTrue(!a.naga.getNavigation().isDone(), "Pursuit must retain a usable path");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void wallOcclusionRequiresNavigationBeforeAttacking(GameTestHelper helper) {
        try (var a = arena(helper, 1320, 15, 0)) {
            for (int z = -8; z <= 8; z++) for (int y = 0; y <= 12; y++)
                helper.getLevel().setBlock(a.origin.offset(7, y, z), Blocks.STONE.defaultBlockState(), 2);
            for (int tick = 0; tick < 30; tick++) a.combat().tickDecision();
            helper.assertTrue(a.combat().action() == NagaAction.IDLE,
                    "A wall must trigger pursuit rather than a blocked " + a.combat().action());
            helper.assertTrue(!a.naga.getNavigation().isDone(), "An occluded target must get a path around the wall");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void elevatedTargetOutsideLaunchRangeIsApproachedOnGround(GameTestHelper helper) {
        try (var a = arena(helper, 1440, 38, 24)) {
            for (int tick = 0; tick < 30; tick++) a.combat().tickDecision();
            helper.assertTrue(a.combat().action() == NagaAction.IDLE,
                    "An elevated target outside launch range must not trigger a ground attack");
            var path = a.naga.getNavigation().getPath();
            helper.assertTrue(path != null && !path.isDone()
                            && Math.abs(path.getTarget().getY() - a.naga.getY()) < 2,
                    "Approach an elevated target using its supported ground projection");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void vanillaNavigationRetainsNearbyCornerWaypoints(GameTestHelper helper) {
        try (var a = arena(helper, 1560, 40, 0)) {
            BlockPos p = a.origin;
            Path path = new Path(List.of(new Node(p.getX(), p.getY(), p.getZ() + 5),
                    new Node(p.getX() + 6, p.getY(), p.getZ() + 5),
                    new Node(p.getX() + 12, p.getY(), p.getZ() + 5),
                    new Node(p.getX() + 25, p.getY(), p.getZ() + 5)),
                    a.target.blockPosition(), true);
            a.naga.getNavigation().createPath(a.target, 1);
            a.naga.getNavigation().moveTo(path, .65);
            a.naga.setNoAi(false);
            a.naga.tickCount = 0;
            a.naga.tick();
            helper.assertTrue(path.getNextNodeIndex() == 0,
                    "A doubled Naga must not discard all waypoints within 16 blocks; skipped "
                            + path.getNextNodeIndex());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void groundWindupClearsOldMovementAndJumpCommands(GameTestHelper helper) {
        try (var a = arena(helper, 1680, 6, 0)) {
            a.naga.getMoveControl().setWantedPosition(a.naga.getX() + .5, a.naga.getY() + 5,
                    a.naga.getZ() + .5, 1);
            a.naga.getMoveControl().tick();
            a.naga.setDeltaMovement(.8, .5, .6);
            a.naga.setJumping(true);
            a.combat().start(NagaAction.BITE);
            a.naga.getMoveControl().tick();
            helper.assertTrue(a.naga.getSpeed() == 0 && a.naga.zza == 0 && a.naga.xxa == 0,
                    "The old MoveControl command must not reactivate during a ground windup");
            helper.assertTrue(a.naga.getDeltaMovement().horizontalDistanceSqr() < 1e-8,
                    "Ground windup must clear residual horizontal locomotion");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void lostTargetCancelsAttackAndMovement(GameTestHelper helper) {
        try (var a = arena(helper, 1800, 6, 0)) {
            a.combat().start(NagaAction.CHARGE);
            a.target.discard();
            a.naga.setDeltaMovement(.8, 0, .6);
            a.combat().tickDecision();
            helper.assertTrue(a.combat().action() == NagaAction.IDLE && a.naga.getTarget() == null,
                    "Losing the target must cancel the attack");
            helper.assertTrue(a.naga.getNavigation().isDone()
                            && a.naga.getDeltaMovement().horizontalDistanceSqr() < 1e-8,
                    "Cancellation must also clear locomotion");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void livePursuitClosesDistanceAndStartsAnAttack(GameTestHelper helper) {
        try (var a = arena(helper, 1920, 44, 0)) {
            a.naga.setNoAi(false);
            // Bootstrap goal scheduling before simulating ticks within one server tick.
            a.naga.tickCount = 0;
            double closest = 44;
            boolean attacked = false;
            StringBuilder trace = new StringBuilder();
            for (int tick = 0; tick < 240; tick++) {
                a.naga.tick();
                closest = Math.min(closest, a.naga.distanceTo(a.target));
                attacked |= a.combat().busy();
                if (tick % 40 == 0) {
                    trace.append(" tick=").append(tick).append(" root=").append(a.naga.position())
                            .append(" speed=").append(a.naga.getSpeed()).append(" grounded=").append(a.naga.onGround())
                            .append(" path=").append(a.naga.getNavigation().getPath())
                            .append(" target=").append(a.naga.getTarget() != null)
                            .append(" action=").append(a.combat().action());
                    for (int part = 0; part < a.combat().poses().size(); part++)
                        if (!NagaTerrain.clear(a.naga, a.combat().poses().get(part), part))
                            trace.append(" blockedPart=").append(part).append("@").append(a.combat().poses().get(part).center());
                }
            }
            helper.assertTrue(closest < 24,
                    "Full entity ticks must close the gap, not merely create a path; closest=" + closest + trace);
            helper.assertTrue(attacked, "Pursuit must eventually hand control back to an in-range attack");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void chargeRequiresRoomBeyondTheTargetAndResumesWhenCleared(GameTestHelper helper) {
        try (var a = arena(helper, 2040, 16, 0)) {
            CompoundTag saved = new CompoundTag(), tail = new CompoundTag();
            tail.putInt("Count", 5);
            saved.put("TwilightWonderlandTail", tail);
            a.combat().loadTail(saved);
            a.naga.tick();
            a.combat().start(NagaAction.SCATTER);
            a.combat().cancel();
            for (int z = -3; z <= 3; z++) for (int y = 0; y < 6; y++)
                helper.getLevel().setBlock(a.origin.offset(21, y, z), Blocks.STONE.defaultBlockState(), 2);
            for (int tick = 0; tick < 25; tick++) a.combat().tickDecision();
            helper.assertTrue(a.combat().action() == NagaAction.IDLE,
                    "A visible target must not bait a committed charge into a wall behind it");
            for (int z = -3; z <= 3; z++) for (int y = 0; y < 6; y++)
                helper.getLevel().setBlock(a.origin.offset(21, y, z), Blocks.AIR.defaultBlockState(), 2);
            for (int tick = 0; tick < 10; tick++) a.combat().tickDecision();
            helper.assertTrue(a.combat().action() == NagaAction.CHARGE,
                    "A clear supported lane must allow charging again; action=" + a.combat().action());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void groundedBiteStillConnectsWithoutPuttingBodyThroughFloor(GameTestHelper helper) {
        try (var a = arena(helper, 2160, 6, 0)) {
            a.target.setInvulnerable(false);
            float health = a.target.getHealth();
            StringBuilder trace = new StringBuilder();
            a.combat().start(NagaAction.BITE);
            for (int tick = 0; tick < NagaAction.BITE.duration; tick++) {
                a.combat().tickDecision();
                a.combat().updateBody();
                a.target.tick();
                if (a.combat().action().active(a.combat().age()))
                    trace.append(" age=").append(a.combat().age())
                            .append(" head=").append(a.combat().poses().get(0).center())
                            .append(" minY=").append(NagaDimensions.box(a.combat().poses().get(0), 0, true).boundsMin().y)
                            .append(" victim=").append(a.target.position());
                for (int part = 0; part < a.combat().poses().size(); part++)
                    helper.assertTrue(NagaTerrain.clear(a.naga, a.combat().poses().get(part), part),
                            "A grounded attack must keep every constrained section out of the floor; tick="
                                    + tick + " part=" + part);
            }
            helper.assertTrue(a.target.getHealth() < health,
                    "Ground clearance must not lift the bite out of reach of an ordinary ground target;" + trace);
        }
        helper.succeed();
    }

}
