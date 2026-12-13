package dev.twilightwonderland;

import com.google.gson.GsonBuilder;
import dev.twilightwonderland.combat.lich.LichAction;
import dev.twilightwonderland.combat.lich.LichCombat;
import dev.twilightwonderland.combat.lich.LichEntities;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Opt-in Boss-vs-Boss fixture for the reworked Wonderland Lich.
 *
 * <p>Reuses the Naga duel method: both bosses keep their native attributes, AI and damage rules,
 * fight for 900 ticks in a flat bedrock arena, and every Forge damage stage plus per-tick health and
 * shield changes is written to {@code build/verification/lich-duel/}.
 */
@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class LichDuelGameTests {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final Map<Mob, Score> RUNNING = new IdentityHashMap<>();
    private static final int DURATION = 900;
    private static final int LONG_DURATION = 1800;

    private record Damage(long tick, String stage, String defender, LichAction action, int actionTick,
                          int phase, int shields, String type, String attacker, String direct,
                          float amount, boolean canceled) {}
    private record Health(long tick, String defender, LichAction action, int actionTick, int phase,
                          int shields, float change, float health) {}
    private record Shields(long tick, int shields, int phase) {}
    private record Cast(long tick, LichAction action, int phase) {}

    private static final class Score {
        final WonderlandLich lich;
        final Mob boss;
        final LichCombat combat;
        final long start;
        final Map<LichAction, Integer> actions = new EnumMap<>(LichAction.class);
        final List<Damage> damage = new ArrayList<>();
        final List<Health> health = new ArrayList<>();
        final List<Shields> shields = new ArrayList<>();
        final List<Cast> casts = new ArrayList<>();
        int lichHits, bossHits, firstLichHit = -1, firstBossHit = -1, targetLocks;
        int idleWalkTicks, idleStrafeTicks, idleStandTicks, hugTicks;
        double edgeDistSum;
        int edgeDistSamples;
        float previousLich, previousBoss, lichDamage, bossDamage, lichHealing, bossHealing;
        int previousShields;
        LichAction lastAction = LichAction.IDLE;
        int resolvedAt = -1;
        String result = "time_limit";

        Score(WonderlandLich lich, Mob boss, LichCombat combat) {
            this.lich = lich;
            this.boss = boss;
            this.combat = combat;
            this.start = lich.level().getGameTime();
            previousLich = lich.getHealth();
            previousBoss = boss.getHealth();
            previousShields = lich.getShieldStrength();
            shields.add(new Shields(0, previousShields, combat.phase()));
        }

        void sample(int tick) {
            LichAction action = combat.action();
            int phase = combat.phase();
            int currentShields = lich.getShieldStrength();
            actions.merge(action, 1, Integer::sum);
            double edgeDist = LichCombat.edgeDistance(lich.distanceTo(boss), lich.getBbWidth(), boss.getBbWidth());
            edgeDistSum += edgeDist;
            edgeDistSamples++;
            if (edgeDist < 0.75) {
                hugTicks++;
            }
            if (action == LichAction.IDLE) {
                double dx = lich.getX() - lich.xo;
                double dz = lich.getZ() - lich.zo;
                boolean moved = (dx * dx + dz * dz) > 0.00025;
                if (combat.isStrafing() && moved) {
                    idleStrafeTicks++;
                } else if (moved) {
                    idleWalkTicks++;
                } else {
                    idleStandTicks++;
                }
            }
            if (action != lastAction) {
                casts.add(new Cast(tick, action, phase));
                lastAction = action;
            }
            if (currentShields != previousShields) {
                shields.add(new Shields(tick, currentShields, phase));
            }
            float lichChange = lich.getHealth() - previousLich;
            float bossChange = boss.getHealth() - previousBoss;
            if (lichChange != 0) {
                health.add(new Health(tick, "lich", action, combat.actionTick(), phase,
                        currentShields, lichChange, lich.getHealth()));
            }
            if (bossChange != 0) {
                health.add(new Health(tick, "boss", action, combat.actionTick(), phase,
                        currentShields, bossChange, boss.getHealth()));
            }
            if (lichChange < 0) {
                lichDamage -= lichChange;
                bossHits++;
                if (firstBossHit < 0) firstBossHit = tick;
            } else lichHealing += lichChange;
            if (bossChange < 0) {
                bossDamage -= bossChange;
                lichHits++;
                if (firstLichHit < 0) firstLichHit = tick;
            } else bossHealing += bossChange;
            previousLich = lich.getHealth();
            previousBoss = boss.getHealth();
            previousShields = currentShields;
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

    private static String entityName(net.minecraft.world.entity.Entity entity) {
        return entity == null ? "none" : String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()));
    }

    private static void recordDamage(LivingEntity victim, DamageSource source, float amount,
                                     String stage, boolean canceled) {
        var score = RUNNING.get(victim);
        if (score == null || score.resolvedAt >= 0) return;
        boolean lich = victim == score.lich;
        score.damage.add(new Damage(victim.level().getGameTime() - score.start, stage,
                lich ? "lich" : "boss", score.combat.action(), score.combat.actionTick(), score.combat.phase(),
                score.lich.getShieldStrength(), damageType(source), entityName(source.getEntity()),
                entityName(source.getDirectEntity()), amount, canceled));
    }

    private static void duel(GameTestHelper helper, String id, String entityId, int arena, long seed, int duration) {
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

        WonderlandLich lich = LichEntities.WONDERLAND_LICH.get().create(level);
        ResourceLocation bossId = new ResourceLocation("cataclysm", entityId);
        if (lich == null) throw new IllegalStateException("Wonderland Lich entity type is not registered");
        if (!ForgeRegistries.ENTITY_TYPES.containsKey(bossId))
            throw new IllegalStateException("Cataclysm Boss was not loaded: " + entityId);
        var type = ForgeRegistries.ENTITY_TYPES.getValue(bossId);
        if (!(type.create(level) instanceof Mob boss))
            throw new IllegalStateException("Cataclysm Boss was not loaded: " + entityId);
        lich.moveTo(x + .5, y, z + .5, 0, 0);
        boss.moveTo(x + .5, y, z + 18.5, 180, 0);
        lich.getRandom().setSeed(seed);
        boss.getRandom().setSeed(seed + 22);
        lich.finalizeSpawn(level, level.getCurrentDifficultyAt(lich.blockPosition()), MobSpawnType.COMMAND, null, null);
        boss.finalizeSpawn(level, level.getCurrentDifficultyAt(boss.blockPosition()), MobSpawnType.COMMAND, null, null);
        lich.moveTo(x + .5, y, z + .5, 0, 0);
        boss.moveTo(x + .5, y, z + 18.5, 180, 0);
        level.addFreshEntity(lich);
        level.addFreshEntity(boss);
        var combat = lich.twilightWonderland$combat();
        lich.setTarget(boss);
        boss.setTarget(lich);

        var score = new Score(lich, boss, combat);
        RUNNING.put(lich, score);
        RUNNING.put(boss, score);
        for (int tick = 1; tick < duration; tick++) {
            int time = tick;
            helper.runAtTickTime(tick, () -> {
                if (score.resolvedAt >= 0) return;
                score.sample(time);
                if (Boolean.getBoolean("wonderland.traceDuel") && time % 20 == 0) {
                    System.out.println("LICH_DUEL_TRACE " + id + " tick=" + time
                            + " action=" + combat.action() + "/" + combat.actionTick()
                            + " phase=" + combat.phase() + " shields=" + lich.getShieldStrength()
                            + " lich=" + lich.getHealth() + " boss=" + boss.getHealth()
                            + " target=" + (lich.getTarget() != null));
                }
                if (!lich.isAlive() || !boss.isAlive()) {
                    score.resolvedAt = time;
                    score.result = lich.isAlive() ? "lich" : boss.isAlive() ? id : "draw";
                    return;
                }
                if (time % 20 == 0) {
                    // Cataclysm bosses normally select players. Supply an opponent only when their target is empty.
                    if (boss.getTarget() == null) {
                        boss.setTarget(lich);
                        score.targetLocks++;
                    }
                    if (lich.getTarget() == null) lich.setTarget(boss);
                }
            });
        }
        helper.runAtTickTime(duration, () -> {
            var row = new LinkedHashMap<String, Object>();
            row.put("ticks", score.resolvedAt < 0 ? duration : score.resolvedAt);
            row.put("result", score.result);
            row.put("lichMaxHealth", lich.getMaxHealth());
            row.put("opponentMaxHealth", boss.getMaxHealth());
            row.put("opponentType", String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(boss.getType())));
            row.put("lichHealth", score.previousLich);
            row.put("opponentHealth", score.previousBoss);
            row.put("lichShields", score.previousShields);
            row.put("finalPhase", combat.phase());
            row.put("damageToOpponent", score.bossDamage);
            row.put("damageToLich", score.lichDamage);
            row.put("lichHealing", score.lichHealing);
            row.put("opponentHealing", score.bossHealing);
            row.put("lichHits", score.lichHits);
            row.put("opponentHits", score.bossHits);
            row.put("firstLichHit", score.firstLichHit);
            row.put("firstOpponentHit", score.firstBossHit);
            row.put("targetLocks", score.targetLocks);
            row.put("shieldBlocks", combat.blockedShieldHits());
            row.put("avgEdgeDistance", score.edgeDistSamples > 0 ? score.edgeDistSum / score.edgeDistSamples : 0.0);
            row.put("hugTicks", score.hugTicks);
            row.put("idleWalkTicks", score.idleWalkTicks);
            row.put("idleStrafeTicks", score.idleStrafeTicks);
            row.put("idleStandTicks", score.idleStandTicks);
            row.put("actionTicks", score.actions);
            row.put("casts", score.casts);
            row.put("shields", score.shields);
            row.put("healthChanges", score.health);
            row.put("forgeDamageEvents", score.damage);
            row.put("damageToOpponentByAttacker", summarize(score.damage, "boss"));
            row.put("damageToLichByAttacker", summarize(score.damage, "lich"));
            REPORT.put(id, row);
            Path out = Path.of(System.getProperty("wonderland.lichDuelReport"));
            try {
                Files.createDirectories(out.getParent());
                Files.writeString(out, new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            } finally {
                RUNNING.remove(lich);
                RUNNING.remove(boss);
                lich.discard();
                boss.discard();
                for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++)
                    level.setChunkForced((x >> 4) + cx, (z >> 4) + cz, false);
            }
            System.out.println("LICH_DUEL " + id + " ticks=" + row.get("ticks") + " result=" + score.result
                    + " damage=" + score.bossDamage + " healing=" + score.bossHealing
                    + " first=" + score.firstLichHit + " hits=" + score.lichHits + "/" + score.bossHits
                    + " phase=" + combat.phase() + " shields=" + score.previousShields
                    + " avgEdge=" + String.format("%.2f", row.get("avgEdgeDistance"))
                    + " walk/strafe/stand=" + score.idleWalkTicks + "/" + score.idleStrafeTicks + "/" + score.idleStandTicks);
            helper.assertTrue(combat.blockedShieldHits() > 0, "Cataclysm Boss must engage the invincibility shields");
            helper.assertTrue(score.lichHits > 0, "Lich must land a hit in the duel");
            helper.assertTrue(score.firstLichHit <= 400, "Lich must land its first hit within twenty seconds");
            helper.succeed();
        });
    }

    private static Map<String, Float> summarize(List<Damage> events, String defender) {
        Map<String, Float> totals = new LinkedHashMap<>();
        for (Damage event : events) {
            if (!event.defender().equals(defender) || !event.stage().equals("post_mitigation") || event.canceled()) {
                continue;
            }
            String key = event.attacker() + " / " + event.direct();
            totals.merge(key, event.amount(), Float::sum);
        }
        return totals;
    }

    @GameTest(template = "empty", timeoutTicks = DURATION + 20)
    public static void ignis(GameTestHelper helper) {
        duel(helper, "ignis", "ignis", 3, 79, DURATION);
    }

    @GameTest(template = "empty", timeoutTicks = DURATION + 20)
    public static void ignisRepeat(GameTestHelper helper) {
        duel(helper, "ignis-repeat", "ignis", 4, 211, DURATION);
    }

    @GameTest(template = "empty", timeoutTicks = LONG_DURATION + 20)
    public static void ignisLong(GameTestHelper helper) {
        duel(helper, "ignis-long", "ignis", 5, 307, LONG_DURATION);
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void shieldBreakRulesMatchMagicOneAndBreakerThree(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(base.below(), Blocks.BEDROCK.defaultBlockState(), 2);
        WonderlandLich lich = LichEntities.WONDERLAND_LICH.get().create(level);
        if (lich == null) throw new IllegalStateException("Wonderland Lich entity type is not registered");
        lich.moveTo(base.getX() + .5, base.getY(), base.getZ() + .5, 0, 0);
        lich.setShieldStrength(LichCombat.INITIAL_SHIELDS);
        level.addFreshEntity(lich);

        Player player = helper.makeMockPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_AXE));
        DamageSource axe = player.damageSources().playerAttack(player);

        setAttackCharge(player, 0);
        for (int hit = 0; hit < 10; hit++) lich.hurt(axe, 10.0F);
        helper.assertTrue(lich.getShieldStrength() == LichCombat.INITIAL_SHIELDS,
                "Uncharged axe hits must not crack the invincibility shields");
        helper.assertTrue(lich.getHealth() == lich.getMaxHealth(), "Uncharged axe hits must not bypass the shields");

        int totalAxeHits = LichCombat.INITIAL_SHIELDS * LichCombat.SHIELD_BREAK_HITS_PER_SHIELD;
        setAttackCharge(player, 1000);
        for (int hit = 1; hit < totalAxeHits; hit++) {
            lich.hurt(axe, 10.0F);
            if (hit % LichCombat.SHIELD_BREAK_HITS_PER_SHIELD == 0) {
                int expected = LichCombat.INITIAL_SHIELDS - hit / LichCombat.SHIELD_BREAK_HITS_PER_SHIELD;
                helper.assertTrue(lich.getShieldStrength() == expected,
                        "Axe hit " + hit + " should leave " + expected + " shields");
            }
        }
        helper.assertTrue(lich.getShieldStrength() == 1,
                (totalAxeHits - 1) + " axe hits must leave exactly one shield");
        lich.hurt(axe, 10.0F);
        helper.assertTrue(lich.getShieldStrength() == 0,
                "Axe hit " + totalAxeHits + " must break the last shield");
        helper.assertTrue(lich.getHealth() == lich.getMaxHealth(), "Shielded hits must never reduce health");

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        lich.setShieldStrength(LichCombat.INITIAL_SHIELDS);
        DamageSource sword = player.damageSources().playerAttack(player);
        for (int hit = 0; hit < 10; hit++) lich.hurt(sword, 10.0F);
        helper.assertTrue(lich.getShieldStrength() == LichCombat.INITIAL_SHIELDS,
                "Sword hits must not crack the invincibility shields");
        helper.assertTrue(lich.getHealth() == lich.getMaxHealth(), "Sword hits must not bypass the shields");

        Zombie zombie = EntityType.ZOMBIE.create(level);
        if (zombie == null) throw new IllegalStateException("Zombie entity type is not registered");
        zombie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_AXE));
        DamageSource enemyAxe = zombie.damageSources().mobAttack(zombie);
        lich.setShieldStrength(LichCombat.INITIAL_SHIELDS);
        for (int hit = 0; hit < LichCombat.SHIELD_BREAK_HITS_PER_SHIELD - 1; hit++) lich.hurt(enemyAxe, 10.0F);
        helper.assertTrue(lich.getShieldStrength() == LichCombat.INITIAL_SHIELDS,
                "Two enemy axe hits must not yet break a shield");
        lich.hurt(enemyAxe, 10.0F);
        helper.assertTrue(lich.getShieldStrength() == LichCombat.INITIAL_SHIELDS - 1,
                "Third enemy axe hit must break one shield without a player charge");

        // Magic damage (> 2.0) breaks 1 shield in a single hit; tiny <= 2.0 ticks must not cheese shields.
        lich.setShieldStrength(LichCombat.INITIAL_SHIELDS);
        DamageSource magic = lich.damageSources().magic();
        lich.hurt(magic, 2.0F);
        helper.assertTrue(lich.getShieldStrength() == LichCombat.INITIAL_SHIELDS,
                "Magic damage <= 2.0 must not break a shield");
        lich.hurt(magic, 6.0F);
        helper.assertTrue(lich.getShieldStrength() == LichCombat.INITIAL_SHIELDS - 1,
                "One magic hit (> 2.0) must break one shield immediately");
        lich.hurt(lich.damageSources().indirectMagic(player, player), 6.0F);
        helper.assertTrue(lich.getShieldStrength() == LichCombat.INITIAL_SHIELDS - 2,
                "One indirect magic hit (> 2.0) must break one shield immediately");
        helper.assertTrue(lich.getHealth() == lich.getMaxHealth(), "Shielded magic hits must never reduce health");
        lich.discard();
        helper.succeed();
    }

    private static void setAttackCharge(Player player, int ticks) {
        try {
            java.lang.reflect.Field field;
            try {
                field = LivingEntity.class.getDeclaredField("attackStrengthTicker");
            } catch (NoSuchFieldException e) {
                field = LivingEntity.class.getDeclaredField("f_20922_");
            }
            field.setAccessible(true);
            field.setInt(player, ticks);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to set player attack charge", e);
        }
    }
}
