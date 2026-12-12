package dev.twilightwonderland.decor;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Wonderland Swing ("断链秋千 / 林间秋千"):
 * A Minecraft-native wooden swing seat suspended by dual iron chains extending seamlessly
 * up to any overhead beam (1–6 blocks above).
 *
 * <ul>
 *   <li>{@code broken=true}: right chain snapped, seat tilted 22.5° on the intact left chain;
 *       right-click with a {@link Items#CHAIN} to repair it.</li>
 *   <li>{@code broken=false}: right-click with an empty hand to sit and gently swing using W/S;
 *       sneak-right-click with shears to snap the chain again for dark-fairy-tale building.</li>
 * </ul>
 */
public final class WonderlandSwingBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty BROKEN = BooleanProperty.create("broken");
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final VoxelShape SHAPE_NS = Block.box(1.0D, 2.0D, 4.0D, 15.0D, 8.0D, 12.0D);
    private static final VoxelShape SHAPE_EW = Block.box(4.0D, 2.0D, 1.0D, 12.0D, 8.0D, 15.0D);

    public WonderlandSwingBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.SOUTH)
                .setValue(BROKEN, false)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, BROKEN, WATERLOGGED);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? SHAPE_NS : SHAPE_EW;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        boolean wet = context.getLevel().getFluidState(context.getClickedPos()).is(FluidTags.WATER);
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(BROKEN, false)
                .setValue(WATERLOGGED, wet);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WonderlandSwingBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        boolean broken = state.getValue(BROKEN);

        if (broken) {
            if (held.is(Items.CHAIN)) {
                if (!level.isClientSide) {
                    level.setBlock(pos, state.setValue(BROKEN, false), Block.UPDATE_ALL);
                    if (!player.getAbilities().instabuild) {
                        held.shrink(1);
                    }
                    level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.9F, 1.15F);
                    level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.45F, 1.45F);
                    if (level instanceof ServerLevel server) {
                        server.sendParticles(ParticleTypes.WAX_ON,
                                pos.getX() + 0.5D, pos.getY() + 0.6D, pos.getZ() + 0.5D,
                                8, 0.35D, 0.35D, 0.35D, 0.02D);
                    }
                    player.displayClientMessage(Component.translatable("message.twilight_wonderland.swing_repaired")
                            .withStyle(ChatFormatting.GRAY), true);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!level.isClientSide && hand == InteractionHand.MAIN_HAND) {
                level.playSound(null, pos, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.55F, 0.72F);
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.swing_broken_hint")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // Allow sneaking with shears to snap the chain back into its haunted broken state.
        if (player.isShiftKeyDown() && held.is(Items.SHEARS)) {
            if (!level.isClientSide) {
                ejectRiders(level, pos);
                level.setBlock(pos, state.setValue(BROKEN, true), Block.UPDATE_ALL);
                level.playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.85F, 0.9F);
                if (!player.getAbilities().instabuild) {
                    held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (player.isShiftKeyDown() || player.isPassenger() || hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        if (!level.isClientSide) {
            List<SwingSeatEntity> existing = level.getEntitiesOfClass(SwingSeatEntity.class, seatSearchBox(pos),
                    seat -> seat.anchorPos().equals(pos) && seat.isAlive());
            for (SwingSeatEntity seat : existing) {
                if (seat.isVehicle()) {
                    return InteractionResult.CONSUME;
                }
                seat.discard();
            }
            int beamHeight = WonderlandSwingBlockEntity.findBeamHeight(level, pos);
            SwingSeatEntity seat = SwingSeatEntity.createAt(level, pos, state.getValue(FACING), beamHeight);
            if (seat != null) {
                level.addFreshEntity(seat);
                player.startRiding(seat);
                level.playSound(null, pos, SoundEvents.WOOD_STEP, SoundSource.BLOCKS, 0.5F, 0.92F);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            ejectRiders(level, pos);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    private static void ejectRiders(Level level, BlockPos pos) {
        if (level.isClientSide) return;
        for (SwingSeatEntity seat : level.getEntitiesOfClass(SwingSeatEntity.class, seatSearchBox(pos),
                s -> s.anchorPos().equals(pos))) {
            seat.ejectPassengers();
            seat.discard();
        }
    }

    public static AABB seatSearchBox(BlockPos pos) {
        return new AABB(pos).inflate(2.5D, 2.0D, 2.5D);
    }
}
