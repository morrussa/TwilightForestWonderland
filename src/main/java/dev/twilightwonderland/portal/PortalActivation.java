package dev.twilightwonderland.portal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import twilightforest.TFConfig;
import twilightforest.advancements.TFAdvancements;
import twilightforest.util.LandmarkUtil;
import twilightforest.world.TFTeleporter;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.Optional;

public final class PortalActivation {
    public static void check(ServerPlayer player, ServerLevel level, float range) {
        if (player.isSpectator() || !PortalTravel.hasEntryProgress(player)) return;
        if (!level.dimension().location().equals(new ResourceLocation(TFConfig.COMMON_CONFIG.originDimension.get()))
                && !TFGenerationSettings.isTwilightPortalDestination(level)
                && !TFConfig.COMMON_CONFIG.allowPortalsInOtherDimensions.get()) return;

        for (Entity candidate : level.getEntities(player, player.getBoundingBox().inflate(range),
                entity -> entity instanceof Rabbit || entity instanceof ItemEntity item && item.getItem().is(Items.RABBIT))) {
            if (tryActivate(level, candidate, player)) return;
        }
    }

    public static boolean tryActivate(ServerLevel level, Entity catalyst, ServerPlayer player) {
        if (TFConfig.COMMON_CONFIG.disablePortalCreation.get() || !catalyst.isAlive()
                || catalyst.isPassenger() || catalyst.isVehicle()) return false;
        PortalKind kind;
        if (catalyst instanceof Rabbit) kind = PortalKind.RABBIT;
        else if (catalyst instanceof ItemEntity item && item.getItem().is(Items.RABBIT)) kind = PortalKind.BLOOD;
        else return false;
        if (player != null && (!PortalTravel.hasEntryProgress(player)
                || TFConfig.COMMON_CONFIG.adminOnlyPortals.get() && !player.hasPermissions(2))) return false;

        Optional<PortalShape> found = PortalShape.find(level, catalyst.blockPosition());
        if (found.isEmpty()) return false;
        PortalShape shape = found.get();
        if (TFConfig.COMMON_CONFIG.checkPortalDestination.get()
                && !TFTeleporter.isSafeAround(level, shape.origin(), catalyst, LandmarkUtil.isProgressionEnforced(level)))
            return false;

        shape.open(level, kind);
        if (catalyst instanceof ItemEntity item) {
            item.getItem().shrink(1);
            if (item.getItem().isEmpty()) item.discard();
        }
        BlockPos origin = shape.origin();
        level.sendParticles(ParticleTypes.CLOUD, origin.getX() + 2, origin.getY() + 0.9, origin.getZ() + 2,
                16, 1.5, 0.1, 1.5, 0.01);
        if (player != null) TFAdvancements.MADE_TF_PORTAL.trigger(player);
        // The rabbit is not killed. The newly opened portal will transport it on contact.
        return true;
    }

    private PortalActivation() {
    }
}
