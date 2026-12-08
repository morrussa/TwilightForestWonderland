package dev.twilightwonderland.guillotine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.common.util.FakePlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * North-facing coordinates: X right, Z back, Y up; the origin is the bottom centre block.
 * Total 3x3x5 gothic scaffold with integrated approach steps (-Z), lunette (0,1,0),
 * open blade guide (0,2,0), blade socket (0,3,0), gothic crown (0,4,0),
 * kneeling bench (0,1,-1), and wicker head basket (0,1,1).
 */
public final class GuillotineStructure {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PART_INDEX = IntegerProperty.create("part", 0, 22);
    public static final int WIDTH = 3;
    public static final int DEPTH = 3;
    public static final int HEIGHT = 5;
    public static final int SOCKET_INDEX = 20;
    public static final List<BlockPos> OFFSETS = makeOffsets();
    private static volatile BiPredicate<ServerPlayer, GuillotineBlockEntity> returnHandler = (player, frame) -> false;

    private GuillotineStructure() {}

    private static List<BlockPos> makeOffsets() {
        List<BlockPos> offsets = new ArrayList<>();
        // 0..8: 3x3 scaffold platform & front lower step
        for (int z = -1; z <= 1; z++)
            for (int x = -1; x <= 1; x++) offsets.add(new BlockPos(x, 0, z));
        // 9..16: left & right gothic uprights (y = 1..4)
        for (int y = 1; y <= 4; y++) {
            offsets.add(new BlockPos(-1, y, 0));
            offsets.add(new BlockPos(1, y, 0));
        }
        // 17: gothic lintel & crown
        offsets.add(new BlockPos(0, 4, 0));
        // 18: lower & upper lunette
        offsets.add(new BlockPos(0, 1, 0));
        // 19: open guide cavity
        offsets.add(new BlockPos(0, 2, 0));
        // 20: blade socket (SOCKET_INDEX)
        offsets.add(new BlockPos(0, 3, 0));
        // 21: head basket behind blade (+Z)
        offsets.add(new BlockPos(0, 1, 1));
        // 22: sloped velvet kneeling bench in front (-Z)
        offsets.add(new BlockPos(0, 1, -1));
        return List.copyOf(offsets);
    }

    /** Main integration installs the guillotine ritual / return service here. */
    public static void setReturnHandler(BiPredicate<ServerPlayer, GuillotineBlockEntity> handler) {
        returnHandler = java.util.Objects.requireNonNull(handler);
    }

    public static BlockPos worldPosition(BlockPos core, Direction facing, BlockPos offset) {
        requireHorizontal(facing);
        return core.relative(facing.getClockWise(), offset.getX()).above(offset.getY())
                .relative(facing.getOpposite(), offset.getZ());
    }

    public static BlockPos bladePosition(BlockPos core) {
        return core.above(3);
    }

    public static BoundingBox bounds(BlockPos core) {
        return new BoundingBox(core.getX() - 1, core.getY(), core.getZ() - 1,
                core.getX() + 1, core.getY() + HEIGHT - 1, core.getZ() + 1);
    }

    public static BlockState expectedPart(int index, Direction facing) {
        requireHorizontal(facing);
        return GuillotineContent.PART.get().defaultBlockState().setValue(FACING, facing).setValue(PART_INDEX, index);
    }

    public static BlockState mountedBlade(Direction facing) {
        requireHorizontal(facing);
        return GuillotineContent.BLADE.get().defaultBlockState()
                .setValue(FACING, facing).setValue(GuillotineBladeBlock.MOUNTED, true);
    }

    /**
     * Places a complete, ready-to-use armed guillotine (with mounted blade) clipped to the chunk box.
     * Safe for cross-chunk structure generation and idempotent across intersecting chunks.
     */
    public static int placeComplete(WorldGenLevel level, BlockPos core, Direction facing, BoundingBox clip) {
        return place(level, core, facing, clip, true);
    }

    /**
     * Places an unarmed frame without a mounted blade (retained for tests / creative construction).
     */
    public static int placeIncomplete(WorldGenLevel level, BlockPos core, Direction facing, BoundingBox clip) {
        return place(level, core, facing, clip, false);
    }

    private static int place(WorldGenLevel level, BlockPos core, Direction facing, BoundingBox clip, boolean withBlade) {
        requireHorizontal(facing);
        int placed = 0;
        for (int i = 0; i < OFFSETS.size(); i++) {
            BlockPos offset = OFFSETS.get(i);
            BlockPos pos = worldPosition(core, facing, offset);
            if (!clip.isInside(pos) || level.isOutsideBuildHeight(pos)) continue;
            BlockState current = level.getBlockState(pos);
            BlockState expected;
            if (offset.equals(BlockPos.ZERO)) {
                expected = GuillotineContent.FRAME.get().defaultBlockState().setValue(FACING, facing);
            } else if (i == SOCKET_INDEX && withBlade) {
                expected = mountedBlade(facing);
            } else {
                expected = expectedPart(i, facing);
            }
            if (current.equals(expected) || (!withBlade && i == SOCKET_INDEX && isMountedBlade(current, facing))) {
                continue;
            }
            if (current.canBeReplaced() && level.setBlock(pos, expected, Block.UPDATE_CLIENTS)) placed++;
        }
        return placed;
    }

