package dev.twilightwonderland;

import com.google.gson.GsonBuilder;
import dev.twilightwonderland.combat.naga.NagaAccess;
import dev.twilightwonderland.combat.naga.NagaEntities;
import dev.twilightwonderland.combat.naga.NagaAction;
import dev.twilightwonderland.combat.naga.NagaCombat;
import dev.twilightwonderland.combat.naga.NagaHit;
import dev.twilightwonderland.combat.naga.NagaTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class NagaDuelGameTests {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final Map<Mob, Score> RUNNING = new IdentityHashMap<>();
    private static final int DURATION = 900;

    private record Damage(long tick, String stage, String defender, NagaAction action, int age,
                          String type, String attacker, float amount, boolean canceled, Integer attempt) {}
    private record Attempt(int id, long tick, NagaAction action, int age, NagaHit.Kind kind, String type,
                           float requested, NagaHit.Outcome outcome, boolean hurtInvoked, boolean accepted,
                           float healthLost, float absorptionLost, double sourceDistance, boolean sourceInFront,
                           boolean mounted) {}
    private record Health(int tick, String defender, NagaAction action, int age, float change, float health) {}
    private record Air(int tick, int age, String moment, double distanceToSlam, float health, boolean held,
                       boolean countered, String contact, String slam, int holdsAccepted, int holdsAttempted) {}

    private static final class Score {
        final Naga naga;
        final Mob boss;
        final NagaCombat combat;
        final long start;
        final Map<NagaAction, Integer> actions = new EnumMap<>(NagaAction.class);
        final Map<NagaAction, Float> damageByAction = new EnumMap<>(NagaAction.class);
        final List<Damage> damage = new ArrayList<>();
        final List<Attempt> attempts = new ArrayList<>();
        final Map<DamageSource, Integer> hitIds = new IdentityHashMap<>();
        final List<Health> health = new ArrayList<>();
        final List<Air> air = new ArrayList<>();
        int nagaHits, bossHits, firstNagaHit = -1, firstBossHit = -1, unsafe, targetLocks;
        float previousNaga, previousBoss, nagaDamage, bossDamage, bossHealing;
        boolean held;
        double groundTravel;
        Vec3 position;
        int resolvedAt = -1;
        String result = "time_limit";

        Score(Naga naga, Mob boss, NagaCombat combat) {
            this.naga = naga;
            this.boss = boss;
            this.combat = combat;
            this.start = naga.level().getGameTime();
            position = naga.position();
            previousNaga = naga.getHealth();
            previousBoss = boss.getHealth();
        }

        int id(DamageSource source) { return hitIds.computeIfAbsent(source, key -> hitIds.size() + 1); }

        void contact(NagaHit hit) {
            if (hit.victim() != boss || resolvedAt >= 0) return;
            var source = hit.source();
            Vec3 offset = source.getSourcePosition().subtract(boss.position());
            boolean front = offset.multiply(1, 0, 1).dot(boss.getViewVector(1)) > 0;
            attempts.add(new Attempt(id(source), naga.level().getGameTime() - start, combat.action(), combat.age(),
                    hit.kind(), damageType(source), hit.requested(), hit.outcome(), hit.outcome() != NagaHit.Outcome.SHIELD,
                    hit.accepted(), hit.healthLost(), hit.absorptionLost(), offset.length(), front, boss.getVehicle() == naga));
        }

        void sample(int tick) {
            var action = combat.action();
            int age = combat.age();
            actions.merge(action, 1, Integer::sum);
            if (action == NagaAction.ADVANCE) groundTravel += position.subtract(naga.position()).horizontalDistance();
            position = naga.position();
            float nagaChange = naga.getHealth() - previousNaga, bossChange = boss.getHealth() - previousBoss;
            if (nagaChange != 0) health.add(new Health(tick, "naga", action, age, nagaChange, naga.getHealth()));
            if (bossChange != 0) health.add(new Health(tick, "boss", action, age, bossChange, boss.getHealth()));
            if (nagaChange < 0) {
                nagaDamage -= nagaChange;
                bossHits++;
                if (firstBossHit < 0) firstBossHit = tick;
            }
            if (bossChange < 0) {
                bossDamage -= bossChange;
                nagaHits++;
                if (firstNagaHit < 0) firstNagaHit = tick;
            } else bossHealing += bossChange;
            previousNaga = naga.getHealth();
            previousBoss = boss.getHealth();
            if (action == NagaAction.AIR_HUNT && combat.air().path() != null) {
                var path = combat.air().path();
                boolean carrying = combat.air().isCaptured(boss);
                String moment = age == NagaAction.ERUPTION_WARNING + path.flightTicks() ? "slam"
                        : age == 0 ? "commit" : carrying != held ? carrying ? "caught" : "released" : null;
                if (moment != null) air.add(new Air(tick, age, moment, boss.position().distanceTo(path.end()),
                        boss.getHealth(), carrying || held, combat.air().countered(), combat.air().contactResult(),
                        combat.air().slamResult(), combat.air().holdHits(), combat.air().holdAttempts()));
                held = carrying;
                if (Boolean.getBoolean("wonderland.traceDuel") && age % 6 == 0)
                    System.out.println("NAGA_DUEL_ARC " + ForgeRegistries.ENTITY_TYPES.getKey(boss.getType())
                            + " tick=" + tick + " age=" + age + " head=" + combat.poses().get(0).center()
                            + " quarry=" + boss.position() + " end=" + path.end() + " health=" + boss.getHealth()
                            + " captured=" + carrying + " " + combat.air().planStatus());
            } else held = false;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void attack(LivingAttackEvent event) {
        recordDamage(event.getEntity(), event.getSource(), event.getAmount(), "attack", event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void shield(ShieldBlockEvent event) {
        recordDamage(event.getEntity(), event.getDamageSource(), event.getBlockedDamage(), "shield", event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void hurt(LivingHurtEvent event) {
        recordDamage(event.getEntity(), event.getSource(), event.getAmount(), "hurt", event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void damage(LivingDamageEvent event) {
        recordDamage(event.getEntity(), event.getSource(), event.getAmount(), "post_mitigation", event.isCanceled());
    }

    private static String damageType(DamageSource source) {
        return source.typeHolder().unwrapKey().map(key -> key.location().toString()).orElse(source.getMsgId());
    }

    private static void recordDamage(LivingEntity victim, DamageSource source, float amount, String stage, boolean canceled) {
        var score = RUNNING.get(victim);
        if (score == null || score.resolvedAt >= 0) return;
        boolean naga = victim == score.naga;
        String attacker = source.getEntity() == null ? "none" : String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(source.getEntity().getType()));
        Integer attempt = !naga && source.getEntity() == score.naga ? score.id(source) : null;
        score.damage.add(new Damage(victim.level().getGameTime() - score.start, stage, naga ? "naga" : "boss",
                score.combat.action(), score.combat.age(), damageType(source), attacker, amount, canceled, attempt));
        if (naga && stage.equals("post_mitigation") && !canceled)
            score.damageByAction.merge(score.combat.action(), amount, Float::sum);
    }

    private static void duel(GameTestHelper helper, String id, int arena) {
        var level = helper.getLevel();
        int x = 4000 + 160 * arena, z = 2000, y = 80;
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

        Naga naga = NagaEntities.WONDERLAND_NAGA.get().create(level);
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

        var score = new Score(naga, boss, combat);
        combat.observeHits(score::contact);
        RUNNING.put(naga, score);
        RUNNING.put(boss, score);
        for (int tick = 1; tick < DURATION; tick++) {
            int time = tick;
            helper.runAtTickTime(tick, () -> {
                if (score.resolvedAt >= 0) return;
                score.sample(time);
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
            row.put("nagaMaxHealth", naga.getMaxHealth());
            row.put("opponentMaxHealth", boss.getMaxHealth());
            row.put("nagaHealth", score.previousNaga);
            row.put("opponentHealth", score.previousBoss);
            row.put("damageToOpponent", score.bossDamage);
            row.put("damageToNaga", score.nagaDamage);
            row.put("opponentHealing", score.bossHealing);
            row.put("nagaHits", score.nagaHits);
            row.put("opponentHits", score.bossHits);
            row.put("firstNagaHit", score.firstNagaHit);
            row.put("firstOpponentHit", score.firstBossHit);
            row.put("groundTravel", score.groundTravel);
            row.put("actionTicks", score.actions);
            row.put("damageTakenByAction", score.damageByAction);
            row.put("unsafe", score.unsafe);
            row.put("targetLocks", score.targetLocks);
            row.put("replans", combat.routeReplans());
            row.put("lastRejection", combat.lastRejection());
            row.put("recoverySteps", combat.rivalRecoverySteps());
            row.put("holdCountersDenied", combat.holdCountersDenied());
            row.put("staggerCountersDenied", combat.staggerCountersDenied());
            row.put("air", score.air);
            row.put("contactAttempts", score.attempts);
            row.put("healthChanges", score.health);
            row.put("forgeDamageEvents", score.damage);
            REPORT.put(id, row);
            Path out = Path.of(System.getProperty("wonderland.duelReport"));
            try {
                Files.createDirectories(out.getParent());
                Files.writeString(out, new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            } finally {
                combat.observeHits(null);
                RUNNING.remove(naga);
                RUNNING.remove(boss);
                naga.discard();
                boss.discard();
                for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++)
                    level.setChunkForced((x >> 4) + cx, (z >> 4) + cz, false);
            }
            System.out.println("NAGA_DUEL " + id + " ticks=" + row.get("ticks") + " result=" + score.result
                    + " damage=" + score.bossDamage + " healing=" + score.bossHealing + " first=" + score.firstNagaHit
                    + " hits=" + score.nagaHits + "/" + score.bossHits + " unsafe=" + score.unsafe);
            helper.assertTrue(score.unsafe == 0, "Ground poses must stay clear and supported");
            helper.assertTrue(score.bossHits > 0, "Cataclysm Boss must engage the Naga");
            helper.assertTrue(score.nagaHits > 0, "Naga must land a hit in the duel");
            helper.assertTrue(score.firstNagaHit <= 300, "Naga must retaliate within fifteen seconds");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = DURATION + 20)
    public static void ignis(GameTestHelper helper) {
        duel(helper, "ignis", 0);
    }

    @GameTest(template = "empty", timeoutTicks = DURATION + 20)
    public static void netheriteMonstrosity(GameTestHelper helper) {
        duel(helper, "netherite_monstrosity", 1);
    }

    @GameTest(template = "empty", timeoutTicks = DURATION + 20)
    public static void enderGuardian(GameTestHelper helper) {
        duel(helper, "ender_guardian", 2);
    }
}
