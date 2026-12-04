package dev.twilightwonderland;

import dev.twilightwonderland.combat.naga.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;
import twilightforest.init.TFEntities;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaGameTests {
    private static Naga naga(GameTestHelper helper) {
        Naga naga = TFEntities.NAGA.get().create(helper.getLevel());
        naga.setNoAi(true);
        BlockPos pos = helper.absolutePos(new BlockPos(3, 3, 3));
        naga.moveTo(pos.getX(), pos.getY(), pos.getZ(), 0, 0);
        naga.setNoGravity(true);
        helper.getLevel().addFreshEntity(naga);
        return naga;
    }
    private static NagaCombat combat(Naga naga) { return ((NagaAccess) naga).twilightWonderland$combat(); }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void headOnlyDamageNeverShedsEvenAtLowHealth(GameTestHelper helper) {
        Naga naga = naga(helper);
        helper.assertTrue(naga.getMovementAI() instanceof NagaCombatGoal, "Rewritten goal must replace the upstream pattern");
        helper.assertTrue(naga.getBbWidth() == 4 && naga.getBbHeight() == 6, "Root locomotion dimensions must also double");
        for (int i = 0; i < 11; i++) {
            naga.invulnerableTime = 0;
            naga.hurt(naga.damageSources().generic(), naga.getMaxHealth() * 0.08F);
        }
        naga.tick();
        helper.assertTrue(naga.getHealth() < naga.getMaxHealth() * 0.2F, "Head attacks must actually deplete boss health");
        helper.assertTrue(combat(naga).count() == 12, "Only attacking the head must leave all twelve segments");
        helper.assertTrue(combat(naga).poses().size() == 13, "Head plus twelve body poses");
        helper.assertTrue(naga.getParts()[11].getBbWidth() > 0, "Low health must not deactivate the tail");
        helper.assertTrue(!naga.shouldDestroyAllBlocks(), "Animation flags must not enable broad block destruction");
        naga.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void enlargedTailUsesTheSameProjectileAndMeleeGeometry(GameTestHelper helper) {
        Naga naga = naga(helper);
        naga.tick();
        var part = naga.getParts()[10];
        Vec3 center = combat(naga).poses().get(11).center();
        Vec3 from = center.add(8, 0, 0), to = center.add(-8, 0, 0);
        var player = helper.makeMockSurvivalPlayer();
        var result = ProjectileUtil.getEntityHitResult(helper.getLevel(), player, from, to,
                new AABB(from, to).inflate(1), candidate -> candidate == part, 0);
        helper.assertTrue(result != null && result.getEntity() == part, "Vanilla projectile query must find enlarged distal segments");
        helper.assertTrue(NagaRaycast.clip(part, from, to).isPresent(), "Melee and projectile queries must use the same part geometry");
        float health = naga.getHealth();
        part.hurt(player.damageSources().arrow(new net.minecraft.world.entity.projectile.Arrow(helper.getLevel(), player), player),
                NagaTailState.threshold(naga.getMaxHealth()) * 1.6F);
        helper.assertTrue(combat(naga).count() == 10 && naga.getHealth() < health, "Projectile damage must feed independent tail durability");
        var removed = ProjectileUtil.getEntityHitResult(helper.getLevel(), player, from, to,
                new AABB(from, to).inflate(1), candidate -> candidate == part, 0);
        helper.assertTrue(removed == null, "The severed projectile target must disappear immediately");
        naga.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void focusedBodyDamageSeversOnlyAtTheBrokenSection(GameTestHelper helper) {
        Naga naga = naga(helper);
        naga.tick();
        var c = combat(naga);
        float hit = NagaTailState.threshold(naga.getMaxHealth()) * 0.80F;
        naga.getParts()[7].hurt(naga.damageSources().generic(), hit);
        naga.invulnerableTime = 0;
        naga.getParts()[8].hurt(naga.damageSources().generic(), hit);
        helper.assertTrue(c.count() == 12, "Damage to different segments cannot pool");
        naga.invulnerableTime = 0;
        naga.getParts()[7].hurt(naga.damageSources().generic(), hit);
        helper.assertTrue(c.count() == 7 && c.poses().size() == 8, "Breaking segment eight removes it and the distal tail");
        helper.assertTrue(c.action() == NagaAction.STAGGER, "Every sever must interrupt attacks");
        helper.assertTrue(naga.getParts()[6].getBbWidth() > 0 && naga.getParts()[7].getBbWidth() == 0,
                "Removed parts must deactivate in the severing tick");
        float health = naga.getHealth();
        naga.invulnerableTime = 0;
        helper.assertTrue(!naga.getParts()[10].hurt(naga.damageSources().generic(), 100), "Detached parts cannot hurt the owner");
        helper.assertTrue(naga.getHealth() == health && c.ray(8, naga.position(), naga.position().add(0, 30, 0)).isEmpty(),
                "Detached parts must not remain pickable or damageable");
        naga.setHealth(naga.getMaxHealth());
        naga.tick();
        helper.assertTrue(c.count() == 7, "Healing must not regrow severed parts");
        naga.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void rejectedHitsAndProtectedNeckCannotCutTail(GameTestHelper helper) {
        Naga naga = naga(helper);
        naga.tick();
        naga.setInvulnerable(true);
        naga.getParts()[10].hurt(naga.damageSources().generic(), 50);
        helper.assertTrue(combat(naga).tail().damage(10) == 0, "Rejected damage must not reduce structural durability");
        naga.setInvulnerable(false);
        float hit = NagaTailState.threshold(naga.getMaxHealth()) * 0.8F;
        naga.getParts()[10].hurt(naga.damageSources().generic(), hit);
        float damage = combat(naga).tail().damage(10);
        naga.getParts()[10].hurt(naga.damageSources().generic(), hit);
        helper.assertTrue(combat(naga).tail().damage(10) == damage, "Invulnerability-frame rejection cannot double-count a cut");
        naga.invulnerableTime = 0;
        naga.getParts()[1].hurt(naga.damageSources().generic(), 30);
        helper.assertTrue(combat(naga).count() == 12 && combat(naga).tail().damage(1) == 0,
                "Neck damage is ordinary boss damage and cannot sever the supporting front");
        naga.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void cutAndPartialDurabilityPersistThroughEntitySave(GameTestHelper helper) {
        Naga naga = naga(helper);
        naga.tick();
        float hit = NagaTailState.threshold(naga.getMaxHealth()) * 0.8F;
        naga.getParts()[6].hurt(naga.damageSources().generic(), hit);
        naga.invulnerableTime = 0;
        naga.getParts()[10].hurt(naga.damageSources().generic(), hit * 2);
        CompoundTag saved = new CompoundTag();
        naga.saveWithoutId(saved);
        Naga loaded = TFEntities.NAGA.get().create(helper.getLevel());
        loaded.load(saved);
        helper.assertTrue(combat(loaded).count() == 10 && combat(loaded).tail().damage(6) > 0,
                "Both cut position and partial per-segment damage must be saved");
        loaded.invulnerableTime = 0;
        loaded.getParts()[6].hurt(loaded.damageSources().generic(), hit);
        helper.assertTrue(combat(loaded).count() == 6, "Persisted partial damage must complete a cut after reload");
        Naga legacy = TFEntities.NAGA.get().create(helper.getLevel());
        saved.remove("TwilightWonderlandTail");
        legacy.load(saved);
        helper.assertTrue(combat(legacy).count() == 12, "Old saves without tail data start intact regardless of health");
        naga.discard(); loaded.discard(); legacy.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void idleBodyHasNoPassiveDamage(GameTestHelper helper) {
        Naga naga = naga(helper);
        naga.tick();
        NagaSegment segment = (NagaSegment) naga.getParts()[0];
        Cow cow = EntityType.COW.create(helper.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(segment.getX(), segment.getY(), segment.getZ());
        helper.getLevel().addFreshEntity(cow);
        float health = cow.getHealth();
        for (int i = 0; i < 15; i++) segment.tick();
        helper.assertTrue(cow.getHealth() == health, "Idle contact must not hurt");
        helper.assertTrue(!naga.doHurtTarget(cow), "Old distance-only melee must not run");
        cow.discard(); naga.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void headDamageInterruptsButBodyDamageDoesNotCountAsHead(GameTestHelper helper) {
        Naga naga = naga(helper);
        naga.tick();
        combat(naga).start(NagaAction.COIL);
        naga.getParts()[0].hurt(naga.damageSources().generic(), 10);
        helper.assertTrue(combat(naga).action() == NagaAction.COIL, "Body damage must not accumulate head stagger");
        naga.invulnerableTime = 0;
        naga.hurt(naga.damageSources().generic(), 10);
        helper.assertTrue(combat(naga).action() == NagaAction.STAGGER, "A strong head hit must cancel coiling immediately");
        helper.assertTrue(naga.isDazed(), "TF dazed feedback must be retained");
        naga.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void breakingScaleAndRemovingBossCancelHazards(GameTestHelper helper) {
        Naga naga = naga(helper);
        ResonantScale scale = new ResonantScale(NagaEntities.SCALE.get(), helper.getLevel());
        scale.setOwner(naga);
        scale.setPos(naga.getX(), naga.getY(), naga.getZ());
        helper.getLevel().addFreshEntity(scale);
        for (int i = 0; i < 12; i++) scale.tick();
        scale.arm(18, 1);
        helper.assertTrue(scale.fuse() == 18, "Resonance must start with a warning delay");
        scale.hurt(helper.getLevel().damageSources().generic(), 1);
        helper.assertTrue(scale.isRemoved(), "A struck scale must disappear without detonation");
        ResonantScale orphan = new ResonantScale(NagaEntities.SCALE.get(), helper.getLevel());
        orphan.setOwner(naga);
        helper.getLevel().addFreshEntity(orphan);
        naga.discard();
        orphan.tick();
        helper.assertTrue(orphan.isRemoved(), "Hazards must disappear when owner is gone");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void retargetedPoseKeepsRaisedHeadAndRaycastGaps(GameTestHelper helper) {
        Naga naga = naga(helper);
        naga.tick();
        var poses = combat(naga).poses();
        helper.assertTrue(poses.get(0).center().y > naga.getY() + 1.8, "Retargeted raised front must survive sampling");
        Vec3 head = poses.get(0).center();
        helper.assertTrue(combat(naga).ray(0, head.add(0, -5, 0), head.add(0, 5, 0)).isPresent(),
                "Head ray must hit the animated part");
        helper.assertTrue(combat(naga).ray(0, head.add(6, -5, 6), head.add(6, 5, 6)).isEmpty(),
                "Empty space must not hit the head");
        naga.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void liveGoalSelectsAndCompletesActionsWithoutRootDrift(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(70, 3, 70));
        for (int x = -18; x <= 18; x++) for (int z = -18; z <= 18; z++) {
            level.setBlock(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
            for (int y = 0; y < 8; y++) level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        Naga naga = TFEntities.NAGA.get().create(level);
        naga.moveTo(origin.getX(), origin.getY(), origin.getZ(), 0, 0);
        Cow cow = EntityType.COW.create(level);
        cow.moveTo(origin.getX(), origin.getY(), origin.getZ() + 6, 0, 0);
        cow.setNoAi(true); cow.setInvulnerable(true);
        level.addFreshEntity(naga); level.addFreshEntity(cow);
        naga.setTarget(cow);
        helper.runAtTickTime(190, () -> {
            helper.assertTrue(combat(naga).sequence() >= 2, "Real goal scheduling must advance through actions");
            helper.assertTrue(naga.position().distanceToSqr(Vec3.atBottomCenterOf(origin)) < 32 * 32,
                    "Animated head offsets must not push the locomotion root across the arena");
            helper.assertTrue(combat(naga).poses().size() == combat(naga).count() + 1, "All active parts must be posed");
            cow.discard(); naga.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 380)
    public static void deathStillCompletesTwilightLootLifecycle(GameTestHelper helper) {
        Naga naga = naga(helper);
        BlockPos chest = naga.blockPosition();
        helper.getLevel().setBlock(chest.below(), Blocks.STONE.defaultBlockState(), 2);
        naga.hurt(naga.damageSources().genericKill(), 10000);
        helper.runAtTickTime(350, () -> {
            helper.assertTrue(naga.isRemoved(), "The upstream death timeline must finish");
            helper.assertTrue(helper.getLevel().getBlockState(chest).is(twilightforest.init.TFBlocks.TWILIGHT_OAK_CHEST.get())
                            || helper.getLevel().getBlockState(chest).is(twilightforest.init.TFBlocks.CANOPY_CHEST.get()),
                    "The upstream boss loot chest must still be deposited");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void vanillaPlayerCanReachAndStrikeAnimatedHead(GameTestHelper helper) {
        Naga naga = naga(helper);
        naga.tick();
        Vec3 head = combat(naga).poses().get(0).center();
        var player = helper.makeMockSurvivalPlayer();
        player.setPos(head.x, head.y - player.getEyeHeight(), head.z + 3);
        player.setYRot(180); player.setYHeadRot(180); player.setXRot(0);
        helper.assertTrue(player.canReach(naga, 0), "Vanilla reach must use the visible raised head");
        float health = naga.getHealth();
        player.attack(naga);
        helper.assertTrue(naga.getHealth() < health, "A vanilla player attack must reach the animated head");
        player.setYRot(0); player.setYHeadRot(0);
        helper.assertTrue(!player.canReach(naga, 0), "Looking into empty space must not reach the head");
        Cow ordinary = EntityType.COW.create(helper.getLevel());
        ordinary.setPos(player.getX(), player.getY(), player.getZ() + 1);
        helper.assertTrue(player.canReach(ordinary, 0), "Non-Naga reach must retain Forge's default behavior");
        naga.discard();
        helper.succeed();
    }
}
