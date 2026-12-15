package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.combat.lich.LichCrownOrb;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Trial 2 carved Lich-skull orb emitter. Launches a steady, deflectable practice {@link LichCrownOrb}
 * that bounces off {@link WardPrismBlock} mirrors and shatters the Cyan Ward Seal's shield layers.
 */
public final class ScepterEmitterBlock extends Block {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 16.0, 14.0);

    public ScepterEmitterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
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
        if (!WonderlandLevels.isWonderland(level) || !LichSealBlock.canInteractWithTower(server, player)) {
            return InteractionResult.CONSUME;
        }
        Direction facing = state.getValue(FACING);
        Vec3 dir = new Vec3(facing.getStepX(), 0.0, facing.getStepZ());
        Vec3 spawn = new Vec3(pos.getX() + 0.5 + dir.x * 0.85, pos.getY() + 0.72, pos.getZ() + 0.5 + dir.z * 0.85);
        LichCrownOrb orb = LichCrownOrb.spawnPuzzleOrb(server, spawn, dir);
        server.addFreshEntity(orb);
        server.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, spawn.x, spawn.y, spawn.z, 10, 0.12, 0.12, 0.12, 0.03);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.3F, 0.9F);
        return InteractionResult.CONSUME;
    }
}
