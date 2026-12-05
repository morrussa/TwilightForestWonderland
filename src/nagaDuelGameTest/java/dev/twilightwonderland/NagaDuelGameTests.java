package dev.twilightwonderland;

import com.google.gson.GsonBuilder;
import dev.twilightwonderland.combat.naga.NagaAccess;
import dev.twilightwonderland.combat.naga.NagaAction;
import dev.twilightwonderland.combat.naga.NagaTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaDuelGameTests {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final int DURATION = 900;
    private static int arenas;

    private static final class Score {
        final Map<NagaAction, Integer> actions = new EnumMap<>(NagaAction.class);
        int nagaHits, bossHits, firstNagaHit = -1, firstBossHit = -1, unsafe, targetLocks;
        float previousNaga, previousBoss, nagaDamage, bossDamage;
        double groundTravel;
        Vec3 position;
        int resolvedAt = -1;
        String result = "time_limit";
    }

    private static void duel(GameTestHelper helper, String id) {
        var level = helper.getLevel();
        int x = 4000 + 160 * arenas++, z = 2000, y = 80;
        level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(false, level.getServer());
        for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++)
            level.setChunkForced((x >> 4) + cx, (z >> 4) + cz, true);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -45; dx <= 45; dx++) for (int dz = -45; dz <= 45; dz++) {
            level.setBlock(pos.set(x + dx, y - 1, z + dz), Blocks.BEDROCK.defaultBlockState(), 2);
            for (int height = y; height < y + 42; height++)
                if (!level.getBlockState(pos.set(x + dx, height, z + dz)).isAir())
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }

        Naga naga = TFEntities.NAGA.get().create(level);
        var type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation("cataclysm", id));
        if (type == null || !(type.create(level) instanceof Mob boss))
            throw new IllegalStateException("Cataclysm Boss was not loaded: " + id);
        naga.moveTo(x + .5, y, z + .5, 0, 0);
        boss.moveTo(x + .5, y, z + 18.5, 180, 0);
        naga.getRandom().setSeed(79);
        boss.getRandom().setSeed(101);
        naga.finalizeSpawn(level, level.getCurrentDifficultyAt(naga.blockPosition()), MobSpawnType.COMMAND, null, null);
        boss.finalizeSpawn(level, level.getCurrentDifficultyAt(boss.blockPosition()), MobSpawnType.COMMAND, null, null);
        naga.moveTo(x + .5, y, z + .5, 0, 0);
        boss.moveTo(x + .5, y, z + 18.5, 180, 0);
        naga.setRestrictionPoint(GlobalPos.of(level.dimension(), naga.blockPosition()));
        level.addFreshEntity(naga);
        level.addFreshEntity(boss);
        var combat = ((NagaAccess) naga).twilightWonderland$combat();
        combat.updateBody();
        helper.assertTrue(combat.hasPose(), "The Naga must spawn on solid ground");
        naga.setTarget(boss);
        boss.setTarget(naga);

        var score = new Score();
        score.position = naga.position();
        score.previousNaga = naga.getHealth();
        score.previousBoss = boss.getHealth();
        for (int tick = 1; tick < DURATION; tick++) {
            int time = tick;
            helper.runAtTickTime(tick, () -> {
                if (score.resolvedAt >= 0) return;
                score.actions.merge(combat.action(), 1, Integer::sum);
                if(Boolean.getBoolean("wonderland.traceDuel")&&combat.action()==NagaAction.AIR_HUNT&&combat.age()%6==0){
                    var path=combat.air().path();var head=combat.poses().get(0);
                    System.out.println("NAGA_DUEL_ARC "+id+" tick="+time+" age="+combat.age()+" head="+head.center()
                            +" quarry="+boss.position()+" health="+boss.getHealth()+" captured="+combat.air().capturedCount()
                            +" countered="+combat.air().countered()+" velocity="+boss.getDeltaMovement()+" "+combat.air().planStatus());
                }
                if (combat.action() == NagaAction.ADVANCE)
                    score.groundTravel += score.position.subtract(naga.position()).horizontalDistance();
                score.position = naga.position();
                if (naga.getHealth() < score.previousNaga) {
                    score.nagaDamage += score.previousNaga - naga.getHealth();
                    score.bossHits++;
                    if (score.firstBossHit < 0) score.firstBossHit = time;
                }
                if (boss.getHealth() < score.previousBoss) {
                    score.bossDamage += score.previousBoss - boss.getHealth();
                    score.nagaHits++;
                    if (score.firstNagaHit < 0) score.firstNagaHit = time;
                }
                score.previousNaga = naga.getHealth();
                score.previousBoss = boss.getHealth();
                if (!naga.isAlive() || !boss.isAlive()) {
                    score.resolvedAt = time;
                    score.result = naga.isAlive() ? "naga" : boss.isAlive() ? id : "draw";
                    return;
                }
                if (time % 20 == 0) {
                    // These bosses normally select players. Supply an opponent only when their target is empty.
                    if (boss.getTarget() == null) {
                        boss.setTarget(naga);
                        score.targetLocks++;
                    }
                    if (naga.getTarget() == null) naga.setTarget(boss);
                    if (!combat.subterranean() && !NagaTerrain.clear(naga, combat.poses(), true)) score.unsafe++;
                }
            });
        }
        helper.runAtTickTime(DURATION, () -> {
            var row = new LinkedHashMap<String, Object>();
            row.put("ticks", score.resolvedAt < 0 ? DURATION : score.resolvedAt);
            row.put("result", score.result);
            row.put("nagaHealth", naga.getHealth());
            row.put("opponentHealth", boss.getHealth());
            row.put("damageToOpponent", score.bossDamage);
            row.put("damageToNaga", score.nagaDamage);
            row.put("nagaHits", score.nagaHits);
            row.put("opponentHits", score.bossHits);
            row.put("firstNagaHit", score.firstNagaHit);
            row.put("firstOpponentHit", score.firstBossHit);
            row.put("groundTravel", score.groundTravel);
            row.put("actionTicks", score.actions);
            row.put("unsafe", score.unsafe);
            row.put("targetLocks", score.targetLocks);
            row.put("replans", combat.routeReplans());
            row.put("lastRejection", combat.lastRejection());
            REPORT.put(id, row);
            Path out = Path.of(System.getProperty("wonderland.duelReport"));
            try {
                Files.createDirectories(out.getParent());
                Files.writeString(out, new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            } finally {
                naga.discard();
                boss.discard();
                for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++)
                    level.setChunkForced((x >> 4) + cx, (z >> 4) + cz, false);
            }
            System.out.println("NAGA_DUEL " + id + " " + row);
            helper.assertTrue(score.unsafe == 0, "Ground poses must stay clear and supported");
            helper.assertTrue(score.bossHits > 0, "Cataclysm Boss must engage the Naga");
            helper.assertTrue(score.nagaHits > 0, "Naga must land a hit in the duel");
            // A charging opponent can close the gap itself; empty movement is not a combat objective.
            helper.assertTrue(score.firstNagaHit <= 300, "Naga must retaliate within fifteen seconds");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = DURATION + 20)
    public static void ignis(GameTestHelper helper) {
        duel(helper, "ignis");
    }

    @GameTest(template = "empty", timeoutTicks = DURATION + 20)
    public static void netheriteMonstrosity(GameTestHelper helper) {
        duel(helper, "netherite_monstrosity");
    }
}
