package dev.twilightwonderland.worldgen;

import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Trial 2 ("Arcane Prism Relay") rotatable cyan crystal mirror.
 *
 * <p>Eight 45-degree orientations ({@code 0=N, 1=NE, 2=E, 3=SE, 4=S, 5=SW, 6=W, 7=NW}).
 * Redirects puzzle {@link dev.twilightwonderland.combat.lich.LichCrownOrb} projectiles cleanly
 * along its aim direction, allowing either mirror-routing or direct combat deflection.
 */
public final class WardPrismBlock extends Block {
    public static final IntegerProperty ROTATION = IntegerProperty.create("rotation", 0, 7);
    private static final VoxelShape SHAPE = Block.box(3.0, 0.0, 3.0, 13.0, 16.0, 13.0);
    private static final double INV_SQRT2 = Math.sqrt(0.5);

    public WardPrismBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ROTATION, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ROTATION);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        int r = state.getValue(ROTATION);
        int next = switch (rotation) {
            case CLOCKWISE_90 -> (r + 2) & 7;
            case CLOCKWISE_180 -> (r + 4) & 7;
            case COUNTERCLOCKWISE_90 -> (r + 6) & 7;
            default -> r;
        };
        return state.setValue(ROTATION, next);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        int r = state.getValue(ROTATION);
        int next = switch (mirror) {
            case LEFT_RIGHT -> (4 - r + 8) & 7; // flip Z (N <-> S)
            case FRONT_BACK -> (8 - r) & 7;     // flip X (E <-> W)
            default -> r;
        };
        return state.setValue(ROTATION, next);
    }

    public static Vec3 aimDirection(int rotationStep) {
        return switch (rotationStep & 7) {
            case 0 -> new Vec3(0, 0, -1);                    // N
            case 1 -> new Vec3(INV_SQRT2, 0, -INV_SQRT2);    // NE
            case 2 -> new Vec3(1, 0, 0);                     // E
            case 3 -> new Vec3(INV_SQRT2, 0, INV_SQRT2);     // SE
            case 4 -> new Vec3(0, 0, 1);                     // S
            case 5 -> new Vec3(-INV_SQRT2, 0, INV_SQRT2);    // SW
            case 6 -> new Vec3(-1, 0, 0);                    // W
            default -> new Vec3(-INV_SQRT2, 0, -INV_SQRT2);  // NW
        };
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        int step = player.isShiftKeyDown() ? 7 : 1;
        int next = (state.getValue(ROTATION) + step) & 7;
        level.setBlockAndUpdate(pos, state.setValue(ROTATION, next));
        Vec3 dir = aimDirection(next);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_STEP, SoundSource.BLOCKS, 1.1F, 1.0F + next * 0.08F);
        // Show a crisp cyan aim guide puff in the new facing direction so alignment is intuitive!
        for (int i = 1; i <= 4; i++) {
            server.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    pos.getX() + 0.5 + dir.x * (i * 0.55),
                    pos.getY() + 0.78,
                    pos.getZ() + 0.5 + dir.z * (i * 0.55),
                    1, 0.02, 0.02, 0.02, 0.0);
        }
        return InteractionResult.CONSUME;
    }
}
