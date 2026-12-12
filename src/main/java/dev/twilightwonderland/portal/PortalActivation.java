package dev.twilightwonderland.portal;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.WonderlandParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
        Vec3 center = shape.particleCenter();
        double sx = shape.particleSpreadX();
        double sz = shape.particleSpreadZ();
        if (kind == PortalKind.RABBIT) {
            level.sendParticles(WonderlandParticles.FAIRY_SPARKLE.get(), center.x, center.y + 0.05, center.z,
                    28, sx, 0.22, sz, 0.03);
            level.sendParticles(WonderlandParticles.FAIRY_PETAL.get(), center.x, center.y + 0.08, center.z,
                    18, sx, 0.18, sz, 0.02);
            level.sendParticles(ParticleTypes.END_ROD, center.x, center.y + 0.04, center.z,
                    14, sx * 0.85, 0.14, sz * 0.85, 0.035);
            level.sendParticles(ParticleTypes.CLOUD, center.x, center.y, center.z,
                    10, sx, 0.08, sz, 0.015);
            level.playSound(null, center.x, center.y, center.z,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.15F);
            level.playSound(null, center.x, center.y, center.z,
                    SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.45F, 1.55F);
        } else {
            level.sendParticles(WonderlandParticles.BLOOD_DROPLET.get(), center.x, center.y, center.z,
                    34, sx, 0.14, sz, 0.08);
            level.sendParticles(WonderlandParticles.BLOOD_BUBBLE.get(), center.x, center.y - 0.04, center.z,
                    16, sx, 0.02, sz, 0.0);
            level.sendParticles(WonderlandParticles.BLOOD_MIST.get(), center.x, center.y + 0.06, center.z,
                    22, sx, 0.12, sz, 0.015);
            level.sendParticles(ParticleTypes.CRIMSON_SPORE, center.x, center.y + 0.1, center.z,
                    20, sx, 0.16, sz, 0.01);
            var heartbeat = dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                    ? dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.get()
                    : SoundEvents.WARDEN_HEARTBEAT;
            var squelch = dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.isPresent()
                    ? dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.get()
                    : SoundEvents.BUCKET_EMPTY_LAVA;
            level.playSound(null, center.x, center.y, center.z,
                    squelch, SoundSource.BLOCKS, 0.90F, 0.78F);
            level.playSound(null, center.x, center.y, center.z,
                    heartbeat, SoundSource.BLOCKS, 0.92F, 0.88F);
        }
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
        AABB interior = shape.interiorBounds();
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
