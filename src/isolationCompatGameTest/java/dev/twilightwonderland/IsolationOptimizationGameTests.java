package dev.twilightwonderland;

import dev.twilightwonderland.isolation.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.*;
import java.util.*;

/** Real world behavior exercised alongside optimization mods; no altered production rules. */
@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IsolationOptimizationGameTests {
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "optimization_poi_reset")
    public static void optimizedPoiColumnIndexesSurviveForgetting(GameTestHelper helper) throws Exception {
        var service = IsolationService.get(helper.getLevel().getServer());
        int x = 500;
        Set<Integer> used = new HashSet<>();
        service.directory.regions().forEach(r -> used.add(r.area.x()));
        while (used.contains(x)) x++;
        IsolationArea area = new IsolationArea(x, 500);
        BlockPos old = new BlockPos(area.x() * 512 + 8, 80, area.z() * 512 + 8);
        var chunk = new net.minecraft.world.level.ChunkPos(old);
        var poi = service.root.getPoiManager();
        var home = service.root.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.POINT_OF_INTEREST_TYPE)
                .getHolderOrThrow(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME);
        poi.add(old, home);
        var any = net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY;
        helper.assertTrue(poi.getInChunk(type -> type == home, chunk, any).anyMatch(p -> p.getPos().equals(old)),
                "Warm the optimizer's column index before forgetting");
        poi.flush(chunk);
        ((IsolationAccess.Poi) poi).isolation$flush().join();
        var region = service.directory.region(area);
        region.resetPending = true;
        service.directory.save(region);
        helper.assertTrue(service.tryReset(region), "Unloaded region with cached POI must enter reset");
        var completion = service.resetCompletion(area);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(completion.isDone(), "Waiting for POI reset"))
                .thenExecute(() -> {
                    completion.join();
                    helper.assertTrue(poi.getInChunk(type -> type == home, chunk, any).noneMatch(p -> p.getPos().equals(old)),
                            "The optimizer's secondary column index must forget removed POI");
                    BlockPos replacement = old.above(32);
                    poi.add(replacement, home);
                    helper.assertTrue(poi.getInChunk(type -> type == home, chunk, any).anyMatch(p -> p.getPos().equals(replacement)),
                            "Regenerated POI must remain discoverable after cached columns were invalidated");
                    poi.remove(replacement);
                }).thenSucceed();
    }
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "optimization_world_state")
    public static void lightingRedstoneAndExperienceStayInTheirScenes(GameTestHelper helper) throws Exception {
        var service = IsolationService.get(helper.getLevel().getServer());
        IsolationArea area = new IsolationArea(31, 31);
        UUID id = UUID.randomUUID();
        var region = service.directory.region(area);
        region.branches.put(id, false);
        service.directory.save(region);
        ForkLevel fork = service.open(area, id, region.epoch);
        BlockPos at = new BlockPos(area.x() * 512 + 8, 220, area.z() * 512 + 8);
        int cx = at.getX() >> 4, cz = at.getZ() >> 4;
        service.root.setChunkForced(cx, cz, true);
        fork.setChunkForced(cx, cz, true);
        for (var level : List.of(service.root, fork)) {
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                level.setBlock(at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(at.offset(x, 0, z), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(at.offset(x, 1, z), Blocks.AIR.defaultBlockState(), 3);
            }
            level.setBlock(at.east(), Blocks.REDSTONE_WIRE.defaultBlockState(), 3);
        }
        fork.setBlock(at, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        BlockPos light = at.north(2);
        fork.setBlock(light, Blocks.GLOWSTONE.defaultBlockState(), 3);
        ExperienceOrb privateOrb = new ExperienceOrb(fork, at.getX() + 2.5, 221, at.getZ() + 2.5, 7);
        ExperienceOrb publicOrb = new ExperienceOrb(service.root, at.getX() + 2.5, 221, at.getZ() + 2.5, 3);
        fork.addFreshEntity(privateOrb);
        service.root.addFreshEntity(publicOrb);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(fork.getBlockState(at.east()).getValue(RedStoneWireBlock.POWER) == 15,
                    "The isolated redstone wire must receive power");
            helper.assertTrue(service.root.getBlockState(at.east()).getValue(RedStoneWireBlock.POWER) == 0,
                    "Redstone optimization must not route updates to the other scene");
            helper.assertTrue(fork.getBrightness(LightLayer.BLOCK, light) == 15,
                    "Isolated light engine must finish the glowstone update");
            helper.assertTrue(service.root.getBrightness(LightLayer.BLOCK, light) == 0,
                    "Light caches must distinguish the two scenes with identical dimension keys");
        }).thenIdle(40).thenExecute(() -> {
            AABB box = new AABB(at).inflate(5);
            helper.assertTrue(fork.getEntitiesOfClass(ExperienceOrb.class, box).stream().noneMatch(e -> e.getUUID().equals(publicOrb.getUUID()))
                            && service.root.getEntitiesOfClass(ExperienceOrb.class, box).stream().noneMatch(e -> e.getUUID().equals(privateOrb.getUUID())),
                    "Experience merging and entity queries must remain scene-local");
            privateOrb.remove(Entity.RemovalReason.DISCARDED);
            publicOrb.remove(Entity.RemovalReason.DISCARDED);
            fork.setChunkForced(cx, cz, false);
            service.root.setChunkForced(cx, cz, false);
            try { service.closeFork(fork); } catch (Exception e) { throw new RuntimeException(e); }
            region.branches.remove(id);
            try { service.directory.save(region); } catch (Exception e) { throw new RuntimeException(e); }
        }).thenSucceed();
    }
}
