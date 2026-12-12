package dev.twilightwonderland.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import twilightforest.block.WroughtIronFenceBlock;
import twilightforest.init.TFBlocks;

/**
 * Shared local-to-world coordinate transforms and Minecraft-authentic detailing helpers
 * for Wonderland dark-fairy-tale worldgen structures.
 *
 * <p>Canonical local space uses {@code facing = Direction.SOUTH}:
 * {@code +Z} is forward, {@code -Z} is backward, {@code +X} is east, {@code -X} is west.
 * Every {@link #worldPos} transform matches {@link BlockState#rotate(Rotation)} identically.
 */
final class WonderlandStructureHelper {
    private WonderlandStructureHelper() {}

    static Rotation rotationFor(Direction facing) {
        return switch (facing) {
            case SOUTH -> Rotation.NONE;
            case WEST -> Rotation.CLOCKWISE_90;
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    static BlockPos worldPos(BlockPos anchor, Direction facing, int localX, int localY, int localZ) {
        return switch (facing) {
            case SOUTH -> anchor.offset(localX, localY, localZ);
            case WEST -> anchor.offset(-localZ, localY, localX);
            case NORTH -> anchor.offset(-localX, localY, -localZ);
            case EAST -> anchor.offset(localZ, localY, -localX);
            default -> anchor.offset(localX, localY, localZ);
        };
    }

    static double worldX(BlockPos anchor, Direction facing, double localX, double localZ) {
        double cx = anchor.getX() + 0.5D;
        return switch (facing) {
            case SOUTH -> cx + localX;
            case WEST -> cx - localZ;
            case NORTH -> cx - localX;
            case EAST -> cx + localZ;
            default -> cx + localX;
        };
    }

    static double worldZ(BlockPos anchor, Direction facing, double localX, double localZ) {
        double cz = anchor.getZ() + 0.5D;
        return switch (facing) {
            case SOUTH -> cz + localZ;
            case WEST -> cz + localX;
            case NORTH -> cz - localZ;
            case EAST -> cz - localX;
            default -> cz + localZ;
        };
    }

    static float rotateYaw(Direction facing, float canonicalSouthYaw) {
        float offset = switch (facing) {
            case SOUTH -> 0.0F;
            case WEST -> 90.0F;
            case NORTH -> 180.0F;
            case EAST -> 270.0F;
            default -> 0.0F;
        };
        float yaw = (canonicalSouthYaw + offset) % 360.0F;
        return yaw < 0.0F ? yaw + 360.0F : yaw;
    }

    static BoundingBox rotatedBounds(BlockPos anchor, Direction facing,
                                     int minX, int minY, int minZ,
                                     int maxX, int maxY, int maxZ) {
        BlockPos a = worldPos(anchor, facing, minX, minY, minZ);
        BlockPos b = worldPos(anchor, facing, maxX, maxY, maxZ);
        return BoundingBox.fromCorners(a, b);
    }

    static void setBlock(WorldGenLevel level, BoundingBox clip, BlockPos anchor, Direction facing,
                         int localX, int localY, int localZ, BlockState canonicalState) {
        BlockPos pos = worldPos(anchor, facing, localX, localY, localZ);
        if (!clip.isInside(pos) || level.isOutsideBuildHeight(pos)) return;
        level.setBlock(pos, canonicalState.rotate(rotationFor(facing)), Block.UPDATE_CLIENTS);
    }

    static void setBlockIfReplaceable(WorldGenLevel level, BoundingBox clip, BlockPos anchor, Direction facing,
                                      int localX, int localY, int localZ, BlockState canonicalState) {
        BlockPos pos = worldPos(anchor, facing, localX, localY, localZ);
        if (!clip.isInside(pos) || level.isOutsideBuildHeight(pos)) return;
        BlockState existing = level.getBlockState(pos);
        if (existing.isAir() || existing.canBeReplaced()) {
            level.setBlock(pos, canonicalState.rotate(rotationFor(facing)), Block.UPDATE_CLIENTS);
        }
    }

    static void fillDownward(WorldGenLevel level, BoundingBox clip, BlockPos anchor, Direction facing,
                             int localX, int startLocalY, int localZ, int maxDepth, BlockState material) {
        BlockPos top = worldPos(anchor, facing, localX, startLocalY, localZ);
        if (!clip.isInside(top)) return;
        BlockState rotated = material.rotate(rotationFor(facing));
        int minY = Math.max(level.getMinBuildHeight() + 1, top.getY() - maxDepth);
        var cursor = new BlockPos.MutableBlockPos(top.getX(), top.getY(), top.getZ());
        for (int y = top.getY(); y >= minY; y--) {
            cursor.setY(y);
            BlockState existing = level.getBlockState(cursor);
            if (y < top.getY() && existing.isFaceSturdy(level, cursor, Direction.UP)
                    && level.getFluidState(cursor).isEmpty()) {
                break;
            }
            level.setBlock(cursor, rotated, Block.UPDATE_CLIENTS);
        }
    }

    static BlockState fence(Block block, boolean north, boolean south, boolean east, boolean west) {
        return block.defaultBlockState()
                .setValue(FenceBlock.NORTH, north)
                .setValue(FenceBlock.SOUTH, south)
                .setValue(FenceBlock.EAST, east)
                .setValue(FenceBlock.WEST, west);
    }

    static BlockState wroughtIronFence(WroughtIronFenceBlock.PostState post,
                                       boolean north, boolean south, boolean east, boolean west) {
        return TFBlocks.WROUGHT_IRON_FENCE.get().defaultBlockState()
                .setValue(WroughtIronFenceBlock.POST, post)
                .setValue(WroughtIronFenceBlock.NORTH_FENCE,
                        north ? WroughtIronFenceBlock.FenceSide.FULL : WroughtIronFenceBlock.FenceSide.NONE)
                .setValue(WroughtIronFenceBlock.SOUTH_FENCE,
                        south ? WroughtIronFenceBlock.FenceSide.FULL : WroughtIronFenceBlock.FenceSide.NONE)
                .setValue(WroughtIronFenceBlock.EAST_FENCE,
                        east ? WroughtIronFenceBlock.FenceSide.FULL : WroughtIronFenceBlock.FenceSide.NONE)
                .setValue(WroughtIronFenceBlock.WEST_FENCE,
                        west ? WroughtIronFenceBlock.FenceSide.FULL : WroughtIronFenceBlock.FenceSide.NONE);
    }

    static void placeWaxedSign(WorldGenLevel level, BoundingBox clip, BlockPos anchor, Direction facing,
                               int localX, int localY, int localZ, BlockState canonicalSignState,
                               DyeColor inkColor, boolean glowing, Component... lines) {
        BlockPos pos = worldPos(anchor, facing, localX, localY, localZ);
        if (!clip.isInside(pos) || level.isOutsideBuildHeight(pos)) return;
        level.setBlock(pos, canonicalSignState.rotate(rotationFor(facing)), Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            SignText front = sign.getFrontText().setColor(inkColor).setHasGlowingText(glowing);
            for (int i = 0; i < 4; i++) {
                Component line = i < lines.length && lines[i] != null ? lines[i] : Component.empty();
                front = front.setMessage(i, line);
            }
            if (sign.getLevel() != null) {
                sign.setText(front, true);
                sign.setWaxed(true);
            } else {
                // During WorldGenRegion decoration, ProtoChunk block entities have a null level;
                // load() populates front_text and is_waxed without invoking level.sendBlockUpdated().
                CompoundTag tag = sign.saveWithoutMetadata();
                SignText.DIRECT_CODEC.encodeStart(NbtOps.INSTANCE, front)
                        .result()
                        .ifPresent(encoded -> tag.put("front_text", encoded));
                tag.putBoolean("is_waxed", true);
                sign.load(tag);
            }
        }
    }

    static void placeLootContainer(WorldGenLevel level, BoundingBox clip, BlockPos anchor, Direction facing,
                                   int localX, int localY, int localZ, BlockState canonicalContainerState,
                                   ResourceLocation lootTable, long lootSeed) {
        BlockPos pos = worldPos(anchor, facing, localX, localY, localZ);
        if (!clip.isInside(pos) || level.isOutsideBuildHeight(pos)) return;
        level.setBlock(pos, canonicalContainerState.rotate(rotationFor(facing)), Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity container) {
            container.setLootTable(lootTable, lootSeed);
        }
    }

    static boolean isSoftVegetationOrTree(BlockState state) {
        return state.isAir()
                || state.canBeReplaced()
                || state.is(Blocks.GRASS)
                || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.FERN)
                || state.is(Blocks.LARGE_FERN)
                || state.is(Blocks.VINE)
                || state.is(net.minecraft.tags.BlockTags.LEAVES)
                || state.is(net.minecraft.tags.BlockTags.LOGS)
                || state.is(net.minecraft.tags.BlockTags.FLOWERS)
                || state.is(net.minecraft.tags.BlockTags.SAPLINGS)
                || state.is(TFBlocks.FALLEN_LEAVES.get())
                || state.is(TFBlocks.MOSS_PATCH.get())
                || state.is(TFBlocks.CLOVER_PATCH.get())
                || state.is(TFBlocks.MAYAPPLE.get())
                || state.is(TFBlocks.FIDDLEHEAD.get())
                || state.is(TFBlocks.MUSHGLOOM.get())
                || state.is(TFBlocks.FIREFLY.get());
    }

    static long hash2D(long seed, int x, int z, long salt) {
        long h = seed ^ salt;
        h ^= x * 0x9E3779B97F4A7C15L;
        h = Long.rotateLeft(h, 27) * 0xBF58476D1CE4E5B9L;
        h ^= z * 0x94D049BB133111EBL;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }
}
