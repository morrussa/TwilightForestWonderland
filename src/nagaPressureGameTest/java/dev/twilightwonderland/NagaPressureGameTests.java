package dev.twilightwonderland;

import com.google.gson.GsonBuilder;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.*;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

import java.nio.file.*;
import java.util.*;

/** Real entity ticks against repeatable trajectories; only damage from this Naga counts. */
@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaPressureGameTests {
    private static int arenas;
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();

    private static final class Target extends Cow {
        final Naga naga;
        final Map<NagaAction, Integer> hits = new EnumMap<>(NagaAction.class);
        int tick, firstHit = -1, lastHit, quiet, meleeHits, airHits, grabs, holds, slams;
        float airDamage;
        Target(Naga naga) { super(EntityType.COW, naga.level()); this.naga = naga; }
        @Override public boolean hurt(DamageSource source, float amount) {
            if (source.getEntity() != naga) return false;
            float before = getHealth();
            if (!super.hurt(source, amount) || getHealth() >= before) return false;
            var action = ((NagaAccess) naga).twilightWonderland$combat().action();
            hits.merge(action, 1, Integer::sum);
            if (action == NagaAction.BITE || action == NagaAction.DOUBLE_BITE || action == NagaAction.CHARGE) meleeHits++;
            if (action == NagaAction.AIR_HUNT) {
                airHits++;
                airDamage += before - getHealth();
                if (amount == NagaAirAttack.CAPTURE_DAMAGE) grabs++;
                if (amount == NagaAirAttack.HOLD_DAMAGE) holds++;
                if (amount == NagaAction.AIR_HUNT.damage) slams++;
            }
            if (firstHit < 0) firstHit = tick;
            quiet = Math.max(quiet, tick - lastHit); lastHit = tick;
            return true;
        }
    }

    private static void scenario(GameTestHelper h, String kind, int duration) {
        var level = h.getLevel();
        int x = 12000 + 160 * arenas++, z = 2000;
        for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++)
            level.setChunkForced((x >> 4) + cx, (z >> 4) + cz, true);
        for (int dx = -48; dx <= 48; dx++) for (int dz = -48; dz <= 48; dz++) {
            level.setBlock(new BlockPos(x + dx, 79, z + dz), Blocks.STONE.defaultBlockState(), 2);
            for (int y = 80; y < 112; y++) {
                var p = new BlockPos(x + dx, y, z + dz);
                if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        Naga naga = NagaEntities.WONDERLAND_NAGA.get().create(level);
        naga.setNoAi(true); naga.moveTo(x + .5, 80, z + .5, 0, 0);
        naga.setRestrictionPoint(GlobalPos.of(level.dimension(), naga.blockPosition()));
        level.addFreshEntity(naga);
        var combat = ((NagaAccess) naga).twilightWonderland$combat();
        combat.updateBody();
        Target target = new Target(naga);
        target.setNoAi(true); target.setNoGravity(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); target.setHealth(1000);
        Vec3 origin = naga.position();
        target.setPos(location(kind, origin, 0));
        level.addFreshEntity(target); naga.setTarget(target); naga.getRandom().setSeed(79); naga.setNoAi(false);
        Map<NagaAction, Integer> actions = new EnumMap<>(NagaAction.class);
        List<String> unsafe = new ArrayList<>();
        double[] travel = {0};
        Vec3[] last = {naga.position()};
        int[] steers = {0}, previousSteers = {0}, jumps = {0}, sequence = {-1}, lostTarget = {0};
        for (int tick = 1; tick < duration; tick++) {
            int time = tick;
            h.runAtTickTime(time, () -> {
                target.tick = time;
                if(naga.getTarget()!=target&&lostTarget[0]++==0)
                    System.out.println("NAGA_PRESSURE_LOST "+kind+" t="+time+" root="+naga.position()+" target="+target.position()+" action="+combat.action());
                if (!combat.air().isCaptured(target)) {
                    target.setPos(location(kind, origin, time));
                    target.setDeltaMovement(Vec3.ZERO);
                }
                actions.merge(combat.action(), 1, Integer::sum);
                if (combat.action() == NagaAction.ADVANCE)
                    travel[0] += naga.position().subtract(last[0]).horizontalDistance();
                last[0] = naga.position();
                int currentSteers = combat.air().steeringCount();
                if (currentSteers > previousSteers[0]) steers[0] += currentSteers - previousSteers[0];
                previousSteers[0] = currentSteers;
                if (combat.sequence() != sequence[0] && combat.action() == NagaAction.BURROW) jumps[0]++;
                sequence[0] = combat.sequence();
                if (time % 200 == 0) System.out.println("NAGA_PRESSURE_TRACE " + kind + " t=" + time
                        + " action=" + combat.action() + " target=" + (naga.getTarget() == target)
                        + " valid=" + combat.validTarget(target) + " root=" + naga.position()
                        + " hp=" + naga.getHealth() + " dismembered=" + combat.dismembered()
                        + " air=" + combat.air().planStatus());
                if (time % 10 == 0 && !combat.subterranean() && !NagaTerrain.clear(naga, combat.poses(), true) && unsafe.size() < 4)
                    unsafe.add(time + " " + combat.action() + " " + NagaTerrain.rejection(naga, List.of(), combat.poses()));
            });
        }
        h.runAtTickTime(duration, () -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("ticks", duration); row.put("damage", 1000 - target.getHealth());
            row.put("firstHit", target.firstHit); row.put("maxQuiet", Math.max(target.quiet, duration - target.lastHit));
            row.put("meleeHits", target.meleeHits); row.put("airHits", target.airHits); row.put("airDamage", target.airDamage);
            row.put("grabs", target.grabs); row.put("holds", target.holds); row.put("slams", target.slams);
            row.put("hitActions", target.hits); row.put("actionTicks", actions); row.put("groundTravel", travel[0]);
            row.put("burrows", jumps[0]); row.put("steers", steers[0]); row.put("unsafe", unsafe);
            row.put("lostTargetTicks",lostTarget[0]);
            row.put("lastRejection", combat.lastRejection());
            row.put("airPlan", combat.air().planStatus());
            REPORT.put(kind, row);
            try {
                Path out = Path.of(System.getProperty("wonderland.pressureReport"));
                Files.createDirectories(out.getParent());
                Files.writeString(out, new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));
                System.out.println("NAGA_PRESSURE " + kind + " " + row);
                h.assertTrue(unsafe.isEmpty(), "Unsafe ground poses: " + row);
                boolean air = kind.equals("air");
                h.assertTrue(target.firstHit >= 0 && target.firstHit <= (air ? 500 : 350), "First contact is too late: " + row);
                h.assertTrue(air ? target.grabs >= 2 && target.holds >= 2 && target.slams >= 2 : target.meleeHits >= 4,
                        "Insufficient purposeful attacks: " + row);
                h.assertTrue(actions.getOrDefault(NagaAction.IDLE, 0) <= 24, "Actions must not stack idle waits: " + row);
                h.assertTrue(air || jumps[0] == 0, "Open ground must not require burrowing: " + row);
                h.assertTrue(air || (int) row.get("maxQuiet") <= 320, "Prolonged idle/chasing loop: " + row);
                h.succeed();
            } catch (java.io.IOException e) { throw new IllegalStateException(e); }
            finally {
                naga.discard(); target.discard();
                for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++)
                    level.setChunkForced((x >> 4) + cx, (z >> 4) + cz, false);
            }
        });
    }
    private static Vec3 location(String kind, Vec3 origin, int tick) {
        return switch (kind) {
            case "orbit" -> origin.add(14 * Math.sin(tick * .014), 0, 12 + 14 * Math.cos(tick * .014));
            case "reversal" -> origin.add(12 * (2 / Math.PI) * Math.asin(Math.sin(tick * .018)), 0, 23);
            case "air" -> origin.add(7 * Math.sin(tick * .018), 12, 18 + 5 * Math.cos(tick * .018));
            default -> origin.add(0, 0, 24);
        };
    }
    @GameTest(template = "empty", timeoutTicks = 940)
    public static void stationary(GameTestHelper h) { scenario(h, "stationary", 900); }
    @GameTest(template = "empty", timeoutTicks = 940)
    public static void orbit(GameTestHelper h) { scenario(h, "orbit", 900); }
    @GameTest(template = "empty", timeoutTicks = 940)
    public static void reversal(GameTestHelper h) { scenario(h, "reversal", 900); }
    @GameTest(template = "empty", timeoutTicks = 1240)
    public static void movingAir(GameTestHelper h) { scenario(h, "air", 1200); }
}
