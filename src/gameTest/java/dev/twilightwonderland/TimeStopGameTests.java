package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.entity.boss.Hydra;
import twilightforest.init.TFEntities;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-side verification for Rabbit Pocket Watch Time Stop T1+T2 boss compatibility guarantees. */
@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopGameTests {
    private static int arenaCounter = 0;

    private static ServerPlayer createEmbodiedPlayer(ServerLevel level, Vec3 pos) {
        ServerPlayer player = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "TimeStopTest_" + arenaCounter++));
        player.connection = new ServerGamePacketListenerImpl(
                level.getServer(), new Connection(PacketFlow.SERVERBOUND), player);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setPos(pos.x, pos.y, pos.z);
        CompanionVessel.record(player).setEmbodiedAsRabbit(true);
        registerInPlayerList(level.getServer().getPlayerList(), player, true);
        return player;
    }

    @SuppressWarnings("unchecked")
    private static void registerInPlayerList(PlayerList list, ServerPlayer player, boolean add) {
        try {
            for (Field f : PlayerList.class.getDeclaredFields()) {
                String typeName = f.getGenericType().getTypeName();
                if (!typeName.contains("ServerPlayer")) continue;
                f.setAccessible(true);
                Object val = f.get(list);
                if (val == null || val.getClass().getName().contains("Unmodifiable")) continue;
                if (val instanceof List<?> rawList) {
                    if (add) ((List<ServerPlayer>) rawList).add(player);
                    else rawList.remove(player);
                } else if (val instanceof Map<?, ?> rawMap && typeName.contains("UUID")) {
                    if (add) ((Map<UUID, ServerPlayer>) rawMap).put(player.getUUID(), player);
                    else rawMap.remove(player.getUUID());
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register test player in PlayerList", e);
        }
    }

    private static void cleanup(ServerLevel level, ServerPlayer player, Entity... entities) {
        if (player != null) {
            if (TimeStopSystem.hasActiveSphere(player.getUUID())) {
                TimeStopSystem.endForOwner(player);
            }
            registerInPlayerList(level.getServer().getPlayerList(), player, false);
        }
        for (Entity e : entities) {
            if (e != null) e.discard();
        }
    }

    @GameTest(template = "empty", batch = "timestop_hydra_burst", timeoutTicks = 120)
    public static void hydraPartDeferredBurstDealsRealDamageOnRelease(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 2, 4));
        for (int dx = -16; dx <= 16; dx++) for (int dz = -16; dz <= 16; dz++) {
            level.setBlock(origin.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 2);
        }

        Hydra hydra = TFEntities.HYDRA.get().create(level);
        helper.assertTrue(hydra != null, "Hydra must spawn");
        hydra.moveTo(origin.getX() + 0.5, origin.getY(), origin.getZ() + 6.5, 180.0F, 0.0F);
        level.addFreshEntity(hydra);

        ServerPlayer player = createEmbodiedPlayer(level, new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5));
        float[] initialHp = new float[1];
        int[] frozenTickStart = new int[1];

        helper.runAtTickTime(10, () -> {
            initialHp[0] = hydra.getHealth();
            helper.assertTrue(TimeStopSystem.toggle(player), "Pocket Watch Time Stop should activate");
            helper.assertTrue(TimeStopSystem.isEntityFrozen(hydra), "Hydra must be frozen inside sphere");
            frozenTickStart[0] = hydra.tickCount;
        });

        for (int i = 0; i < 4; i++) {
            helper.runAtTickTime(15 + i * 3, () -> {
                PartEntity<?>[] parts = hydra.getParts();
                helper.assertTrue(parts != null && parts.length > 0, "Hydra must expose PartEntity hitboxes");
                PartEntity<?> headPart = parts[0];
                // Simulates Player.attack(HydraPart)
                TimeStopSystem.setDirectHitTarget(headPart);
                try {
                    headPart.hurt(level.damageSources().playerAttack(player), 20.0F);
                } finally {
                    TimeStopSystem.clearDirectHitTarget();
                }
            });
        }

        helper.runAtTickTime(30, () -> {
            helper.assertTrue(hydra.tickCount == frozenTickStart[0], "Hydra tickCount must remain frozen");
            helper.assertTrue(hydra.getHealth() == initialHp[0], "Hydra HP must stay deferred while frozen");
            TimeStopSystem.toggle(player);
        });

        helper.runAtTickTime(60, () -> {
            try {
                float lost = initialHp[0] - hydra.getHealth();
                helper.assertTrue(lost > 10.0F, "Hydra must take real deferred PartEntity damage on release, lost=" + lost);
                helper.succeed();
            } finally {
                cleanup(level, player, hydra);
            }
        });
    }

    @GameTest(template = "empty", batch = "timestop_multipart_edge", timeoutTicks = 80)
    public static void multipartBossFreezesWhenTrailingPartEntersSphere(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 2, 4));
        for (int dx = -24; dx <= 24; dx++) for (int dz = -24; dz <= 24; dz++) {
            level.setBlock(origin.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 2);
        }

        Hydra hydra = TFEntities.HYDRA.get().create(level);
        helper.assertTrue(hydra != null, "Hydra must spawn");
        hydra.moveTo(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(hydra);

        ServerPlayer[] playerRef = new ServerPlayer[1];
        helper.runAtTickTime(5, () -> {
            PartEntity<?>[] parts = hydra.getParts();
            helper.assertTrue(parts != null && parts.length > 3, "Hydra must have body/leg/tail parts");
            // Hydra.partArray[3] is always this.tail (positioned 10.5 blocks behind root); ignore inactive heads at (0,0,0)
            PartEntity<?> tailPart = parts[3];
            double tailOffset = tailPart.position().distanceTo(hydra.position());
            helper.assertTrue(tailOffset > 5.0 && tailOffset < 20.0,
                    "Test precondition: Hydra tail must extend 5..20 blocks from root, got " + tailOffset);
            // Place player so Hydra root is ~20 blocks away (> 14 radius), while tail part is ~9.5 blocks away (< 14)
            Vec3 dir = tailPart.position().subtract(hydra.position()).normalize();
            Vec3 playerPos = hydra.position().add(dir.scale(20.0));
            ServerPlayer player = createEmbodiedPlayer(level, playerPos);
            playerRef[0] = player;

            try {
                helper.assertTrue(TimeStopSystem.toggle(player), "Time Stop should activate");
                double rootDist = hydra.position().distanceTo(player.position().add(0, 0.9, 0));
                double partDist = tailPart.position().distanceTo(player.position().add(0, 0.9, 0));
                helper.assertTrue(rootDist > 14.0, "Test precondition: Hydra root must be outside 14-block radius, was " + rootDist);
                helper.assertTrue(partDist < 14.0, "Test precondition: Hydra tail part must be inside 14-block radius, was " + partDist);
                helper.assertTrue(TimeStopSystem.isEntityFrozen(hydra),
                        "Hydra must freeze when any PartEntity intersects the sphere (rootDist=" + rootDist + ", partDist=" + partDist + ")");
            } catch (RuntimeException e) {
                cleanup(level, player, hydra);
                throw e;
            }
        });

        helper.runAtTickTime(12, () -> {
            cleanup(level, playerRef[0], hydra);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "timestop_guards_shatter", timeoutTicks = 90)
    public static void frozenEntityDeniesSelfBuffSnapsBackTeleportAndShattersSequentially(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(4, 2, 4));
        for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 12; dz++) {
            level.setBlock(origin.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 2);
        }

        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        helper.assertTrue(golem != null, "Iron Golem must spawn");
        golem.setNoAi(true);
        Vec3 startPos = new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 5.5);
        golem.moveTo(startPos.x, startPos.y, startPos.z, 0.0F, 0.0F);
        level.addFreshEntity(golem);

        ServerPlayer player = createEmbodiedPlayer(level, new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5));
        float initialHp = golem.getHealth();
        float[] hpRightAfterToggle = new float[1];

        helper.runAtTickTime(5, () -> {
            helper.assertTrue(TimeStopSystem.toggle(player), "Time Stop should activate");
            helper.assertTrue(TimeStopSystem.isEntityFrozen(golem), "Golem must be frozen");
        });

        // After 1 frozen tick has captured the anchor, simulate pre-hurt self-buff & teleport & 4 Revolver hits
        helper.runAtTickTime(8, () -> {
            golem.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 1));
            helper.assertFalse(golem.hasEffect(MobEffects.DAMAGE_RESISTANCE), "Frozen entity must not self-apply buffs");

            // Simulate direct MCreator teleportTo / setPos drift
            golem.setPos(startPos.x + 8.0, startPos.y, startPos.z);

            for (int i = 0; i < 4; i++) {
                boolean banked = TimeStopSystem.tryBankFrozenHit(golem, level.damageSources().playerAttack(player), 10.0F);
                helper.assertTrue(banked, "tryBankFrozenHit must accept hit " + i);
            }
            helper.assertTrue(golem.getHealth() == initialHp, "Frozen entity must not lose HP before release");
        });

        helper.runAtTickTime(11, () -> {
            double drift = golem.position().distanceTo(startPos);
            helper.assertTrue(drift < 0.05, "Frozen anchor must snap drifted entity back to frozen position, drift=" + drift);
            TimeStopSystem.toggle(player);
            hpRightAfterToggle[0] = golem.getHealth();
            helper.assertTrue(hpRightAfterToggle[0] < initialHp, "First Time Shatter strike must land immediately on release");
        });

        helper.runAtTickTime(35, () -> {
            try {
                float totalLost = initialHp - golem.getHealth();
                helper.assertTrue(Math.abs(totalLost - 40.0F) < 0.5F,
                        "All 4 sequential Time Shatter strikes (40 dmg) must complete cleanly, got " + totalLost);
                helper.assertTrue(golem.getHealth() < hpRightAfterToggle[0],
                        "Subsequent sequential shatter hits must deal additional damage after tick 0");
                helper.succeed();
            } finally {
                cleanup(level, player, golem);
            }
        });
    }
}
