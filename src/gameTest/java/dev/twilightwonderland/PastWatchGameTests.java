package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.lake.PastWatchRewind;
import dev.twilightwonderland.lake.PastWatchTarget;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PastWatchGameTests {
    private static ServerPlayer holder(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "WatchTest"));
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), player) {
            @Override public void send(Packet<?> packet) {}
            @Override public void disconnect(Component reason) {}
        };
        BlockPos start = helper.absolutePos(new BlockPos(2, 3, 1));
        player.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(WonderlandLakeContent.PAST_WATCH.get()));
        level.players().add(player);
        return player;
    }

    private static void cleanup(ServerPlayer player, Entity... entities) {
        TimeStopSystem.endForOwner(player);
        player.serverLevel().players().remove(player);
        CompanionVessel.forgetRecord(player);
        for (Entity entity : entities) entity.discard();
    }

    private static Pig pig(ServerLevel level, Vec3 pos) {
        Pig pig = EntityType.PIG.create(level);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setPos(pos);
        level.addFreshEntity(pig);
        return pig;
    }

    @GameTest(template = "empty", batch = "past_watch_mob", timeoutTicks = 65)
    public static void onlyAimedMobRetracesThePathAndResumes(GameTestHelper helper) {
        ServerPlayer player = holder(helper);
        ServerLevel level = helper.getLevel();
        Vec3 end = player.getEyePosition().add(0, -0.45, 5);
        Vec3 start = end.add(3, 0, 0);
        Pig target = pig(level, start);
        Pig other = pig(level, end.add(2, 0, -2));
        for (int i = 1; i <= 12; i++) {
            int step = i;
            helper.runAtTickTime(3 + i, () -> target.setPos(start.add(-0.25 * step, 0, 0)));
        }
        int[] ticks = new int[2];
        helper.runAtTickTime(18, () -> {
            target.setHealth(5);
            player.getCooldowns().addCooldown(WonderlandLakeContent.PAST_WATCH.get(), 2400);
            helper.assertTrue(PastWatchTarget.pick(player) == target, "Expected unobstructed pick");
            PastWatchRewind.toggle(player);
            helper.assertTrue(PastWatchRewind.playing(target), "Normal right-click cooldown must not block rewind");
            ticks[0] = target.tickCount;
            ticks[1] = other.tickCount;
        });
        helper.runAtTickTime(24, () -> {
            helper.assertTrue(target.getX() > end.x && target.getX() < start.x, "Must retrace, not teleport");
            helper.assertTrue(target.tickCount == ticks[0] && other.tickCount > ticks[1], "Only the target suspends ticking");
        });
        helper.runAtTickTime(36, () -> {
            try {
                helper.assertTrue(!PastWatchRewind.playing(target) && target.tickCount > ticks[0], "Target must resume");
                helper.assertTrue(target.position().distanceTo(start) < 0.02, "Must reach original position");
                helper.assertTrue(target.getHealth() == 5 && target.isNoAi(), "Health and AI flags must not roll back");
                helper.succeed();
            } finally {
                cleanup(player, target, other);
            }
        });
    }

    @GameTest(template = "empty", batch = "past_watch_embodiment", timeoutTicks = 40)
    public static void rabbitRefusesBothUsesAndInterruptsActiveRewind(GameTestHelper helper) {
        ServerPlayer player = holder(helper);
        var record = CompanionVessel.record(player);
        var watch = WonderlandLakeContent.PAST_WATCH.get();
        Vec3 end = player.getEyePosition().add(0, -0.45, 5);
        Pig target = pig(helper.getLevel(), end.add(3, 0, 0));
        for (int i = 1; i <= 12; i++) {
            int step = i;
            helper.runAtTickTime(2 + i, () -> target.setPos(end.add(3 - 0.25 * step, 0, 0)));
        }
        helper.runAtTickTime(16, () -> {
            helper.assertTrue(PastWatchTarget.pick(player) == target, "Target must be visible");
            record.setEmbodiedAsRabbit(true);
            PastWatchRewind.toggle(player);
            helper.assertFalse(PastWatchRewind.playing(target), "An embodied player cannot rewind");
            var result = watch.use(helper.getLevel(), player, InteractionHand.OFF_HAND);
            helper.assertFalse(result.getResult().consumesAction() || record.pastWatchSilencing()
                    || player.getCooldowns().isOnCooldown(watch), "The rabbit cannot activate the relic either");
            record.setEmbodiedAsRabbit(false);
            PastWatchRewind.toggle(player);
            helper.assertTrue(PastWatchRewind.playing(target), "Refusal must not consume the rewind cooldown");
        });
        helper.runAtTickTime(19, () -> record.setEmbodiedAsRabbit(true));
        helper.runAtTickTime(21, () -> {
            try {
                helper.assertFalse(PastWatchRewind.playing(target), "Entering the rabbit body must stop playback");
                helper.assertTrue(target.getX() > end.x && target.getX() < end.x + 3, "Stop at the last valid frame");
                helper.succeed();
            } finally {
                cleanup(player, target);
            }
        });
    }

    @GameTest(template = "empty", batch = "past_watch_shatter", timeoutTicks = 70)
    public static void rewindPausesShatterButNotOrdinaryHitCooldown(GameTestHelper helper) {
        ServerPlayer rewinder = holder(helper);
        ServerPlayer caster = holder(helper);
        CompanionVessel.record(caster).setEmbodiedAsRabbit(true);
        ServerLevel level = helper.getLevel();
        Vec3 end = rewinder.getEyePosition().add(0, -0.45, 4);
        Pig target = pig(level, end.add(2, 0, 0));
        float health = target.getHealth();
        helper.runAtTickTime(2, () -> {
            try {
                helper.assertTrue(TimeStopSystem.toggle(caster), "The second player must be able to stop time");
                for (int hit = 0; hit < 6; hit++) target.hurt(level.damageSources().magic(), 1.5F);
            } finally {
                TimeStopSystem.endForOwner(caster);
            }
        });
        for (int i = 1; i <= 16; i++) {
            int step = i;
            helper.runAtTickTime(2 + i, () -> target.setPos(end.add(2 - step * 0.125, 0, 0)));
        }
        float[] hp = new float[1];
        int[] cooldown = new int[1];
        helper.runAtTickTime(19, () -> {
            PastWatchRewind.toggle(rewinder);
            hp[0] = target.getHealth();
            cooldown[0] = target.invulnerableTime;
            helper.assertTrue(PastWatchRewind.playing(target) && hp[0] < health && hp[0] > health - 9,
                    "Start rewind between consecutive shatter hits");
        });
        helper.runAtTickTime(31, () -> {
            helper.assertTrue(PastWatchRewind.playing(target) && target.getHealth() == hp[0],
                    "Pending shatter hits should wait until the target resumes");
            helper.assertTrue(target.invulnerableTime == cooldown[0] - 12,
                    "Normal damage cooldown must keep ticking while movement retraces");
        });
        helper.runAtTickTime(52, () -> {
            try {
                helper.assertTrue(!PastWatchRewind.playing(target) && target.getHealth() == health - 9,
                        "All six hits must land exactly once");
                helper.succeed();
            } finally {
                cleanup(caster);
                cleanup(rewinder, target);
            }
        });
    }

    @GameTest(template = "empty", batch = "past_watch_wall", timeoutTicks = 55)
    public static void obstructionsStopTheOriginalDropWithoutDuplication(GameTestHelper helper) {
        ServerPlayer player = holder(helper);
        ServerLevel level = helper.getLevel();
        Vec3 end = player.getEyePosition().add(0, 0, 5);
        Vec3 start = end.add(4, 0, 0);
        ItemEntity drop = new ItemEntity(level, start.x, start.y, start.z, new ItemStack(Items.FLINT, 3), 0, 0, 0);
        drop.setNoGravity(true);
        level.addFreshEntity(drop);
        BlockPos wall = BlockPos.containing(end.add(2, 0, 0));
        BlockPos screen = BlockPos.containing(end.add(0, 0, -2));
        for (int i = 1; i <= 16; i++) {
            int step = i;
            helper.runAtTickTime(3 + i, () -> drop.setPos(start.add(-0.25 * step, 0, 0)));
        }
        helper.runAtTickTime(22, () -> {
            level.setBlock(screen, Blocks.STONE.defaultBlockState(), 2);
            PastWatchRewind.toggle(player);
            helper.assertFalse(PastWatchRewind.playing(drop), "Must not select through stone");
            level.removeBlock(screen, false);
            PastWatchRewind.toggle(player);
            helper.assertTrue(PastWatchRewind.playing(drop), "A failed pick must not spend the cooldown");
        });
        helper.runAtTickTime(24, () -> level.setBlock(wall, Blocks.STONE.defaultBlockState(), 2));
        helper.runAtTickTime(35, () -> {
            try {
                helper.assertFalse(PastWatchRewind.playing(drop), "New wall must break the path");
                helper.assertTrue(drop.getX() > end.x && drop.getBoundingBox().maxX <= wall.getX(), "Do not phase through blocks");
                helper.assertTrue(drop.isAlive() && drop.getItem().getCount() == 3, "Keep the original stack");
                helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, drop.getBoundingBox().inflate(5),
                        item -> item.getItem().is(Items.FLINT)).size() == 1, "Never duplicate drops");
                helper.succeed();
            } finally {
                level.removeBlock(wall, false);
                cleanup(player, drop);
            }
        });
    }

    @GameTest(template = "empty", batch = "past_watch_sand", timeoutTicks = 55)
    public static void cancelReturnsSandToGravityAndDoesNotRefundTheCast(GameTestHelper helper) {
        ServerPlayer player = holder(helper);
        ServerLevel level = helper.getLevel();
        BlockPos top = BlockPos.containing(player.getEyePosition().add(0, 4, 5));
        var sand = FallingBlockEntity.fall(level, top, Blocks.SAND.defaultBlockState());
        double[] y = new double[2];
        helper.runAtTickTime(11, () -> {
            Vec3 delta = sand.getBoundingBox().getCenter().subtract(player.getEyePosition());
            player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
            y[0] = sand.getY();
            PastWatchRewind.toggle(player);
            helper.assertTrue(PastWatchRewind.playing(sand), "Pick falling sand");
        });
        helper.runAtTickTime(15, () -> {
            y[1] = sand.getY();
            helper.assertTrue(y[1] > y[0] && y[1] < top.getY(), "Sand should be ascending");
            PastWatchRewind.toggle(player);
            helper.assertFalse(PastWatchRewind.playing(sand), "Toggle must cancel without re-aiming");
        });
        helper.runAtTickTime(20, () -> {
            try {
                helper.assertTrue(sand.isAlive() && sand.getY() < y[1], "Gravity resumes immediately after cancel");
                Vec3 delta = sand.getBoundingBox().getCenter().subtract(player.getEyePosition());
                player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
                helper.assertTrue(PastWatchTarget.pick(player) == sand, "Sand is in range and moving again");
                PastWatchRewind.toggle(player);
                helper.assertFalse(PastWatchRewind.playing(sand), "Cancel must not refund the cooldown");
                helper.succeed();
            } finally {
                cleanup(player, sand);
            }
        });
    }

    @GameTest(template = "empty", batch = "past_watch_arrow", timeoutTicks = 50)
    public static void embeddedArrowFliesBackOutAfterRewinding(GameTestHelper helper) {
        ServerPlayer player = holder(helper);
        ServerLevel level = helper.getLevel();
        Vec3 start = player.getEyePosition().add(0, 0, 2);
        BlockPos wall = BlockPos.containing(start.add(0, 0, 5));
        level.setBlock(wall, Blocks.STONE.defaultBlockState(), 2);
        Arrow arrow = new Arrow(level, start.x, start.y, start.z);
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(0, 0, 0.5);
        level.addFreshEntity(arrow);
        helper.runAtTickTime(15, () -> {
            helper.assertTrue(Math.abs(arrow.getZ() - wall.getZ()) < 0.1, "Arrow must have struck stone");
            PastWatchRewind.toggle(player);
            helper.assertTrue(PastWatchRewind.playing(arrow), "An embedded arrow can retrace its flight");
        });
        helper.runAtTickTime(28, () -> {
            try {
                helper.assertFalse(PastWatchRewind.playing(arrow), "Arrow must be released");
                helper.assertTrue(arrow.isAlive() && arrow.getZ() < start.z && arrow.getDeltaMovement().z < -0.3,
                        "Release should send the same arrow back, not leave it embedded: " + arrow.position());
                helper.succeed();
            } finally {
                level.removeBlock(wall, false);
                cleanup(player, arrow);
            }
        });
    }

    @GameTest(template = "empty", batch = "past_watch_owners", timeoutTicks = 40)
    public static void otherWatchCannotStealTargetAndUnequippingReleasesIt(GameTestHelper helper) {
        ServerPlayer first = holder(helper);
        ServerPlayer second = holder(helper);
        Vec3 end = first.getEyePosition().add(0, -0.45, 4);
        Pig target = pig(helper.getLevel(), end.add(3, 0, 0));
        for (int i = 1; i <= 12; i++) {
            int step = i;
            helper.runAtTickTime(i + 1, () -> target.setPos(end.add(3 - step * 0.25, 0, 0)));
        }
        helper.runAtTickTime(16, () -> {
            PastWatchRewind.toggle(first);
            PastWatchRewind.toggle(second);
            helper.assertTrue(PastWatchRewind.playing(target), "Second watch must not cancel the first");
        });
        helper.runAtTickTime(18, () -> first.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY));
        helper.runAtTickTime(21, () -> {
            try {
                helper.assertFalse(PastWatchRewind.playing(target), "Only the original holder controls the cast");
                helper.assertTrue(target.getX() > end.x && target.getX() < end.x + 3, "Release at the intermediate point");
                helper.succeed();
            } finally {
                cleanup(first, target);
                cleanup(second);
            }
        });
    }

    @GameTest(template = "empty", batch = "past_watch_full", timeoutTicks = 65)
    public static void newArrowCanRewindThroughAFullSceneOfIdleDrops(GameTestHelper helper) {
        crowdedArrow(helper, false);
    }

    @GameTest(template = "empty", batch = "past_watch_burst", timeoutTicks = 65)
    public static void simultaneousDropBurstDoesNotStarveAProjectile(GameTestHelper helper) {
        crowdedArrow(helper, true);
    }

    private static void crowdedArrow(GameTestHelper helper, boolean burst) {
        ServerPlayer player = holder(helper);
        ServerLevel level = helper.getLevel();
        Vec3 eye = player.getEyePosition();
        ItemEntity[] drops = new ItemEntity[256];
        for (int i = 0; i < drops.length; i++) {
            var drop = new ItemEntity(level, eye.x + 2 + i % 16 * 0.2, eye.y, eye.z + 1 + i / 16 * 0.2,
                    new ItemStack(Items.FLINT, 64), 0, 0, burst ? 0.1 : 0);
            drop.setNoGravity(true);
            drop.setNeverPickUp();
            if (!burst) level.addFreshEntity(drop);
            drops[i] = drop;
        }
        Arrow arrow = new Arrow(level, eye.x, eye.y, eye.z + 2);
        helper.runAtTickTime(8, () -> {
            if (burst) for (var drop : drops) level.addFreshEntity(drop);
            arrow.setNoGravity(true);
            arrow.setDeltaMovement(0, 0, 0.15);
            level.addFreshEntity(arrow);
        });
        double[] position = new double[1];
        helper.runAtTickTime(20, () -> {
            helper.assertTrue(PastWatchTarget.pick(player) == arrow, "Arrow must be in the reticle");
            position[0] = arrow.getZ();
            PastWatchRewind.toggle(player);
            helper.assertTrue(PastWatchRewind.playing(arrow), "Drops must leave room for an incoming arrow");
        });
        helper.runAtTickTime(25, () -> {
            try {
                helper.assertTrue(arrow.getZ() < position[0] && PastWatchRewind.playing(arrow),
                        "Recording the displaced drop must not overwrite the active flight");
                PastWatchRewind.toggle(player);
                helper.assertTrue(!PastWatchRewind.playing(arrow) && arrow.getDeltaMovement().z < -0.1,
                        "Cancelling must reverse the last applied flight velocity");
                helper.succeed();
            } finally {
                cleanup(player, arrow);
                for (var drop : drops) drop.discard();
            }
        });
    }
}