    /** Requires loaded cells, exact registered block types, matching indices and matching orientation. */
    public static boolean isFrameIntact(Level level, BlockPos core) {
        if (!level.hasChunkAt(core)) return false;
        BlockState state = level.getBlockState(core);
        if (!state.is(GuillotineContent.FRAME.get())
                || !(level.getBlockEntity(core) instanceof GuillotineBlockEntity)) return false;
        Direction facing = state.getValue(FACING);
        for (int i = 0; i < OFFSETS.size(); i++) {
            if (OFFSETS.get(i).equals(BlockPos.ZERO)) continue;
            BlockPos pos = worldPosition(core, facing, OFFSETS.get(i));
            if (!level.hasChunkAt(pos)) return false;
            BlockState found = level.getBlockState(pos);
            if (i == SOCKET_INDEX && isMountedBlade(found, facing)) continue;
            if (!found.equals(expectedPart(i, facing))) return false;
        }
        return true;
    }

    public static boolean isComplete(Level level, BlockPos core) {
        return isFrameIntact(level, core)
                && isMountedBlade(level.getBlockState(bladePosition(core)), level.getBlockState(core).getValue(FACING));
    }

    public static boolean isMountedBlade(BlockState state, Direction facing) {
        return state.is(GuillotineContent.BLADE.get()) && state.getValue(GuillotineBladeBlock.MOUNTED)
                && state.getValue(FACING) == facing;
    }

    /** Returns null for a foreign/orphaned cell, even when another frame happens to be nearby. */
    public static BlockPos findCore(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        BlockState state = level.getBlockState(pos);
        BlockPos core;
        if (state.is(GuillotineContent.FRAME.get())) {
            core = pos;
        } else if (state.is(GuillotineContent.PART.get())) {
            core = worldPosition(pos, state.getValue(FACING),
                    OFFSETS.get(state.getValue(PART_INDEX)).multiply(-1));
        } else if (state.is(GuillotineContent.BLADE.get()) && state.getValue(GuillotineBladeBlock.MOUNTED)) {
            core = pos.below(3);
        } else {
            return null;
        }
        if (!level.hasChunkAt(core)) return null;
        BlockState anchor = level.getBlockState(core);
        if (!anchor.is(GuillotineContent.FRAME.get()) || anchor.getValue(FACING) != state.getValue(FACING)
                || !(level.getBlockEntity(core) instanceof GuillotineBlockEntity)) return null;
        if (state.is(GuillotineContent.PART.get()) && OFFSETS.get(state.getValue(PART_INDEX)).equals(BlockPos.ZERO))
            return null;
        return core;
    }

    /** Server-only inventory transaction. A creative installation consumes nothing, as normal block placement does. */
    public static boolean tryInstall(ServerLevel level, BlockPos core, Player player, ItemStack stack) {
        if (!canUse(level, core, player) || !stack.is(GuillotineContent.BLADE_ITEM.get())
                || !isFrameIntact(level, core)) return false;
        BlockPos socket = bladePosition(core);
        Direction facing = level.getBlockState(core).getValue(FACING);
        if (!level.getBlockState(socket).equals(expectedPart(SOCKET_INDEX, facing))) return false;
        if (!level.setBlock(socket, mountedBlade(facing), Block.UPDATE_ALL)) return false;
        if (!player.getAbilities().instabuild) stack.shrink(1);
        level.playSound(null, socket, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8F, 0.7F);
        return true;
    }

    /** Removing from a damaged frame is deliberately allowed so an installed blade is never trapped. */
    public static boolean tryRemove(ServerLevel level, BlockPos core, Player player) {
        if (!canUse(level, core, player)) return false;
        BlockState frame = level.getBlockState(core);
        if (!frame.is(GuillotineContent.FRAME.get())
                || !(level.getBlockEntity(core) instanceof GuillotineBlockEntity)) return false;
        Direction facing = frame.getValue(FACING);
        BlockPos socket = bladePosition(core);
        if (!level.hasChunkAt(socket) || !isMountedBlade(level.getBlockState(socket), facing)) return false;
        if (!level.setBlock(socket, expectedPart(SOCKET_INDEX, facing), Block.UPDATE_ALL)) return false;
        ItemStack result = new ItemStack(GuillotineContent.BLADE_ITEM.get());
        if (!player.addItem(result)) player.drop(result, false);
        level.playSound(null, socket, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.8F, 0.8F);
        return true;
    }

