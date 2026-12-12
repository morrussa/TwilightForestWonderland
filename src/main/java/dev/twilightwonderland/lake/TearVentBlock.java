package dev.twilightwonderland.lake;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Abyssal Tear Vent ("泪渊喷口"):
 * Inspired by deep-sea hydrothermal vents, reimagined as weeping chasm fissures.
 * When submerged, it projects a rising column of glowing tear-bubbles that acts as a beacon,
 * instantly refills divers' oxygen, and buoys Mushroom-Shrunk swimmers upward.
 */
public final class TearVentBlock extends Block {
    public static final int PLUME_MAX_HEIGHT = 16;

    public TearVentBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!level.getFluidState(pos.above()).is(FluidTags.WATER)) return;
        double cx = pos.getX() + 0.5D;
        double cz = pos.getZ() + 0.5D;
        for (int i = 0; i < 3; i++) {
            double ox = (random.nextDouble() - 0.5D) * 0.48D;
            double oz = (random.nextDouble() - 0.5D) * 0.48D;
            level.addParticle(ParticleTypes.BUBBLE_COLUMN_UP, cx + ox, pos.getY() + 1.05D, cz + oz,
                    0.0D, 0.22D + random.nextDouble() * 0.14D, 0.0D);
        }
        if (random.nextInt(3) == 0) {
            int rise = 1 + random.nextInt(Math.min(10, PLUME_MAX_HEIGHT));
            BlockPos sample = pos.above(rise);
            if (level.getFluidState(sample).is(FluidTags.WATER)) {
                level.addParticle(ParticleTypes.GLOW,
                        cx + (random.nextDouble() - 0.5D) * 0.55D,
                        sample.getY() + random.nextDouble(),
                        cz + (random.nextDouble() - 0.5D) * 0.55D,
                        0.0D, 0.08D, 0.0D);
            }
        }
    }
}
