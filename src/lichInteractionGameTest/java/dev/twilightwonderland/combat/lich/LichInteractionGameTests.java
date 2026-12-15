package dev.twilightwonderland.combat.lich;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionRecord;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LichInteractionGameTests {
    private static final class Guard extends FakePlayer {
        Guard(ServerLevel level, Vec3 pos, int ticks) {
            super(level, new GameProfile(UUID.randomUUID(), "lich-guard"));
            moveTo(pos.x, pos.y, pos.z, 180, 0);
            level.addNewPlayer(this);
            setYHeadRot(180);
            yBodyRot = 180;
            setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
            startUsingItem(InteractionHand.OFF_HAND);
            for (int i = 0; i < ticks; i++) updateUsingItem(getUseItem());
        }
    }

    private static final class Scene {
        final WonderlandLich boss;
        final LichCombat combat;
        final Vec3 base;
        final GameTestHelper helper;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            var level = helper.getLevel();
            base = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
            for (int z = -1; z <= 5; z++) {
                level.setBlock(BlockPos.containing(base).offset(0, -1, z), Blocks.BEDROCK.defaultBlockState(), 2);
            }
            boss = LichEntities.WONDERLAND_LICH.get().create(level);
            boss.moveTo(base.x, base.y, base.z, 0, 0);
            boss.setShieldStrength(0);
            level.addFreshEntity(boss);
            combat = boss.twilightWonderland$combat();
        }

        Zombie target() {
            Zombie target = EntityType.ZOMBIE.create(helper.getLevel());
            target.setPos(base.add(0, 0, 3));
            helper.getLevel().addFreshEntity(target);
            boss.setTarget(target);
            return target;
        }

        void advance(int count) {
            for (int i = 0; i < count; i++) combat.tickServer();
        }

        void check(boolean ok, String message) {
            helper.assertTrue(ok, message + " [" + combat.action() + " / " + combat.actionTick() + "]");
        }

        void done() {
            if (boss.getTarget() != null) boss.getTarget().discard();
            boss.discard();
            helper.succeed();
        }
    }

    @GameTest(template = "empty")
    public static void shieldTiming(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Guard p = new Guard(helper.getLevel(), s.base.add(0, 0, 2), 7);
        try {
            s.boss.setTarget(p);
            s.boss.setShieldStrength(2);
            s.check(p.isBlocking() && p.getTicksUsingItem() == 7, "Shield not ready");
            s.check(p.isDamageSourceBlocked(s.boss.damageSources().mobAttack(s.boss)), "Shield facing away");
            s.check(s.combat.validTarget(p) && helper.getLevel().getEntitiesOfClass(Player.class,
                    s.boss.getBoundingBox().inflate(5)).contains(p), "No visible player in arena");
            s.combat.startAction(LichAction.P1_SWEEP_QUICK);
            s.advance(15);
            s.check(s.boss.getShieldStrength() == 2, "Damage before swing");
            s.advance(1);
            s.check(s.combat.action() == LichAction.PARRY_RECOIL && s.boss.getShieldStrength() == 1, "No parry");
            s.check(s.boss.hurt(p.damageSources().playerAttack(p), 9), "Parry did not expose core");
            s.combat.startAction(LichAction.P2_COMBO_FRENZY);
            s.advance(8);
            s.check(s.combat.action() == LichAction.STAGGER && s.boss.getShieldStrength() == 0, "Final parry replaced stagger");
            s.advance(22);
            s.check(s.combat.action() == LichAction.STAGGER, "Finisher interrupted stagger");
        } finally {
            s.boss.setTarget(null);
            helper.getLevel().removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
        }
        s.done();
    }

    @GameTest(template = "empty")
    public static void sustainedBlock(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Guard p = new Guard(helper.getLevel(), s.base.add(0, 0, 2), 15);
        try {
            s.boss.setTarget(p);
            s.boss.setShieldStrength(3);
            for (int i = 0; i < 2; i++) {
                s.combat.startAction(LichAction.P1_SWEEP_QUICK);
                s.advance(16);
                s.check(s.combat.action() == LichAction.P1_SWEEP_QUICK && s.boss.getShieldStrength() == 3,
                        "Held shield counted as parry");
            }
            s.advance(5);
            s.check(s.combat.action() == LichAction.P1_OVERHEAD_CLEAVE && s.combat.actionTick() == 0,
                    "No telegraphed guard breaker");
            s.advance(23);
            s.check(!p.isBlocking(), "Fissure stole blade's shield break");
        } finally {
            s.boss.setTarget(null);
            helper.getLevel().removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
        }
        s.done();
    }

    @GameTest(template = "empty")
    public static void grabOnOpenFloor(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Zombie target = s.target();
        s.combat.forceStartGrabForFixture(target);
        s.advance(12);
        s.check(target.getHealth() < target.getMaxHealth(), "Missed an unobstructed grab");
        s.advance(24);
        s.check(s.combat.action() == LichAction.GRAB_SLOW_WALK, "Lost the victim");
        s.done();
    }

    @GameTest(template = "empty")
    public static void punishAfterBeamCounter(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Player player = helper.makeMockSurvivalPlayer();
        player.setPos(s.base.add(0, 0, 2));
        s.boss.setTarget(player);
        s.boss.setHealth(150);
        s.combat.restorePhase(2);
        s.advance(1);
        s.check(s.combat.action() == LichAction.EXCALIBUR_BEAM && s.boss.getShieldStrength() == 2, "Missing reforge");
        s.combat.onDeflectedOrbHit(new LichCrownOrb(helper.getLevel(), s.boss, true, false), player);
        s.check(s.combat.action() == LichAction.STAGGER && s.boss.getShieldStrength() == 0, "Counter left a shield");
        float health = s.boss.getHealth();
        s.check(health == 112, "Missing resonance: " + health);
        s.boss.hurt(player.damageSources().playerAttack(player), 10);
        s.check(s.boss.getHealth() < health && s.boss.position().equals(s.base), "Melee punish denied");
        s.done();
    }

    @GameTest(template = "empty")
    public static void beamBackOpening(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Player p = helper.makeMockSurvivalPlayer();
        p.setPos(s.base.add(0, 0, 3));
        s.boss.setTarget(p);
        s.boss.setShieldStrength(2);
        s.combat.startAction(LichAction.EXCALIBUR_BEAM);
        s.advance(53);
        s.check(!s.boss.hurt(p.damageSources().playerAttack(p), 8), "Front should be protected");
        p.setPos(s.base.add(0, 0, -2));
        s.check(s.boss.hurt(p.damageSources().playerAttack(p), 8), "Rear should be vulnerable");
        s.check(s.boss.getShieldStrength() == 2, "Rear hit consumed the shield");
        s.done();
    }

    @GameTest(template = "empty")
    public static void flankOnlyAfterWhiff(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Player p = helper.makeMockSurvivalPlayer();
        p.setPos(s.base.add(0, 0, 3));
        s.boss.setTarget(p);
        s.boss.setShieldStrength(3);
        s.combat.startAction(LichAction.P1_OVERHEAD_CLEAVE);
        s.advance(13);
        p.setPos(s.base.add(2, 0, 0));
        s.advance(12);
        s.check(!s.combat.flankOpening(), "Opening started during contact");
        s.advance(1);
        s.check(s.combat.flankOpening(), "No opening after missed slam");
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var state = new LichNetwork.State(s.boss.getId(), s.boss.getUUID(), s.combat.sequence(),
                    s.combat.action(), s.combat.actionTick(), 1, 3, 0, false, s.combat.flankOpening(), 0, 0);
            LichNetwork.State.encode(state, wire);
            s.check(state.equals(LichNetwork.State.decode(wire)) && !wire.isReadable(), "Flank window lost in transit");
        } finally {
            wire.release();
        }
        p.setPos(s.base.add(0, 0, 2));
        s.check(!s.boss.hurt(p.damageSources().playerAttack(p), 9), "Front was exposed");
        p.setPos(s.base.add(2, 0, 0));
        s.check(s.boss.hurt(p.damageSources().playerAttack(p), 9), "Flank remained invulnerable");
        s.advance(24);
        s.check(!s.combat.flankOpening() && !s.combat.exposesCoreTo(p) && s.boss.getShieldStrength() == 3,
                "Opening persisted after recovery");
        s.done();
    }

    @GameTest(template = "empty")
    public static void committedUppercut(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Zombie target = s.target();
        s.combat.startAction(LichAction.P2_DRAG_UPPERCUT);
        s.advance(9);
        float locked = s.boss.getYRot();
        target.setPos(s.base.add(2.7, 0, 1.2));
        s.advance(11);
        s.check(s.boss.getYRot() == locked && target.getHealth() == target.getMaxHealth(), "Tracked through dodge");
        target.setPos(s.base.add(0, 0, 2));
        s.advance(3);
        s.check(s.combat.action() == LichAction.P2_DRAG_UPPERCUT, "Whiff chained after re-entry");
        s.done();
    }

    @GameTest(template = "empty")
    public static void wallAndGrabMiss(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Zombie target = s.target();
        for (int y = 0; y < 4; y++) {
            helper.getLevel().setBlock(BlockPos.containing(s.base).offset(0, y, 1), Blocks.STONE.defaultBlockState(), 2);
        }
        s.combat.startAction(LichAction.P1_OVERHEAD_CLEAVE);
        s.advance(26);
        s.check(target.getHealth() == target.getMaxHealth(), "Blade or fissure passed through wall");
        s.combat.startAction(LichAction.EXCALIBUR_BEAM);
        s.advance(55);
        s.check(s.combat.beamLength() < 1 && target.getHealth() == target.getMaxHealth(), "Beam crossed wall");
        s.combat.forceStartGrabForFixture(target);
        s.advance(14);
        s.check(s.combat.action() == LichAction.GRAB_MISS && target.getHealth() == target.getMaxHealth(), "Grab crossed wall");
        s.done();
    }

    @GameTest(template = "empty")
    public static void ritualBackfire(GameTestHelper helper) {
        Scene s = new Scene(helper);
        s.combat.startAction(LichAction.RUNE_PLANT_EXTRACT);
        s.advance(29);
        float hp = s.boss.getHealth();
        s.boss.hurt(s.boss.damageSources().magic(), 24);
        s.check(s.combat.action() == LichAction.STAGGER && s.boss.getHealth() == hp - 52, "Backfire swallowed or repeated");
        s.done();
    }

    @GameTest(template = "empty")
    public static void reloadDoesNotReforge(GameTestHelper helper) {
        Scene s = new Scene(helper);
        s.boss.setHealth(140);
        s.combat.restorePhase(3);
        s.boss.setShieldStrength(1);
        CompoundTag data = s.boss.saveWithoutId(new CompoundTag());
        WonderlandLich restored = LichEntities.WONDERLAND_LICH.get().create(helper.getLevel());
        restored.load(data);
        restored.twilightWonderland$combat().tickServer();
        helper.assertTrue(restored.getPhase() == 3 && restored.getShieldStrength() == 1
                && restored.twilightWonderland$combat().action() == LichAction.IDLE, "Replayed transition on reload");
        s.done();
    }

    @GameTest(template = "empty")
    public static void rabbitRemembersOnce(GameTestHelper helper) {
        CompanionRecord record = new CompanionRecord();
        helper.assertTrue(!record.hasLichGrabHint() && record.rememberLichGrabFailure(), "Unexpected first hint");
        record = CompanionRecord.load(record.save());
        helper.assertTrue(record.hasLichGrabHint(), "Forgot after reload");
        record.markLichGrabHintShown();
        record = CompanionRecord.load(record.save());
        helper.assertTrue(!record.rememberLichGrabFailure() && !record.hasLichGrabHint(), "Repeated hint");
        helper.succeed();
    }
}
