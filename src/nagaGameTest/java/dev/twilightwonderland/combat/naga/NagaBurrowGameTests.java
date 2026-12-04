package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaBurrowGameTests {
    private record Arena(Naga naga, Cow target, BlockPos origin) {
        NagaCombat combat() { return ((NagaAccess) naga).twilightWonderland$combat(); }
        void close() { naga.discard(); target.discard(); }
    }
    private static Arena arena(GameTestHelper helper, int offset) {
        var level = helper.getLevel();
        BlockPos p = helper.absolutePos(new BlockPos(offset, 3, 90)).atY(64);
        for (int x = -20; x <= 44; x++) for (int z = -20; z <= 20; z++) {
            level.setBlock(p.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
            for (int y = 0; y <= 46; y++) level.setBlock(p.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
        Naga naga = TFEntities.NAGA.get().create(level);
        naga.moveTo(p.getX()+0.5, p.getY(), p.getZ()+0.5, 0, 0);
        naga.setNoAi(true);
        naga.setRestrictionPoint(GlobalPos.of(level.dimension(), p));
        level.addFreshEntity(naga);
        Cow target = EntityType.COW.create(level);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        target.setHealth(40);
        target.moveTo(p.getX()+12.5, p.getY()+24, p.getZ()+0.5, 0, 0);
        target.setNoAi(true); target.setNoGravity(true);
        level.addFreshEntity(target);
        target.tick();
        naga.setTarget(target);
        naga.tick();
        return new Arena(naga, target, p);
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void airTargetSelectsBurrowButReachableTargetsDoNot(GameTestHelper helper) {
        var a = arena(helper, 90);
        var c = a.combat();
        helper.assertTrue(c.needsAirAttack(a.target), "The courtyard's old seven-block height limit must not reject airborne targets");
        a.target.setPos(a.target.getX(), a.naga.getY()+4, a.target.getZ());
        helper.assertTrue(!c.needsAirAttack(a.target), "Normally reachable heights must not force burrowing");
        a.target.setPos(a.target.getX(), a.naga.getY()+24, a.target.getZ());
        for (int i=0;i<25;i++) {c.tickDecision();c.updateBody();}
        helper.assertTrue(c.action().burrow(), "An elevated target must override ordinary scatter/charge selection");
        helper.assertTrue(!c.action().active(c.age()), "Digging and charge phases must be harmless");
        a.close(); helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void lockedAirStrikeGrabsAndSlamsThenCanRepeat(GameTestHelper helper) {
        var a = arena(helper, 190);
        var c = a.combat();
        c.start(NagaAction.BURROW_TURN);
        float health = a.target.getHealth();
        int heldFrames=0;
        for (int i=0;i<NagaAction.BURROW_TURN.duration;i++) {
            c.tickDecision();c.updateBody();
            a.target.tick();
            helper.assertTrue(i==NagaAction.BURROW_TURN.duration-1 || c.action()==NagaAction.BURROW_TURN,
                    "Unexpected airborne cancellation at " + i + ": " + c.burrowFailure()+" action="+c.action()
                            +" health="+a.target.getHealth()+" alive="+a.target.isAlive()+" target="+a.target.position()
                            +" root="+a.naga.position()+" targetSet="+(a.naga.getTarget()!=null));
            if(a.target.getVehicle()==a.naga)heldFrames++;
            if(c.age()==NagaBurrow.LAUNCH+12) {
                helper.assertTrue(c.poses().get(0).center().y>c.poses().get(1).center().y+1,
                        "The outgoing neck must be below the head after the underground turn");
                helper.assertTrue(c.poses().get(c.count()).center().y<c.poses().get(0).center().y-12,
                        "The airborne tail must follow the head, not be lifted above it");
            }
            if(c.age()==NagaBurrow.EMERGE-1) {
                for(int part=0;part<c.poses().size();part++)
                    helper.assertTrue(NagaDimensions.box(c.poses().get(part),part,false).boundsMax().y<c.burrowLanding().y,
                            "Every section must enter the landing shaft before emergence");
            }
        }
        helper.assertTrue(a.target.getHealth() < health, "The authoritative airborne head must hit the locked target; "
                + c.burrowFailure() + "; final=" + c.action());
        helper.assertTrue(health-a.target.getHealth() <= 12.01F && health-a.target.getHealth()>=11.99F,
                "Exactly one bite and one ground slam, without stacked body damage");
        helper.assertTrue(heldFrames>10, "The first target must actually ride the mouth during descent");
        helper.assertTrue(!a.target.isPassenger() && c.grabbedEntity()==null,"Landing must release the victim");
        helper.assertTrue(!a.naga.isNoGravity(), "Landing must restore normal gravity");
        helper.assertTrue(c.poses().get(0).center().y-a.naga.getY()>6,
                "Source emergence must end with an alert raised head");
        helper.assertTrue(a.naga.position().subtract(c.burrowLanding()).horizontalDistance()<.01,
                "Recovery cannot drift the entity away from its planned landing");
        helper.assertTrue(helper.getLevel().getBlockState(a.origin.below()).is(Blocks.STONE), "Burrow effects cannot destroy the floor");
        a.target.setHealth(a.target.getMaxHealth());
        a.target.setPos(a.naga.getX()+12,a.naga.getY()+24,a.naga.getZ());
        for (int i=0;i<20;i++) {c.tickDecision();c.updateBody();}
        helper.assertTrue(c.action()==NagaAction.IDLE,"A landed attack needs a punishable recovery before repeating");
        for (int i=0;i<65;i++) {c.tickDecision();c.updateBody();}
        helper.assertTrue(c.action().burrow(), "A persistent airborne target may cause another burrow attack");
        a.close();helper.succeed();
    }
    @GameTest(template="empty",timeoutTicks=80)
    public static void cancellingInLandingShaftEmergesAtLandingWithoutTeleport(GameTestHelper helper) {
        var a=arena(helper,890);
        var c=a.combat();
        c.start(NagaAction.BURROW_DIAGONAL);
        for(int tick=0;tick<NagaBurrow.LAND+15;tick++){c.tickDecision();c.updateBody();}
        helper.assertTrue(c.action().burrow()&&c.underground(),"Test must reach the landing shaft: "+c.burrowFailure());
        Vec3 root=a.naga.position(),head=c.poses().get(0).center();
        c.cancel();
        c.updateBody();
        helper.assertTrue(a.naga.position().distanceTo(root)<.01,"Cancel must not jump back to the entry root");
        helper.assertTrue(c.poses().get(0).center().distanceTo(head)<4.01,"Cancel must continue the local tunnel path");
        for(int tick=0;tick<NagaBurrow.END;tick++)c.updateBody();
        helper.assertTrue(c.poses().get(0).center().y>a.naga.getY()+6,"Cancel must complete harmless emergence");
        helper.assertTrue(!a.naga.isNoGravity(),"Cancel releases gravity ownership");
        a.close();helper.succeed();
    }

    @GameTest(template="empty",timeoutTicks=80)
    public static void mouthGrabTakesOneTargetAndReleasesOnInterrupt(GameTestHelper helper) {
        var a=arena(helper,390);
        var c=a.combat();
        Cow other=EntityType.COW.create(helper.getLevel());
        other.setNoGravity(true);other.setNoAi(true);
        other.setPos(a.target.getX()+1.5,a.target.getY(),a.target.getZ());
        helper.getLevel().addFreshEntity(other);
        c.start(NagaAction.BURROW_DIAGONAL);
        for(int i=0;i<NagaBurrow.PEAK+6 && c.grabbedEntity()==null;i++){c.tickDecision();c.updateBody();}
        helper.assertTrue(c.grabbedEntity()!=null,"A real mouth contact must capture a target");
        helper.assertTrue(a.naga.getPassengers().size()==1,"Only one entity can be grabbed per launch");
        var victim=c.grabbedEntity();
        float health=victim.getHealth();
        c.stagger();
        helper.assertTrue(!victim.isPassenger()&&c.grabbedEntity()==null,"Head interruption must free the captive immediately");
        helper.assertTrue(victim.getHealth()==health,"An interrupted grab cannot apply the landing slam");
        other.discard();a.close();helper.succeed();
    }

    @GameTest(template="empty",timeoutTicks=80)
    public static void enteringBurrowDoesNotTurnTowardTheTargetBeforeDigging(GameTestHelper helper) {
        var a=arena(helper,490);
        var c=a.combat();
        var initial=c.poses();
        a.target.setPos(a.naga.getX()-15,a.target.getY(),a.naga.getZ());
        c.start(NagaAction.BURROW_VERTICAL);
        c.updateBody();
        for(int i=0;i<initial.size();i++){
            helper.assertTrue(c.poses().get(i).center().distanceTo(initial.get(i).center())<0.001,"No entry position jump at part "+i);
            helper.assertTrue(Math.abs(NagaPoseSolver.orientation(c.poses().get(i)).dot(NagaPoseSolver.orientation(initial.get(i))))>0.999,
                    "No target-induced entry rotation at part "+i);
        }
        a.close();helper.succeed();
    }

    @GameTest(template="empty",timeoutTicks=80)
    public static void launchedPathIsCommittedAndChecksEverySection(GameTestHelper helper) {
        var a=arena(helper,590);
        var c=a.combat();
        c.start(NagaAction.BURROW_DIAGONAL);
        for(int tick=0;tick<NagaBurrow.LAUNCH+3;tick++){c.tickDecision();c.updateBody();}
        helper.assertTrue(c.action().burrow(),"Clear initial route should launch: "+c.burrowFailure());
        Vec3 original=c.burrowTarget();
        a.target.setPos(a.target.getX(),a.target.getY(),a.target.getZ()+4);
        for(int tick=0;tick<10;tick++){c.tickDecision();c.updateBody();}
        helper.assertTrue(c.burrowTarget().equals(original),"A launched attack must not rewrite its path to home sideways");
        var parts=c.poses();
        int index=4;
        Vec3 wall=parts.get(index).center().add(0,0,1.5);
        BlockPos block=BlockPos.containing(wall);
        helper.getLevel().setBlock(block,Blocks.STONE.defaultBlockState(),2);
        helper.assertTrue(!NagaTerrain.clear(a.naga,parts.get(index),index),"Body terrain checks must detect a block away from the head/root");
        helper.assertTrue(NagaTerrain.clear(a.naga,parts.get(0),0),"The head can be clear while a rear section is obstructed");
        c.tickDecision();c.updateBody();
        helper.assertTrue(!c.burrowFailure().isEmpty(),"Runtime obstacle must stop or retreat the attack");
        helper.getLevel().setBlock(block,Blocks.AIR.defaultBlockState(),2);
        a.close();helper.succeed();
    }

    @GameTest(template="empty",timeoutTicks=80)
    public static void burrowTravelCannotReuseNavigationOrJumpVelocity(GameTestHelper helper) {
        var a=arena(helper,790);
        var c=a.combat();
        a.naga.setNoAi(false);
        a.naga.getMoveControl().setWantedPosition(a.naga.getX()+20,a.naga.getY()+5,a.naga.getZ()+20,1);
        a.naga.setDeltaMovement(.8,.5,.6);
        a.naga.setJumping(true);
        c.start(NagaAction.BURROW_DIAGONAL);
        for(int i=0;i<NagaBurrow.LAUNCH+5;i++) a.naga.tick();
        helper.assertTrue(c.action().burrow(),"Full tick launch must remain valid: "+c.burrowFailure());
        helper.assertTrue(a.naga.getDeltaMovement().lengthSqr()<1e-8,"Scripted flight has a single movement owner");
        a.close();helper.succeed();
    }


    @GameTest(template="empty",timeoutTicks=80)
    public static void landingNeedsSupportAndTunnelDoesNotIgnoreWalls(GameTestHelper helper) {
        var a=arena(helper,690);
        var origin=a.naga.position();
        var floor=NagaTerrain.landing(a.naga,origin.add(8,0,0),origin);
        helper.assertTrue(floor.isPresent(),"A wide supported floor must be accepted");
        for(int x=20;x<=52;x++)for(int z=-20;z<=20;z++)for(int y=-1;y>=-14;y--)
            helper.getLevel().setBlock(a.origin.offset(x,y,z),Blocks.AIR.defaultBlockState(),2);
        helper.assertTrue(NagaTerrain.landing(a.naga,origin.add(39,0,0),origin).isEmpty(),
                "A cliff with no 4-block-wide landing footprint cannot be selected");
        var entering=new NagaCombat.PartPose(origin.add(0,1,0),0,-70);
        BlockPos wall=BlockPos.containing(origin.add(0,2,0));
        helper.getLevel().setBlock(wall,Blocks.STONE.defaultBlockState(),2);
        helper.assertTrue(!NagaTerrain.sweepClear(a.naga,java.util.List.of(entering),java.util.List.of(entering),
                origin,origin,true),"Digging permission is below the floor; it must not ignore a wall above the opening");
        a.close();helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void targetLockCeilingAndTailInterruptionAreRespected(GameTestHelper helper) {
        var a = arena(helper, 290);
        var c=a.combat();
        c.start(NagaAction.BURROW_DIAGONAL);
        for(int i=0;i<NagaBurrow.LOCK+2;i++){c.tickDecision();c.updateBody();}
        Vec3 locked=c.burrowTarget();
        a.target.setPos(a.target.getX()+7,a.target.getY(),a.target.getZ()+3);
        for(int i=0;i<5;i++){c.tickDecision();c.updateBody();}
        helper.assertTrue(c.burrowTarget().distanceTo(locked)>0 && c.burrowTarget().distanceTo(locked)<=2,
                "Runtime interception should follow a moving target with bounded steering; "+c.burrowFailure());
        helper.assertTrue(c.underground() && !a.naga.hurt(a.naga.damageSources().generic(),10),"Fully underground body must not expose the root as a fake hit target");
        c.cancel();
        helper.assertTrue(!a.naga.isNoGravity(), "Cancelling must release gravity ownership");
        for(int i=0;i<90;i++)c.updateBody();
        a.naga.setPos(a.origin.getX()+0.5,a.origin.getY(),a.origin.getZ()+0.5);
        for(int x=-3;x<=18;x++)for(int z=-4;z<=4;z++)
            helper.getLevel().setBlock(a.origin.offset(x,10,z),Blocks.STONE.defaultBlockState(),2);
        c.start(NagaAction.BURROW_DIAGONAL);
        for(int i=0;i<NagaBurrow.LOCK+1;i++){c.tickDecision();c.updateBody();}
        helper.assertTrue(c.action()==NagaAction.STAGGER,"A blocked arc must abort before launch");
        c.cancel();
        for(int i=0;i<60;i++)c.updateBody();
        c.start(NagaAction.BURROW_VERTICAL);
        a.naga.invulnerableTime=0;
        a.naga.getParts()[8].hurt(a.naga.damageSources().generic(),NagaTailState.threshold(a.naga.getMaxHealth())*1.6F);
        helper.assertTrue(c.action()==NagaAction.STAGGER&&!a.naga.isNoGravity(),
                "Severing during visible windup must cancel the jump; count="+c.count()+" head="+c.poses().get(0).center()
                        +" body="+c.poses().get(Math.min(9,c.count())).center()+" damage="+c.tail().damage(8));
        a.close();helper.succeed();
    }
}
