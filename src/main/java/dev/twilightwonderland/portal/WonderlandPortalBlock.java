package dev.twilightwonderland.portal;

import dev.twilightwonderland.sen.WonderlandParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import twilightforest.block.TFPortalBlock;

public final class WonderlandPortalBlock extends TFPortalBlock {
    private final PortalKind kind;

    public WonderlandPortalBlock(PortalKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public PortalKind kind() {
        return kind;
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        // Avoid rendering vanilla blue water underneath our fairytale mirror and blood pool layers.
        return Fluids.EMPTY.defaultFluidState();
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        entity.resetFallDistance();
        if (level.isClientSide) {
            Vec3 motion = entity.getDeltaMovement();
            double speedSqr = motion.x * motion.x + motion.y * motion.y + motion.z * motion.z;
            if (speedSqr > 0.0025 && level.random.nextInt(3) == 0) {
                double sx = entity.getX() + (level.random.nextDouble() - 0.5) * 0.45;
                double sy = pos.getY() + 0.84;
                double sz = entity.getZ() + (level.random.nextDouble() - 0.5) * 0.45;
                if (kind == PortalKind.RABBIT) {
                    level.addParticle(WonderlandParticles.FAIRY_SPARKLE.get(),
                            sx, sy, sz,
                            (level.random.nextDouble() - 0.5) * 0.05,
                            0.025 + level.random.nextDouble() * 0.025,
                            (level.random.nextDouble() - 0.5) * 0.05);
                } else {
                    for (int i = 0; i < 2; i++) {
                        level.addParticle(WonderlandParticles.BLOOD_DROPLET.get(),
                                sx, sy, sz,
                                (level.random.nextDouble() - 0.5) * 0.09,
                                0.07 + level.random.nextDouble() * 0.06,
                                (level.random.nextDouble() - 0.5) * 0.09);
                    }
                }
            }
            return;
        }
        if (level instanceof ServerLevel && entity.level() == level && !state.getValue(DISALLOW_RETURN)) {
            PortalTravel.transfer(entity, kind);
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        double x = pos.getX() + 0.12 + random.nextDouble() * 0.76;
        double z = pos.getZ() + 0.12 + random.nextDouble() * 0.76;

        if (kind == PortalKind.RABBIT) {
            // Dreamy storybook starlight motes spiraling upward out of the mirror
            if (random.nextInt(3) == 0) {
                level.addParticle(WonderlandParticles.FAIRY_SPARKLE.get(),
                        x, pos.getY() + 0.83 + random.nextDouble() * 0.14, z,
                        (random.nextDouble() - 0.5) * 0.015,
                        0.014 + random.nextDouble() * 0.016,
                        (random.nextDouble() - 0.5) * 0.015);
            }
            // Fluttering ivory & pastel blossom petals carried on a gentle fairytale breeze
            if (random.nextInt(7) == 0) {
                level.addParticle(WonderlandParticles.FAIRY_PETAL.get(),
                        x, pos.getY() + 0.86, z,
                        (random.nextDouble() - 0.5) * 0.012,
                        0.012 + random.nextDouble() * 0.010,
                        (random.nextDouble() - 0.5) * 0.012);
            }
            // Occasional luminous fairy wisp
            if (random.nextInt(18) == 0) {
                level.addParticle(ParticleTypes.END_ROD,
                        x, pos.getY() + 0.88, z,
                        (random.nextDouble() - 0.5) * 0.01,
                        0.018 + random.nextDouble() * 0.014,
                        (random.nextDouble() - 0.5) * 0.01);
            }
            // Rare delicate crystalline storybook chime
            if (random.nextInt(140) == 0) {
                level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5,
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS,
                        0.18F + random.nextFloat() * 0.10F,
                        1.15F + random.nextFloat() * 0.45F, false);
            }
        } else {
            // Viscous blood bubbles swelling and bursting directly on the surface
            if (random.nextInt(6) == 0) {
                level.addParticle(WonderlandParticles.BLOOD_BUBBLE.get(),
                        x, pos.getY() + 0.84, z,
                        0.0, 0.0, 0.0);
            }
            // Heavy, low-clinging crimson blood vapor hovering close to the pool
            if (random.nextInt(5) == 0) {
                level.addParticle(WonderlandParticles.BLOOD_MIST.get(),
                        x, pos.getY() + 0.86 + random.nextDouble() * 0.08, z,
                        (random.nextDouble() - 0.5) * 0.008,
                        0.003 + random.nextDouble() * 0.004,
                        (random.nextDouble() - 0.5) * 0.008);
            }
            // Occasional small crimson splash bead
            if (random.nextInt(16) == 0) {
                level.addParticle(WonderlandParticles.BLOOD_DROPLET.get(),
                        x, pos.getY() + 0.83, z,
                        (random.nextDouble() - 0.5) * 0.035,
                        0.05 + random.nextDouble() * 0.04,
                        (random.nextDouble() - 0.5) * 0.035);
            }
            // Rare sluggish viscous bubble pop & dark drip sound
            if (random.nextInt(115) == 0) {
                level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.82, pos.getZ() + 0.5,
                        SoundEvents.LAVA_POP, SoundSource.BLOCKS,
                        0.22F + random.nextFloat() * 0.12F,
                        0.42F + random.nextFloat() * 0.22F, false);
            } else if (random.nextInt(180) == 0) {
                level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.82, pos.getZ() + 0.5,
                        SoundEvents.POINTED_DRIPSTONE_DRIP_LAVA, SoundSource.BLOCKS,
                        0.18F, 0.52F + random.nextFloat() * 0.20F, false);
            }
        }
    }
}
