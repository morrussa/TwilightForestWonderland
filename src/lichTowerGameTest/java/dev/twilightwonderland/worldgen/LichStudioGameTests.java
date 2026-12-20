package dev.twilightwonderland.worldgen;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.isolation.IsolationAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.block.entity.spawner.LichSpawnerBlockEntity;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LichStudioGameTests {
    private static FakePlayer visitor(ServerLevel level, BlockPos anchor) {
        level.getChunkAt(anchor);
        ((IsolationAccess.Level) level).isolation$entities().updateChunkStatus(new ChunkPos(anchor), Visibility.TICKING);
        level.setBlockAndUpdate(anchor, LichTowerBlocks.LICH_STUDIO_ANCHOR.get().defaultBlockState());
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "StudioVisitor"));
        player.moveTo(Vec3.atBottomCenterOf(anchor.east(3)));
        player.setGameMode(GameType.CREATIVE);
        level.addNewPlayer(player);
        return player;
    }

    private static void advance(ServerLevel level, LichStudioAnchorBlockEntity studio, int ticks) {
        for (int i = 0; i < ticks && !studio.isRemoved(); i++) {
            LichStudioAnchorBlockEntity.serverTick(level, studio.getBlockPos(), studio.getBlockState(), studio);
        }
    }

    @GameTest(template = "empty", batch = "studio_visibility")
    public static void hiddenPainterStillOwnsItsStudio(GameTestHelper helper) {
        var level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        var pos = new BlockPos(129, 204, 129);
        var seat = pos.west(2);
        var player = visitor(level, pos);
        var entities = ((IsolationAccess.Level) level).isolation$entities();
        level.getChunkAt(seat);
        entities.updateChunkStatus(new ChunkPos(seat), Visibility.TICKING);
        level.setBlockAndUpdate(seat, LichTowerBlocks.LICH_STUDIO_STOOL.get().defaultBlockState());
        var studio = (LichStudioAnchorBlockEntity) level.getBlockEntity(pos);
        try {
            var original = studio.spawnDormantPainter(level);
            helper.assertTrue(original != null && level.getEntity(original.getUUID()) == original, "Original painter missing");
            entities.updateChunkStatus(new ChunkPos(seat), Visibility.HIDDEN);
            helper.assertTrue(level.getEntity(original.getUUID()) == null && !original.isRemoved(), "Painter must be hidden, not dead");
            advance(level, studio, 220);
            studio.load(studio.saveWithoutMetadata());
            advance(level, studio, 22);
            entities.updateChunkStatus(new ChunkPos(seat), Visibility.TICKING);
            var liches = level.getEntitiesOfClass(WonderlandLich.class, new AABB(pos).inflate(16));
            helper.assertTrue(liches.size() == 1 && liches.get(0) == original && studio.spawnDormantPainter(level) == original,
                    "A missing lookup or a repeat request must not create a second boss");
            original.discard();
            advance(level, studio, 22);
            var next = level.getEntitiesOfClass(WonderlandLich.class, new AABB(pos).inflate(16));
            helper.assertTrue(next.size() == 1 && next.get(0) != original, "A confirmed discard must allow restaging");
            helper.succeed();
        } finally {
            entities.updateChunkStatus(new ChunkPos(seat), Visibility.TICKING);
            level.getEntitiesOfClass(WonderlandLich.class, new AABB(pos).inflate(16)).forEach(Entity::discard);
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            level.removeBlock(seat, false);
            level.removeBlock(pos, false);
        }
    }

    @GameTest(template = "empty", batch = "studio_fallback")
    public static void disabledReworkKeepsTheOriginalBossEntrance(GameTestHelper helper) {
        var level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        var pos = new BlockPos(200, 204, 200);
        var player = visitor(level, pos);
        var studio = (LichStudioAnchorBlockEntity) level.getBlockEntity(pos);
        var config = WonderlandConfig.WONDERLAND_LICH_ENABLED;
        boolean enabled = config.get();
        try {
            config.set(false);
            advance(level, studio, 22);
            helper.assertTrue(level.getBlockEntity(pos) instanceof LichSpawnerBlockEntity
                            && level.getEntitiesOfClass(WonderlandLich.class, new AABB(pos).inflate(16)).isEmpty(),
                    "A new court must hand off to Twilight Forest's own spawner when the rework is disabled");
            helper.succeed();
        } finally {
            config.set(enabled);
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            level.removeBlock(pos, false);
        }
    }

    @GameTest(template = "empty", batch = "studio_outcomes")
    public static void unloadedStudioConsumesOnlyItsOwnResultOnce(GameTestHelper helper) {
        var level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        var pos = new BlockPos(232, 204, 232);
        var player = visitor(level, pos);
        var studio = (LichStudioAnchorBlockEntity) level.getBlockEntity(pos);
        UUID discarded = UUID.randomUUID(), defeated = UUID.randomUUID();
        var data = LichStudioOutcomes.get(level);
        try {
            var saved = studio.saveWithoutMetadata();
            saved.putString("Stage", "COMBAT_ACTIVE");
            saved.putUUID("LichUuid", discarded);
            studio.load(saved);
            data.record(defeated, true);
            advance(level, studio, 22);
            helper.assertTrue(studio.stage() == LichStudioAnchorBlockEntity.Stage.COMBAT_ACTIVE,
                    "A different encounter's death must not conquer this room");
            data.record(discarded, false);
            var restored = LichStudioOutcomes.load(data.save(new CompoundTag()));
            helper.assertTrue(Boolean.FALSE.equals(restored.take(discarded)) && Boolean.TRUE.equals(restored.take(defeated))
                    && restored.take(defeated) == null, "Pending outcomes must survive saving and be consumed once");
            advance(level, studio, 11);
            helper.assertTrue(studio.stage() == LichStudioAnchorBlockEntity.Stage.WAITING, "Discard must release the seat");
            saved.putUUID("LichUuid", defeated);
            studio.load(saved);
            advance(level, studio, 22);
            helper.assertTrue(studio.stage() == LichStudioAnchorBlockEntity.Stage.CONQUERED
                    && studio.spawnDormantPainter(level) == null, "A confirmed death must permanently retire the studio");
            helper.succeed();
        } finally {
            data.take(discarded);
            data.take(defeated);
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            level.removeBlock(pos, false);
        }
    }
}
