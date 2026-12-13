package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;
import twilightforest.init.TFItems;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaRebuildGameTests {
    private static int arenas;
    private static NagaCombat combat(Naga n) { return ((NagaAccess) n).twilightWonderland$combat(); }
    private static float cutDamage(GameTestHelper h) { return NagaTailState.threshold(h.getLevel().getDifficulty()) + 1; }
    private static Naga spawn(GameTestHelper h) {
        int x = 1000 + 120 * arenas++, z = 1000;
        var area = new net.minecraft.world.phys.AABB(x - 45, 75, z - 45, x + 45, 100, z + 55);
        for (var old : h.getLevel().getEntitiesOfClass(LivingEntity.class, area))
            if (old instanceof Naga || old instanceof Cow || old instanceof Zombie) old.discard();
        for (int dx = -40; dx <= 40; dx++) for (int dz = -42; dz <= 48; dz++) {
            h.getLevel().setBlock(new BlockPos(x + dx, 79, z + dz), Blocks.STONE.defaultBlockState(), 2);
            for (int y = 80; y < 112; y++) {
                var p = new BlockPos(x + dx, y, z + dz);
                if (!h.getLevel().getBlockState(p).isAir()) h.getLevel().setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        Naga n = NagaEntities.WONDERLAND_NAGA.get().create(h.getLevel());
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
    private static void alreadyOpened(Naga n) {
        CompoundTag tag = new CompoundTag();
        combat(n).saveTail(tag); tag.putBoolean("WonderlandNagaOpened", true);
        combat(n).loadTail(tag); combat(n).updateBody();
    }
    private static String explainRoar(Naga n) {
        var c = combat(n); var before = c.poses();
        for (int i = 1; i <= NagaAction.ROAR.duration; i++) {
            var next = NagaRig.action(c.poses(), NagaAction.ROAR, i, n.getYRot(), 1);
            if (!NagaTerrain.step(n, before, next, 4))
                return " blocked age=" + i + " clear=" + NagaTerrain.clear(n, next, true) + " root=" + n.position();
            before = next;
        }
        return " path valid busy=" + c.busy() + " action=" + c.action();
    }
    private static String explainBite(Naga n, Cow target) {
        var c = combat(n); var delta = target.position().subtract(c.poses().get(NagaRig.shoulder(c.count())).center());
        float yaw = (float)Math.toDegrees(Math.atan2(-delta.x, delta.z));
        var previous = c.poses();
        String failure = "none";
        for (int tick = 1; tick <= NagaAction.BITE.duration; tick++) {
            var next = NagaRig.action(c.poses(), NagaAction.BITE, tick, yaw, 1);
            if (!NagaTerrain.step(n, previous, next, NagaSourceMotion.maximumStep(NagaAction.BITE, c.count()))) { failure = "tick " + tick + " clear=" + NagaTerrain.clear(n, next, true); break; }
            previous = next;
        }
        return " root=" + n.position() + " target=" + target.position() + " yaw=" + n.getYRot() + "/" + yaw
                + " predicted=" + NagaRig.action(c.poses(), NagaAction.BITE, 43, yaw, 1).get(0).center()
                + " preflight=" + failure + " lineOfSight=" + n.hasLineOfSight(target);
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void fixedHealthAndLegacyWoundsSurviveDifficultyAndReload(GameTestHelper h){
        Naga n=spawn(h);
        var level=h.getLevel();var server=level.getServer();var difficulty=level.getDifficulty();
        try{
            for(var diff:new Difficulty[]{Difficulty.EASY,Difficulty.NORMAL,Difficulty.HARD}){
                server.setDifficulty(diff,true);
                Naga fresh=NagaEntities.WONDERLAND_NAGA.get().create(level);
                fresh.setNoAi(true);fresh.setPos(n.position());
                fresh.finalizeSpawn(level,level.getCurrentDifficultyAt(n.blockPosition()),MobSpawnType.COMMAND,null,null);
                h.assertTrue(fresh.getMaxHealth()==500&&fresh.getHealth()==500,"New Naga must spawn at 500/500 on "+diff);
                var c=combat(fresh);c.updateBody();
                float threshold=NagaTailState.threshold(diff);
                h.assertTrue(c.hurtPart(fresh.damageSources().generic(),threshold-1,10)&&c.count()==12,
                        "One point below "+threshold+" cannot sever on "+diff);
                fresh.invulnerableTime=0;
                h.assertTrue(c.hurtPart(fresh.damageSources().generic(),threshold+.1F,11)&&c.count()==11,
                        "A section breaks at its own difficulty threshold on "+diff);
                fresh.discard();
            }
        }finally{server.setDifficulty(difficulty,true);}
        var health=n.getAttribute(Attributes.MAX_HEALTH);
        health.setBaseValue(120);
        health.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier("Difficulty Health Boost",80,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION));
        n.setHealth(100);
        CompoundTag old=n.saveWithoutId(new CompoundTag());old.remove("WonderlandNagaHealthV2");
        old.putInt("WonderlandNagaSegments",10);
        var wear=new ListTag();wear.add(FloatTag.valueOf(.35F));old.put("WonderlandNagaDamage",wear);
        n.load(old);
        h.assertTrue(n.getMaxHealth()==500&&n.getHealth()==250&&combat(n).count()==10,
                "A half-health old entity migrates without restoring its missing body");
        var saved=n.saveWithoutId(new CompoundTag());
        h.assertTrue(saved.getList("WonderlandNagaDamage",5).getFloat(0)==.35F,"Structural wear is preserved");
        n.load(saved);
        h.assertTrue(n.getHealth()==250,"A second reload must not re-scale a migrated boss");
        old.remove("Attributes");old.putFloat("Health",60);
        Naga bare=NagaEntities.WONDERLAND_NAGA.get().create(level);bare.load(old);
        h.assertTrue(bare.getHealth()==250&&bare.getMaxHealth()==500,"Old unmodified attributes may be absent from disk");
        bare.discard();n.discard();h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void completeMovesStayGroundedAndRecover(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 4.5); var c = combat(n);
        for (var action : new NagaAction[]{NagaAction.ROAR, NagaAction.BITE, NagaAction.DOUBLE_BITE, NagaAction.TAIL, NagaAction.SCATTER, NagaAction.RESONATE, NagaAction.CHARGE}) {
            var initial = c.poses();
            h.assertTrue(c.start(action), "Preflight rejected " + action);
            for (int tick = 0; tick < action.duration; tick++) {
                c.updateBody();
                h.assertTrue(!c.recovering(), action + " unexpectedly aborted at " + tick);
                h.assertTrue(NagaTerrain.clear(n, c.poses(), true), action + " lost support at " + tick);
            }
            if(c.action()==NagaAction.OBSERVE)for(int tick=0;tick<220&&c.busy();tick++)c.updateBody();
            h.assertTrue(!c.busy(), action + " did not finish");
            h.assertTrue(NagaTerrain.clear(n, c.poses(), true), "Native recovery must end with ground contacts");
        }
        h.assertTrue(cow.getHealth() < 500, "Visible bite must cause real damage");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void blockedActionDoesNotStartOrLiftBody(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 4.5); var c = combat(n);
        var before = c.poses();
        int sequence = c.sequence();
        Vec3 strike = NagaRig.action(before, NagaAction.BITE, 43, 0, 1).get(0).center();
        for (int y = 80; y < 85; y++) h.getLevel().setBlock(BlockPos.containing(strike.x, y, strike.z), Blocks.STONE.defaultBlockState(), 2);
        h.assertTrue(!c.start(NagaAction.BITE), "A blocked bite must fail before starting");
        h.assertTrue(c.poses().equals(before), "Obstacle handling must not raise or rearrange the body");
        h.assertTrue(c.action() == NagaAction.IDLE && c.age() == 0 && c.sequence() == sequence,
                "A rejected action must not publish a new action clock");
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
        for (int i = 0; i < 100; i++) c.updateBody();
        h.assertTrue(!c.busy(), "Interrupt must return to supported idle");
        h.assertTrue(cow.getHealth() == health, "Cancelled attack cannot deal delayed damage");
        h.assertTrue(NagaTerrain.clear(n,c.poses(),true), "Native reaction must recover to a supported body");
        h.assertTrue(c.start(NagaAction.OBSERVE), "Observation can follow a completed recoil");
        c.cancel();
        h.assertTrue(c.action() == NagaAction.STAGGER && c.recovering(),
                "The previous recoil's cancellation guard must not prevent a new action from being interrupted");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void teleportClearsRecoilFlagsAndStartsANewClock(GameTestHelper h) {
        Naga n = spawn(h); var c = combat(n);
        c.stagger();
        c.updateBody();
        h.assertTrue(n.isDazed() && c.recovering(), "Begin with a real interrupted action");
        int sequence = c.sequence();
        n.setPos(n.position().add(16, 0, 0));
        c.updateBody();
        h.assertTrue(c.action() == NagaAction.IDLE && c.age() == 0 && !c.recovering() && !n.isDazed(),
                "Teleport must discard both the controller's recoil and the entity's dazed flag");
        h.assertTrue(c.sequence() > sequence, "Teleport invalidates the old action clock");
        h.assertTrue(c.start(NagaAction.OBSERVE), "A fresh action can begin at the destination");
        c.cancel();
        h.assertTrue(c.action() == NagaAction.STAGGER, "Teleport cannot retain the old cancellation guard");
        n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void loadingAnExistingEntityDiscardsRecoilBeforeTheNextTick(GameTestHelper h) {
        Naga n = spawn(h); var c = combat(n);
        c.stagger();
        c.updateBody();
        int sequence = c.sequence();
        CompoundTag saved = n.saveWithoutId(new CompoundTag());
        n.load(saved);
        h.assertTrue(c.action() == NagaAction.IDLE && c.age() == 0 && !c.recovering() && !n.isDazed(),
                "Entity.load must clear transient recoil immediately, before another AI or body update");
        h.assertTrue(c.sequence() > sequence, "Loading into an existing entity invalidates its old action clock");
        c.updateBody();
        h.assertTrue(NagaTerrain.clear(n, c.poses(), true), "Reload rebuilds a supported body");
        n.discard(); h.succeed();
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
        for (int i = 0; i < NagaAction.BITE.activeEnd && !c.recovering(); i++) c.updateBody();
        h.assertTrue(c.recovering(), "Shield contact must interrupt");
        h.assertTrue(shield.getHealth() == health && !shield.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                "Front shield must absorb damage without stagger");
        shield.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void damageFlinchGraceStillAllowsRealShieldCounter(GameTestHelper h) {
        Naga n=spawn(h); var c=combat(n); Cow cow=target(h,n,4.5);
        h.assertTrue(c.start(NagaAction.BITE),"Initial attack");
        c.onHeadDamage(n.getMaxHealth() * .05F);
        h.assertTrue(c.recovering(),"Initial heavy hit flinches");
        for(int tick=0;tick<NagaAction.STAGGER.duration/2;tick++)c.updateBody();
        h.assertTrue(!c.busy()&&c.restTicks()==0,"Ordinary damage recoil returns control without the long shield punish");
        Zombie shield=EntityType.ZOMBIE.create(h.getLevel());shield.setNoAi(true);
        shield.setPos(n.position().add(0,0,4.5));
        shield.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
        h.getLevel().addFreshEntity(shield);shield.startUsingItem(InteractionHand.OFF_HAND);
        for(int tick=0;tick<8;tick++)shield.tick();
        face(shield,c.poses().get(0).center(),false);
        n.setTarget(shield);cow.discard();
        h.assertTrue(c.start(NagaAction.BITE),"Can retaliate after damage flinch");
        c.onHeadDamage(n.getMaxHealth() * .05F);
        h.assertTrue(c.action()==NagaAction.BITE,"Damage flinches cannot chain indefinitely");
        float health=shield.getHealth();
        for(int tick=0;tick<NagaAction.BITE.activeEnd&&!c.recovering();tick++)c.updateBody();
        h.assertTrue(c.recovering()&&shield.getHealth()==health,"Shield bypasses damage-flinch grace");
        shield.discard();n.discard();h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void survivalPlayerStopsRivalWithdrawalWithoutRewindingTheBite(GameTestHelper h) {
        Naga n = spawn(h);
        var c = combat(n);
        var level = h.getLevel();
        var rival = EntityType.WITHER.create(level);
        rival.setNoAi(true);
        rival.setNoGravity(true);
        rival.setPos(n.position().add(0, 0, 5.5));
        level.addFreshEntity(rival);
        rival.setTarget(n);
        n.setTarget(rival);
        var player = new FakePlayer(level, new GameProfile(java.util.UUID.randomUUID(), "naga-survival"));
        try {
            h.assertTrue(c.start(NagaAction.BITE), "A grounded bite can start against a tagged rival");
            while (c.action() == NagaAction.BITE && c.age() < NagaAction.BITE.lastActiveTick()) c.updateBody();
            h.assertTrue(c.rivalRecoverySteps() == 0, "Withdrawal cannot change the active window");
            for (int i = 0; i < 5; i++) c.updateBody();
            int steps = c.rivalRecoverySteps();
            h.assertTrue(c.action() == NagaAction.BITE && steps > 0, "A mutual Boss duel may step away during recovery");
            int age = c.age();
            player.setPos(n.position().add(12, 0, 0));
            level.addNewPlayer(player);
            h.assertTrue(level.players().contains(player) && !player.isCreative() && !player.isSpectator(),
                    "Register a survival participant in the arena");
            c.updateBody();
            h.assertTrue(c.action() == NagaAction.BITE && c.age() > age, "The current recovery must continue forward");
            while (c.action() == NagaAction.BITE) c.updateBody();
            h.assertTrue(c.action() == NagaAction.IDLE && c.rivalRecoverySteps() == steps,
                    "A nearby survival player stops the withdrawal before the next action");
            h.assertTrue(NagaTerrain.clear(n, c.poses(), true), "Finish in a supported pose");
            h.succeed();
        } finally {
            if (level.players().contains(player)) level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            rival.discard();
            n.discard();
        }
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void survivalPlayerDisarmsAnExposedRivalAmbush(GameTestHelper h) {
        Naga n = spawn(h);
        alreadyOpened(n);
        var c = combat(n);
        var level = h.getLevel();
        int[] contacts = {0};
        var rival = new WitherBoss(EntityType.WITHER, level) {
            @Override public boolean hurt(DamageSource source, float amount) {
                if (source.getEntity() == n) contacts[0]++;
                return false;
            }
        };
        rival.setNoAi(true);
        rival.setNoGravity(true);
        Vec3 start = n.position();
        rival.moveTo(start.x, start.y, start.z + 5.5, 180, 0);
        level.addFreshEntity(rival);
        rival.setYHeadRot(180);
        rival.yBodyRot = 180;
        rival.setTarget(n);
        n.setTarget(rival);
        c.tickDecision();
        h.assertTrue(c.action() == NagaAction.BITE || c.start(NagaAction.BITE), "Start a bite into the rival's front");
        for (int i = 0; i < NagaAction.BITE.duration && c.action() == NagaAction.BITE; i++) c.updateBody();
        h.assertTrue(contacts[0] == 1, "Observe one native frontal refusal");
        n.setPersistenceRequired();
        rival.setPersistenceRequired();
        var home = n.chunkPosition();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            level.setChunkForced(home.x + dx, home.z + dz, true);

        h.runAfterDelay(48, () -> {
            var player = new FakePlayer(level, new GameProfile(java.util.UUID.randomUUID(), "naga-ambush"));
            try {
                h.assertTrue(n.isAlive() && rival.isAlive() && level.getEntity(rival.getUUID()) == rival,
                        "Both opponents must remain loaded through the decision delay");
                rival.setPos(start.add(0, 0, 14));
                rival.setDeltaMovement(Vec3.ZERO);
                rival.setTarget(n);
                n.setTarget(rival);
                c.tickDecision();
                h.assertTrue(c.action() == NagaAction.BURROW && !c.enraged(),
                        "A prolonged refusal permits one non-rage ambush, got " + c.action() + " / " + c.age());
                for (int i = 0; i < NagaAction.BURROW.duration && c.action() == NagaAction.BURROW; i++) c.updateBody();
                awaitAmbush(n);
                h.assertTrue(c.action() == NagaAction.AIR_HUNT, "The guarded rival has a supported ambush route");
                int joinAge = NagaAction.ERUPTION_WARNING + 1;
                for (int i = 0; i < joinAge; i++) c.updateBody();
                h.assertTrue(c.action() == NagaAction.AIR_HUNT && c.age() == joinAge, "Join after eruption, while the arc is committed");
                var landing = c.air().path().end();
                rival.setPos(landing.x, start.y, landing.z);
                player.setPos(start.add(12, 0, 0));
                level.addNewPlayer(player);
                h.assertTrue(level.players().contains(player), "Register a survival participant in the arena");
                int before = contacts[0];
                c.updateBody();
                h.assertTrue(c.action() == NagaAction.AIR_HUNT && c.age() > joinAge, "Continue the exposed motion without rewinding");
                awaitPressureExit(h, n);
                h.assertTrue(contacts[0] == before && !rival.isPassenger(), "An interrupted rival ambush must not grab or slam");
                h.succeed();
            } finally {
                if (level.players().contains(player)) level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                rival.discard();
                n.discard();
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                    level.setChunkForced(home.x + dx, home.z + dz, false);
            }
        });
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void halfHealthAtMeleeRangeDefersTheSecondRoar(GameTestHelper h) {
        Naga n=spawn(h);Cow cow=target(h,n,4.5);alreadyOpened(n);var c=combat(n);
        n.setHealth(n.getMaxHealth()*.49F);
        c.tickDecision();
        h.assertTrue(c.enraged(),"Half health changes pacing immediately");
        h.assertTrue(c.action()!=NagaAction.ROAR&&c.busy(),"A nearby enemy gets an attack or pursuit before the phase announcement");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void burrowAndEmergencePreserveTheArenaFloor(GameTestHelper h) {
        Naga n=spawn(h);Cow cow=target(h,n,10);var c=combat(n);
        BlockPos origin=n.blockPosition();
        h.getLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING).set(true,h.getLevel().getServer());
        burrowToLaunch(h,n,cow);
        int budget=NagaAction.AIR_HUNT.duration+NagaAction.EMERGE.duration+8;
        for(int tick=0;tick<budget;tick++)c.updateBody();
        h.assertTrue(!c.subterranean()&&NagaTerrain.clear(n,c.poses(),true),"Entire body must finish emergence on a safe footprint");
        for(int x=-35;x<=35;x++)for(int z=-35;z<=45;z++)
            h.assertTrue(h.getLevel().getBlockState(origin.offset(x,-1,z)).is(Blocks.STONE),
                    "Emergence cannot destroy the floor, even with mobGriefing enabled");
        h.assertTrue(!n.noPhysics&&!n.isNoGravity(),"Restore ordinary physics on exit");
        cow.discard();n.discard();h.succeed();
    }
    private static void pressureDive(GameTestHelper h,Naga n,LivingEntity attacker){
        var c=combat(n);n.setTarget(attacker);
        float before=n.getHealth();
        for(int i=0;i<3;i++){
            n.invulnerableTime=0;
            h.assertTrue(n.hurt(n.damageSources().mobAttack(attacker),n.getMaxHealth()*.052F),"A real hostile hit must count toward pressure");
        }
        h.assertTrue(before-n.getHealth()>=n.getMaxHealth()*.14F,"The pressure threshold was actually crossed");
        c.tickDecision();
        h.assertTrue(c.enraged()&&c.action()==NagaAction.BURROW,"Burst damage must choose a dive ahead of ordinary pursuit: "+c.action());
        for(int i=0;i<NagaAction.BURROW.duration&&c.action()==NagaAction.BURROW;i++)c.updateBody();
        h.assertTrue(c.action()==NagaAction.SUBMERGED&&c.hidden(),"Whole-body dive must transition into actual concealment");
    }
    private static int awaitAmbush(Naga n){
        var c=combat(n);int waited=0;
        while(c.hidden()&&waited<=NagaAction.SUBMERGED.duration){c.tickDecision();c.updateBody();waited++;}
        return waited;
    }
    private static void awaitPressureExit(GameTestHelper h,Naga n){
        var c=combat(n);
        for(int i=0;i<260&&c.subterranean();i++)c.updateBody();
        h.assertTrue(!c.subterranean()&&!n.isInvisible()&&n.isPickable()&&!n.noPhysics&&!n.isNoGravity()
                &&NagaTerrain.clear(n,c.poses(),true),"Exit must restore the visible, supported, targetable Naga");
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void pressureAmbushDealsTheCompleteGrabSequence(GameTestHelper h){
        Naga n=spawn(h);Cow victim=target(h,n,14);var c=combat(n);
        pressureDive(h,n,victim);
        int waited=awaitAmbush(n);
        var path=c.air().path();
        h.assertTrue(c.action()==NagaAction.AIR_HUNT&&path!=null&&path.height()<=3.5,"Open ground needs a low committed breakout: "+c.air().planStatus());
        h.assertTrue(waited>=36&&waited<NagaAction.SUBMERGED.duration,"The timing planner must wait, then take a good opening");
        int caught=-1,landing=NagaAction.ERUPTION_WARNING+path.flightTicks();
        for(int tick=1;tick<landing;tick++){
            c.updateBody();
            if(victim.getVehicle()==n&&caught<0)caught=tick;
            float expected=caught<0?500:480-5*((tick-caught)/10);
            h.assertTrue(victim.getHealth()==expected,"Unexpected capture/hold clock at "+tick+" HP="+victim.getHealth());
        }
        h.assertTrue(caught>=0&&landing-caught>2*NagaAirAttack.HOLD_INTERVAL,"Score must favor early contact and multiple hold hits");
        float before=victim.getHealth();c.updateBody();
        h.assertTrue(!victim.isPassenger()&&victim.getHealth()==before-40,"The forty-point slam hits exactly once and releases the quarry");
        for(int i=landing;i<NagaAction.AIR_HUNT.duration;i++)c.updateBody();
        var firstExit=c.air().exitTell();
        h.assertTrue(c.action()==NagaAction.REFUGE&&c.hidden()&&firstExit!=null,"A clean grab must choose another concealed exit");
        h.assertTrue(firstExit.subtract(path.end()).horizontalDistance()>=7,"The exit must not be on the slam footprint");
        awaitPressureExit(h,n);
        h.assertTrue(victim.getHealth()==before-40,"Refuge exits cannot generate a duplicate attack");
        System.out.println("NAGA_AMBUSH wait="+waited+" capture="+caught+" landing="+landing+" damage="+(500-victim.getHealth()));
        victim.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void blockedRefugeReroutesWithoutAnotherSlam(GameTestHelper h){
        Naga n=spawn(h);Cow victim=target(h,n,14);var c=combat(n);
        pressureDive(h,n,victim);awaitAmbush(n);
        for(int i=0;i<NagaAction.AIR_HUNT.duration&&c.action()==NagaAction.AIR_HUNT;i++)c.updateBody();
        Vec3 warned=c.air().exitTell();
        h.assertTrue(c.action()==NagaAction.REFUGE&&warned!=null,"A completed grab must advertise a refuge");
        float health=victim.getHealth();
        BlockPos center=BlockPos.containing(warned);
        for(var p:BlockPos.betweenClosed(center.offset(-2,0,-2),center.offset(2,5,2)))
            h.getLevel().setBlock(p,Blocks.STONE.defaultBlockState(),2);
        for(int i=0;i<NagaAction.REFUGE.duration+3&&c.action()==NagaAction.REFUGE
                &&warned.equals(c.air().exitTell());i++)c.updateBody();
        Vec3 alternate=c.air().exitTell();
        h.assertTrue(alternate!=null&&alternate.subtract(warned).horizontalDistance()>3,"The sealed warning must not become a visible exit");
        awaitPressureExit(h,n);
        h.assertTrue(victim.getHealth()==health&&h.getLevel().getBlockState(center).is(Blocks.STONE),"No replayed impact or block removal");
        victim.discard();n.discard();h.succeed();
    }

    @GameTest(template="empty",timeoutTicks=180)
    public static void aerialInterceptGrabsLowUsualAndHighQuarries(GameTestHelper h){
        Naga n=spawn(h);var c=combat(n);Vec3 home=n.position();
        for(int elevation:new int[]{34,5,10,29}){
            Cow victim=target(h,n,16);victim.setNoGravity(true);victim.setPos(home.add(0,elevation,16));
            if(elevation>30){
                h.assertTrue(!c.start(NagaAction.BURROW),"An unreachable quarry must not waste a committed dive");
                victim.discard();continue;
            }
            h.assertTrue(c.start(NagaAction.BURROW),"Reachable quarry at "+elevation+": "+c.air().planStatus());
            for(int i=0;i<NagaAction.BURROW.duration;i++)c.updateBody();
            var path=c.air().path();
            h.assertTrue(path!=null&&c.action()==NagaAction.AIR_HUNT&&Math.abs(path.rise()-elevation)<3,
                    "The route must scale to the target at "+elevation+": "+c.air().planStatus());
            boolean caught=false;
            for(int i=0;i<path.impactAge();i++){
                c.updateBody();caught|=c.air().isCaptured(victim);
            }
            h.assertTrue(caught&&!victim.isPassenger()&&victim.getHealth()<=440&&victim.getY()<home.y+1,
                    "The awake world target at "+elevation+" must be caught, slammed and put back on the floor");
            awaitPressureExit(h,n);
            victim.discard();n.moveTo(home.x,home.y,home.z,0,0);c.updateBody();
        }
        n.discard();h.succeed();
    }

    @GameTest(template="empty",timeoutTicks=160)
    public static void pressureSlamCanReachAHeavyBodyWithoutCarryingIt(GameTestHelper h){
        Naga n=spawn(h);var c=combat(n);
        var heavy=EntityType.SLIME.create(h.getLevel());
        heavy.setNoAi(true);heavy.setSize(7,true);
        heavy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);heavy.setHealth(500);
        heavy.setPos(n.position().add(0,0,14));h.getLevel().addFreshEntity(heavy);heavy.setTarget(n);
        pressureDive(h,n,heavy);awaitAmbush(n);
        h.assertTrue(c.action()==NagaAction.AIR_HUNT,"A flat, close heavy target admits a short slam");
        int impact=c.air().path().impactAge();
        for(int i=1;i<=impact;i++){
            c.updateBody();h.assertTrue(!heavy.isPassenger(),"The heavy target must never be carried");
            heavy.invulnerableTime=Math.max(0,heavy.invulnerableTime-1);
        }
        h.assertTrue(heavy.getHealth()==440&&c.air().contactResult().equals("direct")&&c.air().slamResult().equals("hit"),
                "The heavy target must take both independent impacts: "+heavy.getHealth());
        while(c.action()==NagaAction.AIR_HUNT)c.updateBody();
        Vec3 first=c.air().exitTell();
        h.assertTrue(c.action()==NagaAction.REFUGE&&first!=null,"A heavy quarry still gets an advertised exit");
        heavy.setPos(first);heavy.setDeltaMovement(Vec3.ZERO);
        for(int i=0;i<=NagaAction.REFUGE.duration;i++)c.updateBody();
        Vec3 second=c.air().exitTell();
        h.assertTrue(c.action()==NagaAction.REFUGE&&c.age()==0&&second!=null
                &&second.subtract(first).horizontalDistance()>=6,"A threatened exit restarts the tell while still completely concealed");
        heavy.setPos(second);heavy.setDeltaMovement(Vec3.ZERO);
        for(int i=0;i<NagaAction.REFUGE.duration;i++){
            c.updateBody();
            h.assertTrue(c.hidden()&&second.equals(c.air().exitTell()),"The second warning must run its full length");
        }
        c.updateBody();
        h.assertTrue(c.action()==NagaAction.EMERGE,"A pursuer cannot force endless safety reroutes");
        heavy.setPos(first); // This test exercises the concealed warning, not the visible retreat.
        awaitPressureExit(h,n);
        h.assertTrue(heavy.getHealth()==440,"Neither exit can replay the slam");
        heavy.discard();n.discard();h.succeed();
    }

    @GameTest(template="empty",timeoutTicks=180)
    public static void enragedExitRetractsInPlaceAndOnlyReeruptsOnce(GameTestHelper h){
        Naga n=spawn(h);Cow victim=target(h,n,14);var c=combat(n);victim.setTarget(n);
        pressureDive(h,n,victim);awaitAmbush(n);
        int[] slams={0};
        c.observeHits(hit->{if(hit.victim()==victim&&hit.kind()==NagaHit.Kind.SLAM)slams[0]++;});
        for(int i=0;i<NagaAction.AIR_HUNT.duration&&c.action()==NagaAction.AIR_HUNT;i++)c.updateBody();
        for(int i=0;i<25&&c.action()==NagaAction.REFUGE;i++)c.updateBody();
        h.assertTrue(c.action()==NagaAction.EMERGE&&slams[0]==1,"First slam must release before the planned exit");
        Vec3 tell=c.air().exitTell();
        victim.setPos(tell.add(2,0,0));victim.setDeltaMovement(Vec3.ZERO);
        for(int i=0;i<NagaAction.EMERGE.duration&&c.action()==NagaAction.EMERGE;i++)c.updateBody();
        h.assertTrue(c.action()==NagaAction.RETRACT_EXIT&&c.headExposed(),"A close pursuer forces a visible retreat: "+c.action());
        float before=victim.getHealth();
        int frames=0;
        for(;frames<NagaAction.RETRACT_EXIT.duration&&c.action()==NagaAction.RETRACT_EXIT;frames++){
            var previous=c.poses();c.updateBody();
            if(c.action()==NagaAction.RETRACT_EXIT)for(int part=0;part<previous.size();part++)
                h.assertTrue(previous.get(part).center().distanceTo(c.poses().get(part).center())<=2.2,"No snap in retreat");
            h.assertTrue(victim.getHealth()==before&&!victim.isPassenger(),"No replayed slam while retreating");
        }
        h.assertTrue(frames>0&&c.action()==NagaAction.AIR_HUNT&&c.age()==0&&!c.headExposed(),
                "Second flight starts only after burial: "+c.action()+" "+c.air().planStatus());
        for(int i=1;i<NagaAction.ERUPTION_WARNING;i++){
            c.updateBody();
            h.assertTrue(victim.getHealth()==before,"Second impact cannot precede the full warning");
        }
        for(int i=0;i<NagaAction.AIR_HUNT.duration&&c.action()==NagaAction.AIR_HUNT;i++)c.updateBody();
        h.assertTrue(slams[0]==2,"The second flight has a fresh slam ledger: "+slams[0]);
        for(int i=0;i<25&&c.action()==NagaAction.REFUGE;i++)c.updateBody();
        if(c.action()==NagaAction.EMERGE&&c.air().exitTell()!=null)victim.setPos(c.air().exitTell().add(2,0,0));
        for(int i=0;i<130&&c.subterranean();i++){
            c.updateBody();h.assertTrue(c.action()!=NagaAction.RETRACT_EXIT&&c.action()!=NagaAction.AIR_HUNT,"No third leap");
        }
        h.assertTrue(!c.subterranean()&&NagaTerrain.clear(n,c.poses(),true),"The second exit restores ground combat");
        victim.discard();n.discard();h.succeed();
    }

    @GameTest(template="empty",timeoutTicks=160)
    public static void pressureWaitTimesOutWithoutInvisibleHitboxesOrWallDamage(GameTestHelper h){
        Naga n=spawn(h);Cow victim=target(h,n,23);var c=combat(n);
        pressureDive(h,n,victim);
        BlockPos cell=victim.blockPosition();
        for(var p:BlockPos.betweenClosed(cell.offset(-2,0,-2),cell.offset(2,5,2)))
            if(p.getX()!=cell.getX()||p.getZ()!=cell.getZ()||p.getY()>=cell.getY()+2)
                h.getLevel().setBlock(p,Blocks.STONE.defaultBlockState(),2);
        h.assertTrue(n.isInvisible()&&!n.isPickable(),"The underground model and parent hitbox must disappear");
        h.assertTrue(java.util.Arrays.stream(n.getParts()).allMatch(p->p.getBbWidth()==0),"The full multipart hitbox must be inactive");
        float health=n.getHealth();n.invulnerableTime=0;
        h.assertTrue(!n.hurt(n.damageSources().mobAttack(victim),20)&&n.getHealth()==health,"No direct damage to the hidden boss");
        h.assertTrue(!c.hurtPart(n.damageSources().mobAttack(victim),20,0),"No hits on an underground vertebra");
        h.assertTrue(awaitAmbush(n)==NagaAction.SUBMERGED.duration&&c.action()==NagaAction.EMERGE,
                "With no line of attack, underground wait must end at exactly 200 ticks: "+c.air().planStatus());
        awaitPressureExit(h,n);
        h.assertTrue(victim.getHealth()==500,"Timeout cannot hurt the sealed quarry");
        victim.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void lateShieldStopsAPressureAmbush(GameTestHelper h){
        Naga n=spawn(h);var c=combat(n);
        Zombie guard=shieldTarget(h,n,0,14);
        guard.stopUsingItem();pressureDive(h,n,guard);awaitAmbush(n);
        h.assertTrue(c.action()==NagaAction.AIR_HUNT,"Shield was down when the route was selected");
        guard.startUsingItem(InteractionHand.OFF_HAND);
        for(int i=0;i<6;i++)guard.tick();
        face(guard,c.air().path().start(),false);
        float before=guard.getHealth();
        for(int i=0;i<80&&!c.air().countered();i++)c.updateBody();
        h.assertTrue(c.air().countered()&&!guard.isPassenger()&&guard.getHealth()==before,"A guard raised during the tell still stops the combo");
        guard.setTarget(n);
        for(int i=0;i<250&&c.subterranean();i++){
            if(c.action()==NagaAction.EMERGE){
                var head=c.poses().get(0).center();
                guard.setPos(head.x+2,80,head.z);
            }
            c.updateBody();
            h.assertTrue(c.action()!=NagaAction.RETRACT_EXIT,"A shield counter cannot be escaped with a second leap");
        }
        awaitPressureExit(h,n);
        h.assertTrue(guard.getHealth()==before,"A blocked ambush must not apply slam damage later");
        guard.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void pressureFlightAbortsWhenItsCommittedArcBecomesBlocked(GameTestHelper h){
        Naga n=spawn(h);Cow victim=target(h,n,14);var c=combat(n);
        pressureDive(h,n,victim);awaitAmbush(n);
        h.assertTrue(c.action()==NagaAction.AIR_HUNT,"Open runway is initially legal");
        var spot=BlockPos.containing(c.air().path().start());
        for(var p:BlockPos.betweenClosed(spot.offset(-1,-1,-1),spot.offset(1,4,1)))
            h.getLevel().setBlock(p,Blocks.STONE.defaultBlockState(),2);
        awaitPressureExit(h,n);
        h.assertTrue(h.getLevel().getBlockState(spot).is(Blocks.STONE)&&victim.getHealth()==500,
                "A new pillar must be respected instead of destroyed or attacked through");
        victim.discard();n.discard();h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void severingPersistsAndRemovesHitboxes(GameTestHelper h) {
        Naga n = spawn(h); var c = combat(n);
        n.invulnerableTime = 0;
        h.assertTrue(c.hurtPart(n.damageSources().generic(), NagaTailState.threshold(h.getLevel().getDifficulty())+1, 8), "Body hit accepted");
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
        c.hurtPart(n.damageSources().generic(), NagaTailState.threshold(h.getLevel().getDifficulty())+1, 3);
        h.assertTrue(c.count() == 3, "Neck sever must shorten the body");
        h.assertTrue(c.dismembered()&&!c.busy(),"Severed Naga cannot attack or resume navigation");
        var pieces=h.getLevel().getEntitiesOfClass(NagaRemnant.class,n.getBoundingBox().inflate(48))
                .stream().filter(p->n.getUUID().equals(p.encounter())).toList();
        h.assertTrue(pieces.size()==2,"Both head and tail survive as independent pieces");
        h.assertTrue(pieces.stream().noneMatch(p->p.doHurtTarget(n)),"No remnant can attack");
        pieces.forEach(p->p.die(n.damageSources().genericKill()));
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
    @GameTest(template = "empty", timeoutTicks = 160)
    public static void rearTargetUsesTheTailSideThatActuallyConnects(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 4.5); var c = combat(n);
        alreadyOpened(n);
        Vec3 contact = NagaRig.action(c.poses(), NagaAction.TAIL, 39, 0, -1).get(11).center();
        cow.setPos(contact.x, n.getY(), contact.z);
        h.assertTrue(c.start(NagaAction.TAIL), "Native whole-body tail strike must start");
        for (int i = 0; i < NagaAction.TAIL.duration; i++) c.updateBody();
        h.assertTrue(cow.getHealth() >= 500 - NagaAction.TAIL.damage && cow.getHealth() < 500, "The source tail path must actually hit once");
        Vec3 launch=cow.getDeltaMovement(), landed=cow.position();
        h.assertTrue(launch.horizontalDistance()>2,"An open sweep has real launch speed");
        for(int i=0;i<3;i++)cow.move(MoverType.SELF,launch.scale(Math.pow(.84,i)));
        h.assertTrue(cow.position().subtract(landed).horizontalDistance()>7&&!cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                "Open ground throws the target but cannot give a wall stagger");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=120)
    public static void tailLaunchStaggersOnlyOnActualWallAndRespectsResistance(GameTestHelper h){
        Naga n=spawn(h);Cow victim=target(h,n,5), resistant=target(h,n,5);var c=combat(n);
        resistant.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        alreadyOpened(n);n.setTarget(victim);
        Vec3 contact=NagaRig.action(c.poses(),NagaAction.TAIL,39,0,-1).get(11).center();
        victim.setPos(contact.x,n.getY(),contact.z);resistant.setPos(victim.position());
        h.assertTrue(c.start(NagaAction.TAIL),"Sweep starts on a supported whole-body path");
        for(int i=0;i<67&&victim.getHealth()==500;i++)c.updateBody();
        Vec3 push=victim.getDeltaMovement();
        h.assertTrue(victim.getHealth()<500&&push.horizontalDistance()>2&&!victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                "Tail contact launches but does not yet stagger");
        h.assertTrue(resistant.getHealth()<500&&resistant.getDeltaMovement().horizontalDistance()<.1,
                "Fully resistant targets take the hit without a launch");
        resistant.discard();
        Vec3 wall=victim.position().add(push.multiply(1,0,1).normalize().scale(2.45));
        BlockPos cell=BlockPos.containing(wall);
        boolean x=Math.abs(push.x)>Math.abs(push.z);
        for(int across=-4;across<=4;across++)for(int y=0;y<5;y++)
            h.getLevel().setBlock(cell.offset(x?0:across,y,x?across:0),Blocks.BEDROCK.defaultBlockState(),2);
        victim.move(MoverType.SELF,push);
        if(!victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN))victim.move(MoverType.SELF,push.scale(.84));
        var effect=victim.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        h.assertTrue(effect!=null&&effect.getDuration()==32&&victim.horizontalCollision,"A side-wall impact staggers once");
        var source=n.damageSources().mobAttack(victim);
        h.assertTrue(!n.hurt(source,2)&&c.staggerCountersDenied()==1,"Wall stagger closes immediate melee retaliation");
        victim.discard();n.discard();h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 180)
    public static void resonanceRequiresALandedScaleNearTheTarget(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 8); var c = combat(n);
        alreadyOpened(n);
        h.assertTrue(c.start(NagaAction.SCATTER), "Scatter must start");
        for (int i = 0; i < NagaAction.SCATTER.duration; i++) c.updateBody();
        var scales = h.getLevel().getEntitiesOfClass(ResonantScale.class, n.getBoundingBox().inflate(45));
        h.assertTrue(scales.size() == 5 && scales.stream().noneMatch(ResonantScale::readyForResonance), "Flying scales are not ready");
        for (int i = 0; i < 65; i++) for (var scale : scales) scale.tick();
        h.assertTrue(scales.stream().allMatch(ResonantScale::readyForResonance), "Scales must land before selection");
        cow.setPos(n.position().add(0, 0, 27));
        for (int i = 0; i < 40; i++) c.tickDecision();
        h.assertTrue(c.action() != NagaAction.RESONATE, "Distant spent ground must not consume a resonance action");
        c.cancel();
        for (int i = 0; i < 110 && c.busy(); i++) c.updateBody();
        cow.setPos(n.position().add(0, 0, 8));
        for (int i = 0; i < 60 && !c.busy(); i++) c.tickDecision();
        h.assertTrue(c.action() == NagaAction.RESONATE || c.action().locomotion() || c.action() == NagaAction.BITE
                        ||c.subterranean()||c.action()==NagaAction.OBSERVE||c.action().turning(),
                "Target near landed scales may be pressured by a flank, real bite or resonance");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void closeBlindSpotRequestsANewPosition(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 0); var c = combat(n);
        alreadyOpened(n);
        cow.setPos(n.position().add(-3.5, 0, -1));
        for (int i = 0; i < 45 && !c.busy(); i++) c.tickDecision();
        h.assertTrue(c.busy() || !n.getNavigation().isDone(), "A close blind spot must attack or reposition, never idle indefinitely");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void openingRoarIsFirstAndPersistsAcrossTargetsAndReload(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 10); var c = combat(n);
        c.tickDecision();
        h.assertTrue(c.action() == NagaAction.ROAR, "First encounter must telegraph a roar before choosing attacks");
        for (int i = 0; i < NagaAction.ROAR.duration; i++) c.updateBody();
        h.assertTrue(cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && cow.hasEffect(MobEffects.WEAKNESS) && cow.getHealth() == 488,
                "The opening wave deals exactly twelve damage and weakens the target: " + cow.getHealth());
        h.assertTrue(c.restTicks() == 0, "Roar should flow straight into the next move");
        CompoundTag tag = new CompoundTag(); c.saveTail(tag); c.loadTail(tag); c.updateBody();
        Cow replacement = target(h, n, 12);
        for (int i = 0; i < 80 && !c.busy(); i++) c.tickDecision();
        h.assertTrue(c.action() != NagaAction.ROAR, "Reloading or switching target must not replay the opening");
        cow.discard(); replacement.discard(); n.discard(); h.succeed();
    }
    private static Zombie shieldTarget(GameTestHelper h, Naga n, double x, double z) {
        Zombie shield = EntityType.ZOMBIE.create(h.getLevel());
        shield.setNoAi(true); shield.setPos(n.position().add(x, 0, z));
        shield.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
        shield.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        h.getLevel().addFreshEntity(shield);
        shield.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 8; i++) shield.tick();
        shield.clearFire(); shield.setHealth(shield.getMaxHealth());
        return shield;
    }
    private static void face(Zombie shield, Vec3 source, boolean away) {
        Vec3 delta = source.subtract(shield.position());
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z)) + (away ? 180 : 0);
        shield.setYRot(yaw); shield.setYHeadRot(yaw); shield.yBodyRot = yaw;
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void teleportAndReloadCancelRoarWithAValidNetworkClock(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 10); var c = combat(n);
        h.assertTrue(c.start(NagaAction.ROAR), "Roar starts");
        for (int i = 0; i < 16; i++) c.updateBody();
        CompoundTag saved = new CompoundTag(); c.saveTail(saved);
        n.setPos(n.position().add(16, 0, 0)); c.updateBody();
        h.assertTrue(c.action() == NagaAction.IDLE && c.age() == 0, "Teleport must not transmit IDLE with a stale roar age");
        c.loadTail(saved); c.updateBody();
        h.assertTrue(c.action() == NagaAction.IDLE && c.age() == 0, "Reload clears transient action clock");
        for (int i = 0; i < 100; i++) c.updateBody();
        h.assertTrue(!cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Cancelled source cannot release a delayed wave");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void roarUsesRealShieldFacingAndWallOcclusion(GameTestHelper h) {
        Naga n = spawn(h); var c = combat(n);
        Zombie front = shieldTarget(h, n, -3, 10), back = shieldTarget(h, n, 3, 10);
        Cow covered = target(h, n, 12);
        h.assertTrue(c.start(NagaAction.ROAR), "Roar preflight" + explainRoar(n));
        for (int i = 0; i < NagaAction.ROAR.eventTick(); i++) c.updateBody();
        h.assertTrue(c.roarOrigin().equals(NagaRoar.mouth(c.poses().get(0))), "The original visual still starts at the mouth");
        Vec3 origin=c.roarHitOrigin();
        face(front, origin, false); face(back, origin, true);
        Cow rear=target(h,n,12), high=target(h,n,12), far=target(h,n,30);
        rear.setPos(origin.x,80,origin.z-29);
        high.setPos(origin.add(6,NagaRoar.HEIGHT+2,0));
        far.setPos(origin.x-35,80,origin.z);
        Vec3 wall = origin.lerp(covered.getBoundingBox().getCenter(), .85);
        for (int x = -1; x <= 1; x++) for (int y = 80; y < 94; y++)
            h.getLevel().setBlock(new BlockPos((int)Math.floor(wall.x) + x, y, (int)Math.floor(wall.z)),
                    Blocks.STONE.defaultBlockState(), 2);
        for (int i = 0; i < NagaRoar.WAVE_TICKS - 2; i++) c.updateBody();
        h.assertTrue(rear.getHealth()==500,"The 29-block target must not be hit while the ring is still at 28");
        for (int i = 0; i < 2; i++) c.updateBody();
        h.assertTrue(!c.recovering(), "A correctly blocked roar does not stun the boss");
        h.assertTrue(front.isBlocking() && !front.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Front shield absorbs the pressure");
        h.assertTrue(back.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "A backwards shield cannot absorb pressure");
        h.assertTrue(!covered.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Solid cover must stop the roar");
        h.assertTrue(front.getHealth() == front.getMaxHealth() && !front.hasEffect(MobEffects.WEAKNESS)
                && back.getHealth() < back.getMaxHealth() && back.hasEffect(MobEffects.WEAKNESS),
                "A real shield denies both damage and weakness; turning it away does not");
        h.assertTrue(covered.getHealth() == 500,"Solid cover also denies damage");
        h.assertTrue(rear.getHealth()==488&&rear.hasEffect(MobEffects.WEAKNESS),"The wave reaches 29 blocks behind the Naga too");
        h.assertTrue(high.getHealth()==500&&far.getHealth()==500,"Neither a high flyer nor a target beyond the ring is hit");
        var effect = back.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        int duration = effect.getDuration();
        for (int i = 0; i < 8; i++) c.updateBody();
        h.assertTrue(back.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() == duration, "Echoes must not reapply flinch");
        for (var victim : new LivingEntity[]{front, back, covered, rear, high, far}) victim.discard();
        n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void interruptedRoarDoesNotReleaseAndHalfHealthAnnouncesOnce(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 10); var c = combat(n);
        h.assertTrue(c.start(NagaAction.ROAR), "Roar starts");
        for (int i = 0; i < 16; i++) c.updateBody();
        c.onHeadDamage(n.getMaxHealth());
        for (int i = 0; i < 120; i++) c.updateBody();
        h.assertTrue(!cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Interrupted inhale cannot create a delayed roar");
        n.setHealth(n.getMaxHealth() * .49F);
        for (int i = 0; i < 80 && !c.busy(); i++) c.tickDecision();
        h.assertTrue(c.action() == NagaAction.ROAR && c.enraged(), "Half health must announce the new pacing");
        for (int i = 0; i < NagaAction.ROAR.duration; i++) c.updateBody();
        CompoundTag saved = new CompoundTag(); c.saveTail(saved); c.loadTail(saved); c.updateBody();
        for (int i = 0; i < 90 && !c.busy(); i++) c.tickDecision();
        h.assertTrue(c.enraged() && c.action() != NagaAction.ROAR, "Enrage and its one-time announcement persist");
        cow.discard(); n.discard(); h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void biteTracksAnticipationThenCommitsAndCanBeDodged(GameTestHelper h) {
        Naga n=spawn(h); Cow cow=target(h,n,5.5); var c=combat(n);
        h.assertTrue(c.start(NagaAction.BITE),"Probe bite starts");
        for(int i=0;i<7;i++)c.updateBody();
        Vec3 firstAim=c.aim();
        cow.setPos(cow.position().add(1.2,0,0));
        for(int i=0;i<11;i++)c.updateBody();
        h.assertTrue(c.aim().distanceTo(firstAim)>.2,"Windup should respond to the hunter");
        Vec3 locked=c.aim();
        cow.setPos(cow.position().add(12,0,0));
        for(int i=0;i<90;i++)c.updateBody();
        h.assertTrue(c.aim().distanceTo(locked)<.001,"Contact must not magnetically follow a dodge");
        h.assertTrue(cow.getHealth()==500,"A committed bite must miss a lateral dodge");
        h.assertTrue(c.restTicks()==0,"Whiff recovers through its animation without an idle hold");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void doubleBiteHasExactlyTwoContactsAndNativeForwardRecovery(GameTestHelper h) {
        Naga n=spawn(h);Cow cow=target(h,n,5.5);var c=combat(n);
        n.setHealth(400);
        h.assertTrue(c.start(NagaAction.DOUBLE_BITE),"Double bite starts");
        for(int i=0;i<NagaAction.DOUBLE_BITE.duration;i++){cow.invulnerableTime=0;c.updateBody();}
        h.assertTrue(cow.getHealth()==460&&n.getHealth()==416,"Two separate coil bites heal eight each after twenty real damage");
        h.assertTrue(c.start(NagaAction.BITE),"Next probe starts");
        for(int i=0;i<30;i++)c.updateBody();
        c.stagger();
        h.assertTrue(c.action()==NagaAction.STAGGER&&c.age()==0,"Interrupt switches to a source recoil");
        float health=cow.getHealth();
        for(int i=0;i<20;i++){c.updateBody();h.assertTrue(c.age()==i+1,"Reaction clock must advance, never rewind");}
        h.assertTrue(cow.getHealth()==health,"Recoil cannot retain bite damage");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=120)
    public static void travellingBiteHealsActualHealthLossButNotAbsorption(GameTestHelper h){
        Naga n=spawn(h);Cow victim=target(h,n,30);var c=combat(n);alreadyOpened(n);
        c.tickDecision();
        h.assertTrue(c.action()==NagaAction.ADVANCE,"The long target should start a travelling stance");
        for(int i=0;i<14;i++)c.updateBody();
        Vec3 at=n.position().add(NagaRig.forward(c.facing()).scale(5));
        victim.setPos(at);victim.getAttribute(Attributes.ARMOR).setBaseValue(18);
        n.setHealth(400);
        h.assertTrue(c.start(NagaAction.BITE),"Travelling bite uses the live stance");
        for(int i=0;i<NagaAction.BITE.duration;i++)c.updateBody();
        float loss=500-victim.getHealth();
        h.assertTrue(loss>0&&loss<20&&Math.abs(n.getHealth()-(400+loss*.4F))<.01,
                "Armor-reduced real damage pays the travelling bite's heal: "+loss+" / "+n.getHealth());
        float before=n.getHealth();victim.setAbsorptionAmount(30);victim.invulnerableTime=0;victim.setPos(at);
        h.assertTrue(c.start(NagaAction.BITE),"Second travelling bite starts");
        for(int i=0;i<NagaAction.BITE.duration;i++)c.updateBody();
        h.assertTrue(victim.getAbsorptionAmount()<30&&n.getHealth()==before,"Absorption cannot feed the bite");
        victim.discard();n.discard();h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void breakingTwoScalesDuringTheCallBackfiresWithoutDetonating(GameTestHelper h) {
        Naga n=spawn(h);Cow cow=target(h,n,9);var c=combat(n);
        h.assertTrue(c.start(NagaAction.SCATTER),"Scatter starts");
        for(int i=0;i<NagaAction.SCATTER.duration;i++)c.updateBody();
        var scales=h.getLevel().getEntitiesOfClass(ResonantScale.class,n.getBoundingBox().inflate(45));
        h.assertTrue(scales.size()==5,"Five destructible scales form the crescent");
        for(int i=0;i<70;i++)for(var scale:scales)scale.tick();
        h.assertTrue(c.start(NagaAction.RESONATE),"Call starts");
        for(int i=0;i<10;i++)c.updateBody();
        for(int i=0;i<2;i++)h.assertTrue(scales.get(i).hurt(cow.damageSources().generic(),1),"Scale breaks");
        for(int i=0;i<20&&!c.recovering();i++)c.updateBody();
        h.assertTrue(c.action()==NagaAction.STAGGER&&c.recovering(),"Breaking the chorus must expose the head");
        h.assertTrue(scales.stream().filter(ResonantScale::isAlive).allMatch(s->s.fuse()<0),"Backfire cannot leave armed hazards");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=120)
    public static void tailEndsInObservationWithoutAFacingSnap(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,9);var c=combat(n);
        h.assertTrue(c.start(NagaAction.TAIL),"Tail starts");
        for(int i=0;i<NagaAction.TAIL.duration-1;i++)c.updateBody();
        var last=c.poses();c.updateBody();
        h.assertTrue(c.action()==NagaAction.OBSERVE,"Tail must enter target observation");
        h.assertTrue(last.get(0).center().distanceTo(c.poses().get(0).center())<.01,"Native ending cannot pull head across the body");
        h.assertTrue(!c.start(NagaAction.SCATTER),"Observation cannot be skipped by the next attack");
        float observedFacing=c.facing();
        for(int i=0;i<8;i++){
            var before=c.poses();c.updateBody();
            for(int p=0;p<c.poses().size();p++)
                h.assertTrue(before.get(p).center().distanceTo(c.poses().get(p).center())<3.01,"Observation cannot snap the tail");
            h.assertTrue(c.facing()==observedFacing,"Observation cannot spin the neutral body");
        }
        h.assertTrue(c.action()==NagaAction.IDLE&&c.restTicks()==0,"Tail follow-up must not force a long turn or idle");
        c.tickDecision();
        h.assertTrue(c.action()!=NagaAction.IDLE,"Next decision must go straight into pursuit or an attack");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void nativeLeftAndRightTurnsRecoverWithoutAnEndpointSnap(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,8);var c=combat(n);
        for(var action:new NagaAction[]{NagaAction.TURN_LEFT,NagaAction.TURN_RIGHT}){
            float facing=c.facing();Vec3 root=c.anchor();
            h.assertTrue(c.start(action),"Source turn must preflight on flat ground: "+action);
            for(int tick=1;tick<action.duration;tick++){
                if(tick==70)cow.setPos(n.position().add(-25,0,-20));
                c.tickDecision();c.updateBody();
                h.assertTrue(!c.recovering(),"Native turn cannot cancel on flat terrain at "+tick);
                h.assertTrue(c.facing()==facing,"Target motion must not steer a committed turn");
            }
            var before=c.poses();c.updateBody();
            h.assertTrue(c.action()==NagaAction.IDLE,"Turn finishes");
            h.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(c.facing()-facing)-NagaSourceMotion.endYaw(action))<.001,
                    "Finished yaw must come from the source endpoint");
            h.assertTrue(root.distanceTo(c.anchor())>1,"Native root motion must survive");
            for(int p=0;p<c.poses().size();p++)
                h.assertTrue(before.get(p).center().distanceTo(c.poses().get(p).center())<.25,"Turn-to-idle snap");
            before=c.poses();c.updateBody();
            for(int p=0;p<c.poses().size();p++)
                h.assertTrue(before.get(p).center().distanceTo(c.poses().get(p).center())<.25,"First idle tick snap");
        }
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void groundPursuitSkipsCoilingAndNativeTurnSurvivesTargetLoss(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,8);alreadyOpened(n);var c=combat(n);
        cow.setPos(c.anchor().add(NagaRig.forward(-135).scale(16)).add(0,0,0));
        c.tickDecision();
        h.assertTrue(c.action()==NagaAction.ADVANCE,"An open route starts continuous travel, not a seven-second coil turn");
        c.cancel();
        h.assertTrue(c.start(NagaAction.TURN_LEFT),"Native left turn remains available when explicitly committed");
        for(int i=0;i<60;i++)c.updateBody();
        n.setTarget(null);
        for(int i=60;i<144;i++){c.tickDecision();c.updateBody();}
        h.assertTrue(c.action()==NagaAction.IDLE&&!c.recovering(),"Losing a target must finish an ordinary turn, not create a damage recoil");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=120)
    public static void brokenScaleDropsExactlyOneTwilightForestNagaScale(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,8);
        ResonantScale scale=NagaEntities.SCALE.get().create(h.getLevel());
        scale.setOwner(n);scale.setPos(cow.position());h.getLevel().addFreshEntity(scale);
        h.assertTrue(scale.getItem().is(TFItems.NAGA_SCALE.get()),"Scale references the existing Twilight Forest reward");
        var legacy=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                new net.minecraft.resources.ResourceLocation(TwilightWonderland.MOD_ID,"resonant_scale"));
        // Old worlds keep a remapped alias; it must resolve to TF's item, never a separate item.
        h.assertTrue(legacy==null||legacy==Items.AIR||legacy==TFItems.NAGA_SCALE.get(),
                "The old ID may only alias the original Twilight Forest item");
        h.assertTrue(new net.minecraft.resources.ResourceLocation("twilightforest","naga_scale").equals(
                net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(TFItems.NAGA_SCALE.get())),
                "The canonical item ID remains twilightforest:naga_scale");
        h.assertTrue(scale.hurt(cow.damageSources().generic(),1),"Scale breaks");
        h.assertTrue(!scale.hurt(cow.damageSources().generic(),1),"Removed scale cannot drop twice");
        var drops=h.getLevel().getEntitiesOfClass(ItemEntity.class,cow.getBoundingBox().inflate(3))
                .stream().filter(e->e.getItem().is(TFItems.NAGA_SCALE.get())).toList();
        h.assertTrue(drops.size()==1&&drops.get(0).getItem().getCount()==1,"Exactly one existing Twilight Forest naga_scale");
        drops.forEach(Entity::discard);cow.discard();n.discard();h.succeed();
    }
    private static void burrowToLaunch(GameTestHelper h,Naga n,Cow target){
        var c=combat(n);target.setNoGravity(true);target.setPos(n.position().add(0,12,16));
        h.assertTrue(c.start(NagaAction.BURROW),"Aerial path must be available");
        for(int i=0;i<NagaAction.BURROW.duration;i++)c.updateBody();
        h.assertTrue(c.action()==NagaAction.AIR_HUNT&&c.air().path()!=null,"Dive transitions into planned eruption");
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void aerialSweepCapturesMultipleBodiesAndSlamsOnce(GameTestHelper h){
        Naga n=spawn(h);Cow a=target(h,n,8);var c=combat(n);
        burrowToLaunch(h,n,a);
        var path=c.air().path();a.setPos(path.at(.34).add(0,-.5,0));
        Cow b=target(h,n,8);b.setNoGravity(true);b.setPos(path.at(.57).add(0,-.5,0));n.setTarget(a);
        int maximum=0,landing=18+path.flightTicks();
        java.util.Map<Cow,Integer> captureTimes=new java.util.HashMap<>();
        for(int tick=1;tick<landing;tick++){
            c.updateBody();maximum=Math.max(maximum,c.air().capturedCount());
            for(Cow victim:new Cow[]{a,b}){
                if(victim.getVehicle()==n)captureTimes.putIfAbsent(victim,tick);
                Integer caught=captureTimes.get(victim);
                float expected=caught==null?500:480-5*((tick-caught)/10);
                h.assertTrue(victim.getHealth()==expected,
                        "20 damage on capture, then 5 every 10 personal ticks; tick="+tick+" capture="+caught+" hp="+victim.getHealth());
            }
        }
        h.assertTrue(maximum>=2,"The mouth sweep must catch all intersected living bodies: "+maximum);
        h.assertTrue(!captureTimes.get(a).equals(captureTimes.get(b)),"Independent capture times must be exercised");
        h.assertTrue(captureTimes.values().stream().anyMatch(t->landing-1-t>=10),"At least one pressure pulse must occur");
        float beforeA=a.getHealth(),beforeB=b.getHealth();
        c.updateBody();
        h.assertTrue(a.getHealth()==beforeA-40&&b.getHealth()==beforeB-40,
                "Landing delivers 40 once even during the previous hit's cooldown");
        for(int i=0;i<8;i++)c.updateBody();
        h.assertTrue(a.getHealth()==beforeA-40&&b.getHealth()==beforeB-40&&!a.isPassenger()&&!b.isPassenger(),
                "No pressure or duplicate slam after release");
        c.cleanUp();h.assertTrue(!n.isNoGravity()&&!n.noPhysics,"Cleanup restores physics");
        a.discard();b.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=180)
    public static void shieldCountersTheAerialGrabAndReleasesEarlierCaptures(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,8);var c=combat(n);
        burrowToLaunch(h,n,cow);var path=c.air().path();
        cow.setPos(path.at(.25).add(0,-.5,0));
        Zombie shield=shieldTarget(h,n,0,0);shield.setNoGravity(true);shield.setPos(path.at(.53).add(0,-.6,0));
        face(shield,path.at(.50),false);
        boolean caught=false;float atCounter=-1;
        for(int i=0;i<18+path.flightTicks();i++){
            c.updateBody();caught|=cow.getVehicle()==n;
            if(c.air().countered()&&atCounter<0)atCounter=cow.getHealth();
            if(atCounter>=0)h.assertTrue(cow.getHealth()==atCounter,"Counter stops every later pressure pulse and slam");
        }
        h.assertTrue(caught,"Earlier body should be captured before the guard");
        h.assertTrue(c.air().countered(),"A front-facing shield must stop the grab");
        h.assertTrue(!cow.isPassenger()&&!shield.isPassenger(),"Counter releases everyone");
        h.assertTrue(cow.getHealth()<=480&&shield.getHealth()==shield.getMaxHealth(),
                "Earlier bite damage remains; the shield bearer blocks capture and takes no damage");
        c.cleanUp();cow.discard();shield.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=180)
    public static void shieldRaisedAtLandingBlocksTheTenPointSlam(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,8);var c=combat(n);
        burrowToLaunch(h,n,cow);var path=c.air().path();cow.setPos(n.position().add(30,0,0));
        Zombie shield=shieldTarget(h,n,0,0);
        shield.stopUsingItem();shield.setNoGravity(true);
        shield.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);shield.setHealth(500);
        shield.setPos(path.at(.6).add(0,-.6,0));
        int landing=18+path.flightTicks();
        for(int i=0;i<landing-1;i++)c.updateBody();
        h.assertTrue(shield.getVehicle()==n&&shield.getHealth()<500,"Target was bitten before raising its shield");
        shield.startUsingItem(InteractionHand.OFF_HAND);
        for(int i=0;i<8;i++)shield.tick();
        face(shield,path.end(),false);
        h.assertTrue(shield.isBlocking(),"Shield is active at landing");
        float before=shield.getHealth();
        c.updateBody();
        h.assertTrue(c.air().countered()&&!shield.isPassenger(),"Late guard releases the captured target");
        h.assertTrue(shield.getHealth()==before,"Late guard blocks all forty points of slam");
        for(int i=0;i<12;i++)c.updateBody();
        h.assertTrue(shield.getHealth()==before,"No delayed pressure after the shield release");
        c.cleanUp();cow.discard();shield.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void mouthControlStopsOnlyDirectCounterattacksUntilRelease(GameTestHelper h){
        Naga n=spawn(h);Cow victim=target(h,n,8);var c=combat(n);
        Cow rescuer=target(h,n,35);n.setTarget(victim);
        burrowToLaunch(h,n,victim);
        victim.setPos(c.air().path().at(.34).add(0,-.5,0));
        for(int i=0;i<55&&victim.getVehicle()!=n;i++)c.updateBody();
        h.assertTrue(victim.getVehicle()==n,"Test needs a real mouth passenger");
        var direct=n.damageSources().mobAttack(victim);
        float health=n.getHealth();
        h.assertTrue(!n.hurt(direct,2)&&n.getHealth()==health&&c.holdCountersDenied()==1,
                "An actual rider cannot trade direct damage against its captor");
        var indirect=n.damageSources().indirectMagic(victim,victim);
        h.assertTrue(n.hurt(indirect,2)&&n.getHealth()<health,"A spell isn't direct melee, even when both entities are equal");
        n.invulnerableTime=0;
        h.assertTrue(n.hurt(n.damageSources().mobAttack(rescuer),2),"Other entities can attack the captor as normal");
        c.cleanUp();n.invulnerableTime=0;
        h.assertTrue(!victim.isPassenger()&&n.hurt(direct,2),"Releasing the rider immediately restores direct attacks");
        rescuer.discard();victim.discard();n.discard();h.succeed();
    }

    @GameTest(template="empty",timeoutTicks=160)
    public static void chargeUnbalancesAbsorptionButNotAnImmuneTarget(GameTestHelper h){
        Naga n=spawn(h);Cow victim=target(h,n,7);var c=combat(n);
        Cow immune=target(h,n,7);immune.setInvulnerable(true);n.setTarget(victim);
        victim.setAbsorptionAmount(30);
        var contact=NagaRig.action(c.poses(),NagaAction.CHARGE,NagaAction.CHARGE.activeStart,0,c.anchor(),1,
                (x,z)->n.getY()).get(0).center();
        h.assertTrue(c.start(NagaAction.CHARGE),"A legal charge on open ground");
        victim.setPos(contact.add(0,-.6,0));immune.setPos(victim.position());
        for(int i=0;i<NagaAction.CHARGE.activeStart;i++)c.updateBody();
        h.assertTrue(victim.getHealth()==500&&victim.getAbsorptionAmount()<30&&victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                "An unguarded heavy hit spends absorption and applies a visible stagger");
        h.assertTrue(immune.getHealth()==500&&!immune.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"An immune contact cannot stagger");
        var direct=n.damageSources().mobAttack(victim);
        var part=n.getParts()[0];
        h.assertTrue(!n.hurt(direct,1)&&!part.hurt(direct,1)&&c.staggerCountersDenied()==2,
                "Head and body share the same recoil window");
        var blocked=n.damageSources().mobAttack(immune);
        h.assertTrue(!c.suppressesRetaliation(blocked),"Immunity cannot grant the Naga a melee denial window");
        var nagaChunk=n.chunkPosition();var victimChunk=victim.chunkPosition();
        h.getLevel().setChunkForced(nagaChunk.x,nagaChunk.z,true);
        h.getLevel().setChunkForced(victimChunk.x,victimChunk.z,true);
        h.runAfterDelay(19,()->{
            try {
                h.assertTrue(!c.suppressesRetaliation(direct),"The short stagger expires on the world clock");
                n.invulnerableTime=0;
                h.assertTrue(n.isAlive()&&n.hurt(direct,1),"The living Naga accepts a direct hit again after stagger");
                h.succeed();
            } finally {
                immune.discard();victim.discard();n.discard();
                h.getLevel().setChunkForced(nagaChunk.x,nagaChunk.z,false);
                h.getLevel().setChunkForced(victimChunk.x,victimChunk.z,false);
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=160)
    public static void grabPressureRemainsOrdinaryArmorAndResistanceDamage(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,8);var c=combat(n);
        ResourceKey<DamageType> type=ResourceKey.create(Registries.DAMAGE_TYPE,
                new ResourceLocation(TwilightWonderland.MOD_ID,"naga_grab"));
        DamageSource source=new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(type),n,n,n.position());
        h.assertTrue(source.is(DamageTypeTags.BYPASSES_COOLDOWN),"Grab timing is independent of hurt cooldown");
        h.assertTrue(!source.is(DamageTypeTags.BYPASSES_ARMOR)&&!source.is(DamageTypeTags.BYPASSES_RESISTANCE)
                &&!source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)&&!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                &&!source.is(DamageTypeTags.BYPASSES_SHIELD),"Grab does not bypass ordinary defenses");
        cow.getAttribute(Attributes.ARMOR).setBaseValue(20);
        cow.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,400,0));
        burrowToLaunch(h,n,cow);cow.setPos(c.air().path().at(.35).add(0,-.5,0));
        for(int i=0;i<50&&!cow.isPassenger();i++)c.updateBody();
        h.assertTrue(cow.isPassenger(),"Armored target caught");
        h.assertTrue(Math.abs(cow.getHealth()-490.4F)<.01,"Armor and resistance reduce the initial 20 to 9.6");
        float afterBite=cow.getHealth();
        for(int i=0;i<9;i++)c.updateBody();
        h.assertTrue(cow.getHealth()==afterBite,"No early pressure tick");
        c.updateBody();
        h.assertTrue(Math.abs(cow.getHealth()-(afterBite-1.2F))<.01,"Armor and resistance also reduce the 5-point pressure");
        c.cleanUp();float released=cow.getHealth();
        for(int i=0;i<20;i++)c.air().tick(200+i,c.poses(),c.poses());
        h.assertTrue(cow.getHealth()==released,"Cleanup removes every periodic damage timer");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=150)
    public static void aerialTargetWithinCourtyardRemainsValidAndCleanupReleases(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,8);var c=combat(n);
        n.setRestrictionPoint(GlobalPos.of(n.level().dimension(),n.blockPosition()));
        cow.setPos(n.position().add(0,16,14));cow.setNoGravity(true);
        h.assertTrue(c.validTarget(cow),"Courtyard flight above seven blocks must remain targetable");
        burrowToLaunch(h,n,cow);cow.setPos(c.air().path().at(.35).add(0,-.5,0));
        for(int i=0;i<45&&!cow.isPassenger();i++)c.updateBody();
        h.assertTrue(cow.isPassenger(),"Capture ready for unload cleanup");
        c.cleanUp();
        h.assertTrue(!cow.isPassenger()&&!n.isNoGravity()&&!n.noPhysics,"Unload cannot leave passengers or physics flags behind");
        h.assertTrue(c.action() == NagaAction.IDLE && c.age() == 0 && !c.recovering() && c.air().path() == null,
                "Cleanup cannot leave an active flight clock pointing at a released path");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void tailFanSeverDisablesScaleThrowsButPreservesHeadCombat(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,5.5);var c=combat(n);
        h.assertTrue(c.hurtPart(n.damageSources().generic(),cutDamage(h),11),"Tail fan section takes structural damage");
        h.assertTrue(c.count()==11&&!c.dismembered()&&!c.hasTailFan(),"Only the fan was lost");
        for(int i=0;i<100;i++)c.updateBody();
        h.assertTrue(!c.start(NagaAction.SCATTER)&&!c.start(NagaAction.TAIL),"Lost fan cannot scatter or sweep");
        h.assertTrue(c.start(NagaAction.BITE),"Head combat survives an ordinary fan cut");
        h.assertTrue(!h.getLevel().getEntitiesOfClass(NagaBloodStain.class,n.getBoundingBox().inflate(40)).isEmpty(),
                "The burst leaves a procedural ground blood stain");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void bloodStainUsesGroundHeightsWithoutAnEffectCloud(GameTestHelper h){
        Naga n=spawn(h);var level=h.getLevel();Vec3 at=n.position().add(10,0,10);
        for(int dx=0;dx<4;dx++)for(int dz=-3;dz<=3;dz++)
            level.setBlock(BlockPos.containing(at.x+dx,80,at.z+dz),Blocks.STONE.defaultBlockState(),2);
        NagaSeverEffects.burst(level,at.add(0,4,0));
        var stains=level.getEntitiesOfClass(NagaBloodStain.class,new net.minecraft.world.phys.AABB(at,at).inflate(8));
        h.assertTrue(stains.size()==1,"One pooled stain, no individual particle entities");
        var stain=stains.get(0);int low=0,high=0;
        for(int i=0;i<NagaBloodStain.GRID*NagaBloodStain.GRID;i++){
            double y=stain.height(i)+stain.getY();
            if(Math.abs(y-80.018)<.01)low++;
            if(Math.abs(y-81.018)<.01)high++;
        }
        h.assertTrue(low>0&&high>0,"The same splat must follow both terrace heights");
        h.assertTrue(level.getEntitiesOfClass(AreaEffectCloud.class,new net.minecraft.world.phys.AABB(at,at).inflate(8)).isEmpty(),
                "Blood is a texture, not a lingering cloud");
        h.assertTrue(!stain.isPickable(),"Blood cannot intercept attacks");
        CompoundTag saved=new CompoundTag();stain.saveWithoutId(saved);
        var restored=NagaEntities.BLOOD_STAIN.get().create(level);restored.load(saved);
        for(int i=0;i<NagaBloodStain.GRID*NagaBloodStain.GRID;i++)
            h.assertTrue(Double.compare(stain.height(i),restored.height(i))==0,"Surface projection survives save/load");
        stain.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void terrainRecoveryOnlyClearsCourtyardDecorationsAboveTheFloor(GameTestHelper h){
        Naga n=spawn(h);n.setRestrictionPoint(GlobalPos.of(n.level().dimension(),n.blockPosition()));
        BlockPos inside=n.blockPosition().offset(8,2,0),floor=n.blockPosition().offset(8,-1,0),
                outer=n.blockPosition().offset(40,2,0),chest=n.blockPosition().offset(9,2,0),stone=n.blockPosition().offset(10,2,0);
        var level=h.getLevel();
        for(var p:new BlockPos[]{inside,floor,outer})level.setBlock(p,twilightforest.init.TFBlocks.ETCHED_NAGASTONE.get().defaultBlockState(),2);
        level.setBlock(chest,Blocks.CHEST.defaultBlockState(),2);level.setBlock(stone,Blocks.STONE.defaultBlockState(),2);
        h.assertTrue(NagaTerrain.breakableObstruction(n,inside),"Inner courtyard decoration can be cleared");
        h.assertTrue(!NagaTerrain.breakableObstruction(n,floor)&&!NagaTerrain.breakableObstruction(n,outer)
                        &&!NagaTerrain.breakableObstruction(n,chest)&&!NagaTerrain.breakableObstruction(n,stone),
                "Floors, courtyard perimeter, containers and ordinary stone remain intact");
        n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void middleCutAndRecutRequireEveryRemnantToDieBeforeBossCompletion(GameTestHelper h){
        Naga n=spawn(h);Cow cow=target(h,n,5.5);var c=combat(n);
        h.assertTrue(c.hurtPart(n.damageSources().generic(),cutDamage(h),6),"Trunk cut accepted");
        var ledger=NagaRemnantLedger.get(h.getLevel());
        h.assertTrue(c.dismembered()&&n.isAlive()&&ledger.remaining(n.getUUID())==2,"Breaking apart is not victory");
        h.assertTrue(!c.start(NagaAction.BITE)&&!c.start(NagaAction.BURROW),"All attacks disabled");
        var pieces=h.getLevel().getEntitiesOfClass(NagaRemnant.class,n.getBoundingBox().inflate(48))
                .stream().filter(p->n.getUUID().equals(p.encounter())).toList();
        var head=pieces.stream().filter(p->p.first()==0).findFirst().orElseThrow();
        Vec3 cut=head.poses().get(3).center();
        h.assertTrue(head.hurt(new DamageSource(n.damageSources().generic().typeHolder(),cut),cutDamage(h)),
                "A real hit can destroy a second section of the head-side chain");
        h.assertTrue(ledger.remaining(n.getUUID())==3,"Re-cut creates three surviving chains");
        c.updateBody();h.assertTrue(n.isAlive()&&n.deathTime==0,"No early death sequence or courtyard completion");
        var survivors=h.getLevel().getEntitiesOfClass(NagaRemnant.class,n.getBoundingBox().inflate(48))
                .stream().filter(p->p.isAlive()&&n.getUUID().equals(p.encounter())).toList();
        h.assertTrue(survivors.size()==3,"Three independently hittable entities");
        for(int i=0;i<survivors.size()-1;i++){survivors.get(i).die(n.damageSources().genericKill());c.updateBody();h.assertTrue(n.isAlive(),"Last remnant still holds encounter open");}
        h.assertTrue(c.battleProgress()>0,"Boss bar represents surviving pieces");
        survivors.get(survivors.size()-1).die(n.damageSources().genericKill());c.updateBody();
        h.assertTrue(n.isDeadOrDying()&&ledger.remaining(n.getUUID())==0,"Only the final clear finishes the original boss");
        cow.discard();n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void dismemberedSaveDoesNotRegrowOrTreatUnloadedPiecesAsDead(GameTestHelper h){
        Naga n=spawn(h);var c=combat(n);c.hurtPart(n.damageSources().generic(),cutDamage(h),5);
        CompoundTag saved=new CompoundTag();c.saveTail(saved);c.loadTail(saved);c.updateBody();
        h.assertTrue(c.dismembered()&&n.isAlive(),"Reload preserves incapacitation and battle");
        var pieces=h.getLevel().getEntitiesOfClass(NagaRemnant.class,n.getBoundingBox().inflate(48))
                .stream().filter(p->n.getUUID().equals(p.encounter())).toList();
        NagaRemnant original=pieces.get(0);CompoundTag part=new CompoundTag();original.saveWithoutId(part);
        original.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);c.updateBody();
        h.assertTrue(NagaRemnantLedger.get(h.getLevel()).remaining(n.getUUID())==2&&n.isAlive(),"Unloaded living remnant remains outstanding");
        NagaRemnant restored=NagaEntities.REMNANT.get().create(h.getLevel());restored.load(part);h.getLevel().addFreshEntity(restored);
        h.assertTrue(restored.encounter().equals(n.getUUID())&&restored.first()==original.first(),"Remnant identity and section range persist");
        restored.die(n.damageSources().genericKill());pieces.get(1).die(n.damageSources().genericKill());c.updateBody();
        h.assertTrue(n.isDeadOrDying(),"Reloaded pieces still complete the encounter exactly once");
        n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void firstNeckSectionCanLeaveAnIndependentHead(GameTestHelper h){
        Naga n=spawn(h);var c=combat(n);
        h.assertTrue(c.hurtPart(n.damageSources().generic(),cutDamage(h),0),"First neck section can be broken");
        h.assertTrue(c.count()==0&&c.dismembered(),"No hidden protected neck sections");
        c.updateBody();
        var parts=h.getLevel().getEntitiesOfClass(NagaRemnant.class,n.getBoundingBox().inflate(48)).stream()
                .filter(p->n.getUUID().equals(p.encounter())).toList();
        h.assertTrue(parts.size()==2,"Head and distal body both survive");
        var head=parts.stream().filter(p->p.first()==0).findFirst().orElseThrow();
        h.assertTrue(head.last()==0&&head.poses().size()==1&&head.backCut(),"Singleton head has its own exposed neck");
        h.assertTrue(head.ray(head.position().add(0,0,6),head.position().add(0,0,-6)).isPresent(),"Head remains hittable");
        head.hurt(n.damageSources().generic(),10000);c.updateBody();
        h.assertTrue(n.isAlive(),"Killing just the detached head does not finish the encounter");
        parts.stream().filter(p->p.isAlive()).forEach(p->p.hurt(n.damageSources().generic(),10000));
        c.updateBody();h.assertTrue(n.isDeadOrDying(),"Body cleanup finishes the headless encounter");
        n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void liveDetachedTailDefersAnOtherwiseLethalHeadHit(GameTestHelper h){
        Naga n=spawn(h);var c=combat(n);c.hurtPart(n.damageSources().generic(),cutDamage(h),10);
        h.assertTrue(!c.dismembered()&&c.remainingRemnants()==1,"Tail-base cut leaves an active head and a detached tail");
        n.invulnerableTime=0;n.hurt(n.damageSources().generic(),10000);
        h.assertTrue(n.isAlive()&&c.dismembered()&&n.deathTime==0,"Head defeat must wait for the tail");
        var tail=h.getLevel().getEntitiesOfClass(NagaRemnant.class,n.getBoundingBox().inflate(48)).stream()
                .filter(p->n.getUUID().equals(p.encounter())).findFirst().orElseThrow();
        tail.hurt(n.damageSources().generic(),10000);c.updateBody();
        h.assertTrue(n.isDeadOrDying()&&c.remainingRemnants()==0,"Only the final surviving tail releases boss completion");
        n.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void partlyBuriedRemnantSettlesAboveTheSoilInsteadOfBecomingUnkillable(GameTestHelper h){
        Naga n=spawn(h);
        var shape=combat(n).poses().subList(8,13).stream()
                .map(p->new NagaCombat.PartPose(p.center().add(0,-12,0),p.yaw(),p.pitch())).toList();
        var piece=NagaRemnant.spawn(h.getLevel(),n.getUUID(),8,12,shape,true,false,60);
        h.assertTrue(piece!=null,"Buried distal body spawns");
        int chunkX=piece.getBlockX()>>4,chunkZ=piece.getBlockZ()>>4;
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)h.getLevel().setChunkForced(chunkX+dx,chunkZ+dz,true);
        h.runAtTickTime(60,()->{
            try{
                piece.tick();
                h.assertTrue(piece.isAlive()&&piece.poses().stream().allMatch(p->p.center().y>=80),
                        "Burrow sever must leave reachable living remnants above the soil");
                piece.invulnerableTime=0;piece.hurt(n.damageSources().generic(),10000);
                h.assertTrue(!piece.isAlive()&&NagaRemnantLedger.get(h.getLevel()).remaining(n.getUUID())==0,"Settled buried fragment can be cleared");
                n.discard();h.succeed();
            }finally{
                for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)h.getLevel().setChunkForced(chunkX+dx,chunkZ+dz,false);
            }
        });
    }
    @GameTest(template = "empty", timeoutTicks = 1060)
    public static void fullEntityTicksPursueAndAttack(GameTestHelper h) {
        Naga n = spawn(h); Cow cow = target(h, n, 28);
        n.getRandom().setSeed(0x4e414741L);
        Vec3 origin = n.position();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -3; dz <= 3; dz++)
            h.getLevel().setChunkForced((n.getBlockX() >> 4) + dx, (n.getBlockZ() >> 4) + dz, true);
        n.setNoAi(false);
        for (int time : new int[]{100, 300, 590, 990}) h.runAtTickTime(time, () ->
                System.out.println("NAGA_PURSUIT time=" + n.tickCount + " root=" + n.position() + " distance=" + n.distanceTo(cow)
                        + " action=" + combat(n).action() + " age=" + combat(n).age() + " seq=" + combat(n).sequence()
                        + " head=" + combat(n).poses().get(0).center() + " hp=" + cow.getHealth()));
        h.runAtTickTime(1000, () -> {
            h.assertTrue(n.position().distanceTo(origin) > 8, "Real entity ticks must advance along ground; age="
                    + n.tickCount + " root=" + n.position() + " target=" + n.getTarget()
                    + " path=" + n.getNavigation().isDone() + " action=" + combat(n).action());
            h.assertTrue(cow.getHealth() < 500, "AI must enter real reach and land an attack: distance=" + n.distanceTo(cow)
                    + " action=" + combat(n).action() + " sequence=" + combat(n).sequence() + explainBite(n, cow));
            h.assertTrue(combat(n).subterranean()||NagaTerrain.clear(n, combat(n).poses(), true),
                    "Ground pursuit must keep support: "+combat(n).action()+" root="+n.position()+" parts="
                            +combat(n).poses().stream().map(p->p.center()+"/floor="+NagaTerrain.floor(n,
                            p.center().x,p.center().z,n.getY())).toList());
            for (int dx = -2; dx <= 2; dx++) for (int dz = -3; dz <= 3; dz++)
                h.getLevel().setChunkForced((((int)origin.x) >> 4) + dx, (((int)origin.z) >> 4) + dz, false);
            cow.discard(); n.discard(); h.succeed();
        });
    }
}
