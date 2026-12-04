package dev.twilightwonderland;

import dev.twilightwonderland.combat.naga.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaRebuildGameTests {
    private static int arenas;
    private static NagaCombat combat(Naga n) { return ((NagaAccess) n).twilightWonderland$combat(); }
    private static Naga spawn(GameTestHelper h) {
        int x = 1000 + 120 * arenas++, z = 1000;
        var area = new net.minecraft.world.phys.AABB(x - 45, 75, z - 45, x + 45, 100, z + 55);
        for (var old : h.getLevel().getEntitiesOfClass(LivingEntity.class, area))
            if (old instanceof Naga || old instanceof Cow || old instanceof Zombie) old.discard();
        for (int dx = -40; dx <= 40; dx++) for (int dz = -42; dz <= 48; dz++) {
            h.getLevel().setBlock(new BlockPos(x + dx, 79, z + dz), Blocks.STONE.defaultBlockState(), 2);
            for (int y = 80; y < 96; y++) {
                var p = new BlockPos(x + dx, y, z + dz);
                if (!h.getLevel().getBlockState(p).isAir()) h.getLevel().setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        Naga n = TFEntities.NAGA.get().create(h.getLevel());
        n.setNoAi(true); n.moveTo(x + .5, 80, z + .5, 0, 0);
        h.getLevel().addFreshEntity(n);
        combat(n).updateBody();
        h.assertTrue(combat(n).hasPose(), "Flat-ground spawn must immediately have a supported body");
        return n;
    }
    private static Cow target(GameTestHelper h, Naga n, double distance) {
        Cow cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        cow.setHealth(500); cow.setPos(n.position().add(0, 0, distance));
        h.getLevel().addFreshEntity(cow);
        n.setTarget(cow);
        return cow;
    }
    private static String explainBite(Naga n, Cow target) {
        var c = combat(n); var delta = target.position().subtract(c.poses().get(NagaRig.shoulder(c.count())).center());
        float yaw = (float)Math.toDegrees(Math.atan2(-delta.x, delta.z));
        var previous = c.poses();
        String failure = "none";
        for (int tick = 1; tick <= 62; tick++) {
            var next = NagaRig.action(c.poses(), NagaAction.BITE, tick, yaw, 1);
            if (!NagaTerrain.step(n, previous, next)) { failure = "tick " + tick + " clear=" + NagaTerrain.clear(n, next, true); break; }
            previous = next;
        }
        return " root=" + n.position() + " target=" + target.position() + " yaw=" + n.getYRot() + "/" + yaw
                + " predicted=" + NagaRig.action(c.poses(), NagaAction.BITE, 28, yaw, 1).get(0).center()
                + " preflight=" + failure + " lineOfSight=" + n.hasLineOfSight(target);
    }
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void completeMovesStayGroundedAndRecover(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 4.5); var c = combat(n);
        for (var action : new NagaAction[]{NagaAction.BITE, NagaAction.CLOSE_BITE, NagaAction.TAIL, NagaAction.SCATTER, NagaAction.RESONATE, NagaAction.CHARGE}) {
            var initial = c.poses();
            h.assertTrue(c.start(action), "Preflight rejected " + action);
            for (int tick = 0; tick < action.duration; tick++) {
                c.updateBody();
                h.assertTrue(!c.recovering(), action + " unexpectedly aborted at " + tick);
                h.assertTrue(NagaTerrain.clear(n, c.poses(), true), action + " lost support at " + tick);
            }
            h.assertTrue(!c.busy(), action + " did not finish");
            if (action != NagaAction.CHARGE)
                for (int i = 0; i < initial.size(); i++) h.assertTrue(initial.get(i).center().distanceTo(c.poses().get(i).center()) < .0001, "Wrong recovery stance");
        }
        h.assertTrue(cow.getHealth() < 500, "Visible bite must cause real damage");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void blockedActionDoesNotStartOrLiftBody(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 4.5); var c = combat(n);
        var before = c.poses();
        Vec3 strike = NagaRig.action(before, NagaAction.BITE, 28, 0, 1).get(0).center();
        for (int y = 80; y < 85; y++) h.getLevel().setBlock(BlockPos.containing(strike.x, y, strike.z), Blocks.STONE.defaultBlockState(), 2);
        h.assertTrue(!c.start(NagaAction.BITE), "A blocked bite must fail before starting");
        h.assertTrue(c.poses().equals(before), "Obstacle handling must not raise or rearrange the body");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void interruptClosesDamageAndRecovers(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 4.5); var c = combat(n);
        var initial = c.poses();
        h.assertTrue(c.start(NagaAction.BITE), "Bite starts");
        for (int i = 0; i < 18; i++) c.updateBody();
        c.stagger();
        float health = cow.getHealth();
        for (int i = 0; i < 24; i++) c.updateBody();
        h.assertTrue(!c.busy(), "Interrupt must return to supported idle");
        h.assertTrue(cow.getHealth() == health, "Cancelled attack cannot deal delayed damage");
        h.assertTrue(c.poses().get(0).center().distanceTo(initial.get(0).center()) < .001, "Recovery must reach original head position");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void realShieldStopsBite(GameTestHelper h) {
        Naga n = spawn(h); var c = combat(n);
        Zombie shield = EntityType.ZOMBIE.create(h.getLevel());
        shield.setNoAi(true); shield.setPos(n.position().add(0, 0, 4.5));
        shield.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        h.getLevel().addFreshEntity(shield);
        shield.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 8; i++) shield.tick();
        shield.setYRot(180); shield.setYHeadRot(180); shield.yBodyRot = 180;
        n.setTarget(shield);
        h.assertTrue(shield.isBlocking() && c.start(NagaAction.BITE), "Shield and bite ready");
        float health = shield.getHealth();
        for (int i = 0; i < 32 && !c.recovering(); i++) c.updateBody();
        h.assertTrue(c.recovering(), "Shield contact must interrupt");
        h.assertTrue(shield.getHealth() == health, "Front shield must absorb damage");
        shield.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void severingPersistsAndRemovesHitboxes(GameTestHelper h) {
        Naga n = spawn(h); var c = combat(n);
        n.invulnerableTime = 0;
        h.assertTrue(c.hurtPart(n.damageSources().generic(), n.getMaxHealth() * .3F, 8), "Body hit accepted");
        h.assertTrue(c.count() == 8 && c.poses().size() == 9, "Severed section and distal tail removed");
        CompoundTag saved = new CompoundTag(); c.saveTail(saved);
        h.assertTrue(!c.hurtPart(n.damageSources().generic(), 100, 10), "Removed hitbox cannot damage parent");
        c.loadTail(saved);
        h.assertTrue(c.count() == 8, "Save/load must preserve the sever");
        n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void neckSeverFallsOntoNewSupport(GameTestHelper h) {
        Naga n = spawn(h); var c = combat(n);
        c.hurtPart(n.damageSources().generic(), n.getMaxHealth() * .3F, 3);
        h.assertTrue(c.count() == 3, "Neck sever must shorten the body");
        for (int i = 0; i < 45; i++) c.updateBody();
        h.assertTrue(!c.busy() && NagaTerrain.clear(n, c.poses(), true), "Short remnant must settle onto ground");
        h.assertTrue(c.poses().get(0).center().y - n.getY() < 4, "Lost support cannot leave a floating high neck");
        n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void scalesClearOwnerLandAndDetonateOnce(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 8);
        ResonantScale scale = NagaEntities.SCALE.get().create(h.getLevel());
        scale.setOwner(n); scale.setPos(combat(n).poses().get(12).center());
        scale.launch(cow.position()); h.getLevel().addFreshEntity(scale);
        for (int i = 0; i < 65; i++) scale.tick();
        h.assertTrue(scale.onGround(), "Scale must land on the floor");
        h.assertTrue(scale.position().subtract(cow.position()).horizontalDistance() < .8,
                "Own body/root must not stop a launched scale: " + scale.position() + " target=" + cow.position());
        scale.arm(18, 42);
        for (int i = 0; i < 17; i++) scale.tick();
        h.assertTrue(cow.getHealth() == 500, "Telegraph cannot deal early damage");
        scale.tick(); scale.tick();
        h.assertTrue(scale.isRemoved() && cow.getHealth() == 496, "Ground detonation must hit exactly once");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 660)
    public static void fullEntityTicksPursueAndAttack(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 28);
        Vec3 origin = n.position();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -3; dz <= 3; dz++)
            h.getLevel().setChunkForced((n.getBlockX() >> 4) + dx, (n.getBlockZ() >> 4) + dz, true);
        n.setNoAi(false);
        for (int time : new int[]{100, 300, 590}) h.runAtTickTime(time, () ->
                System.out.println("NAGA_PURSUIT time=" + n.tickCount + " root=" + n.position() + " distance=" + n.distanceTo(cow)
                        + " action=" + combat(n).action() + " age=" + combat(n).age() + " seq=" + combat(n).sequence()
                        + " head=" + combat(n).poses().get(0).center() + " hp=" + cow.getHealth()));
        h.runAtTickTime(600, () -> {
            h.assertTrue(n.position().distanceTo(origin) > 8, "Real entity ticks must advance along ground; age="
                    + n.tickCount + " root=" + n.position() + " target=" + n.getTarget()
                    + " path=" + n.getNavigation().isDone() + " action=" + combat(n).action());
            h.assertTrue(cow.getHealth() < 500, "AI must enter real reach and land an attack: distance=" + n.distanceTo(cow)
                    + " action=" + combat(n).action() + " sequence=" + combat(n).sequence() + explainBite(n, cow));
            h.assertTrue(NagaTerrain.clear(n, combat(n).poses(), true), "Pursuit and attack must keep support");
            for (int dx = -2; dx <= 2; dx++) for (int dz = -3; dz <= 3; dz++)
                h.getLevel().setChunkForced((((int)origin.x) >> 4) + dx, (((int)origin.z) >> 4) + dz, false);
            cow.discard(); n.discard(); h.succeed();
        });
    }
}
