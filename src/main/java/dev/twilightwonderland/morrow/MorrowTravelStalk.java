package dev.twilightwonderland.morrow;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.isolation.IsolationArea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import twilightforest.init.TFBlocks;
import twilightforest.init.TFItems;
import twilightforest.init.TFSounds;
import twilightforest.init.TFStructures;
import twilightforest.world.components.structures.trollcave.CloudCastleComponent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** A small, retroactive addition to a real CloudCastleComponent. Never runs during chunk generation. */
final class MorrowTravelStalk {
    private static final String ROOT = "twilight_wonderland:morrow_root";
    private static final String HEIGHT = "twilight_wonderland:morrow_height";
    private static final int MAX = 256;
    private static final int MIN = 4;

    static int height(int soilY, int ceiling) {
        // Leave headroom even if the player climbs all the way onto the cut end.
        return Math.max(0, Math.min(MAX, ceiling - soilY - 3));
    }

    private static BlockPos signAt(BlockPos root) {
        return root.north(2);
    }

    @Nullable
    private static SignBlockEntity marker(Level level, BlockPos root) {
        BlockPos pos = signAt(root);
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof SignBlockEntity sign)) return null;
        var tag = sign.getPersistentData();
        return tag.contains(ROOT) && tag.getLong(ROOT) == root.asLong() ? sign : null;
    }

    /** Read only live chunks, including the referenced start. Getting a StructureManager start
     * unconditionally here would also generate distant chunks on legacy or sparse saves. */
    static void discover(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!WonderlandLevels.isWonderland(level)) return;
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(TFStructures.TROLL_CAVE);
        if (structure == null) return;
        var here = player.chunkPosition();
        var chunks = level.getChunkSource();
        var chunk = chunks.getChunkNow(here.x, here.z);
        if (chunk == null) return;
        for (long reference : chunk.getReferencesForStructure(structure)) {
            var origin = chunks.getChunkNow(ChunkPos.getX(reference), ChunkPos.getZ(reference));
            if (origin == null) continue;
            var start = origin.getStartForStructure(structure);
            if (start == null || !start.isValid()) continue;
            for (var piece : start.getPieces()) {
                if (!(piece instanceof CloudCastleComponent)) continue;
                var bounds = piece.getBoundingBox();
                // TF 4.3: the 16x16 house is at local 8..23, not centered in its 65-wide box.
                BlockPos floor = new BlockPos(bounds.minX() + 8, bounds.minY() + 3, bounds.minZ() + 8);
                if (!floor.offset(8, 1, 8).closerThan(player.blockPosition(), 32) || !loaded(level, floor)) continue;
                if (!level.getBlockState(floor.offset(7, 0, 7)).is(TFBlocks.FLUFFY_CLOUD.get())
                        && !level.getBlockState(floor.offset(15, 2, 7)).is(TFBlocks.GIANT_COBBLESTONE.get())) continue;
                install(level, floor);
                return;
            }
        }
    }

    private static boolean loaded(ServerLevel level, BlockPos floor) {
        for (int cx = (floor.getX() - 3) >> 4; cx <= (floor.getX() + 21) >> 4; cx++)
            for (int cz = (floor.getZ() - 3) >> 4; cz <= (floor.getZ() + 11) >> 4; cz++)
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
        return true;
    }

    private static void install(ServerLevel level, BlockPos floor) {
        BlockPos root = floor.offset(19, 1, 8);
        if (height(root.getY(), level.getMaxBuildHeight()) < MIN
                || level instanceof ForkLevel fork && !fork.area.equals(IsolationArea.at(root))
                || marker(level, root) != null || !level.isEmptyBlock(root.above())
                || !level.isEmptyBlock(root.west())) return;
        // Fill only gaps in the cloud. The two-wide ledge meets the west-facing doorway.
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        for (int x = -2; x <= 20; x++) {
            for (int z = -2; z <= 10; z++) {
                if ((x >= 0 && x < 16 && z >= 0) || (x < 0 && z > 7)) continue;
                BlockPos pos = floor.offset(x, 0, z);
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.is(TFBlocks.WISPY_CLOUD.get())) {
                    plan.put(pos, TFBlocks.FLUFFY_CLOUD.get().defaultBlockState());
                }
            }
        }
        plan.put(root, TFBlocks.UBEROUS_SOIL.get().defaultBlockState());
        plan.put(signAt(root), Blocks.DARK_OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 4));
        // A snapped, crooked stem with a dry tendril hanging down beside the empty seed bed.
        BlockPos dry = root.east();
        for (int i = 0; i < 5; i++) plan.put(dry.above(i), Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState());
        plan.put(dry.above(4).south(), Blocks.DARK_OAK_FENCE.defaultBlockState());
        plan.put(dry.above(4).south(2), Blocks.DARK_OAK_LOG.defaultBlockState());
        plan.put(dry.above(3).south(2), Blocks.HANGING_ROOTS.defaultBlockState());
        for (var entry : plan.entrySet()) {
            BlockPos pos = entry.getKey();
            var state = level.getBlockState(pos);
            if (!level.getWorldBorder().isWithinBounds(pos) || (!state.isAir() && !state.is(TFBlocks.WISPY_CLOUD.get()))
                    || level.getBlockEntity(pos) != null || !level.isUnobstructed(entry.getValue(), pos,
                    net.minecraft.world.phys.shapes.CollisionContext.empty())) return;
        }
        BlockPos support = signAt(root).below();
        if (!plan.containsKey(support) && !level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)) return;
        for (var entry : plan.entrySet()) level.setBlock(entry.getKey(), entry.getValue(), 2);
        if (!(level.getBlockEntity(signAt(root)) instanceof SignBlockEntity sign)) return;
        SignText text = new SignText().setColor(DyeColor.WHITE).setHasGlowingText(true);
        for (int i = 0; i < 4; i++) text = text.setMessage(i, Component.translatable(MorrowTravel.PREFIX + "sign." + i));
        sign.setText(text, true);
        sign.setText(text, false);
        sign.setWaxed(true);
        sign.getPersistentData().putLong(ROOT, root.asLong());
        sign.setChanged();
    }

    static void plant(ServerPlayer player, PlayerInteractEvent.RightClickBlock event) {
        ServerLevel level = player.serverLevel();
        BlockPos root = event.getPos();
        if (!WonderlandLevels.isWonderland(level) || !event.getItemStack().is(TFItems.MAGIC_BEANS.get())
                || !level.getBlockState(root).is(TFBlocks.UBEROUS_SOIL.get())) return;
        SignBlockEntity sign = marker(level, root);
        if (sign == null) return; // Every other use belongs to Twilight Forest.
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        if (player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, root)
                || !player.mayUseItemAt(root, Direction.UP, event.getItemStack())
                || level.getServer().getLevel(Morrow.KEY) == null
                || level instanceof ForkLevel fork && !fork.area.equals(IsolationArea.at(root))) return;
        int top = height(root.getY(), level.getMaxBuildHeight());
        for (int i = 1; i <= top; i++) {
            BlockPos stem = root.above(i);
            if (!level.isEmptyBlock(stem) || !level.isEmptyBlock(stem.west())
                    || !level.getWorldBorder().isWithinBounds(stem.west())
                    || !level.mayInteract(player, stem) || !level.mayInteract(player, stem.west())
                    || !level.getEntitiesOfClass(LivingEntity.class, new AABB(stem),
                    e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
                top = i - 1;
                break;
            }
        }
        if (top < MIN || top != height(root.getY(), level.getMaxBuildHeight())
                || !level.isEmptyBlock(root.west()) || !level.mayInteract(player, root.west())) {
            MorrowTravel.hint(player, "blocked");
            return;
        }
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        plan.put(root, Blocks.DIRT.defaultBlockState());
        BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST);
        for (int i = 0; i <= top; i++) {
            if (i != 0) plan.put(root.above(i), TFBlocks.HUGE_STALK.get().defaultBlockState());
            plan.put(root.west().above(i), ladder);
        }
        if (!place(player, plan)) return;
        sign.getPersistentData().putInt(HEIGHT, top);
        sign.setChanged();
        // Planting is not a player break: never mark a whole isolation region for destructive reset.
        if (!player.getAbilities().instabuild) event.getItemStack().shrink(1);
        player.awardStat(Stats.ITEM_USED.get(TFItems.MAGIC_BEANS.get()));
        level.playSound(null, root, TFSounds.BEANSTALK_GROWTH.get(), SoundSource.BLOCKS, 1.4F, 1.15F);
        MorrowTravel.hint(player, "climb");
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
    }

    private static boolean place(ServerPlayer player, Map<BlockPos, BlockState> plan) {
        ServerLevel level = player.serverLevel();
        var changes = new ArrayList<BlockSnapshot>();
        boolean accepted = false;
        try {
            for (var entry : plan.entrySet()) {
                changes.add(BlockSnapshot.create(level.dimension(), level, entry.getKey()));
                if (!level.setBlock(entry.getKey(), entry.getValue(), 2)) return false;
            }
            accepted = !ForgeEventFactory.onMultiBlockPlace(player, changes, Direction.UP);
            return accepted;
        } finally {
            if (!accepted) {
                for (int i = changes.size() - 1; i >= 0; i--) changes.get(i).restore(true, false);
            }
        }
    }

    record Climb(BlockPos root, int height) {
        double progress(double y) {
            return Math.max(0, Math.min(1, (y - root.getY()) / (height - 1.0)));
        }
    }

    /** Client infers mist from the local blocks only. Only the server can authenticate a planted site. */
    @Nullable
    static Climb climb(Level level, BlockPos feet) {
        if (!WonderlandLevels.isWonderland(level) || !level.getBlockState(feet).is(Blocks.LADDER)) return null;
        BlockPos root = feet.east();
        if (!level.isLoaded(root)) return null;
        int down = 0;
        while (down < MAX && level.getBlockState(root).is(TFBlocks.HUGE_STALK.get())) {
            root = root.below();
            down++;
        }
        if (!level.getBlockState(root).is(Blocks.DIRT) || !level.isLoaded(signAt(root))
                || !level.getBlockState(signAt(root)).is(Blocks.DARK_OAK_SIGN)) return null;
        int top = 0;
        if (level.isClientSide) {
            while (top < MAX && level.getBlockState(root.above(top + 1)).is(TFBlocks.HUGE_STALK.get())) top++;
        } else {
            SignBlockEntity sign = marker(level, root);
            if (sign == null) return null;
            top = sign.getPersistentData().getInt(HEIGHT);
        }
        if (top < MIN || top > height(root.getY(), level.getMaxBuildHeight()) || down > top) return null;
        return new Climb(root, top);
    }

    @Nullable
    static Climb top(Level level, BlockPos feet) {
        var climb = climb(level, feet);
        if (climb == null && level.getBlockState(feet.below()).is(TFBlocks.HUGE_STALK.get()))
            climb = climb(level, feet.below().west());
        return climb != null && climb.progress(feet.getY()) >= 1 ? climb : null;
    }

    private MorrowTravelStalk() {}
}
