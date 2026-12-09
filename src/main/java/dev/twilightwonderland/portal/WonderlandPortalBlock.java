package dev.twilightwonderland.portal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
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
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level instanceof ServerLevel && entity.level() == level && !state.getValue(DISALLOW_RETURN)) {
            PortalTravel.transfer(entity, kind);
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(8) != 0) return;
        Vector3f color = kind == PortalKind.RABBIT
                ? new Vector3f(0.98F, 0.97F, 0.94F) : new Vector3f(0.45F, 0.015F, 0.025F);
        level.addParticle(new DustParticleOptions(color, 0.65F),
                pos.getX() + random.nextDouble(), pos.getY() + 0.85,
                pos.getZ() + random.nextDouble(), 0, 0.015, 0);
    }
}
