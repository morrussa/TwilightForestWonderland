package dev.twilightwonderland.portal;

import dev.twilightwonderland.item.AliceArmorEffects;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.advancements.Advancement;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import twilightforest.TFConfig;
import twilightforest.block.TFPortalBlock;
import twilightforest.util.PlayerHelper;
import twilightforest.world.registration.TFGenerationSettings;

public final class PortalTravel {
    public static boolean hasEntryProgress(ServerPlayer player) {
        if (player.isCreative() || player.isSpectator()) return true;
        var requirementId = TFConfig.getPortalLockingAdvancement(player);
        if (requirementId == null) return true;
        Advancement requirement = PlayerHelper.getAdvancement(player, requirementId);
        return requirement == null || PlayerHelper.doesPlayerHaveRequiredAdvancement(player, requirement);
    }

    public static void transfer(Entity entity, PortalKind kind) {
        if (!(entity.level() instanceof ServerLevel source) || !entity.isAlive()
                || entity.isPassenger() || entity.isVehicle() || entity.isOnPortalCooldown()) return;
        if (entity instanceof ServerPlayer player && !hasEntryProgress(player)) return;
        boolean entering = !source.dimension().equals(TFGenerationSettings.DIMENSION_KEY);
        TFPortalBlock.attemptSendEntity(entity, false, true);
        if (entering && entity instanceof ServerPlayer player
                && player.level().dimension().equals(TFGenerationSettings.DIMENSION_KEY)) {
            PlayerSen.set(player, kind.entrySen());
            AliceArmorEffects.grantOpeningRibbonIfNeeded(player);
        }
        // Non-player entities are recreated by vanilla during a dimension transfer.
        source.getServer().getAllLevels().forEach(level -> {
            if (level != source) {
                Entity moved = level.getEntity(entity.getUUID());
                if (moved != null) moved.setPortalCooldown();
            }
        });
    }

    private PortalTravel() {
    }
}
