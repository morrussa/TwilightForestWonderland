package dev.twilightwonderland.client.lake;

import com.mojang.blaze3d.platform.InputConstants;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.ClientCompanionState;
import dev.twilightwonderland.client.companion.PocketWatchCommandWheel;
import dev.twilightwonderland.client.companion.RabbitHugCinematicClient;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import dev.twilightwonderland.client.item.DealerScene;
import dev.twilightwonderland.client.lich.LichGrabCinematicClient;
import dev.twilightwonderland.lake.PastRabbitNetwork;
import dev.twilightwonderland.lake.PastWatchTarget;
import dev.twilightwonderland.mixin.ArrowInGroundAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class PastWatchClient {
    private static final KeyMapping REWIND = new KeyMapping("key.twilight_wonderland.past_watch",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.twilight_wonderland");
    private static final DustParticleOptions TIDE = new DustParticleOptions(new Vector3f(0.28F, 0.95F, 0.84F), 0.68F);
    private static final Map<Entity, Wake> WAKES = new IdentityHashMap<>();
    private static Entity aimed;

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Keys {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(REWIND);
        }
    }

    private static final class Wake {
        final UUID owner;
        final double[] path;
        Vec3 last;
        int age;

        Wake(UUID owner, double[] path, Vec3 start) {
            this.owner = owner;
            this.path = path;
            last = start;
        }
    }

    public static void sync(int id, UUID uuid, UUID owner, double[] path) {
        var level = Minecraft.getInstance().level;
        Entity target = level == null ? null : level.getEntity(id);
        if (target == null || !target.getUUID().equals(uuid)) return;
        if (path.length == 0) {
            Wake previous = WAKES.remove(target);
            if (previous != null && target instanceof AbstractArrow arrow && !previous.last.equals(target.position())) {
                ((ArrowInGroundAccessor) arrow).twilightWonderland$setInGround(false);
            }
        } else {
            WAKES.put(target, new Wake(owner, path, target.position()));
        }
    }

    public static boolean rewinding() {
        var player = Minecraft.getInstance().player;
        if (player == null || WAKES.isEmpty()) return false;
        for (Wake wake : WAKES.values()) if (wake.owner.equals(player.getUUID())) return true;
        return false;
    }

    /** Mobs already lerp server movement. Loose objects would integrate gravity on top of it. */
    public static boolean skipPhysics(Entity entity) {
        Wake wake = WAKES.get(entity);
        if (wake == null || entity instanceof Mob) return false;
        if (entity instanceof AbstractArrow arrow && !wake.last.equals(entity.position())) {
            ((ArrowInGroundAccessor) arrow).twilightWonderland$setInGround(false);
        }
        entity.xOld = entity.xo = wake.last.x;
        entity.yOld = entity.yo = wake.last.y;
        entity.zOld = entity.zo = wake.last.z;
        wake.last = entity.position();
        return true;
    }

    private static boolean canUse(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.screen == null && mc.getOverlay() == null
                && mc.player.isAlive() && !mc.player.isSpectator() && (!mc.player.isUsingItem() || rewinding())
                && PastWatchTarget.holding(mc.player) && !PocketWatchCommandWheel.showsWheel(mc)
                && !GuillotineCinematicClient.isLockingInput() && !RabbitHugCinematicClient.isLockingInput()
                && !PastRabbitStrangleCinematicClient.isLockingInput() && !LichGrabCinematicClient.isLockingInput()
                && !DealerScene.isAwakening();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        boolean pressed = false;
        while (REWIND.consumeClick()) pressed = true;
        if (mc.isPaused()) return;
        boolean usable = canUse(mc);
        if (pressed && usable) PastRabbitNetwork.requestRewind();
        aimed = usable && !ClientCompanionState.isEmbodiedAsRabbit() && !rewinding() ? PastWatchTarget.pick(mc.player) : null;
        if (WAKES.isEmpty()) return;
        WAKES.entrySet().removeIf(entry -> {
            Entity target = entry.getKey();
            Wake wake = entry.getValue();
            if (target.isRemoved() || target.level() != mc.level || ++wake.age > wake.path.length / 3 + 5) return true;
            double y = target.getBbHeight() * 0.48;
            double radius = 0.2 + target.getBbWidth() * 0.56;
            for (int i = 0; i < 3; i++) {
                double angle = -wake.age * 0.39 + i * Math.PI * 2 / 3;
                mc.level.addParticle(TIDE, target.getX() + radius * Math.cos(angle),
                        target.getY() + y * (1 + 0.55 * Math.sin(angle)), target.getZ() + radius * Math.sin(angle),
                        0, 0.012, 0);
            }
            if (wake.age % 4 == 1) {
                mc.level.addParticle(ParticleTypes.BUBBLE_POP, target.getX(), target.getY() + y, target.getZ(), 0, 0.04, 0);
                for (int i = wake.age * 3; i < wake.path.length; i += 5 * 3) {
                    mc.level.addParticle(TIDE, wake.path[i], wake.path[i + 1] + y, wake.path[i + 2], 0, 0, 0);
                }
            }
            return false;
        });
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || !canUse(mc) || ClientCompanionState.isEmbodiedAsRabbit()) return;
        boolean active = rewinding();
        if (!active && (aimed == null || aimed.isRemoved())) return;
        var key = REWIND.getTranslatedKeyMessage();
        Component prompt = active ? Component.translatable("hud.twilight_wonderland.past_watch.stop", key)
                : Component.translatable("hud.twilight_wonderland.past_watch.aim", key, aimed.getDisplayName());
        var graphics = event.getGuiGraphics();
        graphics.drawCenteredString(mc.font, prompt, graphics.guiWidth() / 2, graphics.guiHeight() / 2 + 15, 0xFF9FF3DF);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            WAKES.clear();
            aimed = null;
        }
    }

    private PastWatchClient() {}
}
