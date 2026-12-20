package dev.twilightwonderland.client.timestop;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.timestop.TimeStopNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Client-side mirror of active spherical Time Stop zones in the current dimension.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientTimeStopState {
    public static final class ClientZone {
        public final UUID ownerId;
        public final Vec3 center;
        public final double radius;
        public final double radiusSqr;
        public final int maxTicks;
        public int remainingTicks;
        public int elapsedTicks;

        ClientZone(TimeStopNetwork.ZoneSnapshot s) {
            this.ownerId = s.ownerId();
            this.center = new Vec3(s.x(), s.y(), s.z());
            this.radius = s.radius();
            this.radiusSqr = s.radius() * s.radius();
            this.maxTicks = Math.max(1, s.maxTicks());
            this.remainingTicks = Math.max(0, s.remainingTicks());
            this.elapsedTicks = Math.max(0, this.maxTicks - this.remainingTicks);
        }

        public boolean contains(Vec3 pos) {
            return pos.distanceToSqr(center) <= radiusSqr;
        }

        public boolean intersects(AABB box) {
            if (box == null) return false;
            double cx = Mth.clamp(center.x, box.minX, box.maxX);
            double cy = Mth.clamp(center.y, box.minY, box.maxY);
            double cz = Mth.clamp(center.z, box.minZ, box.maxZ);
            double dx = cx - center.x;
            double dy = cy - center.y;
            double dz = cz - center.z;
            return dx * dx + dy * dy + dz * dz <= radiusSqr;
        }
    }

    @Nullable private static ClientLevel scene;
    private static final List<ClientZone> ZONES = new ArrayList<>();

    public static void syncZones(ResourceLocation dimensionId, List<TimeStopNetwork.ZoneSnapshot> snapshots) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(dimensionId)) return;
        scene = level;
        ZONES.clear();
        for (TimeStopNetwork.ZoneSnapshot s : snapshots) {
            ZONES.add(new ClientZone(s));
        }
    }

    public static List<ClientZone> activeZones() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != scene) {
            return List.of();
        }
        return ZONES;
    }

    public static boolean isLocalPlayerStoppingTime() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        UUID id = mc.player.getUUID();
        for (ClientZone z : activeZones()) {
            if (z.ownerId.equals(id) && z.remainingTicks > 0) return true;
        }
        return false;
    }

    public static boolean isCameraInsideAnyZone(Vec3 camPos) {
        for (ClientZone z : activeZones()) {
            if (z.remainingTicks > 0 && z.contains(camPos)) return true;
        }
        return false;
    }

    public static boolean isEntityFrozen(@Nullable Entity entity) {
        if (entity == null || ZONES.isEmpty() || entity.level() != scene || entity.isRemoved()) return false;
        Entity subject = entity instanceof PartEntity<?> part ? part.getParent() : entity;
        if (subject == null || subject.isRemoved() || subject instanceof Player || subject instanceof WonderlandCompanion
                || WonderlandConfig.watchExempt(subject.getType())) return false;
        List<ClientZone> zones = activeZones();
        if (zones.isEmpty()) return false;
        Vec3 pos = subject.position();
        AABB box = subject.getBoundingBox();
        PartEntity<?>[] parts = subject.isMultipartEntity() ? subject.getParts() : null;
        for (ClientZone z : zones) {
            if (z.remainingTicks <= 0) continue;
            if (z.contains(pos) || z.intersects(box)) {
                return true;
            }
            if (parts != null) {
                for (PartEntity<?> part : parts) {
                    if (part != null && part.getBbWidth() > 0.0F && part.getBbHeight() > 0.0F
                            && (z.contains(part.position()) || z.intersects(part.getBoundingBox()))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ZONES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        if (mc.level == null || mc.level != scene) {
            clear();
            return;
        }
        for (ClientZone z : ZONES) {
            if (z.remainingTicks > 0) z.remainingTicks--;
            z.elapsedTicks++;
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() == scene) clear();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void clear() {
        ZONES.clear();
        scene = null;
    }

    private ClientTimeStopState() {}
}
