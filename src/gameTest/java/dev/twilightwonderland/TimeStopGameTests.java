package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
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

    /** Real registry types when the corresponding adventure mods are on the GameTest classpath. */
    @GameTestGenerator
    public static List<TestFunction> adventureModControls() {
        return List.of("irons_spellbooks:dead_king", "goety:apostle", "goety:ender_keeper", "goety:vizier",
                        "alexscaves:forsaken", "alexscaves:atlatitan", "eeeabsmobs:nameless_guardian",
                        "eeeabsmobs:realm_warden", "traveloptics:the_nightwarden", "traveloptics:zaevorath",
                        "cataclysm:ender_guardian", "irons_spellbooks:magic_missile", "irons_spellbooks:firebolt",
                        "irons_spellbooks:icicle", "irons_spellbooks:lightning_lance", "alexscaves:seeking_arrow")
                .stream().map(ResourceLocation::parse)
                .filter(id -> ModList.get().isLoaded(id.getNamespace()))
                .map(id -> new TestFunction("watch_adventure", "watch_" + id.toString().replace(':', '_'),
                        TwilightWonderland.MOD_ID + ":empty", 40, 0, true, helper -> checkAdventureEntity(helper, id)))
                .toList();
    }

    private static void checkAdventureEntity(GameTestHelper helper, ResourceLocation id) {
        ServerLevel level = helper.getLevel();
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
        helper.assertTrue(type != null && id.equals(ForgeRegistries.ENTITY_TYPES.getKey(type)), "Missing " + id);
        Vec3 pos = helper.absolutePos(new BlockPos(4, 4, 4)).getCenter();
        ServerPlayer owner = createEmbodiedPlayer(level, pos.add(0, 0, -3));
        Entity frozen = type.create(level);
        Entity control = null;
        try {
            helper.assertTrue(frozen != null, "Failed to create " + id);
            frozen.setPos(pos);
            frozen.setNoGravity(true);
            if (frozen instanceof Mob mob) mob.setNoAi(true);
            helper.assertTrue(level.addFreshEntity(frozen) && TimeStopSystem.toggle(owner)
                    && TimeStopSystem.isEntityFrozen(frozen), "Expected frozen " + id);
            int ticks = frozen.tickCount;
            level.tickNonPassenger(frozen);
            helper.assertTrue(frozen.tickCount == ticks, "Frozen tick escaped for " + id);
            if (frozen instanceof Mob mob) {
                float initial = mob.getHealth();
                mob.hurt(level.damageSources().playerAttack(owner), 8);
                TimeStopSystem.endForOwner(owner);
                float loss = initial - mob.getHealth();
                frozen.discard();
                control = type.create(level);
                Mob normal = (Mob) control;
                normal.setPos(pos);
                normal.setNoGravity(true);
                normal.setNoAi(true);
                helper.assertTrue(level.addFreshEntity(normal), "Missing control for " + id);
                float before = normal.getHealth();
                normal.hurt(level.damageSources().playerAttack(owner), 8);
                float expected = before - normal.getHealth();
                helper.assertTrue(Math.abs(loss - expected) < 0.0001F,
                        id + " damage after thaw: " + loss + ", expected " + expected);
            }
            helper.succeed();
        } finally {
            cleanup(level, owner, frozen, control);
        }
    }

    private static ServerPlayer createEmbodiedPlayer(ServerLevel level, Vec3 pos) {
        ServerPlayer player = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "TimeStopTest_" + arenaCounter++));
        player.connection = new ServerGamePacketListenerImpl(
                level.getServer(), new Connection(PacketFlow.SERVERBOUND), player);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setPos(pos.x, pos.y, pos.z);
        // Compare the same raw hit, not two different rolls of watch offense: the first target
        // can consume the shared pierce cooldown and a frozen one rejects Opening Strike's slow.
        CompanionVessel.record(player).setProgressMask(0x3F);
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
            CompanionVessel.forgetRecord(player);
        }
        for (Entity e : entities) {
            if (e != null) e.discard();
        }
    }

    private static Pig pig(ServerLevel level, Vec3 pos) {
        Pig pig = EntityType.PIG.create(level);
        if (pig == null) throw new IllegalStateException("Could not create test pig");
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setPos(pos);
        if (!level.addFreshEntity(pig)) throw new IllegalStateException("Could not spawn test pig");
        return pig;
    }

    @GameTest(template = "empty", batch = "timestop_watch_offense")
    public static void embodiedOpeningStrikeAppliesJustOnceAtThaw(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = createEmbodiedPlayer(level, helper.absolutePos(new BlockPos(3, 3, 3)).getCenter());
        // Keep Opening Strike live, but isolate it from Rift Pursuit's bonus against slowed targets.
        CompanionVessel.record(player).setProgressMask(0x3F & ~SevenCursesWatch.Stage.NAGA.bit());
        Pig target = pig(level, player.position().add(0, 0, 2));
        try {
            helper.assertTrue(TimeStopSystem.toggle(player), "Sphere should start");
            float before = target.getHealth();
            target.hurt(level.damageSources().playerAttack(player), 4);
            helper.assertTrue(target.getHealth() == before, "No premature strike");
            TimeStopSystem.endForOwner(player);
            helper.assertTrue(Math.abs(before - target.getHealth() - 4.6F) < 0.001F,
                    "Exactly one 15% opening bonus on thaw");
            helper.succeed();
        } finally {
            cleanup(level, player, target);
        }
    }

    private static final class ScaledPig extends Pig {
        int calls;

        ScaledPig(Level level) {
            super(EntityType.PIG, level);
            setNoAi(true);
            setNoGravity(true);
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            calls++;
            return super.hurt(source, amount * 0.5F);
        }
    }

    private static final class NestedDamageProbe {
        final Pig first;
        final Pig second;
        DamageSource replayed;
        boolean triggered;

        NestedDamageProbe(Pig first, Pig second) {
            this.first = first;
            this.second = second;
        }

        @SubscribeEvent
        public void onHurt(LivingHurtEvent event) {
            if (!triggered && event.getEntity() == first) {
                triggered = true;
                replayed = event.getSource();
                second.hurt(second.damageSources().magic(), 4.0F);
                second.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40));
            }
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

    @GameTest(template = "empty", batch = "timestop_nested_release", timeoutTicks = 65)
    public static void replayingOneTargetStillProtectsAnotherFrozenTarget(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 origin = helper.absolutePos(new BlockPos(4, 3, 4)).getCenter();
        double radius = WonderlandConfig.TIME_STOP_RADIUS.get();
        ServerPlayer firstOwner = createEmbodiedPlayer(level, origin.add(-radius, 0, 0));
        ServerPlayer secondOwner = createEmbodiedPlayer(level, origin.add(radius, 0, 0));
        Pig first = pig(level, origin.add(-2, 0, 0));
        Pig second = pig(level, origin.add(2, 0, 0));
        NestedDamageProbe probe = new NestedDamageProbe(first, second);
        float firstHealth = first.getHealth();
        float secondHealth = second.getHealth();
        MinecraftForge.EVENT_BUS.register(probe);
        try {
            helper.assertTrue(TimeStopSystem.toggle(firstOwner), "First sphere should start");
            helper.assertTrue(TimeStopSystem.toggle(secondOwner), "Second sphere should start");
            helper.assertTrue(TimeStopSystem.isEntityFrozen(first) && TimeStopSystem.isEntityFrozen(second),
                    "Each sphere should freeze its own target");
            Arrow projectile = new Arrow(level, firstOwner);
            Vec3 impact = projectile.position();
            first.hurt(level.damageSources().arrow(projectile, firstOwner), 4.0F);
            projectile.setPos(impact.add(5, 0, 0));
            helper.assertTrue(!probe.triggered && firstHealth == first.getHealth(),
                    "The first target's hit should remain deferred until its sphere ends");
            TimeStopSystem.endForOwner(firstOwner);
            helper.assertTrue(probe.triggered, "Replayed first-target damage should trigger the nested test hit");
            helper.assertTrue(probe.replayed.getDirectEntity() == projectile && probe.replayed.isIndirect()
                    && probe.replayed.getEntity() == firstOwner && impact.equals(probe.replayed.getSourcePosition()),
                    "Keep the original projectile, shooter and source position");
            helper.assertTrue(first.getHealth() < firstHealth, "The first target should receive its released hit");
            helper.assertTrue(secondHealth == second.getHealth(), "Nested damage must remain deferred");
            helper.assertFalse(second.hasEffect(MobEffects.MOVEMENT_SPEED), "No cross-sphere effect bypass");
            helper.assertTrue(TimeStopSystem.isEntityFrozen(second),
                    "The second target must remain frozen while the first hit is replaying");
            TimeStopSystem.endForOwner(secondOwner);
            helper.assertTrue(secondHealth - 4 == second.getHealth(), "The nested hit should land exactly once");
            helper.succeed();
        } finally {
            MinecraftForge.EVENT_BUS.unregister(probe);
            cleanup(level, firstOwner, first);
            cleanup(level, secondOwner, second);
        }
    }

    @GameTest(template = "empty", batch = "timestop_identity", timeoutTicks = 30)
    public static void removedEntityUuidCannotTransferFrozenStateOrDamage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 origin = helper.absolutePos(new BlockPos(4, 3, 4)).getCenter();
        ServerPlayer owner = createEmbodiedPlayer(level, origin.add(-WonderlandConfig.TIME_STOP_RADIUS.get(), 0, 0));
        Pig original = pig(level, origin.add(-2, 0, 0));
        Pig replacement = EntityType.PIG.create(level);
        replacement.setUUID(original.getUUID());
        replacement.setNoAi(true);
        replacement.setNoGravity(true);
        Vec3 replacementPos = origin.add(2, 0, 0);
        replacement.setPos(replacementPos);
        float originalHealth = original.getHealth();
        float health = replacement.getHealth();
        try {
            helper.assertTrue(TimeStopSystem.toggle(owner), "Sphere should start");
            helper.assertTrue(TimeStopSystem.tryBankFrozenHit(original, level.damageSources().magic(), 5.0F),
                    "The original entity should receive a deferred hit");
            helper.assertTrue(originalHealth == original.getHealth(), "The original hit must be deferred");
            original.discard();
            helper.assertTrue(level.addFreshEntity(replacement), "The replacement should reuse the removed UUID");
            helper.assertTrue(level.getEntity(original.getUUID()) == replacement, "The new object must be tracked");
            helper.assertFalse(TimeStopSystem.isEntityFrozen(replacement), "The old anchor must be gone before thaw");
            TimeStopSystem.endForOwner(owner);
            helper.assertTrue(health == replacement.getHealth(), "The replacement must not inherit damage");
            helper.assertTrue(replacement.position().equals(replacementPos), "Do not restore the old pose");
            helper.succeed();
        } finally {
            cleanup(level, owner, original, replacement);
        }
    }

    @GameTest(template = "empty", batch = "timestop_custom_hurt", timeoutTicks = 35)
    public static void customHurtPipelineRunsOnceWithoutReapplyingItsDamageScale(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = createEmbodiedPlayer(level, helper.absolutePos(new BlockPos(2, 3, 4)).getCenter());
        ScaledPig frozenTarget = new ScaledPig(level);
        frozenTarget.setPos(owner.position().add(2, 0, 0));
        ScaledPig raw = new ScaledPig(level);
        raw.setPos(owner.position().add(0, 0, 2));
        try {
            helper.assertTrue(level.addFreshEntity(frozenTarget) && level.addFreshEntity(raw), "Both targets must spawn");
            float initialHealth = frozenTarget.getHealth();
            helper.assertTrue(TimeStopSystem.toggle(owner), "Sphere should start");
            helper.assertTrue(TimeStopSystem.isEntityFrozen(frozenTarget), "The custom target should be frozen");
            frozenTarget.hurt(level.damageSources().magic(), 8.0F);
            helper.assertTrue(initialHealth - 4 == frozenTarget.getHealth(), "Custom damage must resolve natively");
            helper.assertTrue(TimeStopSystem.tryBankFrozenHit(raw, level.damageSources().magic(), 8.0F)
                    && raw.calls == 0 && raw.getHealth() == initialHealth, "Pre-hurt input should still be deferred");
            TimeStopSystem.endForOwner(owner);
            helper.assertTrue(frozenTarget.calls == 1 && initialHealth - 4 == frozenTarget.getHealth(),
                    "Thaw must not repeat a custom hurt override");
            helper.assertTrue(raw.calls == 1 && raw.getHealth() == frozenTarget.getHealth(),
                    "The raw hit must run the same override exactly once on release");
            helper.succeed();
        } finally {
            cleanup(level, owner, frozenTarget, raw);
        }
    }

    @GameTest(template = "empty", batch = "timestop_rider", timeoutTicks = 30)
    public static void frozenBoatStillTicksPlayerOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 pos = helper.absolutePos(new BlockPos(4, 3, 4)).getCenter();
        ServerPlayer player = createEmbodiedPlayer(level, pos);
        Boat boat = new Boat(level, pos.x, pos.y, pos.z);
        try {
            helper.assertTrue(level.addFreshEntity(boat) && player.startRiding(boat, true), "Player must be seated");
            helper.assertTrue(TimeStopSystem.toggle(player), "Sphere should start");
            int playerTick = player.tickCount, boatTick = boat.tickCount;
            level.tickNonPassenger(boat);
            helper.assertTrue(boat.tickCount == boatTick && player.tickCount == playerTick + 1,
                    "Freezing a vehicle must not suppress the player's passenger tick");
            helper.succeed();
        } finally {
            player.stopRiding();
            cleanup(level, player, boat);
        }
    }

    @GameTest(template = "empty", batch = "timestop_sword", timeoutTicks = 30)
    public static void acceptedMeleeRunsVanillaHitEffectsOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = createEmbodiedPlayer(level, helper.absolutePos(new BlockPos(3, 3, 3)).getCenter());
        Pig target = pig(level, player.position().add(0, 0, 2));
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.enchant(Enchantments.FIRE_ASPECT, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, sword);
        player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(5);
        player.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(100);
        try {
            helper.assertTrue(TimeStopSystem.toggle(player), "Sphere should start");
            float before = target.getHealth();
            target.setInvulnerable(true);
            player.attack(target);
            helper.assertTrue(sword.getDamageValue() == 0 && !target.isOnFire(), "Rejected hit must not count");
            target.setInvulnerable(false);
            player.attack(target);
            helper.assertTrue(sword.getDamageValue() == 1 && target.isOnFire() && target.getHealth() == before,
                    "A banked melee hit must consume durability and apply Fire Aspect without immediate damage");
            TimeStopSystem.endForOwner(player);
            helper.assertTrue(sword.getDamageValue() == 1 && target.getHealth() == before - 5,
                    "Thaw must deal damage without another swing");
            helper.succeed();
        } finally {
            cleanup(level, player, target);
        }
    }

    @GameTest(template = "empty", batch = "timestop_dragon", timeoutTicks = 30)
    public static void dragonPartDamageKeepsNativePhaseTransitions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = createEmbodiedPlayer(level, helper.absolutePos(new BlockPos(3, 3, 3)).getCenter());
        var dragon = EntityType.ENDER_DRAGON.create(level);
        dragon.moveTo(player.position().add(0, 0, 2));
        try {
            helper.assertTrue(level.addFreshEntity(dragon) && TimeStopSystem.toggle(player)
                    && TimeStopSystem.isEntityFrozen(dragon), "Dragon must be frozen");
            var phases = dragon.getPhaseManager();
            phases.setPhase(EnderDragonPhase.SITTING_SCANNING);
            dragon.head.hurt(level.damageSources().playerAttack(player), 60);
            helper.assertTrue(phases.getCurrentPhase().getPhase() == EnderDragonPhase.TAKEOFF,
                    "A large sitting hit must trigger takeoff");
            phases.setPhase(EnderDragonPhase.HOLDING_PATTERN);
            dragon.invulnerableTime = 0;
            dragon.setHealth(5);
            dragon.head.hurt(level.damageSources().playerAttack(player), 10);
            TimeStopSystem.endForOwner(player);
            helper.assertTrue(phases.getCurrentPhase().getPhase() == EnderDragonPhase.DYING && dragon.getHealth() == 1,
                    "A lethal flying hit must enter the native dying phase, not kill the dragon in place");
            helper.succeed();
        } finally {
            cleanup(level, player, dragon);
        }
    }
}