    public static boolean canUse(ServerLevel level, BlockPos core, Player player) {
        return !(player instanceof FakePlayer) && player.level() == level && player.isAlive()
                && !player.isSpectator()
                && player.distanceToSqr(core.getX() + 0.5, core.getY() + 1.5, core.getZ() + 0.5) <= 64.0
                && level.mayInteract(player, core) && level.mayInteract(player, bladePosition(core));
    }

    public static InteractionResult interact(Level level, BlockPos clicked, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player instanceof FakePlayer) return InteractionResult.FAIL;
        BlockPos core = findCore(level, clicked);
        if (core == null) return InteractionResult.FAIL;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel server) || !canUse(server, core, player)) return InteractionResult.FAIL;
        ItemStack held = player.getItemInHand(hand);
        if (held.is(GuillotineContent.BLADE_ITEM.get())) {
            if (!tryInstall(server, core, player, held)) message(player, "cannot_install");
        } else if (player.getAbilities().instabuild && player.isShiftKeyDown() && held.isEmpty()) {
            if (!tryRemove(server, core, player)) message(player, "blade_missing");
        } else if (!isFrameIntact(server, core)) {
            message(player, "damaged");
        } else if (!isComplete(server, core)) {
            message(player, "blade_missing");
        } else if (player instanceof ServerPlayer real
                && server.getBlockEntity(core) instanceof GuillotineBlockEntity frame) {
            if (frame.isBusy()) {
                message(player, "busy");
            } else if (!returnHandler.test(real, frame)) {
                message(player, "return_unavailable");
            }
        }
        return InteractionResult.CONSUME;
    }

    private static void message(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.guillotine." + key), true);
    }

    /** Restore only the empty socket after ordinary mining/explosion; never overwrite a replacement block. */
    public static void restoreEmptySocket(ServerLevel level, BlockPos core) {
        BlockState anchor = level.getBlockState(core);
        BlockPos socket = bladePosition(core);
        if (anchor.is(GuillotineContent.FRAME.get()) && level.hasChunkAt(socket)
                && level.getBlockEntity(core) instanceof GuillotineBlockEntity && level.getBlockState(socket).isAir()) {
            level.setBlock(socket, expectedPart(SOCKET_INDEX, anchor.getValue(FACING)), Block.UPDATE_ALL);
        }
    }

    public static VoxelShape partShape(BlockState state) {
        BlockPos offset = OFFSETS.get(state.getValue(PART_INDEX));
        VoxelShape shape;
        if (offset.getY() == 0) {
            if (offset.getZ() == -1) {
                // Integrated two-tier approach step (-Z half is 4px, inner half is 8px)
                shape = Shapes.or(Block.box(0, 0, 0, 16, 4, 8), Block.box(0, 0, 8, 16, 8, 16));
            } else {
                shape = Block.box(0, 0, 0, 16, 8, 16);
            }
        } else if (offset.getX() != 0) {
            double x = offset.getX() < 0 ? 5.5 : 6.0;
            shape = Block.box(x, 0, 5, x + 4.5, 16, 11);
        } else if (offset.getY() == 4) {
            shape = Block.box(0, 4, 3.5, 16, 16, 12.5);
        } else if (offset.getY() == 2 || offset.getY() == 3) {
            shape = Shapes.empty();
        } else if (offset.getZ() == 1) {
            shape = Block.box(1.5, 0, 0, 14.5, 4, 12);
        } else if (offset.getZ() == -1) {
            shape = Block.box(2, 0, 2, 14, 3, 16);
        } else {
            shape = Block.box(0, 1, 5.2, 16, 10, 10.8);
        }
        return rotateShape(shape, state.getValue(FACING));
    }

    public static VoxelShape rotateShape(VoxelShape shape, Direction facing) {
        if (facing == Direction.NORTH) return shape;
        VoxelShape[] rotated = {Shapes.empty()};
        shape.forAllBoxes((x1, y1, z1, x2, y2, z2) -> {
            VoxelShape box = switch (facing) {
                case EAST -> Shapes.box(1 - z2, y1, x1, 1 - z1, y2, x2);
                case SOUTH -> Shapes.box(1 - x2, y1, 1 - z2, 1 - x1, y2, 1 - z1);
                case WEST -> Shapes.box(z1, y1, 1 - x2, z2, y2, 1 - x1);
                default -> throw new IllegalArgumentException("Horizontal facing required");
            };
            rotated[0] = Shapes.or(rotated[0], box);
        });
        return rotated[0];
    }

    private static void requireHorizontal(Direction facing) {
        if (facing == null || !facing.getAxis().isHorizontal())
            throw new IllegalArgumentException("Guillotine facing must be horizontal");
    }
}
