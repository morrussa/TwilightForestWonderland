package dev.twilightwonderland.sen;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class CheshireGuidance {
    private static final Map<ServerPlayer, Long> NEXT_HINT = new WeakHashMap<>();

    /** Displacement, not velocity: the client eases along this short path over 3 seconds. */
    public record Hint(Vec3 origin, Vec3 drift) {}

    public static boolean eligible(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isSleeping()
                && player.level().dimension().equals(WonderlandLevels.KEY)
                && PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (!eligible(player)) {
            NEXT_HINT.remove(player);
            return;
        }
        long now = player.serverLevel().getGameTime();
        long next = NEXT_HINT.computeIfAbsent(player, p -> now + 40 + p.getRandom().nextInt(40));
        if (now < next) return;
        Optional<Hint> hint = createHint(player);
        int interval = WonderlandConfig.CHESHIRE_HINT_INTERVAL.get();
        NEXT_HINT.put(player, now + (hint.isPresent() ? interval + player.getRandom().nextInt(interval / 3 + 1) : 80));
        if (player.connection != null) hint.ifPresent(value -> player.serverLevel().sendParticles(
                player, WonderlandParticles.CHESHIRE_GRIN.get(), true,
                value.origin.x, value.origin.y, value.origin.z, 0,
                value.drift.x, value.drift.y, value.drift.z, 1));
    }

    public static Optional<Hint> createHint(ServerPlayer player) {
        if (!eligible(player)) return Optional.empty();
        ServerLevel level = player.serverLevel();
        int searchRadius = WonderlandConfig.CHESHIRE_SEARCH_RADIUS.get();
        if (player.isInWater() || level.getFluidState(player.blockPosition().below()).is(net.minecraft.tags.FluidTags.WATER)) {
            searchRadius = Math.min(64, searchRadius + 14);
        }
        return findTarget(level, player.getEyePosition(), searchRadius)
                .flatMap(target -> {
                    Vec3 look = player.getLookAngle();
                    Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
                    if (forward.lengthSqr() < 0.01) forward = Vec3.directionFromRotation(0, player.getYRot());
                    Vec3 eye = player.getEyePosition();
                    Vec3 origin = unobstructedEnd(player, eye, eye.add(forward.scale(2.8)).add(0, 0.15, 0));
                    if (origin.distanceToSqr(eye) < 0.64) return Optional.empty();
                    Vec3 direction = Vec3.atCenterOf(target).subtract(origin).normalize();
                    // Allow Cheshire's grin to plunge downward into lakes toward submerged treasure chests!
                    boolean sunkenTarget = target.getY() < eye.y - 2.0D
                            && (level.getFluidState(target.above()).is(net.minecraft.tags.FluidTags.WATER)
                            || level.getFluidState(target).is(net.minecraft.tags.FluidTags.WATER)
                            || level.getFluidState(target.above(2)).is(net.minecraft.tags.FluidTags.WATER));
                    double minY = sunkenTarget ? -0.85D : -0.25D;
                    direction = new Vec3(direction.x, Mth.clamp(direction.y, minY, 0.25D), direction.z).normalize();
                    Vec3 drift = unobstructedEnd(player, origin, origin.add(direction.scale(3))).subtract(origin);
                    return drift.lengthSqr() < 0.25 ? Optional.empty() : Optional.of(new Hint(origin, drift));
                });
    }

    public static Optional<BlockPos> findTarget(ServerLevel level, Vec3 eye, int radius) {
        BlockPos closest = null;
        double bestDistance = radius * radius;
        int minX = Mth.floor(eye.x - radius) >> 4, maxX = Mth.floor(eye.x + radius) >> 4;
        int minZ = Mth.floor(eye.z - radius) >> 4, maxZ = Mth.floor(eye.z + radius) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            // Never request/generate chunks just to show an ambient hint.
            LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null) continue;
            for (var entity : chunk.getBlockEntities().values()) {
                double distance = Vec3.atCenterOf(entity.getBlockPos()).distanceToSqr(eye);
                if (distance < 16 || distance > bestDistance
                        || !(entity instanceof RandomizableContainerBlockEntity container)) continue;
                // Inspect metadata only. isEmpty/getItem would unpack the loot table prematurely.
                if (!container.saveWithoutMetadata().contains(RandomizableContainerBlockEntity.LOOT_TABLE_TAG, Tag.TAG_STRING)) continue;
                closest = entity.getBlockPos().immutable();
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(closest);
    }

    private static Vec3 unobstructedEnd(ServerPlayer player, Vec3 from, Vec3 to) {
        var hit = player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.MISS) return to;
        double distance = Math.max(0, from.distanceTo(hit.getLocation()) - 0.4);
        return from.add(to.subtract(from).normalize().scale(distance));
    }

    private CheshireGuidance() {}
}
