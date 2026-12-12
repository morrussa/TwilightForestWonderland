package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.lake.ClientLakeSonar;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server-to-client underwater Tracer Sonar pulse channel.
 * Firing a Tracer Cartridge into or beneath water emits a resonant sonar pulse that briefly
 * highlights sunken loot containers, Tear Crystal Clusters, Tear Vents, Ward Drain Grates,
 * and submerged living entities while clearing underwater fog.
 */
public final class LakeSonarNetwork {
    private static final String VERSION = "1";
    private static final int MAX_TARGETS_PER_GROUP = 48;
    public static final double BASE_SONAR_RADIUS = 22.0D;
    public static final int SONAR_DURATION_TICKS = 120; // 6 seconds

    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "lake_sonar"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.messageBuilder(SonarPulsePacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SonarPulsePacket::encode)
                .decoder(SonarPulsePacket::decode)
                .consumerMainThread(SonarPulsePacket::handle)
                .add();
    }

    /**
     * Scans loaded chunks around a submerged Tracer impact and sends a lightweight sonar ping
     * to the shooter (and nearby tracking players).
     */
    public static void triggerTracerSonar(ServerLevel level, ServerPlayer shooter, Vec3 center, boolean hasPearlWeight) {
        double radius = BASE_SONAR_RADIUS + (hasPearlWeight ? DivingPearlWeightItem.BONUS_SONAR_RADIUS : 0.0D);
        double radiusSq = radius * radius;
        int rInt = Mth.ceil(radius);

        List<BlockPos> lootPositions = new ArrayList<>();
        List<BlockPos> crystalPositions = new ArrayList<>();
        List<BlockPos> ventPositions = new ArrayList<>();

        int minCx = Mth.floor(center.x - rInt) >> 4;
        int maxCx = Mth.floor(center.x + rInt) >> 4;
        int minCz = Mth.floor(center.z - rInt) >> 4;
        int maxCz = Mth.floor(center.z + rInt) >> 4;

        // 1. Fast block-entity scan for unopened sunken loot containers
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var be : chunk.getBlockEntities().values()) {
                    if (lootPositions.size() >= MAX_TARGETS_PER_GROUP) break;
                    if (!(be instanceof RandomizableContainerBlockEntity container)) continue;
                    BlockPos pos = be.getBlockPos();
                    if (Vec3.atCenterOf(pos).distanceToSqr(center) > radiusSq) continue;
                    if (!container.saveWithoutMetadata().contains(RandomizableContainerBlockEntity.LOOT_TABLE_TAG, Tag.TAG_STRING)) {
                        continue;
                    }
                    if (isSubmergedOrNearWater(level, pos)) {
                        lootPositions.add(pos.immutable());
                    }
                }
            }
        }

        // 2. Bounded vertical block scan for Tear Crystal Clusters, Tear Vents, and Ward Drain Grates
        int minY = Math.max(level.getMinBuildHeight() + 1, Mth.floor(center.y - rInt));
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(center.y + rInt));
        int minX = Mth.floor(center.x - rInt);
        int maxX = Mth.floor(center.x + rInt);
        int minZ = Mth.floor(center.z - rInt);
        int maxZ = Mth.floor(center.z + rInt);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double dx = (x + 0.5D) - center.x;
                double dz = (z + 0.5D) - center.z;
                double horizSq = dx * dx + dz * dz;
                if (horizSq > radiusSq) continue;
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                for (int y = minY; y <= maxY; y++) {
                    double dy = (y + 0.5D) - center.y;
                    if (horizSq + dy * dy > radiusSq) continue;
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.is(WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER.get())
                            || state.is(WonderlandLakeContent.WARD_DRAIN_GRATE.get())) {
                        if (crystalPositions.size() < MAX_TARGETS_PER_GROUP) {
                            crystalPositions.add(cursor.immutable());
                        }
                    } else if (state.is(WonderlandLakeContent.TEAR_VENT.get())) {
                        if (ventPositions.size() < MAX_TARGETS_PER_GROUP) {
                            ventPositions.add(cursor.immutable());
                        }
                    }
                }
            }
        }

        // 3. Submerged living entities within radius
        List<Integer> entityIds = new ArrayList<>();
        AABB box = new AABB(center, center).inflate(radius);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != shooter && e.isAlive() && !e.isSpectator() && e.isInWater())) {
            if (entityIds.size() >= MAX_TARGETS_PER_GROUP) break;
            if (entity.position().distanceToSqr(center) <= radiusSq) {
                entityIds.add(entity.getId());
            }
        }

        SonarPulsePacket packet = new SonarPulsePacket(
                center, (float) radius, SONAR_DURATION_TICKS,
                lootPositions, crystalPositions, ventPositions, entityIds);
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> shooter), packet);

        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.95F, 0.72F);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.CONDUIT_ACTIVATE, SoundSource.PLAYERS, 0.55F, 1.35F);
        level.sendParticles(ParticleTypes.GLOW, center.x, center.y, center.z, 22, 0.75D, 0.75D, 0.75D, 0.04D);
        level.sendParticles(ParticleTypes.BUBBLE_POP, center.x, center.y, center.z, 16, 0.55D, 0.55D, 0.55D, 0.05D);
    }

    private static boolean isSubmergedOrNearWater(ServerLevel level, BlockPos pos) {
        if (level.getFluidState(pos).is(FluidTags.WATER)) return true;
        if (level.getFluidState(pos.above()).is(FluidTags.WATER)) return true;
        if (level.getFluidState(pos.above(2)).is(FluidTags.WATER)) return true;
        for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (level.getFluidState(pos.relative(dir)).is(FluidTags.WATER)) return true;
        }
        return false;
    }

    public record SonarPulsePacket(
            Vec3 center,
            float radius,
            int durationTicks,
            List<BlockPos> lootPositions,
            List<BlockPos> crystalPositions,
            List<BlockPos> ventPositions,
            List<Integer> entityIds
    ) {
        static void encode(SonarPulsePacket packet, FriendlyByteBuf buf) {
            buf.writeDouble(packet.center.x);
            buf.writeDouble(packet.center.y);
            buf.writeDouble(packet.center.z);
            buf.writeFloat(packet.radius);
            buf.writeVarInt(packet.durationTicks);
            writePositions(buf, packet.lootPositions);
            writePositions(buf, packet.crystalPositions);
            writePositions(buf, packet.ventPositions);
            buf.writeVarInt(Math.min(MAX_TARGETS_PER_GROUP, packet.entityIds.size()));
            for (int i = 0; i < Math.min(MAX_TARGETS_PER_GROUP, packet.entityIds.size()); i++) {
                buf.writeVarInt(packet.entityIds.get(i));
            }
        }

        static SonarPulsePacket decode(FriendlyByteBuf buf) {
            Vec3 center = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            float radius = Mth.clamp(buf.readFloat(), 4.0F, 64.0F);
            int duration = Mth.clamp(buf.readVarInt(), 20, 400);
            List<BlockPos> loot = readPositions(buf);
            List<BlockPos> crystals = readPositions(buf);
            List<BlockPos> vents = readPositions(buf);
            int entityCount = Math.min(MAX_TARGETS_PER_GROUP, Math.max(0, buf.readVarInt()));
            List<Integer> ids = new ArrayList<>(entityCount);
            for (int i = 0; i < entityCount; i++) {
                ids.add(buf.readVarInt());
            }
            return new SonarPulsePacket(center, radius, duration, loot, crystals, vents, ids);
        }

        static void handle(SonarPulsePacket packet, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientLakeSonar.onSonarPulse(packet)));
            ctx.get().setPacketHandled(true);
        }

        private static void writePositions(FriendlyByteBuf buf, List<BlockPos> list) {
            int count = Math.min(MAX_TARGETS_PER_GROUP, list.size());
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                buf.writeBlockPos(list.get(i));
            }
        }

        private static List<BlockPos> readPositions(FriendlyByteBuf buf) {
            int count = Math.min(MAX_TARGETS_PER_GROUP, Math.max(0, buf.readVarInt()));
            List<BlockPos> out = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                out.add(buf.readBlockPos());
            }
            return out;
        }
    }

    private LakeSonarNetwork() {}
}
