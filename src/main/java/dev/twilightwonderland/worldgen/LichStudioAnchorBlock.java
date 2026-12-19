package dev.twilightwonderland.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Centerpiece anchor on the Lich Tower's top court floor (sharing the exact vertical column as the three
 * lower Scepter Seals so {@link LichSealBlock#severedAt} continues to discover severed debuffs).
 *
 * <p>Automatically stages the dormant Painter encounter when a player climbs to the top floor — no manual
 * altar click required.
 */
public final class LichStudioAnchorBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = Block.box(0.5, 0.0, 0.5, 15.5, 1.0, 15.5);

    public LichStudioAnchorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LichStudioAnchorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return createTickerHelper(type, LichTowerBlocks.LICH_STUDIO_ANCHOR_BE.get(),
                LichStudioAnchorBlockEntity::serverTick);
    }
}
