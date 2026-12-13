package dev.twilightwonderland.portal;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

public final class PortalTravel {
    private static final int LANDING_RADIUS = 16;
    private static final int RETURN_PORTAL_RADIUS = 8;

    public static boolean hasEntryProgress(ServerPlayer player) {
        return meetsAdvancement(player, WonderlandConfig.PORTAL_ADVANCEMENT.get());
    }

    static boolean meetsAdvancement(ServerPlayer player, String configuredId) {
        if (player.isCreative() || player.isSpectator() || configuredId.isBlank()) return true;
        ResourceLocation id = ResourceLocation.tryParse(configuredId);
        var advancement = id == null ? null : player.getServer().getAdvancements().getAdvancement(id);
        return advancement == null || player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    static boolean isPortalLevel(Level level) {
        return level.dimension().equals(Level.OVERWORLD) || WonderlandLevels.isWonderland(level);
    }

    private static @Nullable ServerLevel destination(ServerLevel source) {
        if (WonderlandLevels.isWonderland(source)) return source.getServer().overworld();
        return source.dimension().equals(Level.OVERWORLD) ? source.getServer().getLevel(WonderlandLevels.KEY) : null;
    }

    static boolean hasSafeArrival(Entity entity, ServerLevel source) {
        ServerLevel target = destination(source);
        return target != null && findLanding(entity, source, target) != null;
    }

    public static @Nullable Entity transfer(Entity entity, PortalKind kind) {
        if (!(entity.level() instanceof ServerLevel source) || !entity.isAlive() || !entity.canChangeDimensions()
                || entity.isPassenger() || entity.isVehicle() || entity.isOnPortalCooldown()) return null;
        boolean entering = !WonderlandLevels.isWonderland(source);
        boolean allowReturn = WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.get();
        if (!entering && !allowReturn) return null;
        if (entering && entity instanceof ServerPlayer player && !hasEntryProgress(player)) return null;
        ServerLevel target = destination(source);
        if (target == null || target == source) return null;

        // Forge 1.20.1 removes a ServerPlayer from the source before asking the teleporter for PortalInfo.
        // Resolve the landing first so an unsafe or missing landing leaves the player entirely untouched.
        BlockPos feet = findLanding(entity, source, target);
        if (feet == null) return null;
        Entity moved = entity.changeDimension(target, new WonderlandTeleporter(feet));
        // Forge keeps the same ServerPlayer but can replace other entities, or cancel the transfer.
        if (moved == null || moved.level() != target) return null;
        moved.setPortalCooldown();
        moved.setDeltaMovement(Vec3.ZERO);
        moved.fallDistance = 0;
        if (entering && moved instanceof ServerPlayer player) {
            PlayerSen.set(player, kind.entrySen());
            if (!allowReturn) {
                CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
                if (!data.getBoolean("oneWayNoticeShown")) {
                    data.putBoolean("oneWayNoticeShown", true);
                    player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
                    player.sendSystemMessage(Component.translatable("message.twilight_wonderland.portal_one_way_notice")
                            .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
                }
            }
        }
        if (entering && allowReturn) createReturnPortal(target, moved, kind);
        return moved;
    }

    private record WonderlandTeleporter(BlockPos feet) implements ITeleporter {
        @Override
        public PortalInfo getPortalInfo(Entity entity, ServerLevel target,
                                        Function<ServerLevel, PortalInfo> vanillaPortalInfo) {
            return new PortalInfo(Vec3.atBottomCenterOf(feet), Vec3.ZERO, entity.getYRot(), entity.getXRot());
        }

        @Override
        public Entity placeEntity(Entity entity, ServerLevel source, ServerLevel target, float yaw,
                                  Function<Boolean, Entity> repositionEntity) {
            return repositionEntity.apply(false);
        }
    }

    private static @Nullable BlockPos findLanding(Entity entity, ServerLevel source, ServerLevel target) {
        double scale = DimensionType.getTeleportationScale(source.dimensionType(), target.dimensionType());
        BlockPos mapped = target.getWorldBorder().clampToBounds(entity.getX() * scale, entity.getY(), entity.getZ() * scale);
        BlockPos nearMapped = findSafeNear(target, entity, mapped);
        return nearMapped != null ? nearMapped : findSafeNear(target, entity, target.getSharedSpawnPos());
    }

    private static @Nullable BlockPos findSafeNear(ServerLevel level, Entity entity, BlockPos center) {
        if (isSafeLanding(level, entity, center)) return center;
        for (BlockPos column : BlockPos.withinManhattan(center, LANDING_RADIUS, 0, LANDING_RADIUS)) {
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            level.getChunk(column);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            BlockPos feet = column.atY(y);
            if (isSafeLanding(level, entity, feet)) return feet;
        }
        return null;
    }

    private static boolean isSafeLanding(ServerLevel level, Entity entity, BlockPos feet) {
        AABB box = entity.getBoundingBox().move(Vec3.atBottomCenterOf(feet).subtract(entity.position()));
        var border = level.getWorldBorder();
        if (feet.getY() <= level.getMinBuildHeight() || box.minY < level.getMinBuildHeight()
                || box.maxY > level.getMaxBuildHeight()
                || box.minX < border.getMinX() || box.maxX > border.getMaxX()
                || box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ()) return false;
        for (int x = (int) Math.floor(box.minX) >> 4; x <= (int) Math.floor(box.maxX) >> 4; x++) {
            for (int z = (int) Math.floor(box.minZ) >> 4; z <= (int) Math.floor(box.maxZ) >> 4; z++) {
                level.getChunk(x, z);
            }
        }
        BlockPos floor = feet.below();
        if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                || !level.noCollision(entity, box) || level.containsAnyLiquid(box)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.1, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            var state = level.getBlockState(pos);
            if (state.is(BlockTags.PORTALS) || state.getBlock() instanceof WonderlandPortalBlock
                    || state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.MAGMA_BLOCK)
                    || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POWDER_SNOW)
                    || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POINTED_DRIPSTONE)) return false;
        }
        return true;
    }

    private static void createReturnPortal(ServerLevel level, Entity arrived, PortalKind kind) {
        BlockPos firstSite = null;
        for (BlockPos origin : BlockPos.withinManhattan(arrived.blockPosition().below(),
                RETURN_PORTAL_RADIUS, 0, RETURN_PORTAL_RADIUS)) {
            if (!level.hasChunkAt(origin)) continue;
            if (PortalShape.hasUsablePortal(level, origin)) return;
            if (firstSite == null && PortalShape.canPlaceReturn(level, origin, false)) {
                // Leave the entire landing hitbox supported and outside the new portal surface.
                AABB interior = new AABB(origin, origin.offset(PortalShape.WIDTH, 5, PortalShape.WIDTH));
                if (!interior.intersects(arrived.getBoundingBox())) firstSite = origin.immutable();
            }
        }
        if (firstSite != null) PortalShape.createReturn(level, firstSite, kind, false);
    }

    private PortalTravel() {
    }
}
