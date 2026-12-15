package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.lich.LichEntities;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Regression guard for the reported "meet the Lich, then save" crash.
 *
 * <p>A boss that is alive and mid-fight has the most state to persist: phase, shields, the
 * {@code HomePos} global position and whatever the encounter mutated in the level. The test
 * engages the boss, serialises it, reloads the copy, and then asks the server for a full
 * {@code saveEverything} pass over every dimension, so a save-path failure surfaces here instead
 * of in a player's world.
 */
@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LichSavePersistenceTests {

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void savingAfterMeetingTheLichKeepsTheWorldWritable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        BlockPos base = helper.absolutePos(new BlockPos(3, 2, 3));
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                level.setBlockAndUpdate(base.offset(x, -1, z), Blocks.BEDROCK.defaultBlockState());
            }
        }

        WonderlandLich lich = LichEntities.WONDERLAND_LICH.get().create(level);
        helper.assertTrue(lich != null, "Wonderland Lich must be creatable");
        lich.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0F, 0.0F);
        lich.setRestrictionPoint(GlobalPos.of(level.dimension(), base));
        level.addFreshEntity(lich);

        Zombie quarry = EntityType.ZOMBIE.create(level);
        if (quarry != null) {
            quarry.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 2.5, 0.0F, 0.0F);
            level.addFreshEntity(quarry);
            lich.setTarget(quarry);
        }

        // "Encounter" the boss: run the real server AI, boss bar, phase and tower-link refresh.
        for (int tick = 0; tick < 60; tick++) {
            lich.setDeltaMovement(Vec3.ZERO);
            lich.tick();
        }
        helper.assertTrue(lich.getTarget() != null, "The Lich must stay engaged during the encounter");

        CompoundTag tag = lich.saveWithoutId(new CompoundTag());
        helper.assertTrue(tag.contains("WonderlandLichPhase"), "Phase must be persisted");
        helper.assertTrue(tag.contains("HomePos"), "Home point must be persisted");
        helper.assertTrue(tag.getInt("ShieldStrength") > 0, "Shield strength must survive a near-intact fight");

        WonderlandLich restored = LichEntities.WONDERLAND_LICH.get().create(level);
        helper.assertTrue(restored != null, "A loaded copy must be creatable");
        restored.load(tag);
        restored.moveTo(lich.getX(), lich.getY(), lich.getZ());
        for (int tick = 0; tick < 20; tick++) {
            restored.tick();
        }
        helper.assertTrue(restored.getPhase() == lich.getPhase(), "Phase must survive the round trip");
        helper.assertTrue(restored.getRestrictionPoint() != null, "Home point must survive the round trip");

        boolean saved = server.saveEverything(false, false, true);
        helper.assertTrue(saved, "Saving every level with the Lich present must succeed");
        helper.assertTrue(!restored.isRemoved() && !lich.isRemoved(), "Both Liches must still be alive after saving");
        helper.succeed();
    }
}
