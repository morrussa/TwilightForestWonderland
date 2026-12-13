package dev.twilightwonderland;

import dev.twilightwonderland.combat.naga.NagaAccess;
import dev.twilightwonderland.combat.naga.NagaCombat;
import dev.twilightwonderland.combat.naga.NagaCombatGoal;
import dev.twilightwonderland.combat.naga.NagaEntities;
import dev.twilightwonderland.combat.naga.NagaMoveControl;
import dev.twilightwonderland.combat.naga.NagaRaycast;
import dev.twilightwonderland.combat.naga.WonderlandNaga;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.block.entity.spawner.NagaSpawnerBlockEntity;
import twilightforest.entity.ai.goal.NagaMovementPattern;
import twilightforest.init.TFBlocks;
import twilightforest.init.TFEntities;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.List;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaStartupGameTests {
    @GameTest(template = "empty")
    public static void wonderlandNagaIsCleanlySeparatedFromOriginalTwilightForestNaga(GameTestHelper helper) {
        for (var dimension : List.of(TFGenerationSettings.DIMENSION_KEY, WonderlandLevels.KEY)) {
            var level = helper.getLevel().getServer().getLevel(dimension);
            helper.assertTrue(level != null, "Missing test dimension " + dimension.location());
            String where = " in " + dimension.location();

            // 1. Original TFEntities.NAGA must remain 100% untouched vanilla Twilight Forest Naga everywhere.
            var original = TFEntities.NAGA.get().create(level);
            helper.assertTrue(original != null, "Could not create original TF Naga" + where);
            try {
                helper.assertTrue(!(original instanceof NagaAccess) && !(original instanceof WonderlandNaga),
                        "Original TF Naga must not implement Wonderland NagaAccess" + where);
                helper.assertTrue(original.getAttributeBaseValue(Attributes.MAX_HEALTH) == 120,
                        "Original TF Naga base health must stay 120" + where);
                helper.assertTrue(original.getBbWidth() == 2F && original.getBbHeight() == 3F,
                        "Original TF Naga dimensions must stay untouched" + where);
                original.setPos(.5, level.getMaxBuildHeight() + 16, .5);
                original.finalizeSpawn(level, level.getCurrentDifficultyAt(original.blockPosition()), MobSpawnType.COMMAND, null, null);
                float expectedVanillaHealth = switch (level.getDifficulty()) {
                    case EASY -> 120;
                    case HARD -> 250;
                    default -> 200;
                };
                helper.assertTrue(original.getMaxHealth() == expectedVanillaHealth && original.getHealth() == expectedVanillaHealth,
                        "Original TF Naga spawn health mismatch" + where);
                helper.assertTrue(original.getMovementAI().getClass() == NagaMovementPattern.class
                                && original.getMoveControl() instanceof twilightforest.entity.ai.control.NagaMoveControl,
                        "Original TF Naga must keep upstream AI and MoveControl" + where);
                original.setNoAi(true);
                original.setNoGravity(true);
                original.setHealth(60);
                original.tick();
                var parts = original.getParts();
                helper.assertTrue(parts != null && parts.length == 12 && parts[6].getBbWidth() == 2F && parts[6].getBbHeight() == 2F
                                && parts[7].getBbWidth() == 0F,
                        "Original TF Naga health-based segment sizing must stay untouched" + where);
                helper.assertTrue(!NagaRaycast.handles(original) && !NagaRaycast.handles(parts[0]),
                        "Wonderland raycast must not intercept original TF Naga" + where);
                helper.assertTrue(parts[0].hurt(original.damageSources().generic(), 9F) && original.getHealth() == 54F,
                        "Original TF Naga segments must forward two-thirds damage" + where);
            } finally {
                original.discard();
            }

            // 2. Standalone twilight_wonderland:wonderland_naga must carry the full reworked boss behavior.
            var reworked = NagaEntities.WONDERLAND_NAGA.get().create(level);
            helper.assertTrue(reworked != null, "Could not create WonderlandNaga" + where);
            try {
                helper.assertTrue(reworked instanceof NagaAccess,
                        "WonderlandNaga must implement NagaAccess" + where);
                helper.assertTrue(reworked.getAttributeBaseValue(Attributes.MAX_HEALTH) == NagaCombat.MAX_HEALTH,
                        "WonderlandNaga base health must match reworked MAX_HEALTH" + where);
                helper.assertTrue(reworked.getBbWidth() == 3F && reworked.getBbHeight() == 2.4F,
                        "WonderlandNaga root dimensions mismatch" + where);
                reworked.setPos(.5, level.getMaxBuildHeight() + 16, .5);
                reworked.finalizeSpawn(level, level.getCurrentDifficultyAt(reworked.blockPosition()), MobSpawnType.COMMAND, null, null);
                helper.assertTrue(reworked.getMaxHealth() == NagaCombat.MAX_HEALTH && reworked.getHealth() == NagaCombat.MAX_HEALTH,
                        "WonderlandNaga spawn health mismatch" + where);
                helper.assertTrue(reworked.getMovementAI() instanceof NagaCombatGoal
                                && reworked.getMoveControl() instanceof NagaMoveControl,
                        "WonderlandNaga must use reworked AI and MoveControl" + where);
            } finally {
                reworked.discard();
            }

            // 3. Courtyard spawner routes by dimension: vanilla Naga in TF, WonderlandNaga in Wonderland.
            var spawner = new NagaSpawnerBlockEntity(BlockPos.ZERO, TFBlocks.NAGA_BOSS_SPAWNER.get().defaultBlockState());
            spawner.setLevel(level);
            try {
                var make = twilightforest.block.entity.spawner.BossSpawnerBlockEntity.class.getDeclaredMethod("makeMyCreature");
                make.setAccessible(true);
                var spawned = make.invoke(spawner);
                boolean expectReworked = WonderlandLevels.isWonderland(level);
                helper.assertTrue((spawned instanceof WonderlandNaga) == expectReworked,
                        "NagaSpawnerBlockEntity routed wrong boss class" + where + ": " + spawned.getClass().getName());
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError("Failed to inspect NagaSpawnerBlockEntity routing", ex);
            }
        }
        helper.succeed();
    }
}
