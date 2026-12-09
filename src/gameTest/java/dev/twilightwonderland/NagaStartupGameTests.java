package dev.twilightwonderland;

import dev.twilightwonderland.combat.naga.NagaAccess;
import dev.twilightwonderland.combat.naga.NagaCombat;
import dev.twilightwonderland.combat.naga.NagaCombatGoal;
import dev.twilightwonderland.combat.naga.NagaMoveControl;
import dev.twilightwonderland.combat.naga.NagaRaycast;
import dev.twilightwonderland.combat.naga.NagaTailImpact;
import dev.twilightwonderland.config.NagaStartupConfig;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.entity.ai.goal.NagaMovementPattern;
import twilightforest.init.TFEntities;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.List;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaStartupGameTests {
    @GameTest(template = "empty")
    public static void nagaStartupModeAppliesInBothForests(GameTestHelper helper) {
        boolean overhaul = NagaStartupConfig.enabled();
        helper.assertTrue(NagaTailImpact.Tracked.class.isAssignableFrom(Entity.class) == overhaul,
                "The overhaul-only collision hook must follow the startup mode");
        for (var dimension : List.of(TFGenerationSettings.DIMENSION_KEY, WonderlandLevels.KEY)) {
            var level = helper.getLevel().getServer().getLevel(dimension);
            helper.assertTrue(level != null, "Missing test dimension " + dimension.location());
            var naga = TFEntities.NAGA.get().create(level);
            helper.assertTrue(naga != null, "Could not create a fresh Naga in " + dimension.location());
            String where = " in " + dimension.location();
            try {
                helper.assertTrue((naga instanceof NagaAccess) == overhaul, "Naga mixin does not match the mode" + where);
                helper.assertTrue(naga.getAttributeBaseValue(Attributes.MAX_HEALTH)
                        == (overhaul ? NagaCombat.MAX_HEALTH : 120), "Incorrect base health" + where);
                helper.assertTrue(naga.getBbWidth() == (overhaul ? 3F : 2F) && naga.getBbHeight() == (overhaul ? 2.4F : 3F),
                        "Incorrect root dimensions" + where);
                naga.setPos(.5, level.getMaxBuildHeight() + 16, .5);
                naga.finalizeSpawn(level, level.getCurrentDifficultyAt(naga.blockPosition()), MobSpawnType.COMMAND, null, null);
                float expectedHealth = overhaul ? NagaCombat.MAX_HEALTH : switch (level.getDifficulty()) {
                    case EASY -> 120;
                    case HARD -> 250;
                    default -> 200;
                };
                helper.assertTrue(naga.getMaxHealth() == expectedHealth && naga.getHealth() == expectedHealth,
                        "Incorrect spawn health" + where);
                if (overhaul) {
                    helper.assertTrue(naga.getMovementAI() instanceof NagaCombatGoal && naga.getMoveControl() instanceof NagaMoveControl,
                            "Missing the global overhaul AI" + where);
                } else {
                    helper.assertTrue(naga.getMovementAI().getClass() == NagaMovementPattern.class
                                    && naga.getMoveControl() instanceof twilightforest.entity.ai.control.NagaMoveControl,
                            "Missing original TF AI" + where);
                    naga.setNoAi(true);
                    naga.setNoGravity(true);
                    naga.setHealth(60);
                    naga.tick();
                    var parts = naga.getParts();
                    helper.assertTrue(parts.length == 12 && parts[6].getBbWidth() == 2F && parts[6].getBbHeight() == 2F
                                    && parts[7].getBbWidth() == 0F,
                            "TF's original health-based section activation and size must apply" + where);
                    helper.assertTrue(!NagaRaycast.handles(naga) && !NagaRaycast.handles(parts[0]),
                            "Custom raycasts must not handle an original Naga" + where);
                    helper.assertTrue(parts[0].hurt(naga.damageSources().generic(), 9F) && naga.getHealth() == 54F,
                            "Original segments must forward two-thirds damage to the head" + where);
                }
            } finally {
                naga.discard();
            }
        }
        helper.succeed();
    }
}
