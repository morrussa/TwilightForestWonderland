package dev.twilightwonderland.portal;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.commons.lang3.mutable.MutableInt;
import twilightforest.TFConfig;
import twilightforest.block.TFPortalBlock;
import twilightforest.data.tags.ItemTagGenerator;
import twilightforest.init.TFBlocks;
import twilightforest.util.LandmarkUtil;
import twilightforest.world.TFTeleporter;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.HashMap;
import java.util.Optional;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PortalActivation {
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        int interval = WonderlandConfig.CHECK_PORTAL_DESTINATION.get() ? 100 : 20;
        if (player.tickCount % interval == 0) {
            check(player, player.serverLevel(), WonderlandConfig.ADMIN_ONLY_PORTALS.get() ? 4.0F : 32.0F);
        }
    }

    public static void check(ServerPlayer player, ServerLevel level, float range) {
        if (!canActivate(level, player)) return;
        for (Entity candidate : level.getEntities(player, player.getBoundingBox().inflate(range),
                entity -> entity instanceof Rabbit || entity instanceof ItemEntity item && item.getItem().is(Items.RABBIT))) {
            if (tryActivate(level, candidate, player)) return;
        }
    }

    public static boolean tryActivate(ServerLevel level, Entity catalyst, ServerPlayer player) {
        if (!canActivate(level, player) || catalyst.level() != level || !catalyst.isAlive()
                || catalyst.isPassenger() || catalyst.isVehicle()) return false;
        PortalKind kind;
        if (catalyst instanceof Rabbit) kind = PortalKind.RABBIT;
        else if (catalyst instanceof ItemEntity item && item.getItem().is(Items.RABBIT)) kind = PortalKind.BLOOD;
        else return false;

        Optional<PortalShape> found = PortalShape.find(level, catalyst.blockPosition());
        if (found.isEmpty()) return false;
        PortalShape shape = found.get();
        if (hasStockOffering(level, shape)) return false;
        if (WonderlandConfig.CHECK_PORTAL_DESTINATION.get() && !PortalTravel.hasSafeArrival(catalyst, level)) return false;

        shape.open(level, kind);
        if (catalyst instanceof ItemEntity item) {
            item.getItem().shrink(1);
            if (item.getItem().isEmpty()) item.discard();
        }
        BlockPos origin = shape.origin();
        level.sendParticles(ParticleTypes.CLOUD, origin.getX() + 2, origin.getY() + 0.9, origin.getZ() + 2,
                16, 1.5, 0.1, 1.5, 0.01);
        // The rabbit survives and the newly opened portal transports it on contact.
        return true;
    }

    private static boolean canActivate(ServerLevel level, ServerPlayer player) {
        return PortalTravel.isPortalLevel(level) && !WonderlandConfig.DISABLE_PORTAL_CREATION.get()
                && (player == null || player.level() == level && player.isAlive() && !player.isSpectator()
                && (!WonderlandConfig.ADMIN_ONLY_PORTALS.get() || player.hasPermissions(2))
                && PortalTravel.hasEntryProgress(player));
    }

    /** Give a valid stock offering in this pool to TF's own tick, regardless of player tick order. */
    private static boolean hasStockOffering(ServerLevel level, PortalShape shape) {
        var stock = TFConfig.COMMON_CONFIG;
        if (stock.disablePortalCreation.get()) return false;
        var stockOrigin = ResourceLocation.tryParse(stock.originDimension.get());
        if (!level.dimension().location().equals(stockOrigin) && !TFGenerationSettings.isTwilightPortalDestination(level)
                && !stock.allowPortalsInOtherDimensions.get()) return false;
        AABB interior = new AABB(shape.origin(), shape.origin().offset(PortalShape.WIDTH, 1, PortalShape.WIDTH));
        float range = stock.adminOnlyPortals.get() ? 4.0F : 32.0F;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, interior,
                offering -> offering.getItem().is(ItemTagGenerator.PORTAL_ACTIVATOR))) {
            BlockPos pos = item.blockPosition();
            if (!shape.contains(pos) || !(item.getOwner() instanceof ServerPlayer owner)
                    || !owner.getBoundingBox().inflate(range).intersects(item.getBoundingBox())
                    || stock.adminOnlyPortals.get() && level.getServer().getProfilePermissions(owner.getGameProfile()) == 0
                    || !PortalTravel.meetsAdvancement(owner, stock.portalAdvancementLock.get())) continue;

            var pool = level.getBlockState(pos);
            if (!TFBlocks.TWILIGHT_PORTAL.get().canFormPortal(pool)) continue;
            var checked = new HashMap<BlockPos, Boolean>();
            checked.put(pos, true);
            var size = new MutableInt();
            // Read-only stock validation. TF alone activates the pool, handles lightning, and awards its criterion.
            if (TFPortalBlock.recursivelyValidatePortal(level, pos, checked, size, pool) && size.intValue() >= 4
                    && (!stock.checkPortalDestination.get()
                    || TFTeleporter.isSafeAround(level, pos, item, LandmarkUtil.isProgressionEnforced(level)))) return true;
        }
        return false;
    }

    private PortalActivation() {
    }
}
