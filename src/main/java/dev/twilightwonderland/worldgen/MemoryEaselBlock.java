package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.charcoal.CharcoalReward;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Trial 1 ("True Crown" Portrait Identification) interactive easel and Boss Room framed portrait.
 *
 * <p>Freestanding easels ({@code wall=false}) participate in the Memory trial: {@code art=3} depicts
 * the true crowned Lich silhouette, whereas all other canvases are crownless phantoms or failed Alice
 * drafts (mirroring the boss's Shadow Clone tell). Wall frames ({@code wall=true}) provide atmospheric
 * Wonderland gallery lore.
 */
public final class MemoryEaselBlock extends Block {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty ART = IntegerProperty.create("art", 0, 4);
    public static final BooleanProperty WALL = BooleanProperty.create("wall");
    public static final BooleanProperty SOLVED = BooleanProperty.create("solved");
    public static final int ART_CROWNED_TRUTH = 3;
    private static final int ART_SHATTERED_MIRROR = 4;

    private static final VoxelShape EASEL_SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 16.0, 14.0);
    private static final VoxelShape WALL_NORTH = Block.box(1.0, 1.0, 13.0, 15.0, 15.0, 16.0);
    private static final VoxelShape WALL_SOUTH = Block.box(1.0, 1.0, 0.0, 15.0, 15.0, 3.0);
    private static final VoxelShape WALL_EAST = Block.box(0.0, 1.0, 1.0, 3.0, 15.0, 15.0);
    private static final VoxelShape WALL_WEST = Block.box(13.0, 1.0, 1.0, 16.0, 15.0, 15.0);

    public MemoryEaselBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(ART, 0)
                .setValue(WALL, false)
                .setValue(SOLVED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ART, WALL, SOLVED);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (!state.getValue(WALL)) return EASEL_SHAPE;
        return switch (state.getValue(FACING)) {
            case SOUTH -> WALL_SOUTH;
            case EAST -> WALL_EAST;
            case WEST -> WALL_WEST;
            default -> WALL_NORTH;
        };
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;

        int art = state.getValue(ART);
        if (state.getValue(WALL)) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.memory_easel.lore_" + art), true);
            return InteractionResult.CONSUME;
        }
        if (!WonderlandLevels.isWonderland(level) || !LichSealBlock.canInteractWithTower(server, player)) {
            return InteractionResult.CONSUME;
        }
        if (state.getValue(SOLVED)) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.memory_easel.already_solved"), true);
            return InteractionResult.CONSUME;
        }

        // Only the scriptorium has a freestanding shattered mirror. Leave the false draft
        // unsolved for the other visitors; it must never advance the shared seal.
        if (art == ART_SHATTERED_MIRROR && player instanceof ServerPlayer visitor
                && LichSealBlock.findNearestSeal(server, pos, 0, 30, 7) != null
                && CharcoalReward.grant(visitor, true)) {
            return InteractionResult.CONSUME;
        }
        if (art == ART_CROWNED_TRUTH) {
            level.setBlockAndUpdate(pos, state.setValue(SOLVED, true));
            server.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                    22, 0.35, 0.45, 0.35, 0.05);
            server.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                    18, 0.4, 0.4, 0.4, 0.08);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.5F, 1.35F);
            LichSealBlock.lightConduitChain(server, pos, 0);
            LichSealBlock.advanceNearbySeal(server, pos, 0, player);
        } else {
            // False draft / crownless shadow clone tell
            server.sendParticles(ParticleTypes.WITCH, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5,
                    18, 0.3, 0.4, 0.3, 0.06);
            level.playSound(null, pos, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.BLOCKS, 0.9F, 0.85F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.memory_easel.fake_" + art), true);
        }
        return InteractionResult.CONSUME;
    }
}
